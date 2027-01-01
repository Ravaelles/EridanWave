package Micro.Actions.Combat.Tactics

import Debugging.Visualizations.Forces
import Micro.Actions.Action
import Micro.Agency.{Commander, UnitBehavior}
import Micro.Coordination.Pathing.MicroPathing
import Micro.Heuristics.Potential
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Zealot hit-and-run vs zerglings (owner order 2026-12-30,
 * superseding the parity version: third breakage of this leg -
 * Steamhammer trace GAME_8000F733 unit 138 WalkToSlot/
 * Engage/Chase/Retreat flicker, killed one ling at f6174, died
 * f6190 never kiting). WHY it kept breaking: three gates in
 * series, each added for a different incident - the dispatch
 * sat BEHIND the Walk leg (Walk frames never evaluated it),
 * the parity count term (speedlings >= 3 AND >= 2x friendly
 * melee) almost never held in real skirmishes, and the
 * wound>=4/cooldown>=8 thresholds narrowed the window further.
 * Owner spec now: cooldown >= 7 AND shieldWound > 0 against
 * Zerg melee in range steps off - numbers do not matter, the
 * step-off IS the trade cycle (swing, step, swing). Wired in
 * Combat ahead of the Walk leg (and Brawl/Retreat): a step-off
 * frame owns the hull outright, re-engagement next cycle when
 * blades are ready.
 */
object ZealotKiteAway extends Action with UnitBehavior {

  /** Shield-wound floor for stepping off (owner order
    * 2026-12-30): any shield damage at all (wound >= 1) earns
    * the step-off; untouched zealots keep trading. */
  val minShieldWound: Int = 1

  /** Cooldown floor for stepping off (owner order 2026-12-30):
    * with fewer than seven frames left the swing lands sooner
    * than the step-off pays, so the hull stays in the trade. */
  val minCooldownLeft: Int = 7

  /** Kite-away kernel (pure flags for the suite): zealot,
    * shieldWound past the floor, cooldown past the floor, and
    * a Zerg melee enemy in weapon range. */
  def zealotKiteAwayApplies(isZealot: Boolean, shieldWound: Int, cooldownLeft: Int,
                            zergMeleeInRange: Boolean, enemyOutruns: Boolean = false): Boolean =
    isZealot && shieldWound >= minShieldWound && cooldownLeft >= minCooldownLeft && zergMeleeInRange && ! enemyOutruns

  override def allowed(unit: FriendlyUnitInfo): Boolean =
    Protoss.Zealot(unit) && zealotKiteAwayApplies(
      isZealot = true,
      shieldWound = unit.shieldWound,
      cooldownLeft = unit.cooldownLeft,
      // Victim-class split (review fix): only ground Zerg melee
      // that can actually hit this zealot counts - Drones
      // (workers) and flyers never trigger the step-off.
      zergMeleeInRange = unit.matchups.targetsInRange.exists(t =>
        t.unitClass.isZerg && t.unitClass.melee && ! t.flying && ! t.unitClass.isWorker && t.canAttack(unit)),
      // Outrun stand-down (UMS basics 2027-01-01): a step-off
      // against a strictly faster ling never breaks contact -
      // unupgraded zealots donated every re-approach and died
      // unswung (2Zeal_v_LingUp k0/l2). Equal speed (ladder
      // speed zealots) keeps the step-off trade cycle.
      enemyOutruns = unit.matchups.targetsInRange.exists(t =>
        t.unitClass.isZerg && t.unitClass.melee && ! t.flying && ! t.unitClass.isWorker && t.canAttack(unit) &&
          t.topSpeed > unit.topSpeed))

  override def perform(unit: FriendlyUnitInfo): Unit = {
    // Step off the pack: hard threat avoidance seeds the
    // force-sum waypoint (the Slowlot kite's own chain - simple
    // safety waypoint, tile-path, then forces), a short break
    // from the pack, NOT the full Retreat plan. The hub
    // re-engages next cycle when the blades are ready.
    unit.agent.forces.put(Forces.threat, Potential.hardAvoidThreatRange(unit, 320))
    unit.agent.act("KiteAway")
    val force = unit.agent.forces.sum.radians
    lazy val waypointSimple = MicroPathing.getWaypointInDirection(unit, force, requireSafety = true)
    lazy val waypointPath   = MicroPathing.getWaypointAlongTilePath(unit,
      MicroPathing.getThreatAwarePath(unit, preferHome = false)).map(_.add(unit.pixel.offsetFromTileCenter))
    lazy val waypointForces = Seq(true, false).view
      .map(safety => MicroPathing.getWaypointInDirection(unit, force, requireSafety = safety))
      .find(_.nonEmpty).flatten
    waypointSimple.orElse(waypointPath).orElse(waypointForces).foreach(p => {
      unit.agent.decision.set(p)
      Commander.move(unit)
    })
  }
}
