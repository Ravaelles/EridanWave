package Micro.Agency
import Debugging.{ErrorLedger, Probe, VolleyWaste}
import Lifecycle.With
import Mathematics.Maff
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
  /**
   * Deliberate attack (thin seam over the firing solution): with
   * skipCloseIn the hull issues the attack order at once instead of
   * walking to a firing position first - re-moving to re-aim resets
   * turn and windup and the volley never leaves (1Drag_v_1Zeal f23
   * order, f29 5px closein re-aim, damage f49 instead of ~f35). Set it
   * only when the victim already sits at firing distance (the forced
   * window owns that verdict) - longer walks need closeIn's pathed
   * move, and the engine would chase without our pathing.
   */
  private[Micro] def attack(unit: FriendlyUnitInfo, target: UnitInfo, skipCloseIn: Boolean = false): Unit = {
    // Weaponless hulls never attack (owner order, Shuttle grind): a
    // Shuttle, Observer or Templar issued an attack order chases instead
    // of fleeing or holding - the order also overwrites the flee that
    // owns the frame. Carriers keep their interceptor launch through
    // the same door.
    if ( ! unit.canAttack && ! Protoss.Carrier(unit)) return
    // Vanguard leash (owner order): a drill-bound hull ahead of its pack
    // never walks a duel out - neither by attack nor by the arrival move
    // behind it. The drill owns the frame: hold the line while the pack
    // catches up, the fallback leg below owns the feet. In-range volleys
    // keep flowing; hulls outside the drill (retreats, duels, lone
    // wolves, far anchors) never drill.
    if ( ! unit.inRangeToAttack(target) &&
      Tactic.Squads.MarchOrders.assemblyHolding(unit) &&
      Micro.Actions.Combat.Decisioning.Combat.Dress.DressSnapshot.aheadOfPack(unit)) {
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
    if ( ! skipCloseIn && closeIn(unit, target)) return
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

    // Standing blades attack-move, never close-in (owner order, 4+3Zeal):
    // a close-in Move to a firing position a step away never arrives
    // (deadband, arrival, traffic), so a designated victim a tile out
    // never gets chased while the hull stands loaded - the Close
    // stander the idle ledger counts. Attack-move walks and auto-swings
    // on contact; the re-aim concern below owns moving hulls only - a
    // standing hull protects no windup. Fighters only: retreats keep
    // the old walk out, ranged keep their kite approach.
    if (unit.unitClass.melee && unit.agent.shouldFight &&
      unit.pixelDistanceCenter(unit.previousPixel(VolleyWaste.idleLookbackFrames)) * Maff.inv32 < VolleyWaste.idleDriftTiles) {
      CommanderMove.attackMove(unit, target.pixel)
      Probe.note("Order", unit.id, s"standchase act=${unit.agent.lastAction.getOrElse("-")}")

      return true
    }

    // Hold a fresh chase (owner order, 4+3Zeal): an attackMove already
    // walking at this same victim keeps walking - overriding it with a
    // close-in Move every time the hull stalls restarts acceleration
    // and the walk never finishes (Close/Engage/Approach flapping
    // against Close/Engage/Chase). Only re-aim once the victim left
    // the chase pixel; retreats keep the old walk out.
    if (unit.agent.shouldFight &&
      unit.order == ProxyBwapi.Orders.AttackMove &&
      unit.orderTargetPixel.exists(_.pixelDistance(target.pixel) < 64.0)) {
      Probe.note("Order", unit.id, s"holdchase act=${unit.agent.lastAction.getOrElse("-")}")

      return true
    }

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
  // while already engaging, a stuck gun past three windows without a
  // volley, or Carrier warmup spam. Anything else keeps the move path
  // instead of resetting acceleration every frame.
  private def issueAttack(unit: FriendlyUnitInfo, target: UnitInfo): Boolean = {
    // Allow deliberate repositioning between shots
    var useAttackCommand    = unit.readyForAttackOrder(target) || unit.inRangeToAttack(target)
    useAttackCommand      ||= unit.unitClass.melee
    useAttackCommand      ||= ! unit.canMove
    useAttackCommand      ||= unit.flying && unit.readyForAttackOrder(target) // Flying units can attack directly but if repositioning between shots need a move command
    useAttackCommand      ||= unit.framesToGetInRange(target) <= With.latency.latencyFrames + Math.max(unit.cooldownLeft, With.reaction.agencyAverage)
    useAttackCommand      &&= target.visible
    if ( ! useAttackCommand) return false

    lazy val moving           = unit.moving
    lazy val alreadyInRange   = unit.inRangeToAttack(target)
    lazy val overdueToAttack  = unit.cooldownLeft == 0 && With.framesSince(unit.lastFrameStartingAttack) > 2.0 * unit.cooldownMaxAirGround
    // Stuck trigger (owner order): a hull ordered at a hittable victim
    // that starts no attack for three full periods is wedged, not
    // patient - cooldowns always expire on their own, so a gun still
    // hot past three windows never got its volley out. Re-issue instead
    // of sleeping forever on a stale order; normal duels fire inside a
    // period and never trip it.
    lazy val stuckAttacking = unit.cooldownLeft > 0 && With.framesSince(unit.lastFrameStartingAttack) > 3 * unit.cooldownMaxAirGround
    lazy val thisIsANewTarget = ! unit.orderTarget.contains(target)
    val shouldOrder = (
      thisIsANewTarget
        || ((overdueToAttack || stuckAttacking) && (moving || alreadyInRange))
        || (target.isFriendly && Protoss.Carrier(unit))) // Carrier warmup; spam attack to avoid actually doing damage
    if (shouldOrder) {
      // Drill order commitment (owner order): same twin-swap guard as the
      // move doors - a drilling hull keeps its attack on the same victim
      // instead of re-issuing it every wake and resetting acceleration
      // into the same walk. New victims, dodges and loaded volleys always
      // go through; only the identical re-issue waits out the clock.
      val sameVictim = unit.orderTarget.contains(target)
      val dodging = unit.agent.receivedPushPriority() >= TrafficPriorities.Dodge
      if ( ! dodging && sameVictim && OrderContinue.holdsDrillOrder(
        Tactic.Squads.MarchOrders.isDrilling(unit),
        OrderContinue.isTravelOrAttackOrder(unit.agent.lastOrderKind),
        With.frame - unit.agent.lastOrderFrame)) {
        Debugging.Probe.note("Order", unit.id, "drillhold")
        CommanderCore.sleepAttack(unit)
      } else {
        CommanderCore.issueOrder(unit, OrderIssuer.EngageAttack) {
          unit.bwapiUnit.attack(target.bwapiUnit)
          Debugging.FlapLedger.note(unit.id, unit.unitClass.toString, Debugging.FlapLedger.AttackKind, With.frame)
          Probe.note("Order", unit.id, s"attack #${target.id} act=${unit.agent.lastAction.getOrElse("-")}")
          target.addFutureAttack(unit)
          CommanderCore.sleepAttack(unit)
        }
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


