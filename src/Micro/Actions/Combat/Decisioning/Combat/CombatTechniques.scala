package Micro.Actions.Combat.Decisioning.Combat

import Lifecycle.With
import Macro.Facts.MacroFacts
import Mathematics.Maff
import Micro.Actions.BehaviorContract
import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques._
import Micro.Actions.Combat.Decisioning.Skirmish.NoRetreat
import Micro.Actions.Combat.Decisioning.Combat.Technique.{RetreatVote, TankVote}
import Micro.Actions.Combat.Decisioning.Skirmish.{ReengageLatch, StormStand}
import Tactic.Squads.Decisions.ClusterPosture
import Micro.Actions.Combat.Spells.Protoss.PsionicStorm
import Micro.Coordination.Pushing.TrafficPriorities
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.UnitFilters.{IsSpeedling, IsSpeedlot}

class CombatTechniques(combat: Combat, unit: FriendlyUnitInfo) extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /**
   * Roaming Dragoons belong to the march: the roam gate already walks
   * them at the squad goal, and any duel - even a poke - breaks the roam.
   * Suspended here (Fight base and Abuse), so the hull trots through;
   * retreat still works, so pressure still answers. Same facts as the
   * march gate, or the two phases would disagree on what roaming is.
   */
  private def roaming(unit: FriendlyUnitInfo): Boolean =
    Tactic.Squads.Decisions.DragoonRoaming.mayRoam(
      Protoss.Dragoon(unit),
      With.units.enemy.exists(_.unitClass.isProtoss),
      Macro.Facts.MacroFacts.enemyHasShown(Protoss.Dragoon))

  /**
   * Lone hulls march, they do not duel at range: a reinforcing hull
   * with no pack around stops to poke instead of joining the line,
   * and the march/duel flap bleeds the reinforcement dry before it
   * arrives. In contact the duel still owns the frame - a lone hull
   * already trading holds its ground instead of walking through guns.
   */
  private def marchingAlone: Boolean = {
    val nearest = unit.squad.flatMap(squad => Maff.minBy(squad.units.view.filter(u =>
      u != unit && u.alive && u.unitClass.isWarrior))(_.pixelDistanceCenter(unit.pixel))
      .map(a => unit.pixelDistanceCenter(a.pixel) * Maff.inv32))
    nearest.map(t => Tactic.Squads.Decisions.LoneMarch.marchAlone(unit.id, t)).getOrElse(true)
  }

  private[Decisioning] def selectBaseTechnique(safePassage: Boolean): Unit = {
    // Standing-ground lock, computed once per frame: any sacred-ground
    // rule firing (home soil, tanks on the natural, brave Dragoons and
    // Reavers) pins the technique below to neither Fallback nor Flee, so
    // a verdict the never-retreat family just won is never overruled by
    // the technique. The posture floor carries the same vote cluster-wide.
    standGroundNow = NoRetreat.holdsAny(unit)
    // One retreat permission for both phases: the march already obeys
    // RetreatAllowed (strong clusters hold clear fields, dying hulls
    // keep their way out), but the ladder below fell through to a bare
    // Flee with no enemy check at all - marching out with no foe in
    // sight routed every few frames while the march voted to advance.
    // Gating the terminal on the same predicate makes both phases agree
    // by construction. Computed once, shared with the bus update below.
    val unitsScore = Information.Battles.ArmyStrength.score(
      With.battles.globalAttack.us.skimStrengthUnits,
      With.battles.globalAttack.enemy.skimStrengthUnits)
    // Weak far expedition (owner order): a thin force deep out counts
    // three quarters of its skim, so it walks home instead of trading.
    // Same penalized score on all three arms, or the trio drifts apart.
    // NaturalChoke keeps the raw score - it owns its own weak thresholds.
    val expeditionScore = Tactic.Squads.Decisions.RetreatExtraPenalties.expeditionScore(unitsScore)
    val nearestArmedTiles = Maff.minBy(With.units.enemy.view.filter(e => e.alive && e.likelyStillThere && e.unitClass.canAttack(unit) &&
      ! Micro.Targeting.StaticPower.unpowered(e.isEnemy, e.unitClass.isBuilding, e.unitClass.isProtoss, e.powered)))(_.pixelDistanceCenter(unit.pixel))
      .map(e => unit.pixelDistanceCenter(e.pixel) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val proxyRush = With.enemies.exists(_.isTerran) && With.fingerprints.proxyRax()
    val hardCounterKnown = MacroFacts.enemyHardCounterKnown
    // Visible-contact bar (owner order): no live enemy inside twenty
    // tiles, no flee - the ladder below stands every latch down and
    // the march owns the frame. Same read the bus tick below votes.
    val visibleContactNow = Tactic.Squads.Decisions.RetreatHome.visibleContact(unit)
    // Retreat-goal arrival (owner order, BetaStar f8722): already
    // inside the arrival band of the safety destination - every
    // flee leg stands down and the march owns the frame.
    val atRetreatGoalNow = Tactic.Squads.Decisions.PackCohesion.arrived(
      unit.pixelDistanceCenter(unit.agent.safety) * Maff.inv32)
    TankVote.tick(unit)
    val retreatPermitted = Tactic.Squads.Decisions.RetreatAllowed.forUnit(
      unit.totalHealth,
      expeditionScore,
      nearestArmedTiles,
      proxyRush,
      hardCounterKnown)
    RetreatVote.tick(unit, unitsScore, expeditionScore, nearestArmedTiles, proxyRush, hardCounterKnown)
    // Overwhelming line never routs: when the unit's own squad votes to
    // fight from a clearly superior skim, a latched personal retreat
    // releases immediately instead of waiting for duel confidence that
    // never comes against the few it already outmasses - ten hulls
    // holding off four while the line advances is how grinds stall out.
    // The same release owns the verdict bus below: a stale vote the fog
    // keeps re-arming must not rout a stronger army either. Squads
    // without a posture keep the old latch untouched below.
    val overwhelmingLine = ClusterPosture.overrulesRetreat(
      unit.squad.flatMap(_.battlePosture),
      Information.Battles.ArmyStrength.score(
        With.battles.globalAttack.us.skimStrengthUnits,
        With.battles.globalAttack.enemy.skimStrengthUnits))
    // Latched-retreat leg, named once for the ladder and the split
    // tripwire below: the predicate the chain always read, only the
    // address changed - the frames stay bit-identical. Front band
    // only (owner order): a rear hull never starts a retreat - its
    // personal fallback is suppressed and the dress/march owns it.
    // Dragoon-mass clause (owner order, BetaStar): a dragoon below
    // +25% of the enemy dragoon count never trades - ordinary
    // retreat owns the hull (and the standing swing stands down
    // through shouldRetreat) regardless of commit or posture.
    lazy val dragoonMassRetreat: Boolean = Protoss.Dragoon(unit) && unit.squadIntent.canFlee && ! unit.agent.commit &&
      Tactic.Squads.Decisions.RetreatHome.dragoonMassRetreat(
        With.units.ours.count(o => o.alive && Protoss.Dragoon(o)),
        With.units.enemy.count(e => e.alive && e.likelyStillThere && Protoss.Dragoon(e)))
    lazy val latchRetreat: Boolean = dragoonMassRetreat || (unit.squadIntent.canFlee && ! unit.agent.commit && unit.squad.forall(_.retreatEligible(unit.id)) && ! standGroundNow && ! overwhelmingLine && ! Tactic.Squads.Decisions.RetreatVerdict.suppressUmsOpening(With.umsMode, With.frame) && ReengageLatch.shouldHoldRetreat(
      combat.techniqueIs(Fallback, Flee, Excuse),
      unit.matchups.pixelsEntangled * Maff.inv32,
      ! Tactic.Squads.Decisions.RetreatVerdict.heldArmy(With.frame),
      unit.confidence11))
    val verdictRetreat = Tactic.Squads.Decisions.RetreatVerdict.heldArmy(With.frame) && ! overwhelmingLine &&
      // Corsairs never read the verdict (owner order, Steamhammer flap):
      // only their own flee owns their feet. Their own latch below keeps
      // working - fleeing is dodging, withdrawing is marching home.
      ! Protoss.Corsair(unit) &&
      // Slowlot press (owner order, DragZeal): a pressing dragoon never
      // sees the army retreat - same kernel the march arm reads, so
      // both arms release the hull together.
      ! NoRetreat.dragoonPressesSlowlot(unit)
    // Retreat regroup (owner order, BetaStar f16561): retreating
    // past eight tiles of the squad medoid, the hull walks the
    // center first (rear hulls forward, front hulls in) - the
    // ladder stands every flee down and the march owns the feet
    // until inside the band. A pack must exist to regroup to.
    val regroupNow = {
      val retreating = verdictRetreat || latchRetreat
      val packSize = unit.squad.map(s => s.units.count(u => u.alive && u.unitClass.isWarrior)).getOrElse(0)
      val medoidDistTiles = unit.squad.map(s =>
        unit.pixelDistanceCenter(Tactic.Squads.Decisions.PackCohesion.rallyAnchor(s, unit)) * Maff.inv32)
        .getOrElse(0.0)
      Tactic.Squads.Decisions.PackCohesion.hasPack(packSize) &&
        Tactic.Squads.Decisions.PackCohesion.retreatRegroups(retreating, medoidDistTiles)
    }
    // Templar storm stand: a loaded hull walks into cast range instead
    // of retreating out of it - the cast itself already fired first in
    // the chain, so holding here only keeps it in reach for the next
    // volley. Gated on siege, not race: walking Zerg or unsieged
    // Terran down is allowed danger, walking into siege shells is not
    // (the cast itself still vetoes tank-covered boxes).
    val stormHold = StormStand.shouldHold(
      Protoss.HighTemplar(unit),
      With.enemies.exists(_.isZerg),
      PsionicStorm.canCast(unit),
      Maff.minBy(unit.matchups.enemies.view.filter(_.alive))(_.pixelDistanceEdge(unit))
        .map(unit.pixelDistanceEdge(_) * Maff.inv32)
        .getOrElse(Double.PositiveInfinity),
      unit.squad.exists(_.fightConsensus),
      With.units.enemy.exists(e =>
        e.alive && e.likelyStillThere && Terran.SiegeTankSieged(e)))
    combat.technique = Kernels.TechniqueLadder.decide(
      canMove = unit.canMove,
      latchRetreat = latchRetreat,
      verdictRetreat = verdictRetreat,
      standGroundNow = standGroundNow,
      tankLeave = Tactic.Squads.Decisions.TankVerdict.held(unit.id).contains(Tactic.Squads.Decisions.TankVerdict.Leave),
      shouldFight = unit.agent.shouldFight,
      hasTarget = combat.target.isDefined,
      safePassage = safePassage,
      targetInRange = combat.target.exists(unit.inRangeToAttack),
      stormHold = stormHold,
      canFlee = unit.squadIntent.canFlee,
      retreatPermitted = retreatPermitted,
      visibleContact = visibleContactNow,
      atRetreatGoal = atRetreatGoalNow,
      regroupToMedoid = regroupNow)
    // Split tripwire (observability only, never doctrine): a Flee the
    // held verdict would not order belongs to the latch or to the bare
    // permission - the kernel names exactly that leg, or nothing, so the
    // numbers never lie about the merge. The verdict leg reads heldArmy
    // itself, so it never splits.
    Debugging.RetreatSplit.attribute(
      combat.techniqueIs(Flee),
      Tactic.Squads.Decisions.RetreatVerdict.heldArmy(With.frame),
      latchRetreat,
      retreatPermitted).foreach {
      case Debugging.RetreatSplit.LatchLeg      => Debugging.RetreatSplit.bumpLatch(unit.id, unit.unitClass.toString, With.frame)
      case Debugging.RetreatSplit.PermissionLeg => Debugging.RetreatSplit.bumpPermission(unit.id, unit.unitClass.toString, With.frame)
    }
  }

  /**
   * Dodge discipline: close to our own main a nearly-ready gun holds
   * instead of shuffling - same gate as the execution below, so the
   * label and the move can never disagree. One home (DodgeGate), never
   * two copies of the same read.
   */
  private def shouldDodge: Boolean = DodgeGate.shouldDodge(unit)

  /**
   * Standing-ground lock (one read per frame, set above): while any
   * never-retreat rule fires the unit holds instead of withdrawing.
   * A `var`, not a `def`: the verdict geography walks the ground path
   * (HomeStand), so every transition below reads the memoized frame
   * value instead of re-walking it.
   */
  private var standGroundNow: Boolean = false

  private[Decisioning] def applyTransitions(): Unit = {
    combat.transition(Aim,       ! unit.canMove)
    combat.transition(Dodge,     unit.agent.receivedPushPriority() >= TrafficPriorities.Dodge && shouldDodge)
    // Abuse never pokes out of a retreat: Fallback already shoots while
    // leaving and the rearguard covers through AlwaysAttack, so the poke
    // dance would only flap against the Flee it just left. Abuse needs
    // something hittable: approaching ghosts with attack-move is the
    // blob charge, not a poke - the duel dresses the line instead.
    combat.transition(Abuse,     unit.unitClass.abuseAllowed && ! roaming(unit) && unit.matchups.targetsInRange.nonEmpty && unit.agent.receivedPushPriority() == TrafficPriorities.Freedom && unit.matchups.targetNearest.exists(combat.canAbuse) && (combat.hasSpacetimeToPoke || combat.allThreatsAbusable) && ! combat.shouldRetreat && combat.framesUntilShot < unit.cooldownMaxAirGround)
    combat.transition(SuperKite, unit.isAny(Terran.Wraith, Zerg.Mutalisk))
    combat.transition(Scavenge,  outmatchedPrey)
    combat.transition(Fallback,  ! standGroundNow && unit.isAny(Terran.SiegeTankUnsieged, Terran.Goliath, Protoss.Reaver) && ! unit.airborne)
    // Unit-owned claims (the predicates live with their units; the order
    // lives here because the technique state machine constrains it).
    combat.transition(Fallback,  ! standGroundNow && Micro.Actions.Protoss.Dragoon.DragoonFallback.facesRush(
      Protoss.Dragoon(unit),
      unit.agent.receivedPushPriority(),
      unit.matchups.targetNearest.exists(unit.inRangeToAttack),
      unit.matchups.threatsInFrames(unit.unitClass.framesToPotshot + 9).forall(_.isAny(Terran.Vulture, IsSpeedlot, Zerg.Zergling)),
      unit.matchups.threatsInFrames(unit.unitClass.framesToPotshot + 9).exists(_.unitClass.ranged)))
    combat.transition(Fallback,  ! standGroundNow && Micro.Actions.Protoss.Zealot.ZealotFallback.outnumberedBySpeedlings(
      unit.isAny(Protoss.Archon, Protoss.Zealot),
      unit.matchups.targetsInRange.exists(IsSpeedling)))
  }

  private def outmatchedPrey: Boolean = (
    combat.target.exists(_.matchups.framesToLive > unit.matchups.framesToLive)
      && unit.matchups.threatDeepest.exists(t => unit.canAttack(t) && unit.pixelRangeAgainst(t) >= t.pixelRangeAgainst(unit))
      && unit.totalHealth * 2.0 <= combat.group.meanAttackerHealth
      && unit.totalHealth * 3.0 <= unit.matchups.threatsInPixels(96).map(_.damageOnNextHitAgainst(unit)).sum
  )

  private[Decisioning] def syncConsensus(): Unit = {
    // The skirmish verdict owns shouldFight: FightOrFlee runs before Fight
    // in Idle, so it already spoke this frame and the technique must not
    // talk over it - that overwrite is exactly the verdict flap the audit
    // measures. A retreat technique still walks the safety destination;
    // it only lost the right to flip the vote.
    if (combat.shouldRetreat) {
      unit.agent.decision.set(unit.agent.safety)
    }
  }
}
