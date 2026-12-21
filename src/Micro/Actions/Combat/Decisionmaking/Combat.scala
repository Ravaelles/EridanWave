package Micro.Actions.Combat.Decisionmaking

import Debugging.Visualizations.{ForceLabel, Forces}
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Physics.Force
import Mathematics.Points.Pixel
import Micro.Actions.Action
import Micro.Actions.Combat.Decisionmaking.Techniques._
import Micro.Actions.Combat.Maneuvering.Retreat
import Micro.Actions.Combat.Tactics.Brawl
import Micro.Actions.Protoss.BeReaver
import Micro.Agency.Commander
import Micro.Coordination.Pathing.MicroPathing
import Micro.Coordination.Pushing.TrafficPriorities
import Micro.Formation.{CrescentLine, FormationStandard}
import Micro.Heuristics.Potential
import Micro.Targeting.FiltersSituational.{TargetFilterPotshot, TargetFilterVisibleInRange}
import Micro.Targeting.Target
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Squads.{GenericFriendlyUnitGroup, TFriendlyUnitGroup, UnitGroup}
import Utilities.Time.{Forever, Seconds}
import Utilities.UnitFilters.{IsSpeedling, IsSpeedlot, IsWarrior}
import Utilities.{?, SomeIf}

final class Combat(unit: FriendlyUnitInfo) extends Action {

  var restrained            : Boolean = false
  var restrainedFrames      : Double  = 0.0
  var technique             : Technique = Fight
  var framesUntilShot       : Int = Forever()
  var framesToPokeTarget    : Option[Int] = None
  var idealTargetDistance   : Double = _
  var hasSpacetimeToPoke    : Boolean = _
  var breakFormationToAttack: Boolean = _
  var trapped               : Boolean = _

  protected def group                 : UnitGroup with TFriendlyUnitGroup = unit.squad.orElse(unit.friendlyTeam).getOrElse(new GenericFriendlyUnitGroup(unit))
  protected def target                : Option[UnitInfo]  = unit.agent.toAttack
  protected def squadEngagedUpon      : Boolean = unit.squad.map(_.engagedUpon).getOrElse(unit.matchups.engagedUpon)
  protected def squadEngagingOn       : Boolean = unit.squad.map(_.engagingOn).getOrElse(unit.matchups.engagingOn)
  protected def fightConsensus        : Boolean = unit.squad.map(_.fightConsensus).getOrElse(unit.agent.shouldFight)
  protected def assembling            : Boolean = false && unit.formationEngage.isDefined && ! group.engagedUpon && Math.max(0.25, group.confidence11) < 0.95 - group.restrainedFrames / Seconds(10)()
  protected def targetFleeing         : Boolean = target.exists(t => t.canMove && Maff.isTowards(unit.pixel, t.pixel, t.angleRadians))
  protected def targetDistanceHere    : Double  = target.map(unit.pixelDistanceEdge).getOrElse(0d)
  protected def targetDistanceThere   : Double  = target.map(unit.pixelDistanceEdgeFrom(_, unit.agent.destinationNext())).getOrElse(0d)
  protected def formationHelpsEngage  : Boolean = targetDistanceThere <= Math.min(targetDistanceHere, target.map(unit.pixelRangeAgainst).getOrElse(0d))
  protected def formationHelpsChase   : Boolean = targetDistanceThere <= targetDistanceHere
  protected def idealDistanceForward  : Double  = target.map(unit.pixelDistanceEdge(_) - idealTargetDistance).getOrElse(0d)
  protected def confidentEnoughToChase: Boolean = unit.confidence11 > confidenceChaseThreshold
  protected def shouldChase           : Boolean = (idealDistanceForward > 0 && confidentEnoughToChase && targetFleeing) || (target.exists(_.isAny(Terran.SiegeTankSieged, Protoss.Reaver) && ! With.fingerprints.bio()) && ! unit.flying && ! Protoss.Reaver(unit))
  protected def allThreatsAbusable    : Boolean = unit.matchups.threats.forall(t => canAbuse(t) || t.pixelsToGetInRange(unit) > 24 * 5)
  protected def nudged                : Boolean = unit.agent.receivedPushPriority() > TrafficPriorities.Nudge
  protected def nudgedTowards         : Boolean = nudged && Maff.isTowards(unit.pixel, unit.agent.destinationNext(), unit.agent.receivedPushForce().radians)
  // Settle into formation before contact (owner order 2026-12-21,
  // simplified same day): the pushThrough slot already travels to
  // the station pixel, so settling reuses it instead of reviving
  // the dead Assemble leg. No superiority bars - distance holding
  // lives in the formation geometry (closing radius floored at
  // 10 tiles from the enemy anchor). Contact (squadEngagedUpon)
  // releases the hold absolutely.
  protected def settleBeforeContact   : Boolean = ! squadEngagedUpon

