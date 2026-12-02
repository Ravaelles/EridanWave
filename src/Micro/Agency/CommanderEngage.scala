package Micro.Agency
import Debugging.Probe
import Debugging.ErrorLedger
import Lifecycle.With
import Mathematics.Points.{Pixel, Points, Tile}
import Micro.Coordination.Pushing._
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.Techs.Tech
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.?
import Micro.Actions.BehaviorContract
import Micro.Actions.Combat.Decisioning.Combat.Dress.ApproachEnemyFormation
/** See Commander: role-grouped delegates behind the facade. */
object CommanderEngage extends BehaviorContract {
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  private[Micro] def acceptableAttackFrom(unit: FriendlyUnitInfo, target: UnitInfo, attackFrom: Pixel): Boolean = {
    if ( ! target.visible && target.pixelDistanceCenter(attackFrom) > 16)                         false
    else if (unit.inRangeToAttackFrom(target, attackFrom))                                        true
    else if (unit.pixelsToGetInRange(target) <= unit.pixelsToGetInRangeFrom(target, attackFrom))  false
    else                                                                                          true
  }
  private[Micro] def attack(unit: FriendlyUnitInfo): Unit = unit.agent.toAttack.foreach(attack(unit, _))
  private[Micro] def attack(unit: FriendlyUnitInfo, target: UnitInfo): Unit = {
    // Vanguard leash (owner order): a drill-bound hull ahead of its pack
    // never walks a duel out - neither by attack nor by the arrival move
    // behind it. The drill owns the frame: hold the line while the pack
    // catches up, the fallback leg below owns the feet. In-range volleys
    // keep flowing; hulls outside the drill (retreats, duels, lone
    // wolves, far anchors) never drill.
    if ( ! unit.inRangeToAttack(target) &&
      Tactic.Squads.MarchOrders.assemblyHolding(unit) &&
      Micro.Actions.Combat.Decisioning.Combat.Dress.ApproachEnemyFormation.aheadOfPack(unit)) {
      ErrorLedger.note(
        "drillLeashAttack.at." + unit.unitClass.toString,
        ErrorLedger.Priority.Low,
        f"unit ${unit.id} frame ${With.frame} stood down ahead of the pack")

      return
    }

    unit.agent.toAttack = Some(target)
    lazy val attackFrom = unit.agent.perch.pixel.filter(acceptableAttackFrom(unit, target, _)).getOrElse(unit.agent.choosePerch()())
    if (Protoss.Reaver(unit)) {
      if (unit.loaded)  CommanderCore.pushAway    (unit, attackFrom, TrafficPriorities.Bump)
      else              CommanderCore.pushThrough (unit, attackFrom, TrafficPriorities.Bump)
    } else if ( ! target.visible || ! unit.inRangeToAttack(target)) {
      CommanderCore.pushThrough(unit, attackFrom, TrafficPriorities.Nudge)
    }
    unit.agent.setRideGoal(attackFrom)
    CommanderCore.leadFollower(unit, attack(_, target))
    unit.agent.tryingToMove = unit.pixelsToGetInRange(target) > CommanderCore.tryingToMoveThreshold
    if (unit.unready) return

    if (airliftUnload(unit, target, attackFrom)) return
    if ( ! Zerg.Lurker(unit) && CommanderCore.autoUnburrow(unit)) return
    if (interceptorTarget(unit, target, attackFrom)) return
    if (carrierChase(unit, target, attackFrom)) return
    if (lurkerSiege(unit, target, attackFrom)) return
    if (closeIn(unit, target)) return
    if (issueAttack(unit, target)) return

    CommanderMove.move(unit, attackFrom)
  }

  // Airlifted cargo landing on its target: board out instead of fighting
  // from the hall, unless a Reaver has no scarab path to the target.
  private def airliftUnload(unit: FriendlyUnitInfo, target: UnitInfo, attackFrom: => Pixel): Boolean = {
    if ( ! unit.airlifted) return false
    if ( ! (unit.pixelDistanceCenter(attackFrom) < ?(unit.agent.isPrimaryPassenger, 32, 64) || unit.pixelsToGetInRange(target) <= ?(unit.agent.isPrimaryPassenger, 16, 48))) return false

    if ( ! Protoss.Reaver(unit) || unit.hasScarabPathTo(target, unit.pixel)) CommanderTransport.requestUnload(unit)
    CommanderCore.sleep(unit) //  Although we're not doing anything, it's important to sleep here so we don't keep executing and change our ride goal

    true
  }

