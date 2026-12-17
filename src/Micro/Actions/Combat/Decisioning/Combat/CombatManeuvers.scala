package Micro.Actions.Combat.Decisioning.Combat

import Debugging.Visualizations.{ForceLabel, Forces}
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Physics.Force
import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques._
import Micro.Actions.BehaviorContract
import Micro.Actions.Combat.Decisioning.Pack.PackRegroup
import Micro.Actions.Combat.Decisioning.Combat.Search.HuntBehavior
import Micro.Actions.Combat.Decisioning.Formation.{FormationHold, OverwhelminglyStronger}
import Micro.Actions.Combat.Decisioning.Kiting.KiteProfiles
import Micro.Agency.Commander
import Micro.Coordination.Pathing.MicroPathing
import Micro.Coordination.Pushing.TrafficPriorities
import Micro.Heuristics.Potential
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.?
import Micro.Actions.Combat.Decisioning.Combat.Shared.{NearestShot, AttackIfReadyBehavior}
import Micro.Actions.UnitDecision
import Micro.Actions.Combat.Decisioning.Combat.Dress.ApproachEnemyFormation

class CombatManeuvers(combat: Combat, unit: FriendlyUnitInfo) extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  private[Decisioning] def applyForce(label: ForceLabel, force: Force): Unit = {
    if (force.lengthFast > 0) {
      unit.agent.forces.put(label, force)
    }
  }

  private[Decisioning] def applySeparationForces(): Unit = {
    applyForce(Forces.spacing,  Potential.preferSpacing(unit))
    applyForce(Forces.pushing,  Potential.followPushes(unit))
  }

  private[Decisioning] def moveForcefully(): Boolean = {
    applySeparationForces()
    val radians   = unit.agent.forces.sum.radians
    val forceGoal = MicroPathing.getWaypointInDirection(unit, radians).orElse(unit.agent.destinationNext.pixel)
    unit.agent.forceTo(forceGoal)
    move()
  }

  private[Decisioning] def move(tolerancePixels: Double = 128.0): Boolean = {
    if (unit.canMove) {
      if (Protoss.Reaver(unit) && unit.agent.ride.isDefined && ! unit.agent.commit && ! unit.loaded) {
        if (combat.target
          .map(t => Math.min(unit.pixelsToGetInRange(t), unit.pixelsToGetInRange(t, t.projectFrames(48))) > 64)
          .getOrElse(unit.pixelDistanceTravelling(unit.agent.destinationNext()) > 96)) {
          Commander.rightClick(unit, unit.agent.ride.get)
        }
      }
      // Tight tolerance keeps kites and dodges responsive: the order
      // dedup below skips re-issues inside the deadband, and a kite
      // chasing a moving presser must re-aim every step, not cruise
      // on a stale point while the gap closes for free.
      Commander.move(unit, unit.agent.destinationNext(), tolerancePixels)
    }
    unit.unready
  }

  private[Decisioning] def walk(): Boolean = {
    // No vote here: the skirmish verdict already spoke (FightOrFlee runs
    // first), and safe passage inherits it - usually willingness to trot,
    // but a unit walking home from contact keeps its disengage formation
    // instead of being re-armed by the march it just left.
    unit.agent.fightReason = "Walking"
    // Log every walk (owner order, silent DT home-walk f9907):
    // the sneak and push-priority branches below move without an
    // act of their own, so a hull could travel a thousand frames
    // under a stale label. Hunt re-names itself when it fires.
    unit.agent.act(UnitDecision.March)

    unit.agent.perch.clear() // We're not picking a fight just yet
    if (unit.squadIntent.canSneak) {
      MicroPathing.tryMovingAlongTilePath(unit, MicroPathing.getSneakyPath(unit))
    } else if (unit.agent.receivedPushPriority() > unit.agent.priority) {
      applyForce(Forces.travel, Potential.towards(unit, unit.agent.destinationNext()))
      moveForcefully()
    } else if (combat.fightConsensus && HuntBehavior.run(unit)) {
      // Blind mop-up only (zero visible enemy warriors inside the
      // behavior): with live contact the duel and the formation own the
      // frame, never a ghost hunt. A consensus walk with a useless
      // target and nothing live in sight is a parking lot otherwise.
    } else {
      move()
    }
    unit.unready
  }

  private[Decisioning] def tryDodge(): Boolean = {
    if ( ! unit.ready || ! unit.canMove || unit.loaded || unit.agent.receivedPushPriority() < TrafficPriorities.Dodge) return false

    // Same gate as the technique transition above: a suppressed label
    // with a live dodge (or the reverse) reads as flapping, not doctrine.
    if ( ! DodgeGate.shouldDodge(unit)) return false

    combat.technique = Dodge
    unit.agent.act(combat.technique.toString)
    dodge()
  }

  private[Decisioning] def dodge(): Boolean = {
    if (unit.ready) {
      unit.agent.decideFight(false) // Emergency movement must not become an attack-move when sluggish.
      unit.agent.fightReason = "Dodging"
      unit.agent.escalatePriority(TrafficPriorities.Shove) // Just lower than the dodge itself
      unit.agent.forces(Forces.threat) = Potential.followPushes(unit)
      MicroPathing.moveForcefully(unit)
    }
    unit.unready
  }

  private[Decisioning] def chase(): Boolean = chaseToward(UnitDecision.Attack)

  private def chaseToward(decision: UnitDecision): Boolean = {
    if (unit.ready && combat.target.isDefined) {
      unit.agent.act(decision)
      val to                  = combat.target.get.pixel
      val step                = combat.target.get.presumptiveDestinationNext
      val chaseGoal           = ?(step.traversableBy(unit) && unit.pixelDistanceSquared(step) >= unit.pixelDistanceSquared(to), step, to)
      val extraChaseDistance  = Math.max(0, unit.pixelDistanceCenter(chaseGoal) - unit.pixelDistanceCenter(to))
      unit.agent.decision.set(unit.pixel.project(chaseGoal, combat.idealDistanceForward + extraChaseDistance))
      unit.agent.escalatePriority(TrafficPriorities.Nudge)
      move()
    }
    unit.unready
  }

  private[Decisioning] def charge(): Boolean = {
    if (unit.ready && ( ! combat.target.exists(unit.inRangeToAttack) || ! AttackIfReadyBehavior.run(unit, combat))) {
      // Loaded volley owns the frame: walking past a hittable shot to
      // close distance the hull already holds donates the volley for
      // positioning. Hold and spend it instead - the charge resumes once
      // the gun cools. Air dancers keep their dance (motion is their
      // survival); everyone else stands and shoots. Bleeding hulls never
      // start that volley with blades on top (owner order, 1DragWounded):
      // they kite first and shoot from safety instead. Permission runs
      // through the single gate (rule 11).
      // Vetoed volleys never reach the hold; the one-touch veto stays
      // where it was (the holdsShot bar below already owns dying hulls).
      val nearestMeleeTiles = Maff.minBy(unit.matchups.threats.view.filter(t => t.likelyStillThere && t.unitClass.melee))(
        unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
      val profile = KiteProfiles.forUnit(unit)
      val dragoon = KiteProfiles.asDragoon(profile)
      val atEdge = combat.target.exists(t => profile.holdsTheEdge( unit.pixelDistanceEdge(t) * Maff.inv32, unit.pixelRangeAgainst(t) * Maff.inv32))
      // A blade with masonry hittable swings instead of repositioning:
      // its only play against buildings is contact, so walking to a slot
      // donates the swing it already holds - the shared nearest-shot tail
      // owns the order (deduped while the victim lives), never the march.
      // Live units keep the legacy slotting - only masonry is exempt.
      val masonryHittable = Maff.minBy(unit.matchups.targetsInRange)(
        _.pixelDistanceEdge(unit)).exists(_.unitClass.isBuilding)
      Kernels.ChargeVote.decide(
        cooldownLeft = unit.cooldownLeft,
        targetsInRange = unit.matchups.targetsInRange.nonEmpty,
        marginHold = combat.marginHold,
        crowdedHold = combat.crowdedHold,
        totalHp = unit.totalHealth,
        nearestMeleeTiles = nearestMeleeTiles,
        atEdge = atEdge,
        dogfightingAir = dogfightingAir,
        melee = unit.unitClass.melee,
        masonryHittable = masonryHittable,
        sliding = slidingInFormation,
        breakFormation = combat.breakFormationToAttack,
        dragoon = dragoon,
        isDragoon = Protoss.Dragoon(unit),
        hasLiveDuel = combat.target.exists(t => t.alive && ! t.unitClass.isBuilding)) match {
        case Kernels.ChargeVote.Plant =>
          unit.agent.act(UnitDecision.HoldFire)
          Commander.hold(unit)
        case Kernels.ChargeVote.HoldEdge => holdEdge()
        case Kernels.ChargeVote.MeleeContact => meleeContact()
        case Kernels.ChargeVote.Slide => slideInFormation()
        case Kernels.ChargeVote.Dogfight => dogfightAir()
        case Kernels.ChargeVote.Break => breakToAttack()
        case Kernels.ChargeVote.Push => pushAtEnemy()
        case Kernels.ChargeVote.Slot => moveToSlot()
      }
    }
    unit.unready
  }

  /**
   * Blade contact (shared nearest-shot tail): swing at the nearest
   * hittable instead of walking to a slot - the order dedups while the
   * victim lives, so the march cannot steal the frame mid-swing.
   */
  private def meleeContact(): Unit = {
    NearestShot.take(unit, "MeleeContact", unit.matchups.targetsInRange)
  }

  private def slidingInFormation: Boolean =    // If we have an attack formation
    ! OverwhelminglyStronger.skipFormation(unit) && unit.formationEngage.isDefined && ! unit.flying && combat.shouldChase && combat.formationHelpsChase && FormationHold.shouldAdvanceInFormation(combat.formationReadiness, localAdvantage) && FormationHold.advanceStepDue(With.frame, advanceCadence)

  /** Local duel in ArmyStrength points, same vintage both phases read. */
  private def localAdvantage: Double =
    unit.combatEval() * 100.0

  /** Step cadence this frame: masonry crawls, odds set the rest. */
  private def advanceCadence: Int = {
    val vsStatic = combat.target.exists(t => t.alive && t.unitClass.isStaticDefense)
    FormationHold.advanceCadenceFrames(FormationHold.advanceFactor(localAdvantage), vsStatic)
  }

  private def dogfightingAir: Boolean =
    unit.isAny(Terran.Wraith, Protoss.Corsair, Protoss.Scout, Zerg.Mutalisk, Zerg.Scourge) && combat.target.exists(t =>
      t.flying
      && unit.pixelDistanceEdge(t)          > 0.25 * unit.pixelRangeAgainst(t)
      && unit.speedApproachingEachOther(t)  < 0
      && unit.speedApproaching(t)           < 0.9 * unit.topSpeed)

  private def slideInFormation(): Unit = {
    unit.agent.act(UnitDecision.Dress)
    unit.agent.escalatePriority(TrafficPriorities.Nudge)
    move()
  }

  private def dogfightAir(): Unit = {
    unit.agent.act(UnitDecision.Attack)
    chase()
  }

  private def breakToAttack(): Unit = {
    if (combat.shouldChase && combat.idealDistanceForward >= 32) {
      chase()
    } else if (PackRegroup.run(unit)) {
      // Acted and moved inside: the pack recenters instead of charging.
    } else {
      unit.agent.act(UnitDecision.Attack)
      // Close never ends orderless (owner order, ZDLH stand-off):
      // attacking with no designated victim issues nothing, so the
      // hull would stand on a stale order out of range instead of
      // fighting - walk the nearest threat down instead, or march
      // when nothing threatens.
      val victim = unit.agent.toAttack.orElse(Maff.minBy(unit.matchups.threats.view.filter(_.likelyStillThere))(
        unit.pixelDistanceEdge(_)))
      victim.foreach(t => Commander.attack(unit, t))
      if (victim.isEmpty) pushAtEnemy()
    }
  }


  /** Edge hold (owner order): a cooling gun with a live duel
    * stands the ground it shoots from - the volley cycles back
    * here, never after a walk to a slot and back. */
  private def holdEdge(): Unit = {
    unit.agent.act(UnitDecision.HoldFire)
    Commander.hold(unit)
  }

  /** Push (owner order): nothing hittable means no slot walk -
    * close on the designated victim at edge distance, else on
    * the pack anchor the crescent dresses on. The slot stays
    * the fallback when neither exists (lone or blind pack). */
  private def pushAtEnemy(): Unit = {
    if (combat.target.isDefined) {
      chaseToward(UnitDecision.Push)
    } else {
      ApproachEnemyFormation.packAnchorFor(unit) match {
        case Some(anchor) =>
          unit.agent.act(UnitDecision.Push)
          unit.agent.decision.set(anchor)
          move()
        case None => moveToSlot()
      }
    }
  }

  private def moveToSlot(): Unit = {
    unit.agent.act(UnitDecision.Dress)
    move()
  }
}