  // Dress leg (owner order 2026-12-21, from the temp-log evidence):
  // the settle nudges never owned a frame - charge()/attackIfReady
  // issue direct orders that bypass the force sum, so pre-contact
  // units attack-moved straight at the enemy ("Approach" dominated
  // every early sample). Dress claims the frame instead while
  // nothing is hittable: travel to the formation slot, hold once
  // arrived (<=16px). Default-on (ERIDANWAVE_DRESS_LEG=0 disables).
  protected def dressLeg              : Boolean =
    Combat.dressLegEnabled && ! unit.flying && ! squadEngagedUpon && ! shouldRetreat &&
      unit.formationEngage.isDefined && nearestVisibleFoePx.isDefined &&
      unit.matchups.targetsInRange.isEmpty && unit.matchups.threatsInRange.isEmpty &&
      dressSlot.isDefined

  // Walk-phase settle: same guards as the Dress leg (ground unit,
  // engage formation placed, nothing hittable, foe inside formation
  // range) - the slot is the standing travel force here, so settling
  // starts the moment a station exists and a foe is seen in range.
  protected def terranSiegedNow       : Boolean =
    unit.matchups.threats.exists(t => t.likelyStillThere && Terran.SiegeTankSieged(t))
  protected def nearestFoeEdgePx      : Double =
    Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.visible && e.unitClass.isWarrior))(e => unit.pixelDistanceEdge(e.pixel))
      .map(unit.pixelDistanceEdge(_)).getOrElse(Double.PositiveInfinity)

  // Frozen dress slot (owner order 2026-12-21): snapshot the station
  // pixel when dressing starts and hold it until contact/retreat
  // releases (cleared in perform). Formations rebuild every tick and
  // live stations drift with the pack, so travelling to the live
  // station chases a moving target and never arrives (TempUnitLog
  // evidence: station coordinates moved ~300px under settling hulls).
  // dressSlot itself is a pure read; the snapshot happens only in
  // attendFrozenSlot, when a branch actually claims the frame.
  private var frozenSlot: Option[Pixel] = None

  protected def dressSlot             : Option[Pixel] =
    frozenSlot.orElse(unit.agent.station.pixel)

  protected def nearestVisibleFoePx   : Option[Pixel] =
    Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.visible && e.unitClass.isWarrior))(e => unit.pixelDistanceEdge(e.pixel)).map(_.pixel)

  private var dressHoldFrames: Int = 0

  /** Creep step: after holding the frozen slot long enough, walk it
    * one step toward the nearest visible enemy warrior - the dressed
    * line advances formed instead of standing forever (contact still
    * belongs to the duel: targetsInRange releases Dress). No visible
    * foe: release the claim so the march owns the walk again. */
  protected def creepFrozenSlot(): Unit = {
    dressHoldFrames = 0
    // Creep toward the enemy MEDOID (four nearest warriors to our
    // squad centroid), the same anchor the formation dresses on -
    // per-unit nearest foes shear the line sideways as it creeps.
    val foeCentroid = unit.squad.map(_.centroidGround).getOrElse(unit.pixel)
    val foeMedoid = FormationStandard.enemyMedoid(foeCentroid,
      unit.matchups.enemies.view.filter(e => e.visible && e.unitClass.isWarrior).map(_.pixel).toSeq)
    foeMedoid match {
      case Some(foePx) =>
        frozenSlot = frozenSlot.map(slot => Combat.creepSlotToward(slot, foePx, Combat.dressCreepStepPx))
      case None =>
        frozenSlot = None
    }
  }

  /** Dress/settle attendance for one frame: travel to the frozen slot
    * at Shove priority (ordinary pushes cannot override the travel
    * force - temp-log evidence), hold once arrived, creep after a
    * long hold. */
  private var dressTravelFrames: Int = 0

  protected def attendFrozenSlot(): Unit = {
    if (frozenSlot.isEmpty) frozenSlot = unit.agent.station.pixel
    val slot = frozenSlot.get
    if (unit.pixelDistanceCenter(slot) <= 16) {
      dressTravelFrames = 0
      dressHoldFrames += 1
      if (dressHoldFrames >= Combat.dressCreepHoldFrames) creepFrozenSlot()
      Commander.hold(unit)
    } else {
      dressHoldFrames = 0
      dressTravelFrames += 1
      if (dressTravelFrames >= Combat.dressTravelMaxFrames) {
        // Unreachable slot (occupied/blocked): release the claim so
        // the duel/march owns the hull instead of pushing forever.
        frozenSlot = None
        dressTravelFrames = 0
        return
      }
      unit.agent.decision.set(slot)
      unit.agent.escalatePriority(TrafficPriorities.Shove)
      applyForce(Forces.travel, Potential.towards(unit, slot))
      moveForcefully()
    }
  }

  protected def settleInWalk          : Boolean = {
    if (nearestVisibleFoePx.isEmpty) {
      frozenSlot = None
      return false
    }

    settleBeforeContact && ! unit.flying && unit.formationEngage.isDefined &&
      unit.matchups.targetsInRange.isEmpty &&
      Combat.enemyWithinFormationRange(nearestFoeEdgePx, terranSiegedNow) &&
      dressSlot.isDefined
  }

  // Wounded-dragoon kite (owner order 2026-12-21, A/B-gated experiment):
  // shields spent -> take the Reposition kite cycle (shoot, step back
  // through the cooldown) instead of charging. Env-gated so
  // ums-batch --ab measures it from one jar; default off until verdict.
  protected def woundedKite           : Boolean =
    Protoss.Dragoon(unit) && Combat.woundedDragoonKites(unit.shields(), unit.cooldownLeft, Combat.woundedKiteEnabled)
  protected def pushThrough           : Boolean = shouldEngage && unit.formationEngage.isDefined && ! unit.flying &&
    ((nudged && nudgedTowards) || settleBeforeContact)
  protected def ground10              : Double  = ?(unit.flying, 0, 1)
  protected def shouldRetreat         : Boolean = techniqueIs(Fallback, Flee, Excuse)
  protected def shouldEngage          : Boolean = techniqueIs(Fight, Abuse, Scavenge)
  protected def canAbuse(t: UnitInfo) : Boolean = unit.canAttack(t) && unit.intent.canFight && ( ! t.canAttack(unit) || (unit.topSpeed > t.topSpeed && unit.pixelRangeAgainst(t) > t.pixelRangeAgainst(unit)))

  override def allowed(unit: FriendlyUnitInfo): Boolean = (unit.canMove || unit.canAttack) && unit.intent.canFight
  override def perform(unused: FriendlyUnitInfo = null): Unit = {
    restrained = false
    innerPerform()
    restrainedFrames += ?(restrained, 1.0, -0.5) * With.framesSince(unit.agent.lastFrame)
    restrainedFrames = Math.max(0, restrainedFrames)
    // Cross-bot ledgers (observation only, never behavior): volley waste
    // and hits taken, same math and format as EridanWave, so UMS batches
    // compare on numbers instead of impressions. Read after the duel ran.
    val enemyInBonusReach = unit.matchups.targets.exists(t =>
      t.visible && Debugging.VolleyWaste.inBonusReach(unit.pixelsToGetInRange(t)))
    Debugging.VolleyWaste.bump(unit.id, unit.unitClass.toString, unit.cooldownLeft, enemyInBonusReach, unit.order, unit.unitClass.isWarrior,
      frame = With.frame, staleFrames = With.latency.latencyFrames + 1,
      retreating = shouldRetreat,
      hasHittableNear = enemyInBonusReach,
      standingStill = unit.speed < 1.0,
      framesSinceAttack = With.framesSince(unit.lastFrameStartingAttack),
      periodFrames = unit.cooldownMaxAirGround,
      latencyFrames = With.latency.latencyFrames,
      isMelee = unit.unitClass.melee,
      squadFought = Combat.squadFoughtRecently,
      movedTilesLookback = unit.pixelDistanceCenter(unit.previousPixel(Debugging.VolleyWaste.idleLookbackFrames)) * Mathematics.Maff.inv32,
      totalHealth = unit.totalHealth)
    if (unit.unitClass.isWarrior) Debugging.HitsTaken.bump(unit.id, unit.unitClass.toString, unit.totalHealth)
    if (squadEngagedUpon || shouldRetreat) {
      frozenSlot = None
      dressHoldFrames = 0
      dressTravelFrames = 0
    }
    // TEMP-LOG (owner order 2026-12-21): traces the selected unit's
    // behavior sequence to bwapi-data/write/temp-unit.log when
    // ERIDANWAVE_TEMP_UNIT_LOG=1. Do NOT delete this line when done
    // diagnosing - leave the env unset instead (conventions rule 41).
    if (Debugging.TempUnitLog.shouldTempLogThisUnitToFile(unit)) Debugging.TempUnitLog.logToTempFile(unit)
    if (Debugging.TempUnitLog.logAll && Protoss.Dragoon(unit)) Debugging.TempUnitLog.logSample(unit)
  }
  def innerPerform(): Unit = {
    if (unit.agent.toAttack.isEmpty) {
      Target.choose(unit)
    }
    unit.agent.choosePerch()
    Commander.defaultEscalation(unit)

    framesUntilShot       = Maff.min((Seq(unit.pixel) ++ unit.agent.perch.pixel).view.flatMap(p =>  unit.matchups.threats.map(_.framesToGetInRange(unit, p)))).getOrElse(Forever())
    framesToPokeTarget    = target.map(unit.framesToLaunchAttack(_) + unit.unitClass.framesToPotshot + With.reaction.agencyMax + With.latency.latencyFrames)
    idealTargetDistance   = getIdealTargetDistance
    hasSpacetimeToPoke    = framesToPokeTarget.exists(_ < framesUntilShot) && unit.agent.perch.pixel.forall(p => ! unit.matchups.threats.exists(t => t.inRangeToAttack(unit, p.project(t.pixel, 16))))
    lazy val safePassage  = unit.matchups.ignorant || unit.topSpeedTransported >= 0.9 * group.meanTopSpeed && unit.matchups.pixelsToThreatRange.forall(_ > 32 * ?(unit.agent.receivedPushPriority() < TrafficPriorities.Bump, 2, 16))

    technique =
            if ( ! unit.canMove)                                    Fight
      else  if (unit.agent.shouldFight && target.isDefined)         Fight
      else  if (safePassage && target.exists(unit.inRangeToAttack)) Fight
      else  if (safePassage)                                        Walk
      else  if ( ! unit.intent.canFlee)                             Walk
      else                                                          Flee

    transition(Aim,       ! unit.canMove)
    transition(Dodge,     unit.agent.receivedPushPriority() >= TrafficPriorities.Dodge)
    transition(Abuse,     unit.unitClass.abuseAllowed && unit.agent.receivedPushPriority() == TrafficPriorities.Freedom && unit.matchups.targetNearest.exists(canAbuse) && (hasSpacetimeToPoke || allThreatsAbusable) && (shouldRetreat || framesUntilShot < unit.cooldownMaxAirGround))
    transition(SuperKite, unit.isAny(Terran.Wraith, Zerg.Mutalisk))
    transition(Scavenge,
      target.exists(_.matchups.framesToLive > unit.matchups.framesToLive)
      && unit.matchups.threatDeepest.exists(t => unit.canAttack(t) && unit.pixelRangeAgainst(t) >= t.pixelRangeAgainst(unit))
      && unit.totalHealth * 2.0 <= group.meanAttackerHealth
      && unit.totalHealth * 3.0 <= unit.matchups.threatsInPixels(96).map(_.damageOnNextHitAgainst(unit)).sum)
    transition(Fallback,  unit.isAny(Terran.SiegeTankUnsieged, Terran.Goliath, Protoss.Reaver) && ! unit.airborne)
    transition(Fallback,
      Protoss.Dragoon(unit)
      && unit.agent.receivedPushPriority() < TrafficPriorities.Shove
      && unit.matchups.targetNearest.exists(unit.inRangeToAttack)
      && unit.matchups.threatsInFrames(unit.unitClass.framesToPotshot + 9).forall(_.isAny(Terran.Vulture, IsSpeedlot, Zerg.Zergling)))
    transition(Fallback,  unit.isAny(Protoss.Archon, Protoss.Zealot) && unit.matchups.targetsInRange.exists(IsSpeedling))

    if (shouldEngage && ! unit.agent.shouldFight) {
      unit.agent.shouldFight = true
      unit.agent.fightReason = "Technique"
    }
    if (shouldRetreat) {
      unit.agent.decision.set(unit.agent.safety)
      if (unit.agent.shouldFight) {
        unit.agent.shouldFight = false
        unit.agent.fightReason = "Technique"
      }
    }

    if (technique == Walk       && walk())        return
    if (technique == Aim        && aim())         return
    if (technique == Dodge      && dodge())       return
    if (technique == Fallback   && potshot())     return
    if (shouldRetreat           && Retreat(unit)) return
    if (shouldEngage            && Brawl(unit))   return
    if (technique == Abuse      && abuse())       return
    if (technique == SuperKite  && superkite())   return
    if (shouldEngage            && engage())      {}
  }

  ////////////////
  // Techniques //
  ////////////////

  protected def techniqueIs(techniques: Technique*): Boolean = techniques.contains(technique)
  protected def transition(newTechnique: Technique, predicate: => Boolean): Unit = {
    if (unit.ready && technique.canTransition(newTechnique) && predicate) {
      technique = newTechnique
      unit.agent.act(technique.toString)
    }
  }

  ///////////////
  // Potential //
  ///////////////

  def applyForce(label: ForceLabel, force: Force): Unit = {
    if (force.lengthFast > 0) {
      unit.agent.forces.put(label, force)
    }
  }
  protected def applySeparationForces(): Unit = {
    applyForce(Forces.spacing,  Potential.preferSpacing(unit))
    applyForce(Forces.pushing,  Potential.followPushes(unit))
  }
  protected def moveForcefully(): Boolean = {
    applySeparationForces()
    val radians   = unit.agent.forces.sum.radians
    val forceGoal = MicroPathing.getWaypointInDirection(unit, radians).orElse(unit.agent.destinationNext.pixel)
    unit.agent.forced.set(forceGoal)
    move()
  }

  ////////////////////
  // Decisionmaking //
  ////////////////////

  protected def readyToApproachTarget: Boolean = {
    if (target.isEmpty) return false
    if (unit.unitClass.melee) return true
    if (?(unit.airlifted, 0, unit.framesToBeReadyForAttackOrder(target.get)) > unit.framesToGetInRange(target.get) + 4) return false
    true
  }

  protected val confidenceChaseThreshold = 0.25
  protected def getIdealTargetDistance: Double = {
    if (target.isEmpty) return 0.0
    val t = target.get
    lazy val distance           = unit.pixelDistanceEdge(t)
    lazy val range              = unit.pixelRangeAgainst(t)
    lazy val rangeAgainstUs     = SomeIf(t.canAttack(unit), t.pixelRangeAgainst(unit))
    lazy val rangeEqual         = rangeAgainstUs.contains(range)
    lazy val pixelsOutranged    = rangeAgainstUs.map(_ - unit.pixelRangeAgainst(t)).filter(_ > 0)
    lazy val scourgeApproaching = unit.matchups.threats.exists(t => Zerg.Scourge(t) && t.pixelDistanceEdge(unit) < 32 * 5)
    lazy val projectedUs        = unit.pixel.projectUpTo(t.pixel, 16)
    lazy val projectedTarget    = t.pixel.projectUpTo(t.presumptiveDestinationNext, 16)
    lazy val targetApproaching  = unit.pixelDistanceSquared(t) > unit.pixelDistanceSquared(projectedTarget)
    lazy val targetEscaping     = unit.pixelDistanceSquared(t) < unit.pixelDistanceSquared(projectedTarget)
    lazy val inChoke            = ! unit.flying && unit.zone.edges.exists(_.contains(unit.pixel))
    lazy val sameThreatsChasing = unit.matchups.threats.forall(t => t.inRangeToAttack(unit) == t.inRangeToAttack(unit, projectedUs))
    lazy val obiwanned          = ! unit.flying && ! t.flying && ! unit.unitClass.melee && t.altitude > unit.altitude
    lazy val chaseDistance      = rangeAgainstUs.filter(_ < range).map(r => Math.max(24, (range - r) / 2)).getOrElse(0d)
    // Push through choke
    if ( ! unit.flying && ! t.canMove && ! t.canAttack(unit)) return ?(inChoke && nudgedTowards, 0, range)
    // Some units shouldn't even try to chase
    if (unit.isAny(Terran.SiegeTankUnsieged, Protoss.Reaver)) return range
    // If we're safe, why not chase
    if (unit.matchups.threatDeepest.isEmpty) return 0
    // Some units should usually chase flying targets
    if (unit.isAny(Terran.Wraith, Protoss.Corsair, Protoss.Scout, Zerg.Mutalisk) && t.flying && ! scourgeApproaching && ( ! Zerg.Overlord(t) || unit.matchups.pixelsEntangled < -64)) return 0
    // Chase if they outrange us
    if (pixelsOutranged.isDefined) return chaseDistance
    // Chase if we're in a choke and being nudged towards them
    if (inChoke && nudgedTowards) return chaseDistance
    // Chase if we're confident and fighting up high ground
    if (obiwanned) return chaseDistance
    // Chase if we're confident and being nudged towards them
    if (confidentEnoughToChase && nudgedTowards) return chaseDistance
    // Chase if we're confident and they're about to escape us
    if (confidentEnoughToChase && targetEscaping) return chaseDistance
    // Chase if they're escaping out of our ideal range and chasing won't bring us into range of anyone new
    if (targetEscaping && sameThreatsChasing) return chaseDistance
    // Breathe if range is equal and they shoot first
    if (rangeEqual && t.cooldownLeft < unit.cooldownLeft) return range + unit.topSpeed * Math.max(0, unit.cooldownLeft - With.latency.latencyFrames - unit.framesToTurnTo(t))
    // Maintain maximum range if chasing puts us in range of anyone new
    if ( ! sameThreatsChasing) return range
    // Maintain maximum range if they're a threat coming towards us
    if (targetApproaching) return range
    // Maintain just enough range if we're being nudged
    if (nudgedTowards) return chaseDistance
    // Otherwise, stay near max range. Get a little closer if we can in case they try to flee
    rangeAgainstUs.map(rangeAgainst => Maff.clamp(rangeAgainst + 64, range - 16, range)).getOrElse(range - 16)
  }

  //////////////////
  // Mini-actions //
  //////////////////

  protected def move(): Boolean = {
    if (unit.canMove) {
      if (Protoss.Reaver(unit) && unit.agent.ride.isDefined && ! unit.agent.commit && ! unit.loaded) {
        if (target
          .map(t => Math.min(unit.pixelsToGetInRange(t), unit.pixelsToGetInRange(t, t.projectFrames(48))) > 64)
          .getOrElse(unit.pixelDistanceTravelling(unit.agent.destinationNext()) > 96)) {
          BeReaver.clickShuttle(unit)
        }
      }
      Commander.move(unit)
    }
    unit.unready
  }

  protected def walk(): Boolean = {
    unit.agent.shouldFight = true // This encourages the unit to use its forward formation rather than its retreat formation
    unit.agent.fightReason = "Walking"

    unit.agent.perch.clear() // We're not picking a fight just yet
    if (unit.intent.canSneak) {
      MicroPathing.tryMovingAlongTilePath(unit, MicroPathing.getSneakyPath(unit))
    } else if (settleInWalk) {
      // Settle during the approach (owner order 2026-12-21): the
      // engage() settle gate never ran while walking, so units
      // marched terminus-first into contact unformed. Same kernel
      // verdict as engage().
      unit.agent.act("Settle")
      attendFrozenSlot()
    } else if (unit.agent.receivedPushPriority() > unit.agent.priority) {
      applyForce(Forces.travel, Potential.towards(unit, unit.agent.destinationNext()))
      moveForcefully()
    } else {
      move()
    }
    unit.unready
  }

  def tryDodge(): Boolean = {
    if ( ! unit.ready || ! unit.canMove || unit.loaded || unit.agent.receivedPushPriority() < TrafficPriorities.Dodge) return false
    technique = Dodge
    unit.agent.act(technique.toString)
    dodge()
  }

  protected def dodge(): Boolean = {
    if (unit.ready) {
      unit.agent.shouldFight = false // Emergency movement must not become an attack-move when sluggish.
      unit.agent.fightReason = "Dodging"
      unit.agent.escalatePriority(TrafficPriorities.Shove) // Just lower than the dodge itself
      unit.agent.forces(Forces.threat) = Potential.followPushes(unit)
      MicroPathing.moveForcefully(unit)
    }
    unit.unready
  }

  protected def attackIfReady(): Boolean = {
    if (unit.ready && target.exists(unit.readyForAttackOrder) && readyToApproachTarget) {
      Commander.attack(unit)
    }
    unit.unready
  }

  protected def aim(): Boolean = {
    if (unit.ready) {
      Target.choose(unit, TargetFilterVisibleInRange)
      Commander.attack(unit)
      Commander.hold(unit)
    }
    unit.unready
  }

  protected def potshot(): Boolean = {
    if (unit.ready) {
      val potshotTarget = Maff.orElseFiltered(
          Maff.minBy(unit.matchups.threats)(_.pixelDistanceEdge(unit)).filter(TargetFilterPotshot.legal(unit, _)),
          target.filter(TargetFilterPotshot.legal(unit, _)),
          Target.best(unit, TargetFilterPotshot))(unit.canAttack).headOption
      if (potshotTarget.exists(t => unit.readyForAttackOrder(t) && TargetFilterPotshot.legal(unit, t))) {
        unit.agent.toAttack = potshotTarget
        unit.agent.act("Potshot")
        Commander.attack(unit)
      }
    }
    unit.unready
  }

  protected def charge(): Boolean = {
    if (unit.ready && ( ! target.exists(unit.inRangeToAttack) || ! attackIfReady())) {
      // If we have an attack formation
      if (unit.formationEngage.isDefined && ! unit.flying && shouldChase && formationHelpsChase) {
        unit.agent.act("Slide")
        unit.agent.escalatePriority(TrafficPriorities.Nudge)
        move()

      } else if (unit.isAny(Terran.Wraith, Protoss.Corsair, Protoss.Scout, Zerg.Mutalisk, Zerg.Scourge) && target.exists(t =>
        t.flying
        && unit.pixelDistanceEdge(t)          > 0.25 * unit.pixelRangeAgainst(t)
        && unit.speedApproachingEachOther(t)  < 0
        && unit.speedApproaching(t)           < 0.9 * unit.topSpeed)) {
        unit.agent.act("Dogfight")
        chase()

      } else if (breakFormationToAttack) {
        if (shouldChase && idealDistanceForward >= 32) {
          chase()
        } else {
          unit.agent.act("Approach")
          Commander.attack(unit)
        }
      } else {
        unit.agent.act("Move")
        move()
      }
    }
    unit.unready
  }

  protected def chase(): Boolean = {
    if (unit.ready && target.isDefined) {
      unit.agent.act("Chase")
      val to                  = target.get.pixel
      val step                = target.get.presumptiveDestinationNext
      val chaseGoal           = ?(step.traversableBy(unit) && unit.pixelDistanceSquared(step) >= unit.pixelDistanceSquared(to), step, to)
      val extraChaseDistance  = Math.max(0, unit.pixelDistanceCenter(chaseGoal) - unit.pixelDistanceCenter(to))
      unit.agent.decision.set(unit.pixel.project(chaseGoal, idealDistanceForward + extraChaseDistance))
      unit.agent.escalatePriority(TrafficPriorities.Nudge)
      move()
    }
    unit.unready
  }

  protected def abuse(): Boolean = {
    var minimumSpace = 16.0
    unit.matchups.threatDeepest.foreach(t => {
      if (IsWarrior(t)) {
        minimumSpace += 32
        if (t.presumptiveTarget.contains(unit)) {
          minimumSpace += 32
        }
        if (t.topSpeed > unit.topSpeed) {
          minimumSpace += 32
        }
      }
      lazy val rangeDifferential = unit.pixelRangeAgainst(t) - t.pixelRangeAgainst(unit)
      if (unit.canAttack(t) && rangeDifferential > 0) {
        minimumSpace = Math.min(minimumSpace, rangeDifferential / 2)
      }
    })
    if (target.map(unit.readyForAttackOrder).getOrElse(unit.readyForAttackOrder)) {
      minimumSpace = Math.min(minimumSpace, target.map(unit.pixelRangeAgainst).getOrElse(unit.pixelRangeMax) - 24)
    }

    if (unit.matchups.threatDeepest.exists(_.pixelsToGetInRange(unit) < minimumSpace)) {
      Retreat(unit)
    }
    if ( ! attackIfReady() && unit.matchups.threatDeepest.exists(a => a.presumptiveTarget.contains(unit) || a.speedApproaching(unit) > 0)) {
      Retreat(unit)
    }
    if (idealDistanceForward > 0) {
      chase()
    }
    charge()
    unit.unready
  }

  protected def superkite(): Boolean = {
    target.foreach(t => {
      var kite  = false
      var chase = false
      if (unit.readyForAttackOrder(t)) {
        if (unit.framesToGetInRange(t) < With.game.getRemainingLatencyFrames) {
          if (unit.orderTarget.contains(t)) {
            kite = true
          } else {
            Commander.attack(unit)
          }
        } else {
          chase = true
        }
      } else if (unit.matchups.framesOfSafety < unit.cooldownLeft + unit.cooldownMaxAgainst(t)) {
        kite = true
      }
      if (kite) {
        unit.agent.forces(Forces.threat)      = Potential.hardAvoidThreatRange(unit)
        unit.agent.forces(Forces.regrouping)  = Potential.regroup(unit)
        MicroPathing.moveForcefully(unit)
      } else if (chase) {
        unit.agent.forces(Forces.target)      = Potential.towards(unit, t.pixel)
        unit.agent.forces(Forces.regrouping)  = Potential.regroup(unit) * 0.5
        MicroPathing.moveForcefully(unit)
      }
    })

    unit.unready
  }

  protected def engage(): Boolean = {
    if (unit.ready) {
      breakFormationToAttack  = unit.formationEngage.isEmpty
      breakFormationToAttack ||= target.exists(targ =>
        // Maintain formation if we're not ready to attack yet
        readyToApproachTarget
        // Maintain formation until arriving at a fight or the destinatation
        && (unit.battle.isDefined || unit.pixelDistanceEdge(targ) <= unit.sightPixels || (unit.pixelDistanceEdge(targ) <= 256 && targ.visible))
        // Maintain formation while flanking
        && ! unit.formationEngage.exists(_.flanking)
        // Maintain formation until battle breaks out
        && ( ! formationHelpsEngage || squadEngagedUpon))
      breakFormationToAttack ||= ! unit.formationEngage.exists(_.flanking) && target.exists(unit.pixelsToGetInRange(_) < Math.max(0, 128 * unit.confidence11))
      breakFormationToAttack ||= With.yolo.active

      if ( ! breakFormationToAttack) {
        unit.agent.perch.clear()
      }
      if (dressLeg) {
        unit.agent.act("Dress")
        attendFrozenSlot()
      } else if (woundedKite) {
        // KiteWounded (v2): during the cooldown window only, step back
        // to the absolute edge of our own range vs the target (exact
        // edge distance) instead of standing closer or charging on.
        // Cooldown < 7 falls through to charge() below and shoots with
        // no volley lost. Above pushThrough so settle/nudge travel
        // cannot shadow the step-back.
        unit.agent.act("KiteWounded")
        val edgePoint = target.map(t => {
          val stepBackPx = math.max(0.0, unit.pixelRangeAgainst(t) - unit.pixelDistanceEdge(t))
          unit.pixel.radiateRadians(t.pixel.radiansTo(unit.pixel), stepBackPx)
        }).getOrElse(unit.agent.destinationNext())
        applyForce(Forces.target, Potential.towards(unit, edgePoint))
        applyForce(Forces.threat, Potential.softAvoidThreatRange(unit))
        moveForcefully()
      } else if (pushThrough) {
        unit.agent.act(if (settleBeforeContact && ! (nudged && nudgedTowards)) "Settle" else "Push")
        applySeparationForces()
        if (! attackIfReady() || unit.agent.forces(Forces.spacing).lengthFast > 0) {
          if (settleBeforeContact) unit.agent.escalatePriority(TrafficPriorities.Shove)
          applyForce(Forces.travel, Potential.towards(unit, dressSlot.orElse(unit.agent.perch.pixel).getOrElse(unit.agent.destinationNext())))
          applyForce(Forces.target, Potential.towards(unit,                                 unit.agent.perch.pixel .getOrElse(unit.agent.destinationNext())))
          applyForce(Forces.threat, Potential.softAvoidThreatRange(unit) * 1.5)
          moveForcefully()
        }
      } else if (assembling && group.groupUnits.size > 1) {
        unit.agent.act("Assemble")
        val targetRangeDelta  = unit.matchups.pixelsToTargetRange.getOrElse(unit.sightPixels.toDouble) - group.meanAttackerTargetDistance
        val forwardness       = if (unit.flying) 0.0 else Maff.fastTanh11(targetRangeDelta / 96.0)
        applyForce(Forces.travel,     Potential.towards(unit, unit.agent.destinationNext()))
        applyForce(Forces.threat,     Potential.hardAvoidThreatRange(unit, 96.0))
        applyForce(Forces.regrouping, Potential.regroup(unit))
        moveForcefully()
        restrained = target.forall(t => unit.pixelsToGetInRange(t) < unit.pixelsToGetInRangeFrom(t, unit.agent.destinationNext()))
        restrained ||= unit.intent.terminus.exists(p => unit.pixelDistanceTravelling(p) < unit.pixelDistanceTravelling(unit.agent.destinationNext(), p))
      } else if (techniqueIs(Scavenge)) {
        if ( ! potshot()) {
          unit.agent.act("Snipe")
          val framesSafe      = unit.matchups.threatSoonest.map(_.framesToLaunchAttack(unit)).getOrElse(Forever())
          val framesToAttack  = target.map(unit.framesToLaunchAttack).getOrElse(0)
          if (framesToAttack >= framesSafe || ! attackIfReady()) {
            unit.agent.act("Lurk")
            unit.agent.escalatePriority(TrafficPriorities.Bump) // Stronger than attackers, less than full retreaters
            applyForce(Forces.target,   Potential.towardsTarget(unit))
            applyForce(Forces.threat,   Potential.hardAvoidThreatRange(unit, Math.max(unit.topSpeed * framesToAttack, 64.0)))
            applyForce(Forces.leaving,  Potential.towards(unit, unit.agent.safety) * ground10)
            moveForcefully()
          }
        }
      } else if (readyToApproachTarget || ! unit.matchups.wantsToVolley.contains(true) || shouldChase) {
        unit.agent.act("Engage")
        charge()
      } else {
        unit.agent.act("Reposition")
        val urgency01 = Math.max(0.0, (unit.cooldownMaxAirGround - unit.cooldownLeft).toDouble / (unit.cooldownMaxAirGround))
        // Haven't tried this out; might help with sliding into formation
        // engageFormation.flatMap(_(unit)).foreach(f => applyForce(Forces.travel, Potential.towards(unit, f)))
        applyForce(Forces.target,   Potential.towardsTarget(unit) * urgency01)
        applyForce(Forces.threat,   Potential.softAvoidThreatRange(unit))
        applyForce(Forces.leaving,  Potential.towards(unit, unit.agent.safety) * ground10 * (1 - urgency01))
        moveForcefully()
      }
    }
    unit.unready
  }
}