  // Interceptors are not a target: attack-move at the firing position so
  // the shots catch whatever the Carrier sends out.
  private def interceptorTarget(unit: FriendlyUnitInfo, target: UnitInfo, attackFrom: => Pixel): Boolean = {
    if ( ! Protoss.Interceptor(target)) return false

    CommanderMove.attackMove(unit, attackFrom)

    true
  }

  // Grounded guns on a Carrier attack-move off cooldown: the Interceptors
  // die on the way in even when no route to the hull exists.
  private def carrierChase(unit: FriendlyUnitInfo, target: UnitInfo, attackFrom: => Pixel): Boolean = {
    if ( ! (Protoss.Carrier(target) && unit.readyForAttackOrder(target) && ! unit.inRangeToAttack(target) && ! unit.flying)) return false

    CommanderMove.attackMove(unit, attackFrom)

    true
  }

  // Burrowed Lurkers hold their spine: burrow in range, walk up otherwise.
  private def lurkerSiege(unit: FriendlyUnitInfo, target: UnitInfo, attackFrom: => Pixel): Boolean = {
    if ( ! (Zerg.Lurker(unit) && ! unit.burrowed)) return false

    if (unit.inRangeToAttack(target)) {
      CommanderAbilities.burrow(unit)
    } else {
      CommanderMove.move(unit, attackFrom)
    }

    true
  }

  // Closing in: walk to a firing position by the target instead of
  // issuing a raw attack order. A raw order re-issued while walking
  // resets acceleration to a crawl (the sticking the safe-arrival math
  // guards against), so a shooter closing twenty tiles never arrives.
  // A designated victim is walked deliberately with a plain move:
  // attack-move would hand fire control to the engine's nearest
  // auto-acquire and split the line across whatever stands closest
  // (owner order: one victim, no opportunistic splits). Victimless
  // walking keeps attack-move. Kiting (in range but cooling) keeps the
  // move path below untouched.
  private def closeIn(unit: FriendlyUnitInfo, target: UnitInfo): Boolean = {
    if ( ! (unit.canMove && ! unit.inRangeToAttack(target))) return false

    if (unit.agent.toAttack.exists(_.alive)) {
      CommanderMove.move(unit, unit.pixelToFireAtExhaustive(target))
      Probe.note("Order", unit.id, s"closein act=${unit.agent.lastAction.getOrElse("-")}")

      return true
    }

    CommanderMove.attackMove(unit, unit.pixelToFireAtExhaustive(target))
    Probe.note("Order", unit.id, s"attackmove act=${unit.agent.lastAction.getOrElse("-")}")

    true
  }

