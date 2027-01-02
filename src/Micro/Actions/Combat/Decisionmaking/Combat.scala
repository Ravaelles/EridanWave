package Micro.Actions.Combat.Decisionmaking

import Debugging.Visualizations.{ForceLabel, Forces}
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Physics.Force
import Mathematics.Points.Pixel
import Micro.Actions.{Action, Idle}
import Micro.Actions.Combat.Decisionmaking.Techniques._
import Micro.Actions.Combat.Maneuvering.{HoldToShoot, ReaverAlwaysAttackInRange, Retreat}
import Micro.Actions.Combat.Tactics.Brawl
import Micro.Actions.Protoss.{BeDarkTemplar, BeReaver}
import Micro.Agency.Commander
import Micro.Formation.FormationExempt
import Micro.Coordination.Pathing.MicroPathing
import Micro.Coordination.Pushing.TrafficPriorities
import Micro.Heuristics.Potential
import Micro.Targeting.FiltersSituational.{TargetFilterPotshot, TargetFilterVisibleInRange}
import Micro.Targeting.Target
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitTracking.AliveEnemyTargets
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Squads.{GenericFriendlyUnitGroup, Squad, TFriendlyUnitGroup, UnitGroup}
import Utilities.Time.{Forever, Seconds}
import Utilities.UnitFilters.{IsSpeedling, IsSpeedlot, IsWarrior}
import Utilities.{?, SomeIf}

final class Combat(unit: FriendlyUnitInfo) extends Action {

  var restrained            : Boolean = false
  var restrainedFrames      : Double  = 0.0
  var technique             : Technique = Fight
  // Previous Combat frame's final technique (review fix M2):
  // squad-level readers (choke-retreat / retreat-follow) read THIS
  // uniform last-frame vintage for every mate, never the live
  // technique field (this-frame for processed mates, stale for the
  // rest - the verdict depended on iteration order).
  var lastFrameTechnique    : Technique = Fight
  var framesUntilShot       : Int = Forever()
  var framesToPokeTarget    : Option[Int] = None
  var idealTargetDistance   : Double = _
  var hasSpacetimeToPoke    : Boolean = _
  var breakFormationToAttack: Boolean = _
  var trapped               : Boolean = _
  private var fleeStartFrame: Int = Int.MinValue
  // Slot-stick wait tracking (owner order 2026-12-30): the frame
  // this hull first read dressed-and-waiting (station reached,
  // no enemy in band) and the last frame the stick was actually
  // evaluated - the timeout releases the stick to charge, and a
  // gap wider than one frame reseeds the clock so a stale wait
  // cannot release instantly on re-entry (review fix 2026-12-30:
  // the getter is conditionally evaluated behind leash/slot
  // branches, so unevaluated gaps must not spend the budget).
  private var lastSlotEvalFrame: Int = Int.MinValue
  private var slotWaitStartFrame: Int = Int.MinValue
  // Slot-stick release latch (review fix 2027-01-02): set when
  // the dressed wait times out; cleared on in-band contact.
  private var slotStickReleased: Boolean = false
  // Forward-detach latch state (review fix): entry/release
  // hysteresis for the forward rally, per hull.
  private var forwardLeashLatched: Boolean = false

  /** Consecutive still frames ending now (pixel unchanged). */
  protected def stillFramesNow: Int = {
    var still = 0
    var back = 1
    while (back <= 3 && unit.pixel == unit.previousPixel(back)) {
      still = back
      back += 1
    }
    still
  }
  private var fightStartFrame: Int = Int.MinValue
  private var lastSeenAttackFrame: Int = Int.MinValue
  // Settle-episode clock (owner order 2026-12-27): ticks only while
  // the settle posture is actually held (see updateSettleClock in
  // perform) - never during marches, retreats or other brains, so a
  // long approach cannot spend the dressing budget before arrival.
  // Walk-progress watchdog anchor (owner order 2026-12-28,
  // PurpleWave trace: dragoon pairs stood in bare Fight/Walk for
  // 832 frames while the army advanced - head-on slot/barrier
  // deadlock with no timeout on the Walk leg, and Unstick never
  // fires on shuffling hulls). Checked in walk().
  private var walkAnchorPixel: Option[Pixel] = None
  private var walkAnchorFrame: Int = 0
  private var settleFramesAccum: Double = 0.0
  private var settleLastTickFrame: Int = Int.MinValue
  // Walk-advance latch state (owner order 2027-01-01, Iron
  // trace GAME_CFD498C0 f7848-10598: dragoons held static guard
  // slots at a choke for 2750 frames - live slots recompute
  // around the pack centroid, so a dressed pack equilibrates
  // at its station and the Walk deadband had no timeout).
  private var walkHoldStartFrame: Int = Int.MinValue
  // Walk slot-march still anchor (review fix 2027-01-02):
  // the pixel the hull last stood on while heading to a slot
  // destination, frame-stamped; re-anchored on any movement.
  // (The old branch fed a max-3-frame lookback into a >=192
  // line - dead code since birth.)
  private var slotMarchAnchorPixel: Option[Mathematics.Points.Pixel] = None
  private var slotMarchAnchorFrame: Int = Int.MinValue
  private var walkHoldStationPixel: Option[Pixel] = None
  private var walkAdvanceLatched: Boolean = false
  private var walkLastEvalFrame: Int = Int.MinValue
  private var walkAdvanceSquad: Option[Tactic.Squads.Squad] = None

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
  // Wounded-dragoon kite (owner order 2026-12-21, A/B-gated experiment):
  // shields spent -> take the Reposition kite cycle (shoot, step back
  // through the cooldown) instead of charging. Env-gated so
  // ums-batch --ab measures it from one jar; default off until verdict.
  /** Hold-to-shoot plant (owner order 2026-12-27, EriWave2
    * HoldToShoot race): a dragoon whose gun comes back BEFORE the
    * closing chaser reaches effective range stands its ground
    * instead of donating kite distance - the shot lands on
    * arrival. Speed-calibrated by construction (approach lead
    * capped by the chaser's own top speed; effective range grows
    * with windup closure, shrinks with braking). Promoted to
    * default ON after the minimap A/B batches; gate removed. */
  protected def holdToShootAgrees     : Boolean = {
    if ( ! Protoss.Dragoon(unit)) return false

    // Race judged against the hull's own designated target when it
    // is a ground threat (the plant then holds toward the same
    // unit the force aims at), else the nearest ground threat.
    // Closing speed carries a deadband (review fix): a chaser
    // standing to fire reads ~0 velocity and must not flap the
    // plant on/off at swing cadence.
    val designated = target.filter(t => t.alive && ! t.flying && t.canAttack(unit))
    val nearestOther = Maff.minBy(
      unit.matchups.threats.view.filter(t => ! t.flying && t.canAttack(unit) && ! designated.exists(_.id == t.id)))(
      t => unit.pixelDistanceEdge(t))
    // Multi-threat veto (review fix Major 4): the designated (or
    // nearest) chaser AND the next approaching threat must both
    // pass the race - planting beside a second closer whose
    // arrival beats the gun is the pack over-hold shape.
    val chasers = designated.toSeq ++ nearestOther.filter(o => !designated.exists(_.id == o.id))
    if (designated.isEmpty && chasers.isEmpty) return false

    def raceFor(c: UnitInfo): Boolean = {
      val gapPx = unit.pixelDistanceEdge(c)
      val approachRaw = c.speedApproaching(unit.pixel)
      val closing = HoldToShoot.closingAfterDeadband(approachRaw)
      val facingUs = closing > 0
      if (Combat.holdToShootV2Enabled && ! Terran.Vulture(c)) {
        // Vector race v2: our own velocity component joins the
        // enemy's (signed), braking allowance inside the kernel,
        // alignment gate against sideways passers.
        HoldToShoot.alignedApproach(approachRaw, c.speed) &&
          HoldToShoot.shouldStandRace(
            gapPx = gapPx,
            effectiveRangePx = unit.pixelRangeAgainst(c) +
              HoldToShoot.approachBonusPx(closing, c.topSpeed),
            cooldownLeft = unit.cooldownLeft,
            latencyFrames = With.latency.latencyFrames,
            enemyApproachPxPerFrame = closing,
            ourTowardEnemyPxPerFrame = unit.speedApproaching(c.pixel),
            brakingFrames = HoldToShoot.brakingFrames,
            holdMarginFrames = HoldToShoot.holdMarginFrames)
      } else if (Terran.Vulture(c))
        HoldToShoot.shouldStandVsVulture(
          distPx = gapPx,
          rangePx = unit.pixelRangeAgainst(c),
          cooldownLeft = unit.cooldownLeft,
          latencyFrames = With.latency.latencyFrames,
          closingPxPerFrame = closing,
          foeFacingUs = facingUs,
          chaserTopSpeedPxPerFrame = c.topSpeed)
      else
        HoldToShoot.shouldStand(
          gapPx = gapPx,
          effectiveRangePx = unit.pixelRangeAgainst(c) +
            HoldToShoot.approachBonusPx(closing, c.topSpeed),
          cooldownLeft = unit.cooldownLeft,
          latencyFrames = With.latency.latencyFrames,
          closingPxPerFrame = closing,
          holdMarginFrames = HoldToShoot.holdMarginFrames)
    }

    HoldToShoot.plantClears(chasers.map(raceFor))
  }

  // Zealot hold-back (owner order 2026-12-27): minority melee
  // (<30% of combat units) holds Reposition behind the dragoon
  // ball while no dragoon has fired or been attack-ordered yet -
  // unless an enemy is already inside this hull's own reach, in
  // which case it fights like everyone else.
  protected def zealotHoldBackAgrees  : Boolean =
    Protoss.Zealot(unit) && Combat.zealotHoldBack && ! unit.matchups.targetsInRange.exists(unit.canAttack)

  protected def woundedKite           : Boolean =
    Protoss.Dragoon(unit) && Combat.woundedDragoonKites(unit.shields(), unit.cooldownLeft, Combat.woundedKiteEnabled)
  // Local-outmatch read (owner trace 2026-12-28, 15Drag_v_16Drag:
  // front hulls planted through cooldown alone at spawn-scatter
  // positions while the pack straggled in - stand-still postures
  // (bold hold, ChargeHold) and the fight latch all read this one
  // seam over the local battle's skim sums, HP-weighted effective
  // beside HP-blind counts; no battle reads parity).
  protected def localOutmatchApplies  : Boolean = {
    val s = localBattleSums
    FightOrFlee.locallyOutmatched(s._1, s._2, s._3, s._4)
  }
  // Crush retreat release (owner order 2026-12-30): a retreat
  // older than ninety frames, with at most two anti-ground
  // enemies inside fifteen tiles and a crushing local eval
  // (>= 8x), releases - the hull stops fleeing token presence
  // and resumes Fight (or Walk when nothing is designated).
  // Kernel in FightOrFlee beside the retreat latch it releases.
  protected def crushRetreatReleaseNow: Boolean =
    fleeStartFrame != Int.MinValue && FightOrFlee.crushRetreatReleaseApplies(
      retreatFrames = With.frame - fleeStartFrame,
      antiGroundWithin15 = unit.matchups.enemies.count(e =>
        e.alive && e.likelyStillThere && e.unitClass.attacksGround && e.canAttack(unit) &&
          unit.pixelDistanceEdge(e) <= FightOrFlee.crushRetreatReleaseTiles * 32.0),
      combatEval = unit.combatEval())
  // Pack dressed read (owner order 2026-12-29, scaled
  // 2026-12-31): the required dressed share of the squad
  // shrinks with measured army strength (dressPercentRequired)
  // - at ASU 369 the pack no longer waits for near-total
  // dressing before fighting (Steamhammer trace f10067+:
  // AttackWalk<->WalkToSlot dressing cycles at crushing
  // advantage). Squads with fewer than three slotted warriors
  // read dressed (duels and fragments hold nothing).
  /** Nearest tracked enemy from the squad medoid (own pixel
    * squadless), in center tiles - the squad-uniform
    * no-enemy read shared by the dress bar and the
    * walk-advance latch. */
  protected def nearestEnemyTilesNow: Double = {
    val ref = unit.squad.flatMap(s => Combat.squadMedoid(s)).map(_.pixel).getOrElse(unit.pixel)
    With.units.enemy.view.filter(e => e.alive && e.likelyStillThere)
      .map(e => ref.pixelDistance(e.pixel) * Maff.inv32)
      .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
  }

  /** Narrow-choke hold seam (owner order 2027-01-01): the
    * nearest choke edge to this hull, its diameter, and
    * whether `beyond` sits across its center from the hull. */
  protected def narrowChokeHoldNow(beyond: Pixel): Boolean = {
    if (unit.flying) return false

    val medoidEval = unit.squad.flatMap(s => Combat.squadMedoid(s)).map(_.combatEvalGlobal()).getOrElse(unit.combatEvalGlobal())
    // Any narrow edge inside the hold radius counts (not just
    // the nearest - a wide nearest choke must not mask a
    // narrow one beside it); "beyond" reads on the edge's own
    // axis toward this hull's zone, radial as fallback.
    With.geography.edges.view.exists(choke => {
      val center = choke.pixelCenter
      val distTiles = unit.pixelDistanceCenter(center) * Maff.inv32
      val toward = choke.pixelTowards(unit.zone)
      val axisX = toward.x - center.x
      val axisY = toward.y - center.y
      val beyondChoke =
        if (axisX != 0 || axisY != 0)
          (beyond.x - center.x) * axisX + (beyond.y - center.y) * axisY < 0
        else
          (beyond.x - center.x) * (unit.pixel.x - center.x) +
            (beyond.y - center.y) * (unit.pixel.y - center.y) < 0
      Combat.narrowChokeHoldApplies(
        chokeDiameterTiles = choke.diameterPixels * Maff.inv32,
        distToChokeCenterTiles = distTiles,
        combatEval = medoidEval,
        destBeyondChoke = beyondChoke)
    })
  }

  protected def packDressedNow        : Boolean = {
    val dists = unit.squad.map(s => s.units.view
      .filter(u => u.alive && u.unitClass.isWarrior)
      .flatMap(u => u.agent.station.pixel.map(p => u.pixelDistanceCenter(p))).toSeq.sorted).getOrElse(Seq.empty)
    dists.size < 3 || Combat.packDressedPercentileApplies(
      dists,
      // No-enemy dress bar (owner order 2027-01-01): past
      // twenty tiles from any enemy a third dressed moves.
      Combat.dressPercentRequiredFor(
        Information.Battles.Army.strengthUnitsReliable,
        nearestEnemyTilesNow),
      Combat.walkSlotDeadbandPx)
  }
  // Weaker-army hold (owner order 2026-12-28): local skim deficit
  // reads the same battle sums - the pack holds its formation
  // slots (travelToStation) and lets the enemy close instead of
  // charging attack orders into a stronger force.
  protected def localSkimBehind       : Boolean = {
    val s = localBattleSums
    FightOrFlee.locallyBehind(s._1, s._2)
  }
  // Slow approach (owner order 2026-12-29): at ASU <= 130 this hull
  // closes at slot pace (travelToStation below) instead of attack-
  // order charges, unless its LOCAL fight is a measured crush
  // (combatEval >= 7 gates the exception per hull).
  protected def slowApproachNow       : Boolean =
    // Reliability-floored vintage (review fix): the display read
    // returns the 600 sentinel against an unscouted foe, which
    // switched the slow approach off precisely while our real
    // mobile strength was unmeasured - floored reads 100 (<=130)
    // until a real foe skim replaces it.
    Information.Battles.ArmyStrength.slowApproachApplies(
      Information.Battles.Army.strengthUnitsReliable, unit.combatEval())
  // Slot-stick seam (owner order 2026-12-29): ranged slotted
  // hulls travel to their station until a hittable enemy is
  // inside reach + 0.5 tiles (kernel above) - charge() owns the
  // frame only from contact. The scan is skipped for melee and
  // slotless hulls (kernel false by construction).
  protected def slotHoldUntilContactNow : Boolean = {
    if (unit.unitClass.melee || unit.formationEngage.isEmpty) false
    else {
      if (lastSlotEvalFrame != Int.MinValue && With.frame - lastSlotEvalFrame > 1)
        slotWaitStartFrame = Int.MinValue
      lastSlotEvalFrame = With.frame
      val nearest = Maff.minBy(unit.matchups.enemies.view.filter(e => e.alive && unit.canAttack(e)))(e => unit.pixelDistanceEdge(e))
      val edgePx = nearest.map(unit.pixelDistanceEdge(_)).getOrElse(Double.PositiveInfinity)
      val rangePx = nearest.map(unit.pixelRangeAgainst(_)).getOrElse(0.0)
      val inBand = edgePx <= rangePx + Combat.slotContactMarginPx
      if (inBand) slotWaitStartFrame = Int.MinValue
      // Dressed-wait clock (owner order 2026-12-30): only an
      // arrived hull (travel-arrival read on its station) spends
      // the timeout - a hull still walking to its slot is
      // traveling, not waiting. Steamhammer choke trace: dressed
      // hulls held travelToStation ~1555 frames while the enemy
      // held beyond the choke and never entered the band.
      val dressed = unit.agent.station.pixel.exists(sp =>
        Combat.travelArrivalApplies(unit.pixelDistanceCenter(sp), stillFramesNow))
      val dressedWaitFrames =
        if (dressed && ! inBand) {
          if (slotWaitStartFrame == Int.MinValue) slotWaitStartFrame = With.frame
          With.frame - slotWaitStartFrame
        } else {
          slotWaitStartFrame = Int.MinValue
          0
        }
      // Slot-stick release latch (review fix 2027-01-02): once
      // timed out, stay released until in-band contact - moving
      // off-station undresses the hull and used to re-arm the
      // wait, slot-pulling it off its attack for another cycle.
      slotStickReleased = Combat.slotStickReleasedApplies(
        waitFrames = dressedWaitFrames, inBand = inBand, latched = slotStickReleased)
      if (slotStickReleased) false
      else Combat.slotHoldUntilContactApplies(
        isMelee = false,
        hasFormation = true,
        nearestEnemyEdgePx = edgePx,
        rangeAgainstNearestPx = rangePx,
        dressedWaitFrames = dressedWaitFrames)
    }
  }