object Combat {

  /** Dress leg default (owner order 2026-12-21): ON unless
    * ERIDANWAVE_DRESS_LEG=0. The A/B verdict (16Drag x3: lost
    * 12.3 -> 8.5/game at equal kills, temp-log held-in-place
    * samples 4508/4904) made the frame-owning dress the default;
    * env 0 restores settle-only behavior for measurements. */
  lazy val dressLegEnabled: Boolean =
    ! scala.sys.env.get("ERIDANWAVE_DRESS_LEG").contains("0")

  /** Max frames travelling to a frozen slot before the claim is
    * released (unreachable/occupied slot must not pin the hull). */
  val dressTravelMaxFrames: Int = 240

  /** Visible enemy inside formation range (pure pixels for the suite). */
  def enemyWithinFormationRange(nearestFoeEdgePx: Double, terranSieged: Boolean): Boolean =
    nearestFoeEdgePx <= CrescentLine.formationRangeTiles(terranSieged) * 32

  /** Frames held on a frozen slot before it creeps one step toward
    * the enemy (owner order 2026-12-21): long enough to actually
    * dress, short enough that the line keeps closing. */
  val dressCreepHoldFrames: Int = 48

  /** Creep step, in pixels: one tile per hold cycle. */
  val dressCreepStepPx: Double = 32.0

