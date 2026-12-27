package Micro.Actions.Combat.Maneuvering

import Mathematics.Maff
import Micro.Actions.Combat.Decisionmaking.{Combat, Techniques}
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import ProxyBwapi.UnitTracking.AliveEnemyTargets

/**
 * Always-attack victims in reach (ported from f/step-a
 * TopPriorityStage): a grounded warrior shoots the targets that
 * must die first, regardless of anything else the unit is doing -
 * even retreating. Cases, in claim order:
 *
 * 1. Dragoon vs closer (owner order 2026-12-27): a dragoon whose
 *    gun is essentially ready shoots a closing vulture NOW,
 *    instead of waiting for the Fallback potshot's
 *    ready-for-attack-order window, which a fast edge-of-range
 *    vulture slips between volleys (Hao Pan traces). Narrow by
 *    construction: dragoons only, near-ready gun only. Kernel:
 *    HoldToShoot.shouldPotshotVulture. The v2 generalization
 *    (ERIDANWAVE_HOLD_TO_SHOOT_V2) widens the victim set to any
 *    aligned ground warrior closer (zealot, ling, vulture,
 *    dragoon) via shouldPotshotCloser - same reach+bonus test,
 *    alignment in place of the vulture facing boolean.
 * 2. The prey ladder (CrucialAirSnipe): Scourge, Carrier, Science
 *    Vessel, Battlecruiser, Wraith, detected Observer, Reaver,
 *    Dark Templar, High Templar - each half walks its victim down
 *    inside the chase margin.
 *
 * The shot only fires when the duel will not run this frame
 * (retreating Fallback/Flee/Excuse, or any non-Fight technique):
 * an advancing Fight duel owns its frame and kites on cooldown,
 * so a standing shot here would pin it in place and starve the
 * kite. Candidates come from the AliveEnemyTargets registry -
 * invisible, chaff and doom-passed hulls are never picked.
 */
object AlwaysAttackInRange {

  private final case class Prey(matches: UnitInfo => Boolean, kind: CrucialAirSnipe.VictimKind)

  private val zergAir: Seq[Prey] = Seq(
    Prey(Zerg.Scourge, CrucialAirSnipe.Scourge))

  private val terranAir: Seq[Prey] = Seq(
    Prey(Terran.ScienceVessel, CrucialAirSnipe.Vessel),
    Prey(Terran.Battlecruiser, CrucialAirSnipe.Battlecruiser),
    Prey(Terran.Wraith, CrucialAirSnipe.Wraith))

  private val protossAir: Seq[Prey] = Seq(
    Prey(Protoss.Carrier, CrucialAirSnipe.Carrier),
    Prey(o => Protoss.Observer(o) && ! o.effectivelyCloaked, CrucialAirSnipe.Observer))

  private val protossGround: Seq[Prey] = Seq(
    Prey(Protoss.Reaver, CrucialAirSnipe.Reaver),
    Prey(Protoss.DarkTemplar, CrucialAirSnipe.DarkTemplar),
    Prey(Protoss.HighTemplar, CrucialAirSnipe.HighTemplar))

