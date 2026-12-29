package Micro.Actions.Combat.Tactics

import Debugging.Visualizations.Forces
import Micro.Actions.Action
import Micro.Actions.Combat.Maneuvering.Retreat
import Micro.Agency.UnitBehavior
import Micro.Heuristics.Potential
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Zealot hit-and-run vs zerglings (owner order 2026-12-29,
 * Steamhammer PvZ trace GAME_D9280E88 f3925-4063: zealot #137
 * Push/FormUp into >=4 lings, Brawl-traded at f3969, Retreat
 * f4049, died f4063 - standing in the melee through its weapon
 * cooldown donated the hits). A hurt zealot whose blades are
 * still down (cooldownLeft >= 8) steps off the ling pack toward
 * safety instead of trading; when the cycle is ready the hub
 * re-engages through Brawl/engage as before. Wired in Combat's
 * Fight hub immediately before Brawl (the leg Brawl would
 * otherwise own), so the kite preempts the trade, never the
 * retreat above it. Scope is victim-keyed (zerglings only -
 * the parity-vs-upgraded-lings stand order still owns equal
 * fights through zealotFallbackApplies; see the smoke/basics
 * watch on this leg).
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

  /** Kite-away kernel (pure numbers/flags for the suite). */
  def zealotKiteAwayApplies(isZealot: Boolean, shieldWound: Int, cooldownLeft: Int, hasLingThreat: Boolean): Boolean =
    isZealot && hasLingThreat && shieldWound >= minShieldWound && cooldownLeft >= minCooldownLeft

  override def allowed(unit: FriendlyUnitInfo): Boolean =
    Protoss.Zealot(unit) && zealotKiteAwayApplies(
      isZealot = true,
      shieldWound = unit.shieldWound,
      cooldownLeft = unit.cooldownLeft,
      hasLingThreat = unit.matchups.threatsInPixels(64).exists(Zerg.Zergling(_)))

  override def perform(unit: FriendlyUnitInfo): Unit = {
    // Step off the pack: hard threat avoidance seeds the shared
    // Retreat back (same force-sum waypoint family the dragoon
    // kite rides), so the step breaks toward safety instead of
    // sideways into more lings. The hub re-engages next cycle.
    unit.agent.forces.put(Forces.threat, Potential.hardAvoidThreatRange(unit, 320))
    unit.agent.act("KiteAway")
    Retreat(unit)
  }
}