  // One vintage per frame (review): latch, hold-posture and the
  // stand-downs all read the same sums within a frame instead of
  // rescanning the battle partition per gate.
  private var localSumsFrame: Int = Int.MinValue
  private var localSumsMemo: (Double, Double, Double, Double) = (0.0, 0.0, 0.0, 0.0)
  private def localBattleSums: (Double, Double, Double, Double) = {
    if (localSumsFrame != With.frame) {
      localSumsFrame = With.frame
      localSumsMemo = computeLocalBattleSums
    }
    localSumsMemo
  }
  private def computeLocalBattleSums: (Double, Double, Double, Double) = (
    unit.battle.map(battle => battle.us.units.view
      .filter(u => u.alive && u.unitClass.isWarrior)
      .map(_.subjectiveValue).sum).getOrElse(0.0),
    unit.battle.map(battle => battle.enemy.units.view
      .filter(u => u.alive && (u.unitClass.isWarrior || u.unitClass.isStaticDefense))
      .map(_.subjectiveValue).sum).getOrElse(0.0),
    unit.battle.map(battle => battle.us.units.view
      .filter(u => u.alive && u.unitClass.isWarrior)
      .map(u => u.subjectiveValue * u.totalHealth / u.unitClass.maxTotalHealth).sum).getOrElse(0.0),
    unit.battle.map(battle => battle.enemy.units.view
      .filter(u => u.alive && (u.unitClass.isWarrior || u.unitClass.isStaticDefense))
      .map(u => u.subjectiveValue * u.totalHealth / u.unitClass.maxTotalHealth).sum).getOrElse(0.0))
  // Formation hold until latched pack contact: pushThrough travels to the
  // station instead of charge() moving straight at the enemy (history: commits).
  protected def settleBeforeContact   : Boolean =
    Combat.shouldSettleFormation(unit.agent.packEngagedLatched, settleFramesAccum)