  /** Slot creep step (pure pixels for the suite): move the slot one
    * step toward the anchor, capped at the anchor itself. */
  def creepSlotToward(slot: Pixel, anchor: Pixel, stepPx: Double): Pixel =
    slot.projectUpTo(anchor, stepPx)

  /** Shields at/below which a dragoon swaps charging for the kite
    * cycle (owner order 2026-12-21): shields essentially gone, hull
    * damage next - stop volunteering volleys at close range. */
  val woundedKiteMaxShields: Int = 5

  /** Cooldown frames at/above which the kite step-back applies
    * (owner order 2026-12-21, v2 after the v1 A/B loss): only while
    * the gun cannot fire anyway does the wounded dragoon fall back
    * to the absolute edge of its range; inside this window the
    * normal charge shoots on cooldown expiry with no volley lost. */
  val woundedKiteMinCooldown: Int = 7

  /** A/B gate for the wounded-dragoon kite (ums-batch --ab): env set
    * by the batch arm, read once. Unset/0 = current behavior. */
  lazy val woundedKiteEnabled: Boolean =
    scala.sys.env.get("ERIDANWAVE_WOUNDED_KITE").contains("1")

  /** Wounded-kite predicate (pure numbers for the suite). */
  def woundedDragoonKites(shields: Int, cooldownLeft: Int, enabled: Boolean): Boolean =
    enabled && shields <= woundedKiteMaxShields && cooldownLeft >= woundedKiteMinCooldown

  // Pack-fought flag for the VolleyWaste idle channel: any warrior has
  // started an attack inside the idle window. Frame-memoized - the
  // per-unit Combat.perform feed used to rescan the whole army per
  // hull per frame. (Global, not squad-scoped: the pack is the army
  // on duel maps; name kept from the ledger.)
  private var squadFoughtFrame: Int = Int.MinValue
  private var squadFoughtValue: Boolean = false

  def squadFoughtRecently: Boolean = {
    if (squadFoughtFrame != With.frame) {
      squadFoughtFrame = With.frame
      squadFoughtValue = With.units.ours.exists(o =>
        o.alive && o.unitClass.isWarrior && With.framesSince(o.lastFrameStartingAttack) <= Debugging.VolleyWaste.meleeIdleWindowFrames)
    }
    squadFoughtValue
  }
}