  // Attack command only when deliberate: a new target, an overdue shot
  // while already engaging, or Carrier warmup spam. Anything else keeps
  // the move path instead of resetting acceleration every frame.
  private def issueAttack(unit: FriendlyUnitInfo, target: UnitInfo): Boolean = {
    // Allow deliberate repositioning between shots
    var useAttackCommand    = unit.readyForAttackOrder(target) || unit.inRangeToAttack(target)
    useAttackCommand      ||= unit.unitClass.melee
    useAttackCommand      ||= ! unit.canMove
    useAttackCommand      ||= unit.flying && unit.readyForAttackOrder(target) // Flying units can attack directly but if repositioning between shots need a move command
    useAttackCommand      ||= unit.framesToGetInRange(target) <= With.latency.latencyFrames + Math.max(unit.cooldownLeft, With.reaction.agencyAverage)
    useAttackCommand      &&= target.visible
    if ( ! useAttackCommand) return false

    // Order-continuity latch (owner order): no re-attack on the step's
    // heels - a go issued inside the window keeps the frame unless the
    // gun truly speaks here (geometric range, ready gun). Grid ghosts
    // and cooling guns keep walking instead of resetting acceleration
    // on the edge; the step below owns those frames instead.
    Debugging.FlapLedger.lastOrder(unit.id) match {
      case Some((last, lastFrame))
        if (last == Debugging.FlapLedger.MoveKind || last == Debugging.FlapLedger.AttackMoveKind) &&
          With.frame - lastFrame <= OrderLatch.flapWindowFrames &&
          ! OrderLatch.allowsAttack(
            Micro.Actions.Combat.Decisioning.Combat.Shared.VolleyDiscipline.geometricallyInRange(
              unit.pixelsToGetInRange(target), 0.0),
            unit.readyForAttackOrder(target)) =>
        ErrorLedger.note(
          "latchHoldsAttack.at." + unit.unitClass.toString,
          ErrorLedger.Priority.Low,
          f"unit ${unit.id} frame ${With.frame} target ${target.id}")

        return false

      case _ =>
    }

    lazy val moving           = unit.moving
    lazy val alreadyInRange   = unit.inRangeToAttack(target)
    lazy val overdueToAttack  = unit.cooldownLeft == 0 && With.framesSince(unit.lastFrameStartingAttack) > 2.0 * unit.cooldownMaxAirGround
    lazy val thisIsANewTarget = ! unit.orderTarget.contains(target)
    val shouldOrder = (
      thisIsANewTarget
        || (overdueToAttack && (moving || alreadyInRange))
        || (target.isFriendly && Protoss.Carrier(unit))) // Carrier warmup; spam attack to avoid actually doing damage
    if (shouldOrder) {
      CommanderCore.issueOrder(unit, OrderIssuer.EngageAttack) {
        unit.bwapiUnit.attack(target.bwapiUnit)
        Debugging.FlapLedger.note(unit.id, unit.unitClass.toString, Debugging.FlapLedger.AttackKind, With.frame)
        Probe.note("Order", unit.id, s"attack #${target.id} act=${unit.agent.lastAction.getOrElse("-")}")
        target.addFutureAttack(unit)
        CommanderCore.sleepAttack(unit)
      }
    } else {
      CommanderCore.sleep(unit)
    }

    true
  }
  // Return the waypoint or a nearby point with collision clearance, or None if none fits.
  // BW treats touching outer collision boxes as a unit destination. Keep a pixel of clearance.
  private[Micro] def useTech(unit: FriendlyUnitInfo, tech: Tech): Unit = {
    if (With.framesSince(unit.agent.lastStim) < TechCooldowns.recastFrames(tech)) return

    if (TechCooldowns.recastFrames(tech) > 0) unit.agent.lastStim = With.frame

    CommanderCore.ready(unit) {
      CommanderCore.issueOrder(unit, OrderIssuer.EngageTech) {
        unit.bwapiUnit.useTech(tech.bwapiTech)
        CommanderCore.sleep(unit)
      }
    }
  }
  private[Micro] def useTechOnUnit(unit: FriendlyUnitInfo, tech: Tech, target: UnitInfo): Unit = {
    unit.agent.setRideGoal(target.pixel)
    CommanderCore.ready(unit) {
      CommanderCore.issueOrder(unit, OrderIssuer.EngageTechOnUnit) {
        unit.bwapiUnit.useTech(tech.bwapiTech, target.bwapiUnit)
        TechCooldowns.after(tech).map(CommanderCore.sleep(unit, _)).getOrElse(CommanderCore.sleep(unit))
      }
    }
  }
  private[Micro] def useTechOnPixel(unit: FriendlyUnitInfo, tech: Tech, target: Pixel): Unit = {
    unit.agent.setRideGoal(target)
    CommanderCore.ready(unit) {
      CommanderCore.issueOrder(unit, OrderIssuer.EngageTechOnPixel) {
        unit.bwapiUnit.useTech(tech.bwapiTech, target.bwapi)
        TechCooldowns.after(tech).map(CommanderCore.sleep(unit, _)).getOrElse(CommanderCore.sleepAttack(unit))
      }
    }
  }
}