  // Once-per-perform settle clock: an episode is a continuous
  // stretch in the settle posture (engaging technique, ground
  // formation assigned, pack contact not latched). Latching ends
  // the episode; squad rotation deliberately does NOT (measured
  // 2026-12-27: resets on squad change let continuous Settle spans
  // reach 303f past the 192f timeout in the Crona verification
  // game - the budget belongs to this hull's dressing time, not
  // to squad identity); a >settleGapResetFrames pause (retreat,
  // another brain preempting Combat) starts a fresh one instead
  // of expiring the hold on return.
  protected def updateSettleClock(): Unit = {
    val resetEpisode = unit.agent.packEngagedLatched
    val settlingPosture = shouldEngage && unit.formationEngage.isDefined && ! unit.flying && ! unit.agent.packEngagedLatched
    val (accumNext, lastNext) = Combat.nextSettleFrames(settleFramesAccum, settleLastTickFrame, With.frame, settlingPosture, resetEpisode)
    settleFramesAccum = accumNext
    settleLastTickFrame = lastNext
  }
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
    // TEMP-LOG (owner order 2026-12-21): traces the selected unit's
    // behavior sequence to bwapi-data/write/temp-unit.log when
    // ERIDANWAVE_TEMP_UNIT_LOG=1. Do NOT delete this line when done
    // diagnosing - leave the env unset instead (conventions rule 41).
    if (Debugging.TempUnitLog.shouldTempLogThisUnitToFile(unit)) Debugging.TempUnitLog.logToTempFile(unit)
    if (Debugging.TempUnitLog.logAll && (Protoss.Dragoon(unit) || unit.unitClass.melee)) Debugging.TempUnitLog.logSample(unit)
    // DETACHED-AUDIT (owner order 2026-12-22): every 5 frames, the
    // dragoon nearest the enemy logs ally/enemy/slot distances and
    // flags stretches where it is >1 tile from both ally and slot
    // while the formation hold forbids breaking. Diagnostic only;
    // env-gated inside (ERIDANWAVE_DETACHED_AUDIT=1). Keep the call.
    if (Debugging.DetachedUnitAudit.enabled) Debugging.DetachedUnitAudit.audit(unit)
    lastFrameTechnique = technique
  }
  def innerPerform(): Unit = {
    if (unit.agent.toAttack.isEmpty) {
      Target.choose(unit)
    }
    // Early DT target filter (owner order 2026-12-28): before nine
    // minutes a Dark Templar's Engage/Approach must not chase
    // non-essential buildings (early pylon/shield battery) - the
    // registered pick is dropped unless it is a detection-ladder
    // building, a worker/unit, or the game is past the window.
    // PvP only (review fix): the ladder tiers are Protoss
    // detection buildings; vs Terran/Zerg every building would be
    // tier -1 and DTs could never shell a turret/spore early.
    // Provenance exemption (review fix): targets BeDarkTemplar
    // itself claimed THIS frame (its leg act is the chain tail)
    // are never stripped after the attack order was issued - the
    // brain's ladder tail (Nexus fallthrough) already respects
    // the ordering; intent/target-choose registrations are what
    // this filter exists to catch.
    if (Protoss.DarkTemplar(unit) && With.enemies.exists(_.isProtoss)
      && ! unit.agent.lastAction.exists(_.startsWith("DT"))) {
      unit.agent.toAttack = unit.agent.toAttack.filter(t =>
        BeDarkTemplar.dtTargetEligibleEarly(
          isDarkTemplar = true,
          frame = With.frame,
          isBuilding = t.unitClass.isBuilding,
          earlyTier = BeDarkTemplar.earlyTierOf(t)))
    }
    // Zealot building interrupt (owner order 2026-12-31): a
    // fighting zealot shelling a building re-picks the moment
    // an enemy combat unit reaches its blades - the duel
    // outranks masonry. Scoped by the kernel (zealot +
    // shouldFight + building target + combat in range) so the
    // no-re-pick rule below keeps owning every other hull.
    if (Target.zealotBuildingInterruptApplies(
          isZealot = Protoss.Zealot(unit),
          shouldFight = unit.agent.shouldFight,
          currentTargetIsBuilding = unit.agent.toAttack.exists(_.unitClass.isBuilding),
          combatUnitInRange = unit.matchups.targetsInRange.exists(t =>
            ! t.isWorker && ! t.unitClass.isBuilding && t.canAttack(unit))) ||
        // Weak-army static ban (owner order 2026-12-31): a
        // zealot already shelling a Sunken/Cannon/Creep drops
        // it while ASU<=130 and local eval<=3 - re-pick lands
        // on workers/combat through the gated band.
        Target.zealotStaticBanInterruptApplies(
          isZealot = Protoss.Zealot(unit),
          currentTargetIsPriorityStatic = unit.agent.toAttack.exists(t =>
            t.isAny(Zerg.SunkenColony, Protoss.PhotonCannon, Zerg.CreepColony)),
          banned = Target.zealotStaticBanned(unit),
          shouldFight = unit.agent.shouldFight,
          committedToStatic = FightOrFlee.committedToStatic(unit)))
      Target.choose(unit)

    // No re-pick here (review fix 2026-12-26): rewriting the intent
    // target before technique selection hijacked Flee/Walk hulls -
    // a far intent target became an in-range pick, the next frame's
    // safePassage branch read Fight, and a fleeing hull flipped.
    // Mop-up re-picking lives in the firing slot (travelToStation,
    // after attackIfReady fails), where the technique has already
    // been chosen Walk/Settle and the volley is the point.
    unit.agent.choosePerch()
    Commander.defaultEscalation(unit)

    framesUntilShot       = Maff.min((Seq(unit.pixel) ++ unit.agent.perch.pixel).view.flatMap(p =>  unit.matchups.threats.map(_.framesToGetInRange(unit, p)))).getOrElse(Forever())
    framesToPokeTarget    = target.map(unit.framesToLaunchAttack(_) + unit.unitClass.framesToPotshot + With.reaction.agencyMax + With.latency.latencyFrames)
    idealTargetDistance   = getIdealTargetDistance
    hasSpacetimeToPoke    = framesToPokeTarget.exists(_ < framesUntilShot) && unit.agent.perch.pixel.forall(p => ! unit.matchups.threats.exists(t => t.inRangeToAttack(unit, p.project(t.pixel, 16))))
    lazy val safePassage  = unit.matchups.ignorant || unit.topSpeedTransported >= 0.9 * group.meanTopSpeed && unit.matchups.pixelsToThreatRange.forall(_ > 32 * ?(unit.agent.receivedPushPriority() < TrafficPriorities.Bump, 2, 16))

    val squadRetreatForced = unit.squad.exists(s => FightOrFlee.retreatForcedFresh(Combat.squadRetreatForcedFrame(s), With.frame))

    // Volley refresh (owner order 2026-12-28, 1Drag_v_1Drag audit):
    // track lastFrameStartingAttack by CHANGE, not by equality
    // with the perform frame - tracking updates and agency
    // performs are not same-frame aligned, so == frame can stay
    // dead forever and the latch below expired mid-duel. The
    // recorded shot frame itself is the refresh point.
    if (unit.lastFrameStartingAttack != lastSeenAttackFrame && unit.lastFrameStartingAttack > 0) {
      lastSeenAttackFrame = unit.lastFrameStartingAttack
      fightStartFrame = unit.lastFrameStartingAttack
    }

    technique =
            if ( ! unit.canMove)                                    Fight
      // Opening dressing window (owner order 2026-12-28,
      // 15Drag_v_16Drag temp-log: slots teleport ~150px at the
      // enemy-mean face flip (~f25) and then recede at pack speed
      // as live carpet - hulls chased them through first contact
      // without ever dressing, eastern hulls Approach-dragging
      // the centroid from f9): for the first three seconds a
      // formation hull with no enemy in weapon reach walks its
      // slot instead of engaging - the pack dresses before it
      // fights. Enemy in reach always fights (rush maps safe).
      else  if (Combat.dressingWindowApplies(
          frame = With.frame,
          hasFormation = unit.formationEngage.isDefined,
          packEngagedLatched = unit.agent.packEngagedLatched,
          // Any enemy weapon in reach exempts the walk (review
          // fix): an approaching melee closer that is not the
          // designated target must fight now, not be walked past
          // for three seconds. The threatsInRange scan only runs
          // inside the window (short-circuit).
          targetInRange = target.exists(unit.inRangeToAttack) ||
            ((With.frame < Combat.formationDressFrames || Combat.dressHoldStateBased) && unit.matchups.threatsInRange.nonEmpty) ||
            // Pack-wide contact (owner order 2027-01-02): a
            // fighting packmate forbids slot walking for the
            // whole pack - the dressing window releases for
            // every hull the moment anyone trades.
            Combat.slotWalkForbiddenApplies(
              hasFormation = unit.formationEngage.isDefined,
              anyFoeInRange = unit.squad.exists(s => s.units.exists(u2 =>
                u2.alive && u2.matchups.threatsInRange.nonEmpty))),
          locallyOutmatched = localOutmatchApplies,
          // State-based hold (owner order 2026-12-29, env A/B):
          // past the 72f clock the pack keeps slot-walking until
          // dressed (median station distance in the deadband) -
          // the scan only runs when the arm is on.
          packDressed = ! Combat.dressHoldStateBased || packDressedNow,
          stateBasedHold = Combat.dressHoldStateBased))          Walk
      // Static standoff (owner order 2026-12-30): inside ten
      // tiles of a Sunken/Cannon field at ASU <= 125 without a
      // crushing local eval, the approach is banned - Flee
      // technique walks the hull back out of the band instead
      // of trading into static fields it cannot out-trade.
      // Sits below the dressing window and above shouldFight;
      // touching-distance finishes keep the suicide commit
      // below (kernel band starts past 0.5 tiles).
      // Never-retreat holds outrank the standoff (owner order
      // 2027-01-01, BetaStar trace f6641: Fight(WorkerGuard)/
      // Retreat - the guard verdict fired every frame while the
      // standoff branch above shouldFight kept selecting Flee.
      // holdsGround already blocked the latch flips; the fresh
      // standoff selection was the remaining hole.
      else  if (! FightOrFlee.holdsGround(unit) && FightOrFlee.staticStandoffLatched(unit)) Flee
      else  if (unit.agent.shouldFight && target.isDefined)         Fight
      else  if (FightOrFlee.committedToStatic(unit))               Fight
      else  if (FightOrFlee.suicideVsBuilding(unit))               Fight
      else  if (safePassage && target.exists(unit.inRangeToAttack)) Fight
      // Engagement latch also holds Walk (owner order 2026-12-28):
      // safePassage walked the hull off mid-duel while the enemy
      // sat in sight just outside weapon reach - every walk frame
      // also reset fightStartFrame below, so the Flee rescue never
      // saw the engagement. An exchanging duel is Fight until the
      // volleys actually stop (latch floor) or the target leaves
      // sight; a squad-forced retreat still outranks it. Local
      // outmatch releases it (PurpleWave f8432/f9407 review): a
      // fragment decisively outnumbered locally must be able to
      // retreat and regroup even while its volleys still land -
      // HP-weighted effective skim over the local battle.
      // Intent gate (review fix 2027-01-01, Steamhammer trace
      // f12275-12529: a zealot whose intent flipped to
      // CantFight mid-duel kept chasing hydras 20 tiles from
      // the army on the volley-refreshed latch alone and died
      // solo - the latch must never override an explicit
      // canFight=false intent).
      else  if (fightStartFrame != Int.MinValue && unit.intent.canFight && ! squadRetreatForced && ! localOutmatchApplies
        && FightOrFlee.fightLatched(
          framesSinceFightStart = With.frame - fightStartFrame,
          threatsRemain = unit.matchups.threats.exists(_.canAttack(unit)),
          targetInSight = target.exists(t => unit.pixelDistanceEdge(t) <= unit.sightPixels))) Fight
      else  if (safePassage)                                        Walk
      else  if (RetreatExceptions.hardRetreatHold(unit)) Walk
      else  if ( ! unit.intent.canFlee)                             Walk
      else                                                          Flee

    // Global retreat propagation (owner order 2026-12-28,
    // Steamhammer trace: front zealots Attack/Settle while rear
    // squadmates 15 tiles back Flee-latch in cycles - split-brain
    // army): a fleeing hull embedded in the squad body stamps
    // the squad flag; members honor it from the next frame
    // (committed branches above selection already excluded).
    // Below density the army is dispersed by definition and no
    // global retreat is forced (retreatPropagates kernel).
    // Radius widened to ten tiles and the stamp holds for the
    // retreat-latch floor (owner order 2026-12-29, GAME_D0A51A92
    // f10480: unanimity band - within ten tiles all flee or all
    // fight; the old 6-tile/1-frame stamp died as the fleeing
    // blob dispersed and the front dragoon re-engaged alone).
    // (squadRetreatForced computed above, before technique selection,
    // so the engagement latch in the selection chain can read it.)

    // Fight latch bookkeeping (owner order 2026-12-28): mirror of
    // the retreat latch below - a hull in an ongoing engagement
    // keeps Fight for the floor instead of flipping on a
    // one-volley judgment swing (the turn itself donates the
    // volleys that lose equal duels; 1Drag_v_1Drag Fight->Retreat
    // x5). The latch itself is read ONCE, in the selection chain
    // above (it covers Walk and Flee alike - a post-selection
    // Flee rescue copy here was dead by construction and removed
    // in review); this block only tracks the window: seeded on
    // first Fight, refreshed per landed volley above selection
    // (change-tracked, not frame-equality), reset whenever the
    // selection is not Fight. Judgment owns exits after the
    // floor, exactly like the retreat latch's release.
    if (technique == Fight) {
      if (fightStartFrame == Int.MinValue) fightStartFrame = With.frame
    } else {
      fightStartFrame = Int.MinValue
    }

    var stampSquad: Option[Squad] = None
    unit.squad.foreach(squad => {
      if (technique == Flee) {
        val mates = squad.units.view.filter(u => u.alive && u.id != unit.id).toSeq
        val within10 = mates.count(u => unit.pixelDistanceEdge(u) <= FightOrFlee.retreatPropagationTiles * 32)
        if (FightOrFlee.retreatPropagates(within10, squad.units.size)) stampSquad = Some(squad)
      } else if ((technique == Fight || technique == Walk) && squadRetreatForced
        && ! FightOrFlee.holdsGround(unit) && ! crushRetreatReleaseNow
        // Scoped flip (review fix 2026-12-29): only hulls inside
        // the same ten-tile band around the medoid flip, only
        // while threats actually remain - a distant fragment
        // never flees a stamp it cannot see, and the stamp
        // releases when the fight is gone instead of expiring
        // on a timer (herd flap on one frame).
        && Combat.squadMedoid(squad, excludeIds = Set(unit.id)).exists(medoid =>
          FightOrFlee.retreatForcedApplies(
            distToMedoidTiles = unit.pixelDistanceEdge(medoid) * Maff.inv32,
            threatsRemain = unit.matchups.threats.exists(_.canAttack(unit))))) {
        technique = Flee
        stampSquad = Some(squad)
      }
    })
    // A flipped hull is not fighting (review fix 2027-01-02):
    // clear the fight-latch seed the pre-flip bookkeeping set,
    // or next frame's latch resurrects Fight mid-retreat.
    if (technique != Fight) fightStartFrame = Int.MinValue

    // Retreat latch (owner order 2026-12-24): once Flee starts it
    // holds for the latch floor while threats remain - judgment
    // flipping at the range edge no longer jitters Fight/Retreat
    // every few frames (MadMixT trace f5652-5680). A static commit
    // overrides the latch outright (fight to the death inside
    // 2.5 tiles beats completing a retreat); storm Dodge still
    // preempts via transition below. The home last line overrides
    // it the same way (owner order 2026-12-25, Crona trace): the
    // last defenders at main do not complete a retreat through
    // the base they guard. The rich-army hold overrides it too:
    // at 190+ supply / 1200+ minerals nothing completes a retreat
    // it started before the bank filled (owner order 2026-12-25).
    // Suicide runs and canFlee=false orders override it as well
    // (review fix M1): the chain above chose Fight/Walk deliberately
    // for them - the latch must not flip an ordered stand or a
    // building suicide back into Flee.
    if (technique == Flee) {
      if (crushRetreatReleaseNow) {
        // Crush release (owner order 2026-12-30): token
        // anti-ground presence and a crushing local eval after
        // a long retreat - stop fleeing, resume the fight (or
        // the march when nothing is designated).
        fleeStartFrame = Int.MinValue
        technique = if (unit.agent.shouldFight && target.isDefined) Fight else Walk
      } else if (fleeStartFrame == Int.MinValue) fleeStartFrame = With.frame
    } else {
      val latched = fleeStartFrame != Int.MinValue && ! crushRetreatReleaseNow && FightOrFlee.retreatLatched(
        framesSinceFleeStart = With.frame - fleeStartFrame,
        threatsRemain = unit.matchups.threats.exists(_.canAttack(unit)),
        committed = FightOrFlee.holdsGround(unit),
        isMeleeWarrior = unit.unitClass.melee)
      if (latched) technique = Flee
      else fleeStartFrame = Int.MinValue
    }

    transition(Aim,       ! unit.canMove)
    transition(Dodge,     unit.agent.receivedPushPriority() >= TrafficPriorities.Dodge)
    // Abuse/Scavenge step back by design (abuse() delegates Retreat
    // to keep the range edge): forbidden under the rich-army hold
    // like Fallback above (owner order 2026-12-25, HaoPan rematch
    // audit: Abuse/Retreat leaves inside rich windows).
    transition(Abuse,     ! RetreatExceptions.hardRetreatHold(unit) && unit.unitClass.abuseAllowed && unit.agent.receivedPushPriority() == TrafficPriorities.Freedom && unit.matchups.targetNearest.exists(canAbuse) && (hasSpacetimeToPoke || allThreatsAbusable) && (shouldRetreat || framesUntilShot < unit.cooldownMaxAirGround))
    // SuperKite steps back between shots like every retreat family:
    // the rich-army hold forbids it too (review fix - it was the one
    // ungated step-back transition).
    transition(SuperKite, ! RetreatExceptions.hardRetreatHold(unit) && unit.isAny(Terran.Wraith, Zerg.Mutalisk))
    transition(Scavenge,
      ! RetreatExceptions.hardRetreatHold(unit) && ! FightOrFlee.committedToStatic(unit) && ! FightOrFlee.suicideVsBuilding(unit)
      && target.exists(_.matchups.framesToLive > unit.matchups.framesToLive)
      && unit.matchups.threatDeepest.exists(t => unit.canAttack(t) && unit.pixelRangeAgainst(t) >= t.pixelRangeAgainst(unit))
      && unit.totalHealth * 2.0 <= group.meanAttackerHealth
      && unit.totalHealth * 3.0 <= unit.matchups.threatsInPixels(96).map(_.damageOnNextHitAgainst(unit)).sum)
    // Fallback potshot steps are retreats by another name: the
    // rich-army hold forbids them outright (owner order 2026-12-25).
    transition(Fallback,  ! RetreatExceptions.hardRetreatHold(unit) && ! FightOrFlee.reaverBackline(unit) && ! FightOrFlee.reaverReady(unit) && ! FightOrFlee.reaverStand(unit) && ! FightOrFlee.reaverHold(unit) && unit.isAny(Terran.SiegeTankUnsieged, Terran.Goliath, Protoss.Reaver) && ! unit.airborne)
    transition(Fallback,
      Protoss.Dragoon(unit) && ! RetreatExceptions.hardRetreatHold(unit)
      && unit.agent.receivedPushPriority() < TrafficPriorities.Shove
      && unit.matchups.targetNearest.exists(unit.inRangeToAttack)
      // Non-empty imminent set required (owner order 2026-12-28,
      // 1Drag_v_1Drag trace f247: enemy gun just fired, nobody
      // reaches us inside the potshot window, vacuous forall read
      // "all closers" and Fallback stepped the hull away mid-duel
      // for 50 frames - latch bypassed entirely, since it only
      // rescues the Flee branch).
      && unit.matchups.threatsInFrames(unit.unitClass.framesToPotshot + 9).nonEmpty
      && unit.matchups.threatsInFrames(unit.unitClass.framesToPotshot + 9).forall(_.isAny(Terran.Vulture, IsSpeedlot, Zerg.Zergling)))
    // Zealot step-off precedence (review fix): ZealotKiteAway
    // owns the wounded-and-cooling cycle ahead of Walk in
    // dispatch; this Fallback transition covers the remaining
    // case - ready, unwounded zealots potshot-stepping off
    // speedling packs at parity. Different sub-questions, one
    // frame owner by dispatch order.
    transition(Fallback,  unit.isAny(Protoss.Archon, Protoss.Zealot) && ! RetreatExceptions.hardRetreatHold(unit) && ! FightOrFlee.committedToStatic(unit) && ! FightOrFlee.suicideVsBuilding(unit)
      && Combat.zealotFallbackApplies(
        speedlingsInRange = unit.matchups.targetsInRange.count(IsSpeedling),
        friendlyMelee = FightOrFlee.friendlyMeleeCount(unit)))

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

    // Settle clock ticks here (review fix): technique and
    // transitions are resolved, so the posture read is this
    // frame's, not last perform's sampled at perform() entry.
    updateSettleClock()

    // Stamp lands only on the FINAL technique (review fix): a
    // hull that selected Flee but transitioned to Fallback/
    // Abuse must not stamp a phantom forced retreat.
    if (technique == Flee) stampSquad.foreach(_.retreatForcedFrame = With.frame)

    if (technique == Aim        && aim())         return
    if (technique == Dodge      && dodge())       return
    // Zealot hit-and-run vs Zerg melee (owner order 2026-12-30,
    // third breakage: GAME_8000F733 unit 138 never kited - the
    // leg sat BEHIND walk(), so every WalkToSlot frame returned
    // before it was ever evaluated, and the parity term behind
    // it almost never held in real skirmishes). Now ahead of
    // Walk and Brawl, and evaluated in Walk technique too: a
    // wounded cooling zealot steps off the melee pack instead
    // of walking its slot into the ling.
    if ((shouldEngage || technique == Walk) && ! RetreatExceptions.hardRetreatHold(unit) && Micro.Actions.Combat.Tactics.ZealotKiteAway(unit)) return
    if (technique == Walk       && walk())        return
    if (technique == Fallback   && potshot())     return
    // Brain-owned exemption (owner order 2026-12-30): Dark
    // Templar survival movement belongs to their own legs
    // (evade, cannon ring) running ahead of Combat in the
    // Fight chain - the generic Retreat leg walking them home
    // on every cannon-ring frame was the BetaStar loop. The
    // engage tail below presses their chosen target instead.
    if (shouldRetreat && ! FormationExempt.brainOwned(unit) && Retreat(unit)) return
    if (shouldEngage            && Brawl(unit))   return
    if (technique == Abuse      && abuse())       return
    if (technique == SuperKite  && superkite())   return
    if ((shouldEngage || FormationExempt.brainOwned(unit)) && engage()) {}
  }

  ////////////////
  // Techniques //
  ////////////////

  protected def techniqueIs(techniques: Technique*): Boolean = techniques.contains(technique)
  protected def transition(newTechnique: Technique, predicate: => Boolean): Unit = {
    if (unit.ready && technique.canTransition(newTechnique) && predicate) {
      technique = newTechnique
      unit.agent.act(if (newTechnique == Dodge) dodgeCause else technique.toString)
    }
  }

  /** Concrete dodge cause this frame (seam): the strongest
    * Dodge-priority push received, named by its case - a storm
    * step-off reads DodgePsionicStorm, never bare Dodge. */
  protected def dodgeCause: String =
    Maff.maxBy(unit.agent.receivedPushForces().view.filter(_._1.priority >= TrafficPriorities.Dodge))(_._1.priority)
      .map(push => Combat.dodgeCauseLabel(push._1.getClass.getSimpleName))
      .getOrElse("DodgePush")

  /** March destination suffix this frame (seam): which stack
    * level owns destinationNext - the concrete case behind
    * every Walk/Move label. */
  protected def marchDestSuffix: String = {
    // destinationNext() reads as Pixel in this scope (its
    // Destination converts at the call) - the level kind comes
    // from the stack itself (DestinationStack.destinationNext's
    // own pick), so labels name the owning level for real.
    val dest = Maff.minBy(unit.agent.destinationsDefined)(
      d => ?(d.level < 0, 100, 0) - d.level).getOrElse(unit.agent.terminus)
    Combat.marchDestLabel(dest.level)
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

  /** Melee cohesion leash (owner order 2026-12-28, generalized
    * same day to all melee warriors - archons included): a melee
    * hull in Walk farther than meleeLeashTiles from its nearest
    * living dragoon rendezvouses back to the ball (hold distance
    * meleeLeashHoldTiles off the dragoon, on the hull's side)
    * instead of walking a stale slot/terminus alone - the
    * E_14:50:45 PurpleWave trace stranded both zealots 1100+
    * frames in bare-Fight Walk while dragoons fought elsewhere.
    * Split armies die in detail; the leash is the hard bound.
    * At crush strength (ASU >= 600) the leash stands down entirely. */
  protected def meleeLeash(): Boolean = {
    // Mission-controlled hulls (drop operations and the like) are
    // exempt by SQUAD TYPE, not action identity (review fix):
    // raiding/landing drop passengers are explicitly set to Idle
    // (MissionDrop raid()/land()), so an action check exempts
    // exactly the wrappers that delegate to Idle and leashes the
    // canonical drop case it meant to spare. A hull already
    // swinging in range is likewise exempt (it is fighting, not
    // stranded - mirrors zealot hold-back's in-range carve-out).
    if (Superiority.noFormations
      || ! unit.unitClass.melee || ! unit.unitClass.isWarrior || FormationExempt.brainOwned(unit)
      || unit.squad.exists(_.isInstanceOf[Tactic.Missions.MissionDrop])
      || unit.matchups.targetsInRange.exists(unit.canAttack)) false
    else Maff.minBy(Combat.livingDragoons)(d => unit.pixelDistanceEdge(d))
      .exists(dragoon => {
        val distTiles = unit.pixelDistanceEdge(dragoon) * Maff.inv32
        val vultureCount = With.units.enemy.count(e => e.alive && e.likelyStillThere && Terran.Vulture(e))
        if ( ! Combat.meleeLeashApplies(isMeleeWarrior = true, distToNearestDragoonTiles = distTiles, dragoonCount = Combat.livingDragoons.size,
          boundTiles = Combat.meleeLeashBoundTiles(
            hasSingularityCharge = With.self.hasUpgrade(Protoss.DragoonRange),
            enemyIsTerran = With.enemies.exists(_.isTerran),
            enemyVultureCount = vultureCount,
            isZealot = Protoss.Zealot(unit),
            shieldWound = unit.shieldWound))) false
        else {
          val enemyPx =
            if (unit.matchups.threats.nonEmpty) Maff.centroid(unit.matchups.threats.view.map(_.pixel).toSeq)
            else With.scouting.enemyThreatOrigin.center
          val dest = Combat.meleeLeashDest(dragoon.pixel, unit.pixel, enemyPx, Combat.meleeLeashHoldTiles)
          unit.agent.act("MeleeLeash")
          unit.agent.decision.set(dest.traversiblePixel(unit).clamp(32))
          // Barrier routing (review fix): a plain move to the
          // rendezvous wedges on cliffs forever while the leash
          // preempts the watchdog's tile-path branch - route the
          // same way walk() does when the straight road is blocked.
          if (Combat.walkNeedsTilePath(
              destTraversable = dest.traversableBy(unit),
              travellingPx = unit.pixelDistanceTravelling(dest),
              centerPx = unit.pixelDistanceCenter(dest))) {
            MicroPathing.tryMovingAlongTilePath(unit, MicroPathing.getSneakyPath(unit))
          } else {
            Commander.move(unit)
          }
          true
        }
      })
  }

  /** Pack leash (owner order 2026-12-29, BetaStar PvP trace
    * GAME_BFAAFAD9 f8248-9932 - sixth report of this defect):
    * dragoons #152/#182 stayed in WalkToSlot for 500-1700 frames
    * while the pack fought without them. Root cause: live slots
    * recede with the advancing pack, so a lagging hull (fresh
    * reinforcement, displaced dresser) chases a slot that
    * retreats at pack speed while the 64px deadband holds it in
    * equilibrium crawl - it keeps MOVING, so the stall watchdog
    * (no-displacement) never fires, yet it never arrives. Hard
    * rule: farther than six tiles from the pack medoid (the
    * living warrior nearest the squad centroid) AND behind it
    * (farther from the squad terminus than the medoid by the
    * same six-tile band - review fix: the old behind>0 let
    * wide-arc flankers read epsilon-behind and collapse onto
    * the ring) -> RallyToPack: walk to
    * the medoid ring instead of the slot until back inside the
    * band. Exemptions mirror meleeLeash: crush march, swinging
    * in range, MissionDrop squads; DTs (formation-exempt),
    * Reavers (backline cohesion owns their depth), workers and
    * flyers never leash. */
  protected def packLeash(): Boolean = {
    if (! unit.unitClass.isWarrior || unit.unitClass.isWorker || unit.flying
      || FormationExempt.brainOwned(unit) || Protoss.Reaver(unit)
      || unit.squad.exists(_.isInstanceOf[Tactic.Missions.MissionDrop])) false
    else unit.squad.flatMap(squad =>
      Combat.squadMedoid(squad, excludeIds = Set(unit.id))
        .flatMap(medoid => {
          val distTiles = unit.pixelDistanceEdge(medoid) * Maff.inv32
          // Behind = axis projection onto medoid->terminus (review
          // fix): a terminus-distance difference reads lateral
          // offset as "behind" once the pack reaches the terminus
          // plane (flank hulls at the destination read a full
          // lateral gap behind); the projection only counts
          // genuine trailing along the march axis.
          val axisRead = unit.agent.destinationFinal.pixel.map(terminus => {
            val axisX = (terminus.x - medoid.pixel.x).toDouble
            val axisY = (terminus.y - medoid.pixel.y).toDouble
            val len = math.hypot(axisX, axisY)
            (len, ((medoid.pixel.x - unit.pixel.x) * axisX + (medoid.pixel.y - unit.pixel.y) * axisY) / math.max(1.0, len) * Maff.inv32)
          })
          val behindTiles = axisRead.map(_._2).getOrElse(0.0)
          // Degenerate axis (medoid sitting on the terminus):
          // ahead falls back to plain distance so a detached
          // hull still rallies (review fix).
          val aheadTiles = if (axisRead.map(_._1).getOrElse(0.0) < 32.0) distTiles else -behindTiles
          // Swinging exemption scoped to the behind case only
          // (owner order 2026-12-31): a forward-detached ranged
          // hull trading alone (BetaStar trace f22576: one
          // dragoon twenty tiles out, ChargeHold-cycling and
          // dying) rallies even mid-swing while losing locally;
          // melee charge-ahead and winning front hulls exempt.
          val swinging = unit.matchups.targetsInRange.exists(unit.canAttack)
          // Behind leash stands down at noFormations (crush
          // march owns laggers); the forward rally does NOT
          // (owner order 2026-12-31, Iron trace f13044: lone
          // dragoons hug-chased tanks past eight tiles from a
          // dragoon medoid during crush/strong-advance and
          // died solo - detachment recall outranks the march).
          val behindLeash = ! Superiority.noFormations && ! swinging &&
            Combat.packLeashApplies(eligible = true, distToMedoidTiles = distTiles, behindMedoidTiles = behindTiles)
          val forwardMinDist =
            if (medoid.unitClass.melee) Combat.packLeashForwardMinDistTiles
            else Combat.packLeashForwardRangedMedoidMinDistTiles
          // Rich-bank blanket (owner order 2027-01-01): at
          // 1000+ minerals no formation behavior at all, the
          // forward rally included (the crush exemption above
          // stands - this gate reads the bank, not crush).
          // Forward eligibility (review fix 2027-01-01): melee
          // charge-ahead keeps its exemption EXCEPT under the
          // worker guard - a guarding zealot detached ahead of
          // the medoid rallies like a ranged hull instead of
          // solo-chasing (Monster trace f9150-9227).
          val forwardLeash = ! Superiority.richMineralBan && Combat.packLeashForwardApplies(
            eligibleRanged = ! unit.unitClass.melee || FightOrFlee.workerGuard(unit),
            distToMedoidTiles = distTiles,
            aheadOfMedoidTiles = aheadTiles,
            combatEval = unit.combatEval(),
            latched = forwardLeashLatched,
            minDistTiles = forwardMinDist)
          forwardLeashLatched = forwardLeash
          if ( ! behindLeash && ! forwardLeash) None
          else {
            val dest = medoid.pixel.project(unit.pixel, Combat.packLeashHoldTiles * 32.0)
            unit.agent.act("RallyToPack")
            unit.agent.decision.set(dest.traversiblePixel(unit).clamp(32))
            if (Combat.walkNeedsTilePath(
                destTraversable = dest.traversableBy(unit),
                travellingPx = unit.pixelDistanceTravelling(dest),
                centerPx = unit.pixelDistanceCenter(dest))) {
              MicroPathing.tryMovingAlongTilePath(unit, MicroPathing.getSneakyPath(unit))
            } else {
              Commander.move(unit)
            }
            Some(true)
          }
        })).getOrElse(false)
  }

  /** Tank hug (owner order 2026-12-30): a dragoon whose
    * designated target is a visible sieged tank and whose gun
    * is cooling past seven frames walks straight at the tank
    * until the edges touch, instead of standing at maximum
    * dragoon range through the duel (ChargeHold planted it
    * there every cycle). At seven frames or fewer the leg
    * stands down and the ordinary charge/volley machinery owns
    * the shot from wherever the hug has brought it. Sits ahead
    * of the slot-travel and plant branches inside engage(). */
  protected def hugTank(): Boolean = {
    if ( ! Protoss.Dragoon(unit) || ! unit.canMove || unit.flying) false
    else target.exists(tank => {
      val edgeTiles = unit.pixelDistanceEdge(tank) * Maff.inv32
      // Close-cap (review fix): the hug only preempts inside
      // weapon reach plus the ground the hull covers while the
      // gun cools - from farther out the ordinary approach owns
      // the closing and slot discipline stands.
      val closeCapTiles = (unit.pixelRangeAgainst(tank) + unit.topSpeed * unit.cooldownLeft) * Maff.inv32
      if ( ! tank.visible || ! Combat.tankHugApplies(
            isDragoon = true,
            targetIsSiegedTank = Terran.SiegeTankSieged(tank),
            cooldownLeft = unit.cooldownLeft,
            edgeDistTiles = edgeTiles,
            maxEdgeTiles = closeCapTiles)) false
      else {
        // Act name TankHug, distinct from the FightOrFlee
        // "HugTank" no-retreat verdict that shares the concept.
        unit.agent.act("TankHug")
        // Barrier routing (mirror of the leashes): a straight
        // move wedges on cliffs/minerals short of the tank -
        // route via tile-path waypoints when the direct road
        // to a point one tile short of the tank is blocked.
        val centerPx = unit.pixelDistanceCenter(tank.pixel)
        val short = unit.pixel.project(tank.pixel, math.max(0.0, centerPx - 32.0))
        if (Combat.walkNeedsTilePath(
            destTraversable = short.traversableBy(unit),
            travellingPx = unit.pixelDistanceTravelling(short),
            centerPx = unit.pixelDistanceCenter(short))) {
          unit.agent.decision.set(short)
          MicroPathing.tryMovingAlongTilePath(unit, MicroPathing.getSneakyPath(unit))
        } else {
          unit.agent.decision.set(tank.pixel)
          Commander.move(unit)
        }
        true
      }
    })
  }

  /** Walk progress watchdog (owner order 2026-12-28): every
    * walkStallFrames the hull's displacement is judged - barely
    * moved while its destination still sits past the slot
    * deadband means deadlock (head-on slot swap, barrier wedge),
    * and the Walk leg has no other timeout (Settle's releases
    * charge; Walk just stands - PurpleWave dragoon pair, 832
    * bare-Fight frames). Yield = geometric-left perpendicular
    * sidestep (facing hulls have opposite destination vectors,
    * so the same left rule parts them to opposite world sides
    * with no shared counter to desync), then the normal slot
    * walk resumes from the new anchor. */
  protected def walkStallYield(): Boolean =
    // Brain-owned hulls never take the sidestep yield (owner
    // order 2026-12-30): their driver owns wedge recovery
    // (Unstick still applies); the yield's perpendicular hop
    // only knocked Dark Templars off their ring/terminus line.
    if (FormationExempt.brainOwned(unit)) false
    else Combat.walkAnchorVerdict(walkAnchorFrame, With.frame, unit.ready, walkAnchorPixel.isDefined) match {
      case "Seed" | "Reseed" =>
        walkAnchorPixel = Some(unit.pixel)
        walkAnchorFrame = With.frame
        false
      case "Judge" =>
        val dest         = unit.agent.destinationNext()
        val displacement = unit.pixel.pixelDistance(walkAnchorPixel.get)
        val stalled      = Combat.walkStalled(displacement, unit.pixelDistanceCenter(dest))
        walkAnchorPixel  = Some(unit.pixel)
        walkAnchorFrame  = With.frame
        if ( ! stalled) false
        else {
          val dx    = (dest.x - unit.pixel.x).toDouble
          val dy    = (dest.y - unit.pixel.y).toDouble
          val len   = math.max(1.0, math.hypot(dx, dy))
          val (px, py) = Combat.walkYieldPerp(dx / len, dy / len)
          val leftAside = Pixel(
            unit.pixel.x + (px * Combat.walkYieldSidestepPx).round.toInt,
            unit.pixel.y + (py * Combat.walkYieldSidestepPx).round.toInt)
          val snappedLeft = leftAside.traversiblePixel(unit).clamp(32)
          // Left side blocked (snap collapsed onto the hull):
          // yield to the right side instead this once.
          val sidestep =
            if (snappedLeft.pixelDistance(unit.pixel) > 16.0) snappedLeft
            else Pixel(
              unit.pixel.x - (px * Combat.walkYieldSidestepPx).round.toInt,
              unit.pixel.y - (py * Combat.walkYieldSidestepPx).round.toInt)
              .traversiblePixel(unit).clamp(32)
          unit.agent.act("WalkYield")
          unit.agent.decision.set(sidestep)
          Commander.move(unit)
          true
        }
      case _ => false
    }

  protected def walk(): Boolean = {
    // Slot-march still-clock upkeep (review fix 2027-01-02):
    // re-anchor on movement, age in place.
    if ( ! slotMarchAnchorPixel.contains(unit.pixel)) {
      slotMarchAnchorPixel = Some(unit.pixel)
      slotMarchAnchorFrame = With.frame
    }
    unit.agent.shouldFight = true // This encourages the unit to use its forward formation rather than its retreat formation
    unit.agent.fightReason = "Walking"

    unit.agent.perch.clear() // We're not picking a fight just yet
    // Formation-setup visibility (owner order 2026-12-28): marching
    // to a formation slot logs WalkToSlot - bare-Fight spans hid
    // slot setup entirely (traces showed only Fight -> ZealotLeash
    // while hulls dressed for minutes). Read before any leg this
    // frame writes Decision, so it names the incoming destination.
    // Formation-exempt hulls never dress (owner order 2026-12-30):
    // their station IS the intent terminus, so slot naming would
    // label every march WalkToSlot - the march legs below still
    // move them, they just never log as dressing.
    val headingToSlot = ! unit.isFormationExempt &&
      unit.agent.station.pixel.exists(sp => unit.agent.destinationNext() == sp)
    // Walk-advance equilibrium break (owner order
    // 2027-01-01, Iron trace GAME_CFD498C0 f7848-10598:
    // dragoons held static guard slots at the choke for
    // 2750 frames - live slots recompute around the pack,
    // so the deadband hold equilibrated forever). A hull
    // holding its station past the slot timeout with no
    // enemy inside twenty tiles latches an advance toward
    // the enemy threat origin until contact or arrival.
    val stationPixel = unit.agent.station.pixel
    val atStation = headingToSlot && stationPixel.exists(sp => unit.pixelDistanceCenter(sp) <= 96.0)
    // Gap reset (review fix): technique absences (Fight/Flee
    // episodes) must not count toward the hold clock - mirror
    // slotHoldUntilContactNow's >1-frame gap reset.
    if (walkLastEvalFrame != Int.MinValue && With.frame - walkLastEvalFrame > 1 &&
      ! walkAdvanceLatched) walkHoldStartFrame = Int.MinValue
    walkLastEvalFrame = With.frame
    // Squad change clears a stale latch (the advance was
    // latched for the previous squad's terminus/slots).
    if (Combat.squadLatchStaleApplies(
        hasStored = walkAdvanceSquad.isDefined,
        squadUnchanged = walkAdvanceSquad == unit.squad)) {
      walkAdvanceLatched = false
      walkHoldStartFrame = Int.MinValue
    }
    if (atStation) {
      // Slot jitter tolerance: placements recompute each tick
      // and wander a few pixels - only a station that truly
      // moved (past the deadband) restarts the hold clock.
      val stationMoved = walkHoldStationPixel.exists(held => stationPixel.get.pixelDistance(held) > Combat.walkSlotDeadbandPx)
      if (walkHoldStartFrame == Int.MinValue || stationMoved) {
        walkHoldStartFrame = With.frame
        walkHoldStationPixel = stationPixel
      }
    } else if ( ! walkAdvanceLatched) {
      walkHoldStartFrame = Int.MinValue
    }
    val forwardPixel = With.scouting.enemyThreatOrigin.center
    val forwardStationDistTiles = stationPixel.map(sp => sp.pixelDistance(forwardPixel) * Maff.inv32).getOrElse(0.0)
    val walkHoldFrames = if (walkHoldStartFrame == Int.MinValue) 0 else With.frame - walkHoldStartFrame
    val nearestEnemyTiles = if (atStation || walkAdvanceLatched) nearestEnemyTilesNow else Double.PositiveInfinity
    // Narrow-choke priority (review fix): the newer choke-hold
    // rule outranks the advance - never latch through a narrow
    // choke the hold rule is guarding this frame.
    if (Combat.walkAdvanceApplies(walkHoldFrames, nearestEnemyTiles, forwardStationDistTiles) &&
      ! narrowChokeHoldNow(forwardPixel)) {
      walkAdvanceLatched = true
      walkAdvanceSquad = unit.squad
    }
    if (walkAdvanceLatched && (nearestEnemyTiles <= Combat.walkAdvanceNoEnemyTiles ||
      unit.pixelDistanceCenter(forwardPixel) <= Combat.walkSlotDeadbandPx ||
      narrowChokeHoldNow(forwardPixel))) walkAdvanceLatched = false
    if (Superiority.noFormations) {
      // Crush march (owner order 2026-12-28; no-WalkToSlot gate
      // 2026-12-30 beside it): at ASU >= 600 no formation setup
      // at all - straight at the terminus.
      unit.agent.act("WalkCrush")
      unit.agent.destinationFinal.pixel.foreach(p => {
        unit.agent.decision.set(p)
        move()
      })
    } else if (meleeLeash()) {
      // Rendezvous order issued inside; the leash re-evaluates
      // every frame until the hull is back inside the bound.
    } else if (packLeash()) {
      // RallyToPack order issued inside (owner order 2026-12-29):
      // a lagger chasing its receding live slot rejoins at the
      // medoid ring first; slot dressing resumes inside the band.
    } else if (walkStallYield()) {
      // Sidestep order issued inside; the watchdog re-anchors, so
      // the normal slot walk resumes next frame from new ground.
    } else if (unit.intent.canSneak) {
      unit.agent.act("WalkTilePath")
      MicroPathing.tryMovingAlongTilePath(unit, MicroPathing.getSneakyPath(unit))
    } else if (unit.agent.receivedPushPriority() > unit.agent.priority) {
      unit.agent.act("WalkPushed")
      applyForce(Forces.travel, Potential.towards(unit, unit.agent.destinationNext()))
      moveForcefully()
    } else if (walkAdvanceLatched) {
      unit.agent.act("WalkAdvance")
      unit.agent.decision.set(forwardPixel)
      if (Combat.walkNeedsTilePath(
          destTraversable = forwardPixel.traversableBy(unit),
          travellingPx = unit.pixelDistanceTravelling(forwardPixel),
          centerPx = unit.pixelDistanceCenter(forwardPixel)) &&
          ! Combat.dtHealthyDirectApplies(
            isDarkTemplar = Protoss.DarkTemplar(unit),
            shieldHealthy = unit.shieldHealthy,
            destTraversable = forwardPixel.traversableBy(unit),
            travellingPx = unit.pixelDistanceTravelling(forwardPixel),
            centerPx = unit.pixelDistanceCenter(forwardPixel))) {
        MicroPathing.tryMovingAlongTilePath(unit, MicroPathing.getSneakyPath(unit))
        if (unit.ready) move()
      } else move()
    } else if (unit.formationEngage.isDefined &&
      unit.agent.destinationNext.pixel.exists(p => narrowChokeHoldNow(p))) {
      // Narrow-choke hold (owner order 2027-01-01): inside
      // five tiles of a narrower-than-seven-tiles choke at
      // combat eval <= 3.5 the pack dresses to slots instead
      // of proceeding through - no march across the center.
      unit.agent.act("WalkToSlot")
      travelToStation()
    } else if (unit.agent.destinationNext.pixel.exists(p =>
      Combat.walkNeedsTilePath(
        destTraversable = p.traversableBy(unit),
        travellingPx = unit.pixelDistanceTravelling(p),
        centerPx = unit.pixelDistanceCenter(p)) &&
        ! Combat.dtHealthyDirectApplies(
          isDarkTemplar = Protoss.DarkTemplar(unit),
          shieldHealthy = unit.shieldHealthy,
          destTraversable = p.traversableBy(unit),
          travellingPx = unit.pixelDistanceTravelling(p),
          centerPx = unit.pixelDistanceCenter(p)))) {
      // Terrain barrier (owner order 2026-12-27, Crona formation
      // crawl): straight BW move orders wedge the pack against
      // mineral/cliff edges for thousands of frames - route via
      // tile-path waypoints around the barrier instead, falling
      // back to the direct move when no path waypoint resolves.
      // (Deadband-first reorder measured 2026-12-29 and reverted:
      // parking the advancing pack at spawn slots let the enemy
      // partition unevenly and spiral into a no-fire retreat.)
      unit.agent.act(if (headingToSlot) "WalkToSlot" else "WalkTilePath")
      MicroPathing.tryMovingAlongTilePath(unit, MicroPathing.getSneakyPath(unit))
      if (unit.ready) move()
    } else if (unit.agent.destinationNext.pixel.exists(p => Combat.walkSlotMarchApplies(
        atDestination = Combat.walkSlotHeld(unit.pixelDistanceCenter(p)),
        stillFrames = With.frame - slotMarchAnchorFrame,
        deadbandPx = unit.pixelDistanceCenter(p)) &&
        Combat.stillClockApplies(
          framesSinceAnchor = With.frame - slotMarchAnchorFrame,
          pixelMoved = ! slotMarchAnchorPixel.contains(unit.pixel)))) {
      // Walk slot-march (owner order 2027-01-02, Sunkens4 timer
      // defeat; review fix): parked still at the destination
      // past the stall line - write the TERMINUS into Decision
      // (plain move() reads destinationNext = the station the
      // hull already sits on; the old branch marched nowhere).
      unit.agent.act("WalkSlotMarch")
      unit.agent.decision.set(unit.agent.destinationFinal.pixel.getOrElse(unit.pixel))
      move()
    } else if (unit.agent.destinationNext.pixel.exists(p => Combat.walkSlotHeld(unit.pixelDistanceCenter(p)))) {
      // Destination deadband (owner order 2026-12-27): at/near the
      // live destination (any stack level - Station slot usually,
      // but Decision/Forced can outrank it), hold ground instead
      // of micro-chasing its drift - the crawl equilibrium
      // breaks, catch-up walks run at full speed once the
      // destination drifts past the band.
      unit.agent.act(if (headingToSlot) "WalkToSlot" else "WalkHold")
      unit.unready
    } else {
      unit.agent.act("Walk" + marchDestSuffix)
      move()
    }
    unit.unready
  }

  def tryDodge(): Boolean = {
    if ( ! unit.ready || ! unit.canMove || unit.loaded || unit.agent.receivedPushPriority() < TrafficPriorities.Dodge) return false
    technique = Dodge
    unit.agent.act(dodgeCause)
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
    } else if (unit.ready) {
      // Available-target shot (owner order 2026-12-30, Steamhammer
      // trace GAME_08EBCA66 unit 223): the designated prey stayed
      // out of reach while a hittable overlord stood in range -
      // the hull Engage<->ChargeHold cycled past it without an
      // Attack act and flew on. Attacking available targets is
      // top priority: when the designated target cannot be fired
      // on this frame, shoot the nearest ready in-range enemy
      // (non-building: sticky-building doctrine keeps masonry).
      // Commander.attack re-designates, so the next frames finish
      // the victim instead of re-acquiring the far prey.
      val candidates = unit.matchups.targetsInRange.view
        .filter(t => t.alive && ! t.unitClass.isBuilding && unit.readyForAttackOrder(t))
        .map(t => (t.id, unit.pixelDistanceEdge(t))).toSeq
      Combat.bestAvailableShotId(candidates)
        .flatMap(id => unit.matchups.targetsInRange.find(_.id == id))
        .foreach(t => Commander.attack(unit, t))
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
      // Reaver must-shoot (owner order 2026-12-31): a scarabbed
      // Reaver in Fallback fires on attack order whenever the
      // gun is ready or the enemy stands past seven tiles -
      // stepping back through the whole cooldown donated every
      // volley (BetaStar trace: Fallback/Retreat forever, no
      // shot). The order closes the last pixels itself.
      val mustShoot = Protoss.Reaver(unit) && potshotTarget.exists(t =>
        ReaverAlwaysAttackInRange.mustShootApplies(
          scarabs = unit.scarabs,
          cooldownLeft = unit.cooldownLeft,
          nearestEnemyTiles = unit.pixelDistanceEdge(t) * Maff.inv32))
      if (mustShoot || potshotTarget.exists(t => unit.readyForAttackOrder(t) && TargetFilterPotshot.legal(unit, t))) {
        unit.agent.toAttack = potshotTarget
        unit.agent.act("Potshot")
        Commander.attack(unit)
      }
    }
    unit.unready
  }

  // pushThrough body, shared. charge() must not gate through here (measured: starves contact).
  // Pack-mean nearest-enemy edge distance (front-outlier baseline).
  protected def squadAverageEnemyDistancePx: Double =
    Combat.meanDistancePx(group.groupFriendlyUnits.view.flatMap(u =>
      Maff.minBy(u.matchups.enemies)(e => u.pixelDistanceEdge(e.pixel))
        .map(e => u.pixelDistanceEdge(e.pixel))).toSeq)

  protected def travelToStation(): Boolean = {
    unit.agent.act(if (settleBeforeContact && ! (nudged && nudgedTowards)) "AttackWalk" else "Push")
    applySeparationForces()
    // Attack evaluation FIRST (review fix 2026-12-25, HaoPan trace
    // f25424+: dragoons in the enemy base cycled Push/Settle for
    // thousands of frames without firing). The old spacing-first
    // short-circuit skipped attackIfReady() whenever separation
    // forces were nonzero - in a crowded base, always - so a ready
    // gun with its target in range never got its volley off while
    // dressing on live slots. Firing while settling does not lunge
    // (movement still goes through the slot pull below once the
    // attack order sleeps the hull).
    // Mop-up re-pick lives HERE, in the firing slot (review fix
    // 2026-12-26): the intent pick stands far off while a visible
    // victim already sits in weapon reach - register that victim
    // and let attackIfReady fire the volley, exactly like potshot
    // registers its pick. Technique was already chosen (this leg
    // only runs on the Walk/Settle path), so no Flee hull can be
    // flipped by the rewrite.
    var attacked = attackIfReady()
    if ( ! attacked && ! target.exists(unit.inRangeToAttack)) {
      // Restore the intent pick when the re-pick cannot fire
      // (review fix): the stale-target overwrite otherwise lives
      // for the rest of the frame (perch/force reads below).
      val previousTarget = target
      Target.best(unit, TargetFilterVisibleInRange)
        .filter(t => unit.inRangeToAttack(t))
        .foreach(t => unit.agent.toAttack = Some(t))
      attacked = attackIfReady()
      if ( ! attacked) unit.agent.toAttack = previousTarget
    }
    // Building commit (owner order 2026-12-27, Crona f24330): in
    // weapon reach of a building target, no slot pull drags the
    // hull off between swings - attackIfReady above owns the
    // volley and the standing BW attack order owns the hull.
    val buildingCommit = target.exists(t =>
      Combat.buildingCommitApplies(t.unitClass.isBuilding, unit.inRangeToAttack(t)))
    // Slot arrival (owner order 2026-12-30, widened from the
    // 2026-12-27 16px deadband): inside one tile, or inside two
    // tiles without moving for three frames (slot occupied by a
    // mate), no pull drags the hull into the occupant (the
    // Push<->Unstick loop at destroyed-base slots).
    val slotReached = unit.agent.station.pixel.exists(p =>
      Combat.travelArrivalApplies(unit.pixelDistanceCenter(p), stillFramesNow))
    val nearestEnemyTiles = Maff.minBy(unit.matchups.enemies)(e => unit.pixelDistanceEdge(e.pixel))
      .map(unit.pixelDistanceEdge(_) * Mathematics.Maff.inv32).getOrElse(Double.PositiveInfinity)
    if (Combat.pushMarchApplies(nearestEnemyTiles)) {
      // No-foe march (owner order 2027-01-02, Iron trace
      // f15902-16221): in a wrecked base the slot pull aims at
      // a station inside rubble - forces sum to ~0, hull
      // shuffles in place, Unstick only stops it, Push resumes.
      // Nothing to dress against: march the tile path to the
      // pack terminus (move() owns pathing around rubble) and
      // let the slot pull resume when a foe actually appears.
      unit.agent.act("PushMarch")
      move()
    } else if (Combat.slotPullApplies(attacked, buildingCommit, slotReached)) {
      if (settleBeforeContact) unit.agent.escalatePriority(TrafficPriorities.Shove)
      // Slot pull scales travel while settling only; ancestor weights otherwise.
      val slotWeight =
        if (settleBeforeContact) {
          val enemyPx = Maff.minBy(unit.matchups.enemies)(e => unit.pixelDistanceEdge(e.pixel))
            .map(e => unit.pixelDistanceEdge(e.pixel)).getOrElse(Double.PositiveInfinity)
          Combat.slotPullWeight(
            slotDistancePx = unit.agent.station.pixel.map(unit.pixelDistanceCenter).getOrElse(0.0),
            enemyDistancePx = enemyPx,
            squadAverageEnemyDistancePx = squadAverageEnemyDistancePx,
            combatEval = unit.combatEval())
        } else 1.0
      applyForce(Forces.travel, Potential.towards(unit, unit.agent.station.pixel.orElse(unit.agent.perch.pixel).getOrElse(unit.agent.destinationNext())) * slotWeight)
      applyForce(Forces.target, Potential.towards(unit,                                 unit.agent.perch.pixel .getOrElse(unit.agent.destinationNext())))
      applyForce(Forces.threat, Potential.softAvoidThreatRange(unit) * 1.5)
      // Dead-force escape (owner order 2027-01-02, UMS survey
      // timer-defeats): opposing forces cancel the slot pull
      // inside rubble (sum ~0) - the hull shuffles in place to
      // the map timer. When the sum is dead, march the tile
      // path to the terminus instead; move() routes around
      // the rubble the forces could not.
      if (Combat.deadForceApplies(unit.agent.forces.sum.lengthSquared)) {
        unit.agent.act("PushMarch")
        move()
      } else {
        moveForcefully()
      }
    }
    unit.unready
  }

  protected def charge(): Boolean = {
    // In-range cooldown hold (owner order 2026-12-28, 1Drag_v_1Drag
    // shot log: approach steps during the last cooldown frames
    // delayed every volley past the 45f cadence bound): already
    // in weapon reach with the gun cooling - stand and fire the
    // instant it is ready instead of walking toward the target.
    // Ranged hulls only (review): melee closers keep the attack
    // chase through their cooldown, and Dark Templars are exempt
    // from this cadence machinery entirely. Locally outmatched
    // hulls never stand either (15Drag_v_16Drag trace: front
    // hulls held position alone at spawn-scatter ground taking
    // focus fire - they kite back to the pack instead).
    if (unit.ready && Combat.chargeHoldApplies(
        isMelee = unit.unitClass.melee,
        isReaver = Protoss.Reaver(unit),
        cooldownLeft = unit.cooldownLeft,
        targetInRange = target.exists(unit.inRangeToAttack),
        enabled = Combat.chargeHoldEnabled) && ! localOutmatchApplies) {
      unit.agent.act("ChargeHold")
      Commander.hold(unit)
    } else if (unit.ready && ( ! target.exists(unit.inRangeToAttack) || ! attackIfReady())) {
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
        // Closability gates BOTH the confident chase below and the
        // attack order (review fix Major 7): an unclosable target
        // must not be move-chased past the terminus either - the
        // march branch owns it.
        val closable = target.exists(t => Combat.approachAttackApplies(
          distPx = unit.pixelDistanceEdge(t),
          centerDistPx = unit.pixelDistanceCenter(t.pixel),
          weaponRangePx = unit.pixelRangeAgainst(t),
          sightPx = unit.sightPixels.toDouble,
          targetVisible = t.visible,
          targetMovingAway = t.speedApproaching(unit) < -0.25,
          targetAtLeastAsFast = t.topSpeed >= unit.topSpeed,
          minRangePx = unit.pixelRangeMin))
        if (shouldChase && idealDistanceForward >= 32 && closable) {
          chase()
        } else if (closable) {
          unit.agent.act("Approach")
          Commander.attack(unit)
        } else {
          // Unclosable chase (review fix): a same-speed target
          // kiting straight away (or an unseen memory beyond sight)
          // never closes under attack orders - the hull circles
          // after it forever (PurpleWave trace: dragoon Approach
          // bursts for 170s+, distance never shrinking). March to
          // the squad terminus instead; contact resumes when the
          // pack actually arrives. Perch cleared first (mirror
          // walk()): destinationNext would otherwise resolve to
          // the perch - recomputed after the fleeing target every
          // frame - and move() would chase it instead of marching.
          unit.agent.perch.clear()
          unit.agent.act("Move" + marchDestSuffix)
          move()
        }
      } else {
        unit.agent.act("Move" + marchDestSuffix)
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

    // Point-blank shot first (owner order 2026-12-29, Iron Bot
    // trace GAME_04FD82B1 f11435-11635: dragoons circled SCVs/
    // Vultures at <1 tile for ~470 frames without firing - the
    // spacing Retreat below consumed the very readiness
    // attackIfReady needed, every cycle): a threat already
    // inside our weapon reach with the gun ready against IT
    // gets the shot before the step-off. Spacing resumes next
    // frame through the ordinary retreat lines below.
    val pointBlank = Maff.minBy(unit.matchups.threats.view.filter(t =>
      unit.inRangeToAttack(t) && AliveEnemyTargets.isValidTargetFor(unit, t)))(t => unit.pixelDistanceEdge(t))
    val shotSpent = Combat.abuseShotFirstApplies(threatInOurRange = pointBlank.isDefined,
        gunReadyAgainstThreat = pointBlank.exists(unit.readyForAttackOrder))
    if (shotSpent) {
      unit.agent.toAttack = pointBlank
      Commander.attack(unit)
      unit.unready
    } else if (unit.matchups.threatDeepest.exists(_.pixelsToGetInRange(unit) < minimumSpace)) {
      Retreat(unit)
    }
    // Already-ordered subcase (review fix 2026-12-29): when the
    // standing order already targets the point-blank threat,
    // Commander.attack no-ops (no sleep) and attackIfReady
    // reads not-spent - the spacing lines below must not
    // overwrite the standing volley with a retreat.
    if ( ! shotSpent && ! attackIfReady() && unit.matchups.threatDeepest.exists(a => a.presumptiveTarget.contains(unit) || a.speedApproaching(unit) > 0)) {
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
    // NOTE (owner order 2026-12-28, regression): the zealot leash
    // deliberately does NOT preempt engage() - a charging zealot
    // is SUPPOSED to outrun the dragoon ball by more than six
    // tiles; rendezvousing it mid-charge (the e8e4c4f88 extension)
    // turned zealots back before contact in game after game.
    // Cohesion is enforced in Walk transit only, where the
    // original stranding incident lived.
    if (unit.ready) {
      breakFormationToAttack  = unit.formationEngage.isEmpty
      // Crush march (owner order 2026-12-28): at ASU >= 600 the
      // formation breaks immediately - no slot setup at all.
      breakFormationToAttack ||= Superiority.crushFormation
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
      // Undefended buildings end the settle (review fix 2026-12-25):
      // pack contact never latches against masonry that cannot
      // shoot back, so formation-hold cycled Push/Settle around
      // the enemy base forever instead of shelling it. A target
      // building that cannot attack ground, already inside our
      // weapon reach, breaks formation outright - charge() owns
      // the kill, slot dressing resumes for anything that shoots.
      val buildingBreak = target.exists(t =>
        Combat.breakFormationForBuilding(
          isBuilding = t.unitClass.isBuilding,
          attacksGround = t.unitClass.attacksGround,
          pixelsToGetInRange = unit.pixelsToGetInRange(t)))
      breakFormationToAttack ||= buildingBreak
      // Duel break (owner order 2027-01-01, Zeal_v_Zeal trace):
      // a duel-registered melee target inside the ring owns the
      // hull - charge() chases it; pushThrough below stands down
      // so slot travel cannot cancel the chase with Move orders.
      val duelBreak = Combat.duelBreakApplies(
        duelOwned = Micro.Actions.Combat.Tactics.DuelCommit.duelOwned(unit),
        isMelee = unit.unitClass.melee,
        edgeDistTiles = target.map(unit.pixelDistanceEdge(_) * Mathematics.Maff.inv32).getOrElse(Double.PositiveInfinity))
      breakFormationToAttack ||= duelBreak
      breakFormationToAttack ||= With.yolo.active
      // Worker-guard pack break (owner order 2027-01-01,
      // Steamhammer trace f9582): the guard verdict is
      // pack-uniform (FightOrFlee.workerGuard), so the break
      // is too - every pack member charges together instead
      // of one hull engaging while mates walk their slots.
      breakFormationToAttack ||= FightOrFlee.workerGuard(unit)

      if ( ! breakFormationToAttack) {
        unit.agent.perch.clear()
      }
      // Building break preempts the settle hold (owner order
      // 2026-12-27, Crona f24330): pushThrough used to win over
      // breakFormationToAttack, so slot travel dragged hulls off
      // a lone undefended building between swings forever.
      if (FightOrFlee.workerGuard(unit) && meleeLeash()) {
        // Worker-guard rendezvous (owner order 2027-01-01,
        // BetaStar trace f6643: a guard zealot chased alone
        // while its dragoons stood/retreated - the Walk-only
        // melee leash never reached Fight-technique guard
        // hulls). Order issued inside meleeLeash; swinging
        // hulls are exempt there, so a zealot already trading
        // in range keeps its duel.
      } else if (packLeash()) {
        // Rally to pack (owner order 2026-12-30): a hull trailing
        // the medoid by the pack-leash band rejoins the medoid
        // ring from inside Engage too, not only in Walk transit -
        // the army-split fix (GAME_907637C9 + UMS ZealDrag temp
        // logs: foremost hulls traded while support was still
        // approaching, and Push-state laggards sat 8-13 tiles off
        // the centroid at contact). Forward hulls never leash
        // (behind-projection), swinging hulls are exempt inside
        // packLeash, and the melee charge-ahead case keeps its
        // Dec-28 exemption above by never reading as behind.
      } else if (hugTank()) {
        // Tank hug (owner order 2026-12-30): order issued inside
        // - a cooling dragoon closes on its sieged tank to
        // touching distance ahead of every slot/plant branch,
        // so the volleys land point-blank instead of max-range.
      } else if (zealotHoldBackAgrees) {
        // Minority-melee hold-back (owner order 2026-12-27):
        // zealots under 30% of the army stay in Reposition behind
        // the dragoon ball until a dragoon actually engages -
        // no solo charges into fire while the guns reposition.
        reposition()
      } else if ((pushThrough || (((localSkimBehind || slowApproachNow || slotHoldUntilContactNow) ||
          narrowChokeHoldNow(target.map(_.pixel).getOrElse(unit.pixel))) && unit.formationEngage.isDefined)) && ! buildingBreak && ! duelBreak && ! Superiority.noFormations && ! Superiority.strongAdvantage) {
        // Weaker-army hold rides the same slot pull (owner order
        // 2026-12-28): locally behind, hulls dress to formation
        // slots and fire from them, letting the enemy close -
        // no attack-order charges into a stronger force.
        // Strong advantage breaks the pull (owner order
        // 2026-12-31, Steamhammer f10067+: at ASU 369 hulls
        // cycled AttackWalk dressing instead of fighting -
        // measured superiority charges, dressing is for equals).
        travelToStation()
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
      } else if (Combat.holdToShootEnabled && ! localOutmatchApplies && (
          ((! Combat.holdMeleeOnly || target.exists(_.unitClass.melee)) && (holdToShootAgrees || (Protoss.Dragoon(unit) && Combat.dragoonBoldHoldApplies(unit.shields(), unit.cooldownLeft) && target.exists(unit.inRangeToAttack))))
          // Kite-forbid vs dragoons (owner order 2026-12-29, A/B):
          // env-armed totalHp line plants even past the melee-only
          // gate (ranged mirror targets would otherwise never
          // reach the plant branch at all).
          || (Protoss.Dragoon(unit) && Combat.dragoonPlantVsDragoonApplies(unit.totalHealth, target.exists(Protoss.Dragoon(_)), Combat.dragoonKitePlantMinHp) && target.exists(unit.inRangeToAttack)))) {
        // Hold-to-shoot plant (or bold dragoon hold, owner order
        // 2026-12-28: a healthy dragoon trades in place through
        // its cooldown - kite-away reposition is only for the
        // heavily wounded per dragoonBoldHoldApplies, and for the
        // locally outmatched per localOutmatchApplies): the race math says the gun is back
        // before the chaser reaches effective range - plant at
        // the edge and take the shot on arrival instead of
        // donating kite distance. Leaving/threat forces are
        // explicitly zeroed (review fix): applyForce only writes
        // non-empty forces, so an earlier same-frame leg's threat
        // force would otherwise leak into the plant's sum.
        unit.agent.act("HoldShot")
        unit.agent.forces.put(Forces.leaving, Force(0.0, 0.0))
        unit.agent.forces.put(Forces.threat, Force(0.0, 0.0))
        val urgency01 = Math.max(0.0, (unit.cooldownMaxAirGround - unit.cooldownLeft).toDouble / (unit.cooldownMaxAirGround))
        // Plant means STOP (owner order 2026-12-28, Drag_v_LingsUpg
        // + 1Drag_v_1Drag audits): drifting toward the target with
        // urgency force brought contact BEFORE the gun was ready
        // (melee) and donated the volley race (mirror duel: gap
        // grows past 45f while approach steps delay every shot).
        // The drift only closes the race gap while the target is
        // still OUT of reach; once in weapon range the plant
        // stands truly still and the charge branch fires the
        // moment the gun is ready. Vs a non-closing target (one
        // kiting away during our cooldown) the urgency creep
        // donated ~5 tiles before the gun was back (71f volley
        // gaps in the trace) - full-strength chase there, per
        // Combat.plantDriftScale.
        val driftScale = target.map(t => Combat.plantDriftScale(
          urgency01 = urgency01,
          targetMelee = t.unitClass.melee,
          targetInRange = unit.inRangeToAttack(t),
          enemyClosingPxPerFrame = t.speedApproaching(unit.pixel))).getOrElse(0.0)
        if (driftScale > 0.0) {
          applyForce(Forces.target, Potential.towardsTarget(unit) * driftScale)
        }
        moveForcefully()
      } else {
        reposition()
      }
    }
    unit.unready
  }

  /** Reposition drift (shared by the engage fallthrough and the
    * zealot hold-back branch): target pull scaled by cooldown
    * urgency, soft threat avoidance, leaving toward safety. */
  protected def reposition(): Unit = {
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

object Combat {

  /** Winning-duel commit lines (owner order 2026-12-24): a melee
    * warrior past 20 total HP with the swing essentially ready
    * (cooldown <= 2), a favorable local combat evaluation
    * (>= 1.0), exactly one melee enemy inside 3 tiles - the same
    * one inside 2 - and that enemy weaker than us, takes the
    * swing instead of cycling around it. */
  val duelCommitMinHp: Int = 20
  val duelCommitMaxCooldown: Int = 2
  val duelCommitMinCombatEval: Double = 1.0

  /** Shielded-duel wound line (owner order 2026-12-24): shields
    * essentially whole (maxShields - shieldPoints <= 2). */
  val duelShieldWoundMax: Int = 2

  /** BW-reachable melee read (pure pixels for the suite, review
    * fix 2026-12-26): Brood War melee connects on CENTER distance
    * against radii plus weapon reach - edge-range math reads
    * "in range" through a mineral tile while the swing whiffs
    * forever (DT and zealot traces). Shared by BeDarkTemplar's
    * swing legs and DuelCommit's melee scan. */
  def meleeReachable(centerDistPx: Double, rangePx: Double, ownDimMax: Int, targetDimMax: Int): Boolean =
    centerDistPx <= rangePx + (ownDimMax + targetDimMax) / 2.0

  /** Walk routing (pure numbers for the suite; owner order
    * 2026-12-27, Crona formation crawl: the pack slid along a
    * mineral/cliff edge at ~6% speed for 5300 frames because
    * walk() issued straight BW move orders at stations across
    * the barrier): route via tile path when the destination
    * tile is not traversable or the travelling path runs more
    * than two tiles past center distance. */
  def walkNeedsTilePath(destTraversable: Boolean, travellingPx: Double, centerPx: Double): Boolean =
    ! destTraversable || travellingPx > centerPx + 64.0

  /** Healthy-DT direct-line kernel (pure flags for the suite,
    * owner order 2027-01-02): a Dark Templar at full shields
    * (unit.shieldHealthy) never takes a modified path - the
    * barrier routing (WalkTilePath waypoint reshape) stands
    * down and the direct move owns the hull. Wounded DTs and
    * every other hull keep the barrier verdict. */
  def dtHealthyDirectApplies(isDarkTemplar: Boolean, shieldHealthy: Boolean,
                             destTraversable: Boolean, travellingPx: Double, centerPx: Double): Boolean =
    isDarkTemplar && shieldHealthy

  /** Slot deadband for walk() (pure pixels for the suite; owner
    * order 2026-12-27, Crona formation crawl: live slots creep
    * with the pack centroid and walk() chased every micro-shift
    * at blob-collision speed (~0.25px/f for 5300 frames, unit
    * perpetually 6-32px from its slot): inside the deadband the
    * walk issues no move order - the hull holds until its slot
    * drifts past the band, then walks to it at full speed.
    * Per-leg value: travelToStation carries its own tighter
    * 16px band (travelSlotDeadbandPx below) - do not cross-wire. */
  val walkSlotDeadbandPx: Double = 64.0

  def walkSlotHeld(slotDistancePx: Double): Boolean =
    slotDistancePx <= walkSlotDeadbandPx

  /** Opening dressing window length, in frames (owner order
    * 2026-12-28): three seconds at game start for the pack to
    * dress to its formation slots before engaging. */
  val formationDressFrames: Int = Seconds(3)()

  /** Dressing-window kernel (pure flags for the suite): inside
    * the window, a formation hull whose pack contact has not
    * latched and which has no enemy in weapon reach walks its
    * slot instead of engaging. Locally outmatched hulls never
    * dress-walk (review fix): the window sits above Flee
    * selection, and a fragment being overrun must regroup now,
    * not walk slots toward the guns for three seconds. */
  /** Slot-walk ban kernel (pure flags for the suite, owner
    * order 2027-01-02): with a formation and ANY fighting
    * packmate (enemy weapon in reach of any hull), slot walking
    * is forbidden squad-wide - the pack attacks or retreats as
    * one, never split (Steamhammer trace: half Chase/Approach,
    * half WalkToSlot/RallyToPack). */
  def slotWalkForbiddenApplies(hasFormation: Boolean, anyFoeInRange: Boolean): Boolean =
    hasFormation && anyFoeInRange

  def dressingWindowApplies(frame: Int, hasFormation: Boolean, packEngagedLatched: Boolean, targetInRange: Boolean, locallyOutmatched: Boolean,
                            packDressed: Boolean, stateBasedHold: Boolean): Boolean =
    hasFormation && ! packEngagedLatched && ! targetInRange && ! locallyOutmatched &&
      (frame < formationDressFrames || (stateBasedHold && ! packDressed))

  /** Dressed-share requirement (pure numbers for the suite,
    * owner order 2026-12-31): percent of slotted warriors
    * that must sit inside the slot deadband before the pack
    * counts dressed - max(10, 85 - sqrt(ASU)): even armies
    * wait for near-total dressing, crushes barely wait. */
  def dressPercentRequired(armyStrengthUnits: Double): Double =
    math.max(10.0, 85.0 - math.sqrt(math.max(0.0, armyStrengthUnits)))

  /** No-enemy dress bar (owner order 2027-01-01): past this
    * many tiles from the nearest enemy, dressing to the
    * scaled bar is wasted time - a third dressed moves. */
  val dressNoEnemyTiles: Double = 20.0
  val dressNoEnemyPercent: Double = 100.0 / 3.0

  /** Dress requirement with the no-enemy read (pure numbers
    * for the suite). */
  def dressPercentRequiredFor(armyStrengthUnits: Double, nearestEnemyTiles: Double): Double =
    if (nearestEnemyTiles > dressNoEnemyTiles) dressNoEnemyPercent
    else dressPercentRequired(armyStrengthUnits)

  /** Walk-advance lines (owner order 2027-01-01): the
    * no-enemy radius above, and the minimum forward distance
    * (station to threat origin, in tiles) worth advancing to. */
  val walkAdvanceNoEnemyTiles: Double = 20.0
  val walkAdvanceMinForwardTiles: Double = 8.0

  /** Walk-advance entry kernel (pure numbers for the suite):
    * station held past the slot timeout, no enemy inside
    * twenty tiles, forward point meaningfully past the
    * station - the three facts of the choke freeze. */
  def walkAdvanceApplies(holdFrames: Int, nearestEnemyTiles: Double, forwardStationDistTiles: Double): Boolean =
    holdFrames >= slotHoldMaxFrames && nearestEnemyTiles > walkAdvanceNoEnemyTiles &&
      forwardStationDistTiles > walkAdvanceMinForwardTiles

  /** Narrow-choke hold lines (owner order 2027-01-01):
    * chokes narrower than this diameter, the hold radius
    * around their center, and the combat-eval ceiling at or
    * below which the pack dresses instead of pushing through. */
  val narrowChokeMaxDiameterTiles: Double = 7.0
  val narrowChokeHoldTiles: Double = 5.0
  val narrowChokeHoldMaxCombatEval: Double = 3.5

  /** Narrow-choke hold kernel (pure numbers for the suite):
    * inside the hold radius of a narrower-than-seven-tiles
    * choke, at combat eval at most 3.5, with the destination
    * beyond the choke center - hold formation slots instead
    * of proceeding through. */
  def narrowChokeHoldApplies(chokeDiameterTiles: Double, distToChokeCenterTiles: Double,
                             combatEval: Double, destBeyondChoke: Boolean): Boolean =
    chokeDiameterTiles < narrowChokeMaxDiameterTiles &&
      distToChokeCenterTiles <= narrowChokeHoldTiles &&
      combatEval <= narrowChokeHoldMaxCombatEval &&
      destBeyondChoke

  /** Percentile dressed read (pure sorted pixels for the
    * suite): the required-percentile station distance sits
    * inside the deadband. Index math: ceil(percent * n) - 1,
    * clamped into [0, n-1]; fewer than three slotted warriors
    * never reach here (the seam reads them dressed). */
  def packDressedPercentileApplies(sortedStationDistsPx: Seq[Double], requiredPercent: Double, deadbandPx: Double): Boolean = {
    if (sortedStationDistsPx.isEmpty) true
    else {
      val idx = math.min(sortedStationDistsPx.size - 1,
        math.max(0, math.ceil(requiredPercent / 100.0 * sortedStationDistsPx.size).toInt - 1))
      sortedStationDistsPx(idx) <= deadbandPx
    }
  }

  /** State-based dressing hold switch (owner order 2026-12-29,
    * A/B arm): exact "1" extends the dressing window past the
    * 72-frame clock until the pack actually dresses (scaled
    * percentile inside the deadband) - contact in weapon
    * reach still exempts instantly. Default OFF (clock only):
    * the 2026-12-31 default-ON trial produced a no-contact
    * Zeal_v_Zeal stalemate (0/0 timer defeat) in basics, so the
    * percentile ships as the armed-mode read and the shipped
    * anti-dressing mechanism at strength is the slot-travel
    * strong-advantage exclusion in engage().
    * @ab ERIDANWAVE_DRESS_HOLD (manual env arms) */
  lazy val dressHoldStateBased: Boolean =
    scala.sys.env.get("ERIDANWAVE_DRESS_HOLD").contains("1")

  /** Walk-stall watchdog lines (pure numbers for the suite,
    * owner order 2026-12-28): over this many frames a walking
    * hull that moved less than the displacement line while its
    * destination still sits past the slot deadband is deadlocked
    * and sidesteps (walkYieldSidestepPx perpendicular). Held
    * hulls at their slot (inside the deadband) never yield. */
  val walkStallFrames: Int = 192
  val walkStallDisplacementPx: Double = 128.0
  val walkYieldSidestepPx: Double = 96.0

  def walkStalled(displacementPx: Double, destinationDistPx: Double): Boolean =
    displacementPx < walkStallDisplacementPx && destinationDistPx > walkSlotDeadbandPx

  /** Sidestep perpendicular (pure numbers for the suite):
    * geometric left of the unit destination direction. Facing
    * hulls have opposite directions, so the same left rule parts
    * them to opposite world sides with no shared counter to
    * desync (count-parity schemes relocated the original
    * same-side bug to desynced counters). */
  def walkYieldPerp(dirX: Double, dirY: Double): (Double, Double) =
    (-dirY, dirX)

  /** Walk-anchor transition (pure numbers for the suite):
    * "Defer" while unready (no re-anchor, no judgement consumed -
    * Commander.move would silently drop the sidestep order);
    * "Seed" first contact; "Judge" at the first ready frame at
    * or past one window (deferral sleeps of a few frames still
    * judge); "Reseed" only past two windows (a real gap:
    * non-Walk technique or preemption), never judging
    * displacement across it; "Wait" inside the window. */
  def walkAnchorVerdict(anchorFrame: Int, frame: Int, ready: Boolean, hasAnchor: Boolean): String =
    if ( ! ready) "Defer"
    else if ( ! hasAnchor) "Seed"
    else if (frame - anchorFrame > 2 * walkStallFrames) "Reseed"
    else if (frame - anchorFrame >= walkStallFrames) "Judge"
    else "Wait"

  /** Melee-dragoon cohesion leash (pure numbers for the suite,
    * owner order 2026-12-28, PurpleWave trace: both zealots in
    * the game stranded 1100+ frames in bare-Fight Walk after
    * retreat latches while dragoons fought alone - a split army
    * is the most dangerous failure shape): a melee warrior
    * farther than this many edge tiles from its nearest living
    * dragoon rendezvouses back instead of walking its stale slot.
    * Covers every melee warrior (zealots, archons) - DTs are
    * exempt at the seam (exemptFromFormations). */
  val meleeLeashTiles: Double = 6.0

  /** Rendezvous hold distance from the dragoon, in tiles: the
    * melee hull rejoins at the ball's edge, not inside the guns. */
  val meleeLeashHoldTiles: Double = 4.0

  /** Leash army-size floor (review fix 2027-01-01, was 4): a
    * lone surviving dragoon inside the twenty-tile ceiling
    * IS the ball remnant - flooring at 4 silenced the leash
    * entirely in the Monster trace (1 dragoon alive, guard
    * zealot chased hydras solo and died). The ceiling still
    * bounds the rendezvous. */
  val meleeLeashMinDragoons: Int = 1

  /** Leash reach ceiling, in edge tiles: past this the nearest
    * dragoon is another battle entirely - the melee hull keeps
    * its own walk/slot orders instead of abandoning its post to
    * cross the map (owner order 2026-12-28). */
  val meleeLeashMaxTiles: Double = 20.0

  /** No-Singularity leash discount, in tiles (owner order
    * 2026-12-30): without Singularity Charge dragoon range is
    * two tiles shorter (192px vs 256px), so the leash bound
    * tightens by exactly that range difference. */
  val meleeLeashNoSingularityDiscountTiles: Double =
    ProxyBwapi.UnitInfo.CombatUnit.singularityRangeBonusPx / 32.0

  /** Effective leash bound for the dragoon range actually
    * fielded (pure flag for the suite). */
  def meleeLeashTilesFor(hasSingularityCharge: Boolean): Double =
    if (hasSingularityCharge) meleeLeashTiles else meleeLeashTiles - meleeLeashNoSingularityDiscountTiles

  /** PvT vulture leash bound, in tiles (owner order
    * 2027-01-01): against two or more enemy Vultures, a
    * shield-wounded zealot (this hull's shieldWound at/above
    * the line) leashes at this bound instead - tight enough
    * that vulture passes and spider mines cannot peel it off
    * the dragoon ball while it is already bleeding shields. */
  val meleeLeashVultureBoundTiles: Double = 1.8
  val meleeLeashVultureMinCount: Int = 2
  val meleeLeashVultureMinShieldWound: Int = 5

  /** PvT vulture bound kernel (pure flags/numbers for the suite). */
  def meleeLeashVultureBoundApplies(enemyIsTerran: Boolean, enemyVultureCount: Int, isZealot: Boolean, shieldWound: Int): Boolean =
    enemyIsTerran && enemyVultureCount >= meleeLeashVultureMinCount && isZealot &&
      shieldWound >= meleeLeashVultureMinShieldWound

  /** Effective leash bound (pure for the suite): the vulture
    * bound overrides the fielded-range bound when it applies. */
  def meleeLeashBoundTiles(hasSingularityCharge: Boolean, enemyIsTerran: Boolean, enemyVultureCount: Int, isZealot: Boolean, shieldWound: Int): Double =
    if (meleeLeashVultureBoundApplies(enemyIsTerran, enemyVultureCount, isZealot, shieldWound)) meleeLeashVultureBoundTiles
    else meleeLeashTilesFor(hasSingularityCharge)

  /** Melee-leash rendezvous destination (pure pixels for the
    * suite, owner order 2027-01-01): a hull on the enemy side
    * of its dragoon rendezvouses BEHIND the dragoon (home
    * side by the hold distance) - never on the enemy-side
    * ring, where it stood looped six tiles ahead taking the
    * pokes alone (BetaStar f8023+/f8650). Home-side hulls
    * keep the hull-side ring. */
  def meleeLeashDest(dragoon: Pixel, unit: Pixel, enemy: Pixel, holdTiles: Double): Pixel = {
    val unitVecX = unit.x - dragoon.x
    val unitVecY = unit.y - dragoon.y
    val enemyVecX = enemy.x - dragoon.x
    val enemyVecY = enemy.y - dragoon.y
    val enemySide = unitVecX * enemyVecX + unitVecY * enemyVecY > 0
    if (enemySide) dragoon.project(unit, -holdTiles * 32.0)
    else dragoon.project(unit, holdTiles * 32.0)
  }

  def meleeLeashApplies(isMeleeWarrior: Boolean, distToNearestDragoonTiles: Double, dragoonCount: Int,
                        boundTiles: Double): Boolean =
    isMeleeWarrior && ! distToNearestDragoonTiles.isInfinity &&
      dragoonCount >= meleeLeashMinDragoons &&
      distToNearestDragoonTiles > boundTiles && distToNearestDragoonTiles <= meleeLeashMaxTiles

  /** Dodge cause label (pure class-name string for the suite,
    * owner order 2027-01-01): a Dodge frame names the concrete
    * push case that owns it (storm, scarab, mine blast, EMP...),
    * never bare "Dodge". The Explosion prefix comes off; an
    * unnamed push falls back to DodgePush. */
  def dodgeCauseLabel(pushSimpleName: String): String = {
    val stripped = pushSimpleName.stripPrefix("Explosion")
    if (stripped.isEmpty) "DodgePush" else "Dodge" + stripped
  }

  /** March destination-kind label suffix (pure flags for the
    * suite, owner order 2027-01-01): Walk/Move legs name where
    * they are going (slot, terminus, forced, decision), never
    * bare "Walking"/"Move". Station wins ties (the dress read). */
  def marchDestLabel(destinationLevel: Int): String = destinationLevel match {
    case 2  => "ToSlot"
    case 0  => "ToTerminus"
    case 1  => "ToPerch"
    case 3  => "ToForced"
    case 4  => "ToDecision"
    case -1 => "ToRedoubt"
    case -2 => "ToHome"
    case _  => "March"
  }

  /** Pack-leash lines (owner order 2026-12-29): a warrior more
    * than this many edge tiles from its pack medoid AND behind
    * it (farther from the squad terminus than the medoid, in
    * tiles) rallies to the pack instead of chasing its receding
    * live slot. Arc slots are equidistant from the face, so a
    * laterally dressing flanker never reads as behind. */
  val packLeashTiles: Double = 6.0

  /** Rally hold distance from the medoid, in tiles: the lagger
    * rejoins at the pack's edge ring, not inside the centroid
    * (mirror of meleeLeashHoldTiles). */
  val packLeashHoldTiles: Double = 4.0

  /** Pack-leash kernel (pure tiles for the suite): BOTH axes
    * must clear the six-tile band - lateral distance alone
    * (a flanker at the arc's edge, epsilon-behind by geometry)
    * never rallies; the hull must be genuinely detached behind
    * the medoid (review fix 2026-12-29: behind>0 collapsed
    * wide-arc flanks onto the medoid ring). */
  def packLeashApplies(eligible: Boolean, distToMedoidTiles: Double, behindMedoidTiles: Double): Boolean =
    eligible && ! distToMedoidTiles.isInfinity &&
      distToMedoidTiles > packLeashTiles && behindMedoidTiles > packLeashTiles

  /** Forward-detach eval ceiling (owner order 2026-12-31):
    * a ranged hull ahead of the medoid rallies back only
    * while losing locally - a winning front hull trades on. */
  val packLeashForwardMaxCombatEval: Double = 1.0

  /** Forward-detach distance floor, in tiles (owner order
    * 2026-12-31, narrowed after ZealDrag spot-checks): twice
    * the behind band - mixed-ball dragoons legitimately stand
    * 6-10 tiles ahead of a zealot medoid; the incident hull
    * was twenty tiles detached. */
  val packLeashForwardMinDistTiles: Double = 12.0

  /** Forward-detach kernel (pure numbers for the suite): a
    * ranged warrior beyond the forward floor from the medoid
    * in BOTH axes (distance and ahead projection) while
    * locally losing rallies to the pack - melee charge-ahead
    * stays exempt (eligibleRanged gate at the seam). */
  /** Forward-release distance, in tiles (review fix): a
    * latched forward rally holds until this close to the
    * medoid - entry at twelve, release at eight (hysteresis,
    * no charge/rally strobe at the entry line). */
  val packLeashForwardReleaseDistTiles: Double = 8.0

  /** Forward-release eval line: latched hulls keep rallying
    * until locally winning past this eval (entry at 1.0). */
  val packLeashForwardReleaseCombatEval: Double = 1.25

  /** Ranged-medoid forward floor, in tiles (owner order
    * 2026-12-31, Iron trace f13044): when the medoid itself
    * is ranged, a hull eight-plus tiles out is detached -
    * mixed-ball dragoons ahead of a zealot medoid keep the
    * twelve-tile floor above. */
  val packLeashForwardRangedMedoidMinDistTiles: Double = 8.0

  /** Lateral-detach floor, in tiles: past this distance the
    * ahead projection no longer matters - the hull is simply
    * gone from the pack (tank-chase sideways off the axis). */
  val packLeashForwardLateralDistTiles: Double = 16.0

  def packLeashForwardApplies(eligibleRanged: Boolean, distToMedoidTiles: Double, aheadOfMedoidTiles: Double, combatEval: Double, latched: Boolean, minDistTiles: Double): Boolean =
    eligibleRanged && ! distToMedoidTiles.isInfinity &&
      (if (latched)
         distToMedoidTiles > packLeashForwardReleaseDistTiles &&
           (aheadOfMedoidTiles > 0.0 || distToMedoidTiles > 10.0) &&
           combatEval < packLeashForwardReleaseCombatEval
       else
         combatEval < packLeashForwardMaxCombatEval &&
           ((distToMedoidTiles > minDistTiles && aheadOfMedoidTiles > packLeashTiles) ||
             distToMedoidTiles > packLeashForwardLateralDistTiles))

  /** Point-blank shot-first kernel (pure flags for the suite,
    * owner order 2026-12-29): a threat already inside our
    * weapon reach with the gun ready for an attack order
    * against it gets shot before any spacing step-off. */
  def abuseShotFirstApplies(threatInOurRange: Boolean, gunReadyAgainstThreat: Boolean): Boolean =
    threatInOurRange && gunReadyAgainstThreat

  /** Slot-arrival deadband for travelToStation (owner order
    * 2026-12-27, HaoPan f21284 Settle<->Unstick loop at a base edge):
    * inside this center distance of its station slot the hull is
    * dressed - no slot pull drags it into the wall it cannot
    * occupy the last pixels of. Per-leg value, distinct from
    * walk()'s 64px walkSlotDeadbandPx above - do not cross-wire. */
  val travelSlotDeadbandPx: Double = 16.0

  /** Travel-arrival kernel (pure pixels/frames for the suite,
    * owner order 2026-12-30): inside one tile (32px) the slot
    * counts as reached outright; inside two tiles (64px) it
    * counts as reached once the hull has not changed pixel for
    * three frames - blocked by the occupant mate standing on
    * the slot, not en route (a moving hull changes pixel every
    * frame and keeps its slot pull). Iron Bot trace
    * GAME_26FA9038 f25886+: Unstick<->Push loops at occupied
    * slots sat 20-60px short forever. */
  def travelArrivalApplies(centerDistPx: Double, stillFrames: Int): Boolean =
    centerDistPx <= 32.0 || (centerDistPx <= 64.0 && stillFrames >= 3)

  /** Zealot hold-back (pure counts for the suite; owner order
    * 2026-12-27, Crona trace f17707: minority zealots charged into
    * fire and died f17744 while the dragoon ball behind them had
    * not engaged): when zealots are under 30% of combat units and
    * no dragoon is on cooldown or under attack orders yet, melee
    * also holds Reposition behind the guns instead of feeding in
    * alone. Integer share math (strict <30%). */
  def zealotHoldBackApplies(zealots: Int, combatUnits: Int, dragoonsOnCooldown: Int, dragoonsAttackOrdered: Int): Boolean =
    combatUnits > 0 && zealots * 10 < combatUnits * 3 && dragoonsOnCooldown == 0 && dragoonsAttackOrdered == 0

  private var zealotHoldFrame: Int = Int.MinValue
  private var memoZealotHoldBack: Boolean = false

  /** Live hold-back read, memoized per frame (army-wide scan). */
  def zealotHoldBack: Boolean = {
    if (zealotHoldFrame != With.frame) {
      zealotHoldFrame = With.frame
      var zealots = 0
      var warriors = 0
      var dragoonsOnCooldown = 0
      var dragoonsAttackOrdered = 0
      With.units.ours.foreach(u =>
        if (u.alive && u.unitClass.isWarrior) {
          warriors += 1
          if (Protoss.Zealot(u)) zealots += 1
          else if (Protoss.Dragoon(u)) {
            if (u.cooldownLeft > 0) dragoonsOnCooldown += 1
            if (u.orderTarget.isDefined) dragoonsAttackOrdered += 1
          }
        })
      memoZealotHoldBack = zealotHoldBackApplies(zealots, warriors, dragoonsOnCooldown, dragoonsAttackOrdered)
    }
    memoZealotHoldBack
  }

  private var dragoonListFrame: Int = Int.MinValue
  private var memoDragoons: Seq[FriendlyUnitInfo] = Seq.empty

  /** Per-game memo reset (CherryVis.initialize seam): frame-keyed
    * memos below would otherwise reuse the previous game's last
    * frame on a same-frame first read in a shared JVM. */
  def resetWalkMemos(): Unit = {
    zealotHoldFrame = Int.MinValue
    dragoonListFrame = Int.MinValue
    memoDragoons = Seq.empty
    memoZealotHoldBack = false
  }

  /** Living dragoons, memoized per frame (the leash scans them
    * per zealot per frame otherwise). */
  def livingDragoons: Seq[FriendlyUnitInfo] = {
    if (dragoonListFrame != With.frame) {
      dragoonListFrame = With.frame
      memoDragoons = With.units.ours.view.filter(u => u.alive && Protoss.Dragoon(u)).toSeq
    }
    memoDragoons
  }

  /** Squad medoid (owner order 2026-12-29): the living warrior
    * nearest the squad centroid - the pack's center hull, the
    * rally reference for the pack leash and the Reaver fast
    * drop. Read live per call (rule 43): squads churn hulls
    * every tactic tick, a stored medoid would go stale. The
    * evaluating hull (and any caller-named exclusions, e.g. a
    * loaded Reaver's fellow passengers) never anchor to
    * themselves (review fix 2026-12-29: a self-medoid made the
    * leash distance read ~0 and silently disabled itself).
    * Memoized per frame per (squad, exclusions) - the medoid is
    * one vintage per frame, never frame-to-frame latched. */
  private var medoidMemoFrame: Int = Int.MinValue
  private val medoidMemo = scala.collection.mutable.HashMap.empty[(Squad, Set[Int]), Option[FriendlyUnitInfo]]

  /** Forced-retreat stamp snapshot (review fix 2026-12-29):
    * one vintage per frame for every hull in the squad - the
    * first read this frame freezes each squad's stamp frame,
    * stamps written mid-tick by earlier hulls apply from the
    * next frame, exactly like the technique vintage discipline
    * (the old read-at-perform-start let later hulls honor a
    * same-tick stamp earlier hulls could not see). */
  private var forcedStampMemoFrame: Int = Int.MinValue
  private val forcedStampMemo = scala.collection.mutable.HashMap.empty[Squad, Int]

  def squadRetreatForcedFrame(squad: Squad): Int = {
    if (forcedStampMemoFrame != With.frame) {
      forcedStampMemoFrame = With.frame
      forcedStampMemo.clear()
    }
    forcedStampMemo.getOrElseUpdate(squad, squad.retreatForcedFrame)
  }

  def squadMedoid(squad: Squad, excludeIds: Set[Int] = Set.empty): Option[FriendlyUnitInfo] = {
    if (medoidMemoFrame != With.frame) {
      medoidMemoFrame = With.frame
      medoidMemo.clear()
    }
    medoidMemo.getOrElseUpdate((squad, excludeIds),
      Maff.minBy(squad.units.view.filter(u => u.alive && u.unitClass.isWarrior && ! excludeIds.contains(u.id)))(_.pixelDistanceCenter(squad.centroidGround)))
  }

  /** Approach-attack closability (pure numbers for the suite;
    * review fix 2026-12-27, PurpleWave traces f12140 + diagnostic
    * games: slotless dragoons attack-ordered a same-speed kiting
    * dragoon for minutes - distance never shrank, perch recomputed
    * after the fleeing target every cycle, hull circling forever
    * instead of marching with the pack). Attack orders apply only
    * when the target can actually be closed on: not fleeing
    * directly away at our speed (unless already inside weapon
    * reach, where the volley trades), slower than us, or visible
    * inside sight - an unseen memory beyond sight marches to
    * terminus instead. */
  def approachAttackApplies(distPx: Double, centerDistPx: Double, weaponRangePx: Double, sightPx: Double,
                            targetVisible: Boolean, targetMovingAway: Boolean, targetAtLeastAsFast: Boolean,
                            minRangePx: Double = 0.0): Boolean =
    // Sight is CENTER-based OWN sight; weapon range is edge-based
    // (matches inRangeToAttack) - the two distances stay separate.
    // A target visible only via allies beyond own sight passes the
    // sight term (closability is about closing, not firing;
    // Commander's attack-order fallback owns the actual shot).
    // Min-range term (review fix): inside the weapon's blind spot
    // an attack order can never fire - same term inRangeToAttack
    // already carries.
    if ( ! targetVisible && centerDistPx > sightPx) false
    else if (targetMovingAway && targetAtLeastAsFast) distPx <= weaponRangePx && distPx > minRangePx
    else true

  def duelCommitApplies(isMeleeWarrior: Boolean, totalHp: Int, shieldWound: Int, cooldownLeft: Int, combatEval: Double,
                        meleeEnemiesWithin3: Int, meleeEnemiesWithin2: Int, weakestEnemyHp: Int, strongestEnemyHp: Int,
                        isDarkTemplar: Boolean = false,
                        rangedThreatsInRange: Int = 0, victimOutruns: Boolean = false): Boolean = {
    // DTs exempt (owner order 2026-12-26): their own brain gates
    // every engagement; the generic duel bypassed those gates.
    // Ranged isolation + closability (review fix 2026-12-27, Hao
    // Pan trace: a no-speed zealot duel-claimed a fleeing target
    // under vulture fire, detached from the pack, and died at
    // f7490 without a kill): any ranged enemy already bearing on
    // the duelist breaks the isolation, and a victim that outruns
    // the duelist while fleeing away can never be finished.
    val classic = isMeleeWarrior && ! isDarkTemplar && totalHp > duelCommitMinHp && cooldownLeft <= duelCommitMaxCooldown &&
      combatEval >= duelCommitMinCombatEval && rangedThreatsInRange == 0 && ! victimOutruns &&
      meleeEnemiesWithin3 == 1 && meleeEnemiesWithin2 == 1 && weakestEnemyHp < totalHp
    // Shielded variant: full shields extend the duel to two weaker
    // melee enemies inside 2 tiles (our totalHp above every one of
    // them), but only on a strictly favorable evaluation (> 1.0) -
    // and only when nobody else stands inside 3 tiles (review fix):
    // the wider ring counts the reinforcements the pack would meet
    // mid-swing, exactly as the classic branch's isolation demands.
    val shielded = isMeleeWarrior && ! isDarkTemplar && shieldWound <= duelShieldWoundMax && totalHp > duelCommitMinHp &&
      cooldownLeft <= duelCommitMaxCooldown && combatEval > duelCommitMinCombatEval &&
      rangedThreatsInRange == 0 && ! victimOutruns &&
      meleeEnemiesWithin3 == meleeEnemiesWithin2 &&
      meleeEnemiesWithin2 >= 1 && meleeEnemiesWithin2 <= 2 && strongestEnemyHp < totalHp
    classic || shielded
  }

  /** Duel registration revocation (pure booleans/counts for the
    * suite; owner order 2026-12-27, Crona trace f11447: five
    * zealots hung at bare DuelCommit for ~6000 frames after their
    * duel target died or left - Combat never re-chooses while
    * agent.toAttack is Defined, and the old revocation read only
    * ranged fire / outrunning, never target death or isolation
    * loss): revoke a melee-shaped registration when the target is
    * dead, no melee enemy remains inside 3 tiles, a ranged enemy
    * bears on us, the victim outruns us fleeing, or the target is
    * geometrically near but terrain-unreachable (owner order
    * 2026-12-27, Crona f4595 barrier hang: edge distance through
    * a cliff kept the gates green while BW never arrived, and
    * the re-issued attack order starved Combat of every frame). */
  def duelRevoked(rangedThreatsInRange: Int, victimOutruns: Boolean, targetAlive: Boolean,
                  meleeEnemiesWithin3: Int, targetMeleeShaped: Boolean,
                  targetReachable: Boolean = true): Boolean =
    targetMeleeShaped && (rangedThreatsInRange > 0 || victimOutruns || ! targetAlive || meleeEnemiesWithin3 == 0 || ! targetReachable)

  /** Duel provenance match (pure ids for the suite; review fix
    * Major 5): revocation may only clear a registration THIS brain
    * placed (recorded at claim/register time) - targets registered
    * by other brains (BeZealotVsZealot, DT prey) are never cleared
    * by duel logic, whatever their shape. */
  def duelProvenanceMatches(registeredTargetId: Option[Int], currentTargetId: Int): Boolean =
    registeredTargetId.contains(currentTargetId)

  /** Zealot-vs-speedling fallback numbers (pure counts for the
    * suite): the step-back potshot cycle is anti-surround behavior
    * for swarms only. At parity (or a lone zealot against two
    * lings, a fight it wins straight) the transition must not fire
    * - one potshot per cooldown cycle while faster lings keep
    * contact is a losing trade by construction (owner order
    * 2026-12-24, UMS 2Zeal_v_LingUp focus log: Fallback/Potshot
    * <-> Retreat every ~28 frames until the hull drained). */
  def zealotFallbackApplies(speedlingsInRange: Int, friendlyMelee: Int): Boolean =
    friendlyMelee >= 1 && speedlingsInRange >= 3 && speedlingsInRange >= 2 * friendlyMelee

  /** Formation-hold predicate (pure for the suite): hold until
    * latched pack contact (owner order 2026-12-22 - the any-hull
    * trigger broke formation at first sight on close spawns; the
    * latch lives in DestinationStack, threshold
    * formationBreakStreakFrames). No strength term: combatEval was
    * measured at ~1.0 parity at spawn and never gated anything
    * (2026-12-21). Settle timeout (owner order 2026-12-27, Crona/
    * HaoPan traces: the hold starved whenever sustained contact
    * never latched - buildings-only fights, flickering contact -
    * and three quarters of the army stood dressed while the fight
    * happened elsewhere): after settleMaxFrames of dressing
    * without the latch, the hold releases and charge owns the
    * hulls. The settling clock lives in the Combat instance
    * (updateSettleClock): it ticks only while the settle posture
    * is held, so marches and retreats do not spend the budget. */
  val settleMaxFrames: Double = 192.0

  /** Pause longer than this between settle ticks (retreat,
    * preemption by another brain) starts a fresh episode rather
    * than expiring the hold the moment the posture resumes. */
  val settleGapResetFrames: Double = 48.0

  def shouldSettleFormation(packEngagedLatched: Boolean, settlingFrames: Double): Boolean =
    ! packEngagedLatched && settlingFrames < settleMaxFrames

  /** Slot-stick contact margin (owner order 2026-12-29): half a
    * tile past weapon reach. */
  val slotContactMarginPx: Double = 16.0

  /** Slot-stick kernel (pure numbers for the suite): a ranged
    * hull with a formation sticks to travel-to-slot while no
    * hittable enemy stands within weapon reach plus the margin
    * - the pack dresses first, contact comes to the line.
    * Melee closes regardless; slotless hulls hold nothing. */
  /** Slot-stick timeout (owner order 2026-12-30): dressed-wait
    * ceiling in frames (ten seconds) - past it the stick
    * releases and charge owns the push through the choke. */
  val slotHoldMaxFrames: Int = 240

  def slotHoldUntilContactApplies(isMelee: Boolean, hasFormation: Boolean, nearestEnemyEdgePx: Double, rangeAgainstNearestPx: Double,
                                  dressedWaitFrames: Int = 0): Boolean =
    ! isMelee && hasFormation && nearestEnemyEdgePx > rangeAgainstNearestPx + slotContactMarginPx &&
      dressedWaitFrames <= slotHoldMaxFrames
  /** Slot-stick release latch kernel (pure flags for the suite,
    * review fix 2027-01-02): once the dressed wait times out
    * the stick stays released until the enemy enters the
    * contact band - moving off-station must not re-arm it. */
  def slotStickReleasedApplies(waitFrames: Int, inBand: Boolean, latched: Boolean): Boolean =
    if (inBand) false
    else latched || waitFrames >= slotHoldMaxFrames

  /** Squad-latch staleness kernel (pure flags for the suite,
    * review fix 2027-01-02): a stored squad latch is stale
    * when a latch exists and the current squad differs -
    * option equality, so squadless (None) latches survive
    * while squadless instead of self-clearing every frame. */
  def squadLatchStaleApplies(hasStored: Boolean, squadUnchanged: Boolean): Boolean =
    hasStored && ! squadUnchanged


  /** Pure settle-clock transition (suite-pinned): returns
    * (accumulated, lastTickFrame). Episode reset (latched
    * contact) zeroes both; outside the settle posture the clock
    * pauses AND advances its tick (review fix: freezing the tick
    * charged the whole paused gap to the budget on resume -
    * marches/retreats spent dressing time they never held);
    * inside it, frame deltas accumulate (same-frame re-evaluation
    * never double-counts, and a gap over settleGapResetFrames
    * between TICKS - preemption, where the clock is not called
    * at all - restarts the episode at zero). */
  def nextSettleFrames(accum: Double, lastTickFrame: Int, frame: Int, settlingPosture: Boolean, resetEpisode: Boolean): (Double, Int) =
    if (resetEpisode) (0.0, Int.MinValue)
    else if ( ! settlingPosture) (accum, frame)
    else if (lastTickFrame == Int.MinValue || frame <= lastTickFrame) (accum, frame)
    else {
      val delta = (frame - lastTickFrame).toDouble
      (if (delta > settleGapResetFrames) 0.0 else accum + delta, frame)
    }

  /** Formation-break vs undefended buildings (pure flags for the
    * suite, review fix 2026-12-25): a target building that cannot
    * attack ground, already inside weapon reach, ends the settle
    * outright - pack contact never latches against masonry, so
    * without this the hold cycles slot travel forever. Anything
    * that shoots back keeps the formation doctrines. */
  def breakFormationForBuilding(isBuilding: Boolean, attacksGround: Boolean, pixelsToGetInRange: Double): Boolean =
    isBuilding && ! attacksGround && pixelsToGetInRange <= 0.0

  /** Building commit inside travelToStation (pure flags for the
    * suite; owner order 2026-12-27, Crona f24330: zealots swung
    * at a lone building, slot-pull dragged them off between
    * swings, swung again - forever): a hull already in weapon
    * reach of a building target is never slot-pulled away; the
    * standing attack orders own it until the building falls. */
  def buildingCommitApplies(isBuilding: Boolean, inRangeToAttack: Boolean): Boolean =
    isBuilding && inRangeToAttack

  /** Duel-break ring, in edge tiles (owner order 2027-01-01):
    * the same 3-tile ring whose loss revokes a duel
    * registration in DuelCommit. */
  val duelBreakTiles: Double = 3.0

  /** Duel-break kernel (pure flags/numbers for the suite): a
    * melee hull whose designated target is duel-registered
    * (DuelCommit provenance) inside the ring charges instead of
    * slot-travelling - the slot pull's Move orders cancelled
    * the attack chase every cooldown in pure-zealot brawls
    * (Zeal_v_Zeal k5/l16, DEATHWATCH order alternation). */
  def duelBreakApplies(duelOwned: Boolean, isMelee: Boolean, edgeDistTiles: Double): Boolean =
    duelOwned && isMelee && edgeDistTiles <= duelBreakTiles

  /** Slot-pull kernel (UMS mirror trace 2027-01-01): an attack
    * order issued this frame owns the hull - a same-frame slot
    * move would overwrite it in Commander (last decision wins)
    * and the volley never reaches BW (zealots alternated
    * AttackUnit/Move every cooldown and died unswung). The pull
    * resumes next frame; building commit and slot arrival stand
    * it down as before. */
  def slotPullApplies(attacked: Boolean, buildingCommit: Boolean, slotReached: Boolean): Boolean =
    ! attacked && ! buildingCommit && ! slotReached

  /** Dead-force floor, in squared force-sum units (owner order
    * 2027-01-02): below this the slot pull's force sum cannot
    * move the hull - opposing separation cancels it inside
    * rubble (survey timer-defeats: Push<->WalkToSlot shuffle
    * to the 4820f limit with zero losses taken). */
  val deadForceFloor: Double = 0.05

  /** Dead-force kernel (pure numbers for the suite): the force
    * sum is dead when its squared length reads under the floor
    * squared (0.05^2) - travelToStation then marches to the
    * terminus on the tile path instead of slot-pulling. */
  def deadForceApplies(forceSumSquared: Double): Boolean =
    forceSumSquared < deadForceFloor * deadForceFloor

  /** Walk slot-march stall line, in frames (owner order
    * 2027-01-02): hull parked still at its destination this
    * long is in the WalkHold<->WalkToSlot equilibrium (timer
    * defeats at wrecked bases) - march instead. */
  val walkSlotMarchFrames: Int = 192

  /** Walk slot-march kernel (pure flags/numbers for the suite):
    * at destination (inside the deadband), still past the
    * stall line, and the destination is not the hull's own
    * pixel (a genuine hold-at-self never marches). */
  def walkSlotMarchApplies(atDestination: Boolean, stillFrames: Int, deadbandPx: Double): Boolean =
    atDestination && stillFrames >= walkSlotMarchFrames && deadbandPx > 0.0

  /** Still-clock kernel (pure flags for the suite, review fix
    * 2027-01-02): the hull still stands on its anchor pixel
    * and the anchor is at least the slot-march line old. */
  def stillClockApplies(framesSinceAnchor: Int, pixelMoved: Boolean): Boolean =
    ! pixelMoved && framesSinceAnchor >= walkSlotMarchFrames

  /** No-foe march band, in edge tiles (owner order 2027-01-02):
    * inside this of every living enemy weapon there is nothing
    * to dress against - the slot pull stands down. */
  val pushMarchNoFoeTiles: Double = 12.0

  /** No-foe march kernel (pure numbers for the suite): slot
    * pull does NOT apply when no living enemy stands inside
    * the band - travelToStation marches to the terminus on
    * the tile path instead of grinding forces inside rubble
    * (Push<->Unstick loops at wrecked bases, trace f15902). */
  def pushMarchApplies(nearestEnemyTiles: Double): Boolean =
    nearestEnemyTiles > pushMarchNoFoeTiles

  /** Mean of per-hull distances (pure kernel for the suite):
    * empty input reads as infinitely far (no enemy known). */
  def meanDistancePx(distances: Seq[Double]): Double =
    if (distances.isEmpty) Double.PositiveInfinity else distances.sum / distances.size

  /** Base slot-pull weight while dressing (owner order 2026-12-22):
    * the ancestor unit-vector travel force lost to spacing/target/
    * threat sums, leaving front hulls hundreds of pixels from their
    * slots for 80+ frames (8Drag detached audit). */
  val slotPullBaseWeight: Double = 4.0

  /** Local superiority at/above which the extra slot pull stands
    * down (owner order 2026-12-22): combatEval 9.5 = 950 points on
    * the ArmyStrength scale (cap 10.0) - below it there is NO
    * combatEval exception to dressing. */
  val slotPullBreakCombatEval: Double = 9.5

  /** Slot-pull weight kernel (pure numbers for the suite): base
    * weight grows exponentially with slot distance in tiles
    * (capped at eight tiles), doubles for a front outlier more
    * than twice as close to its nearest enemy as the pack average,
    * and stands down to 1.0 at combatEval >= 9.5. */
  def slotPullWeight(slotDistancePx: Double, enemyDistancePx: Double, squadAverageEnemyDistancePx: Double, combatEval: Double): Double =
    if (combatEval >= slotPullBreakCombatEval) 1.0
    else {
      val slotTiles = slotDistancePx / 32.0
      val distanceFactor = Math.exp(Math.min(slotTiles, 8.0) * 0.35)
      val frontFactor = if (squadAverageEnemyDistancePx > 0 && enemyDistancePx * 2.0 < squadAverageEnemyDistancePx) 2.0 else 1.0
      slotPullBaseWeight * distanceFactor * frontFactor
    }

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
    * by the batch arm, read once. Unset/0 = current behavior.
    * @ab ERIDANWAVE_WOUNDED_KITE (ums-batch --ab=ERIDANWAVE_WOUNDED_KITE) */
  lazy val woundedKiteEnabled: Boolean =
    scala.sys.env.get("ERIDANWAVE_WOUNDED_KITE").contains("1")

  /** Vector hold-to-shoot race v2 (owner order 2026-12-27): both
    * velocity components along the gap axis plus a braking
    * allowance in the plant race. (The companion potshot widening
    * in AlwaysAttackInRange was reverted same day - special
    * victims only there; this gate now covers the plant race.)
    * PROMOTED default
    * ON after the iter1 A/B (n=5 x4 maps: 16W-4L vs 15W-5L, volley
    * waste down everywhere, hp/durations down on 3 of 4 maps,
    * 3Zeal flip with kills; first-shot tiles on zealot maps stay
    * below the spawn-advance baseline - see .ai/in-progress.md).
    * ERIDANWAVE_HOLD_TO_SHOOT_V2=0 restores v1 behavior.
    * @ab ERIDANWAVE_HOLD_TO_SHOOT_V2 (manual env arms; --ab retired for this gate) */
  lazy val holdToShootV2Enabled: Boolean =
    ! scala.sys.env.get("ERIDANWAVE_HOLD_TO_SHOOT_V2").exists(_ == "0")

  /** Hold-to-shoot plant master switch (owner order 2026-12-28,
    * 15Drag_v_16Drag suspicion test - losses 11-15/6-15 with the
    * plant dominating pack acts): exact "0" disables the Combat
    * plant branch entirely (race + bold disjuncts; cooling
    * dragoons fall through to Reposition). Slowlot's own plant
    * claim is a separate brain and is not gated here.
    * @ab ERIDANWAVE_HOLD_TO_SHOOT (manual env arms) */
  lazy val holdToShootEnabled: Boolean =
    ! scala.sys.env.get("ERIDANWAVE_HOLD_TO_SHOOT").exists(_ == "0")

  /** Melee-only plant (owner order 2026-12-28, basics A/B: mirrors
    * 4Drag/8Drag/15v16 all equal-or-better with the plant restricted
    * to melee designated targets - vs ranged foes cooling dragoons
    * fall through to Reposition instead of planting in place):
    * PROMOTED default ON; exact "0" restores plant-vs-all.
    * Slowlot's own plant claim is melee-only by branch definition.
    * @ab ERIDANWAVE_HOLD_MELEE_ONLY (manual env arms; =0 restores) */
  lazy val holdMeleeOnly: Boolean =
    ! scala.sys.env.get("ERIDANWAVE_HOLD_MELEE_ONLY").exists(_ == "0")

  /** ChargeHold master switch (owner order 2026-12-28, 15Drag_v_16Drag
    * suspicion test - the newest stand-still behavior in pack
    * fights): exact "0" disables the in-range cooldown hold in
    * charge() (attack-order reissue owns the frames again).
    * @ab ERIDANWAVE_CHARGE_HOLD (manual env arms) */
  lazy val chargeHoldEnabled: Boolean =
    ! scala.sys.env.get("ERIDANWAVE_CHARGE_HOLD").exists(_ == "0")

  /** Rendezvous plant (owner order 2026-12-27, measured on
    * 1Drag_v_1Zeal n=5): instead of stopping in place, the Slowlot
    * planter tracks the firing point computed from the enemy's
    * predicted position at gun-ready time, so the volley lands
    * at effective range on arrival. Dominated the stop-plant on
    * every owner metric on that map (first shot 23f->17f, hp
    * 38.6->36.6, volley distance up). PROMOTED default ON;
    * ERIDANWAVE_HOLD_RENDEZVOUS=0 restores the stop plant.
    * @ab ERIDANWAVE_HOLD_RENDEZVOUS (manual env arms) */
  lazy val holdRendezvousEnabled: Boolean =
    ! scala.sys.env.get("ERIDANWAVE_HOLD_RENDEZVOUS").exists(_ == "0")

  /** Rendezvous aim offset in frames of enemy closure past weapon
    * range (owner calibration order 2026-12-27): the tracked
    * firing point sits weaponRange + closing*aimFrames (EDGE
    * allowance, bridged to center in the seam) from the predicted
    * enemy. Positive = stop farther out and wait longer for entry;
    * negative = sit inside range and wait for the gun. Owner
    * target: 0-1 frames between stop and shot. Re-swept after the
    * center/edge units fix (review Major 2) on 1Drag_v_1Zeal
    * (n=5/aim): -9 23f/3.50t/hp65.4, -6 17f/3.63t/hp21.6 (best),
    * -3 18f/3.56t/hp22.6, -1 23f/3.44t/hp48.4. Default -6: with the
    * half-dims bridge the point lands essentially at weapon-range
    * edge stance, BWAPI entry coinciding with gun-ready.
    * @ab ERIDANWAVE_RENDEZVOUS_AIM (manual env sweep) */
  lazy val rendezvousAimFrames: Double =
    scala.sys.env.get("ERIDANWAVE_RENDEZVOUS_AIM").flatMap(s => scala.util.Try(s.toDouble).toOption).getOrElse(-6.0)

  // Hold-to-shoot gate removed at promotion (2026-12-27): minimap
  // A/B batches (fresh games only) read B-on 20W-0L vs A 19W-1L
  // across 1v1s plus 8Drag fresh 4W-0L k8.0/l2.8 vs 3W-1L k6.5/l4.0,
  // with the expected volley-waste uptick from planting shots.
  // @ab ERIDANWAVE_HOLD_TO_SHOOT was ums-batch --ab=ERIDANWAVE_HOLD_TO_SHOOT (history)

  /** Wounded-kite predicate (pure numbers for the suite). */
  def woundedDragoonKites(shields: Int, cooldownLeft: Int, enabled: Boolean): Boolean =
    enabled && shields <= woundedKiteMaxShields && cooldownLeft >= woundedKiteMinCooldown

  /** Bold dragoon hold (pure numbers for the suite, owner order
    * 2026-12-28): a dragoon trades in place EXCEPT while heavily
    * wounded (shields at the wounded-kite line) with the gun
    * cooling - only then may it kite away. The engage fallthrough
    * previously repositioned every cooling dragoon regardless of
    * health, donating volleys in mirror duels (ZealDrag trace:
    * dragoon Reposition churn + volley waste while healthy).
    * Uses the shipped wounded-kite thresholds, ungated. */
  def dragoonBoldHoldApplies(shields: Int, cooldownLeft: Int): Boolean =
    ! woundedDragoonKites(shields, cooldownLeft, enabled = true)

  /** Dragoon-vs-dragoon kite-forbid line (owner order
    * 2026-12-29, A/B on 15Drag_v_16Drag n=3/arm: baseline-off
    * 1W/2L k2/6/16, 140: 1W/2L, 120: 3W/0L k16/16/16 (595 shots,
    * tightest arrival), 100: 1W/2L, 80: 0W/3L, 60: 0W/3L - a
    * clean inverted-U peaking at 120. BUT the confirmation run
    * at promoted default 120 went 0W/3L (k15/0/9): pooled
    * 120-behavior is 3W/3L, mean kills above baseline-off with
    * overlapping tails - inconclusive at n=3/arm on this
    * high-variance map. Promotion REVERTED same day; default
    * stays disabled (pure kite-away as before), env arms the
    * line for a larger-n rerun (recommend n>=8/arm).
    * @ab ERIDANWAVE_DRAGOON_KITE_MIN_HP (manual env arms) */
  lazy val dragoonKitePlantMinHp: Int =
    scala.sys.env.get("ERIDANWAVE_DRAGOON_KITE_MIN_HP")
      .flatMap(s => scala.util.Try(s.toInt).toOption)
      .getOrElse(Int.MaxValue)

  /** Kite-forbid kernel (pure numbers/flags for the suite). */
  def dragoonPlantVsDragoonApplies(totalHealth: Int, enemyIsDragoon: Boolean, minTotalHp: Int): Boolean =
    enemyIsDragoon && totalHealth >= minTotalHp

  /** Plant drift scale (pure numbers for the suite, owner order
    * 2026-12-28, 1Drag_v_1Drag trace: 71-frame volley gaps while
    * the enemy dragoon kited away during our cooldown - the
    * urgency-scaled drift creeped at a fraction of full speed
    * early in the cooldown and donated ~5 tiles before the gun
    * was back): vs a target OUT of weapon reach that is not
    * closing (fleeing, or standing off), the plant chases at
    * full strength so the gap never grows. Approaching targets
    * keep the urgency drift (the hold race owns that geometry);
    * melee and in-range targets get no drift at all. Closing
    * deadband 0.25px/f matches the hold-race velocity deadband. */
  def plantDriftScale(urgency01: Double, targetMelee: Boolean, targetInRange: Boolean, enemyClosingPxPerFrame: Double): Double =
    if (targetMelee || targetInRange) 0.0
    else if (enemyClosingPxPerFrame <= HoldToShoot.closingDeadbandPxPerFrame) 1.0
    else urgency01

  /** ChargeHold kernel (pure flags for the suite, owner order
    * 2026-12-29): in-range cooldown hold applies to ranged hulls
    * only - melee closers keep the attack chase, and REAVERS are
    * exempt (a cooling Reaver standing in dragoon range donates
    * scarab-cycle volleys while BeReaver's Hop/Refresh legs own
    * its endangered frames; trace f18686 ChargeHold then death). */
  def chargeHoldApplies(isMelee: Boolean, isReaver: Boolean, cooldownLeft: Int, targetInRange: Boolean, enabled: Boolean): Boolean =
    enabled && ! isMelee && ! isReaver && cooldownLeft > 0 && targetInRange

  /** Tank hug lines (owner order 2026-12-30): a dragoon fighting
    * a sieged tank closes to touching distance while its gun
    * cools past seven frames, then stands and fires - standing
    * at max dragoon range through the whole duel (the hug never
    * fired in practice: every volley was taken from afar) is
    * exactly what this replaces. */
  val tankHugCooldownLine: Int = 7
  val tankHugEdgeTiles: Double = 0.05

  /** Tank-hug kernel (pure numbers for the suite): dragoon,
    * sieged-tank target, gun cooling past the line, edges still
    * apart past touching distance. */
  def tankHugApplies(isDragoon: Boolean, targetIsSiegedTank: Boolean, cooldownLeft: Int, edgeDistTiles: Double, maxEdgeTiles: Double): Boolean =
    isDragoon && targetIsSiegedTank &&
      cooldownLeft > tankHugCooldownLine &&
      edgeDistTiles > tankHugEdgeTiles &&
      edgeDistTiles <= maxEdgeTiles

  /** Available-shot pick (pure (id, edgePx) pairs for the suite,
    * owner order 2026-12-30): the nearest ready in-range enemy.
    * Callers prefilter by readyForAttackOrder. */
  def bestAvailableShotId(candidates: Seq[(Int, Double)]): Option[Int] =
    candidates.sortBy(_._2).headOption.map(_._1)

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