  private val allPrey: Seq[Prey] = zergAir ++ terranAir ++ protossAir ++ protossGround

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! appliesToUnit(unit)) return false

    // Cheap species gate first: matchups.targets rebuilds per
    // access, so only pay it when a prey kind (or a dragoon's
    // vulture) exists anywhere relevant.
    if ( ! anyPreyPresent(unit)) return false

    val hits = hitsOf(unit)
    if (hits.isEmpty) return false

    // Ladder first (review fix): a suicidal Scourge outranks the
    // closer potshot - the closer case only spends frames the
    // ladder declined (no prey pick, or the duel owns Fight).
    preyLadder(unit, hits) || dragoonVsCloser(unit, hits)
  }

  private def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.unitClass.isWarrior

  private def anyPreyPresent(unit: FriendlyUnitInfo): Boolean =
    unit.matchups.enemies.exists(e => e.alive &&
      (allPrey.exists(_.matches(e)) ||
        (Protoss.Dragoon(unit) && Terran.Vulture(e)) ||
        (Protoss.Dragoon(unit) && Combat.holdToShootV2Enabled && ! e.flying && e.unitClass.isWarrior)))

  private def hitsOf(unit: FriendlyUnitInfo): Seq[UnitInfo] =
    unit.matchups.targets.view.filter(t => AliveEnemyTargets.isValidTargetFor(unit, t)).toSeq

  /** technique is last frame's verdict (Combat.perform runs after
    * this leg); the duel owns Fight frames, every other technique fires. */
  private def duelWillNotRun(unit: FriendlyUnitInfo): Boolean =
    unit.agent.combat.technique != Techniques.Fight

  /** Case 1: dragoon vs vulture (see object doc). The kernel
    * gates on live gap/reach/cooldown/facing with its reach+bonus
    * reach test - the bonus IS the point (owner order
    * 2026-12-27): a retreating dragoon has no reach on a vulture
    * closing from behind/side, and by the time it steps inside
    * guns it fires once and leaves. Attack-ordering at
    * reach+1.5 tiles (foe facing us, gun nearly ready) turns and
    * stops the hull BEFORE entry, so the volley lands on arrival
    * instead of donating the shot window. Commander.attack's own
    * ready-for-order projection decides fire-vs-close inside. */
  private def dragoonVsCloser(unit: FriendlyUnitInfo, hits: Seq[UnitInfo]): Boolean = {
    if ( ! Protoss.Dragoon(unit) || ! duelWillNotRun(unit)) return false

    def isVulturePotshot(t: UnitInfo): Boolean =
      Terran.Vulture(t) && HoldToShoot.shouldPotshotVulture(
        distPx = unit.pixelDistanceEdge(t),
        ownRangePx = unit.pixelRangeAgainst(t),
        cooldownLeft = unit.cooldownLeft,
        foeFacingUs = t.speedApproaching(unit) > 0)

    // V2 generalization: any aligned ground warrior closer draws
    // the same reach+bonus shot (kernel alignment gate replaces
    // the facing boolean; buildings and workers never qualify).
    def isCloserPotshot(t: UnitInfo): Boolean =
      Combat.holdToShootV2Enabled && ! t.flying && t.unitClass.isWarrior && t.canAttack(unit) &&
        HoldToShoot.shouldPotshotCloser(
          distPx = unit.pixelDistanceEdge(t),
          ownRangePx = unit.pixelRangeAgainst(t),
          cooldownLeft = unit.cooldownLeft,
          enemyApproachPxPerFrame = t.speedApproaching(unit.pixel),
          enemySpeedPxPerFrame = t.speed)

    val candidates = hits.filter(t => isVulturePotshot(t) || isCloserPotshot(t))
    NearestShot.pick(candidates, (t: UnitInfo) => unit.pixelDistanceEdge(t)).exists { pick: UnitInfo =>
      // Register like the ladder does (review fix): NearestShot.take
      // alone leaves a stale agent.toAttack for Combat's next frame
      // when the hull is already attack-ordered onto the vulture.
      unit.agent.toAttack = Some(pick)
      NearestShot.take(unit, "AlwaysAttack", Seq(pick))
    }
  }

  /** Case 2: the prey ladder. */
  private def preyLadder(unit: FriendlyUnitInfo, hits: Seq[UnitInfo]): Boolean = {
    val pairs = airVictims(unit, hits) ++ groundVictims(unit, hits)
    val victims = duelFilteredVictims(unit, pairs)
    if (victims.isEmpty) return false

    val marks = pairs.collect { case (t, kind) if victims.contains(t) => CrucialAirSnipe.Mark(
      distTiles = unit.pixelDistanceEdge(t) * Maff.inv32,
      kind = kind,
      totalHealth = t.totalHealth) }
    val pick = CrucialAirSnipe.pick(marks.toSeq)
    if ( ! duelWillNotRun(unit)) return false

    pick.foreach(i => {
      unit.agent.toAttack = Some(victims(i))
      NearestShot.take(unit, "AlwaysAttack", Seq(victims(i)))
    })
    true
  }

  private def airVictims(unit: FriendlyUnitInfo, hits: Seq[UnitInfo]): Seq[(UnitInfo, CrucialAirSnipe.VictimKind)] = {
    if ( ! unit.unitClass.attacksAir) return Seq.empty

    val rows =
      (if (hits.exists(_.unitClass.isZerg)) zergAir else Seq.empty[Prey]) ++
        (if (hits.exists(_.unitClass.isTerran)) terranAir else Seq.empty[Prey]) ++
        (if (hits.exists(_.unitClass.isProtoss)) protossAir else Seq.empty[Prey])
    victimsOf(unit, rows, hits, flying = true)
  }

  private def groundVictims(unit: FriendlyUnitInfo, hits: Seq[UnitInfo]): Seq[(UnitInfo, CrucialAirSnipe.VictimKind)] = {
    if ( ! unit.unitClass.attacksGround || ! hits.exists(_.unitClass.isProtoss)) Seq.empty
    else victimsOf(unit, protossGround, hits, flying = false)
  }

  /** Dark Templars duel on terms (see CrucialAirSnipe.duelsDarkTemplar). */
  private def duelFilteredVictims(unit: FriendlyUnitInfo, pairs: Seq[(UnitInfo, CrucialAirSnipe.VictimKind)]): Vector[UnitInfo] =
    pairs
      .filterNot { case (t, _) => Protoss.DarkTemplar(t) && ! CrucialAirSnipe.duelsDarkTemplar(
        unit.cooldownLeft,
        unit.unitClass.melee,
        unit.pixelDistanceEdge(t) * Maff.inv32) }
      .map { case (t, _) => t }.toVector

  private def victimsOf(
    unit: FriendlyUnitInfo,
    rows: Seq[Prey],
    hits: Seq[UnitInfo],
    flying: Boolean): Seq[(UnitInfo, CrucialAirSnipe.VictimKind)] =
    rows.flatMap(row =>
      hits.view.filter(t => t.flying == flying && row.matches(t) && CrucialAirSnipe.inSnipeReach(
        row.kind,
        unit.inRangeToAttack(t),
        unit.canAttackWithBonus(CrucialAirSnipe.chaseMarginTiles, t),
        t.speedApproaching(unit) > 0)).map(t => (t, row.kind))).toSeq
}
