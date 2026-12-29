package Micro.Actions.Combat.Tactics

import Debugging.Visualizations.Forces
import Micro.Actions.Action
import Micro.Actions.Combat.Decisionmaking.{Combat, FightOrFlee}
import Micro.Agency.{Commander, UnitBehavior}
import Micro.Coordination.Pathing.MicroPathing
import Micro.Heuristics.Potential
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.UnitFilters.IsSpeedling

/**
 * Zealot hit-and-run vs zerglings (owner order 2026-12-29,
 * Steamhammer PvZ trace GAME_D9280E88 f3925-4063: zealot #137
 * Push/FormUp into >=4 lings, Brawl-traded at f3969, Retreat
 * f4049, died f4063 - standing in the melee through its weapon
 * cooldown donated the hits). A hurt zealot whose blades are
 * still down (cooldownLeft >= 8) steps OFF the ling pack -
 * a short threat-force waypoint, NOT the full Retreat plan
 * (review fix 2026-12-29: run-home/choke-clamp mid-cycle
 * donated the re-engagement) - and re-engages when the cycle
 * is ready. Parity-gated through the shipped
 * zealotFallbackApplies count term (speedlings in range >=3
 * and >=2x friendly melee): at equal numbers the zealots
 * stand and trade (UMS 2Zeal_v_LingUp precedent), the kite
 * only fires outnumbered. Wired in Combat's Fight hub ahead
 * of the shouldRetreat leg and Brawl: in the swarm case the
 * Fallback/Retreat legs own the frame first otherwise, and
 * the kite preempts engage() entirely for its frames (by
 * design - the step-off IS the frame's order).
 */
object ZealotKiteAway extends Action with UnitBehavior {

  /** Shield-wound floor for stepping off (owner order
    * 2026-12-29): untouched or barely grazed zealots keep
    * trading - the step-off only earns its donated contact
    * once the hull is actually taking damage. */
  val minShieldWound: Int = 4

  /** Cooldown floor for stepping off: with fewer frames left
    * the swing lands sooner than the step-off pays, so the
    * hull stays in the trade. */
  val minCooldownLeft: Int = 8

  /** Kite-away kernel (pure numbers for the suite): the
    * wound/cooldown terms plus the shipped parity term -
    * Combat.zealotFallbackApplies over the same inputs the
    * Fallback transition feeds it (review fix: the old
    * boolean hasLingThreat fired on a single ling, contra
    * the parity stand order). */
  def zealotKiteAwayApplies(isZealot: Boolean, shieldWound: Int, cooldownLeft: Int,
                            speedlingsInRange: Int, friendlyMelee: Int): Boolean =
    isZealot && shieldWound >= minShieldWound && cooldownLeft >= minCooldownLeft &&
      Combat.zealotFallbackApplies(speedlingsInRange, friendlyMelee)

  override def allowed(unit: FriendlyUnitInfo): Boolean =
    Protoss.Zealot(unit) && zealotKiteAwayApplies(
      isZealot = true,
      shieldWound = unit.shieldWound,
      cooldownLeft = unit.cooldownLeft,
      speedlingsInRange = unit.matchups.targetsInRange.count(IsSpeedling),
      friendlyMelee = FightOrFlee.friendlyMeleeCount(unit))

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
