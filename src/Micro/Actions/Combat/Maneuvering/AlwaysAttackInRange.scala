package Micro.Actions.Combat.Maneuvering

import Mathematics.Maff
import Micro.Actions.Combat.Decisionmaking.Techniques
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import ProxyBwapi.UnitTracking.AliveEnemyTargets

/**
 * Always-attack victims in reach (ported from f/step-a TopPriorityStage):
 * a grounded warrior shoots the targets that must die first, regardless
 * of anything else the unit is doing - even retreating. Air victims need
 * anti-air guns, ground victims anti-ground; each half walks its victim
 * down inside the chase margin (CrucialAirSnipe). The shot only fires
 * when the duel will not run this frame (retreating Fallback/Flee/
 * Excuse, or any non-Fight technique): an advancing Fight duel owns
 * its frame and kites on cooldown, so a standing shot here would pin
 * it in place and starve the kite. Candidates come from the
 * AliveEnemyTargets registry - invisible, chaff and doom-passed
 * hulls are never picked.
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

  // Ground harassers that must eat the shot in reach even mid-retreat
  // (review fix 2026-12-27, Hao Pan trace: retreating dragoons never
  // fired at in-range vultures - Vulture was simply not prey, and
  // Fallback potshots only lottery-fired occasionally).
  private val terranGround: Seq[Prey] = Seq(
    Prey(Terran.Vulture, CrucialAirSnipe.Vulture))

  private val allPrey: Seq[Prey] = zergAir ++ terranAir ++ protossAir ++ protossGround ++ terranGround

  def run(unit: FriendlyUnitInfo): Boolean = {
    if (unit.flying) return false
    if ( ! unit.unitClass.isWarrior) return false

    // Cheap species gate first: matchups.targets rebuilds per access,
    // so only pay it when a prey kind exists anywhere relevant.
    if ( ! unit.matchups.enemies.exists(e => e.alive && allPrey.exists(_.matches(e)))) return false

    val hits = unit.matchups.targets.view.filter(t => AliveEnemyTargets.isValidTargetFor(unit, t)).toSeq
    if (hits.isEmpty) return false

    val zergShown    = hits.exists(_.unitClass.isZerg)
    val terranShown  = hits.exists(_.unitClass.isTerran)
    val protossShown = hits.exists(_.unitClass.isProtoss)

    val air: Seq[(UnitInfo, CrucialAirSnipe.VictimKind)] =
      if ( ! unit.unitClass.attacksAir) Seq.empty
      else victimsOf(unit,
        (if (zergShown) zergAir else Seq.empty) ++
          (if (terranShown) terranAir else Seq.empty) ++
          (if (protossShown) protossAir else Seq.empty),
        hits,
        flying = true)
    val ground: Seq[(UnitInfo, CrucialAirSnipe.VictimKind)] =
      if ( ! unit.unitClass.attacksGround) Seq.empty
      else victimsOf(unit,
        (if (protossShown) protossGround else Seq.empty) ++
          (if (terranShown) terranGround else Seq.empty),
        hits, flying = false)
    val victims = (air ++ ground)
      .filterNot { case (t, _) => Protoss.DarkTemplar(t) && ! CrucialAirSnipe.duelsDarkTemplar(
        unit.cooldownLeft,
        unit.unitClass.melee,
        unit.pixelDistanceEdge(t) * Maff.inv32) }
      .map { case (t, _) => t }.toVector
    if (victims.isEmpty) return false

    val marks = (air ++ ground).collect { case (t, kind) if victims.contains(t) => CrucialAirSnipe.Mark(
      distTiles = unit.pixelDistanceEdge(t) * Maff.inv32,
      kind = kind,
      totalHealth = t.totalHealth) }
    val pick = CrucialAirSnipe.pick(marks.toSeq)

    // technique is last frame's verdict (Combat.perform runs after
    // this leg); the duel owns Fight frames, every other technique fires.
    if (unit.agent.combat.technique != Techniques.Fight) {
      pick.foreach(i => {
        unit.agent.toAttack = Some(victims(i))
        NearestShot.take(unit, "AlwaysAttack", Seq(victims(i)))
      })
      true
    } else false
  }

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
