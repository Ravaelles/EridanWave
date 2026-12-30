package Micro.Targeting

import Micro.Actions.{BehaviorContract, UnitControl}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Wall-in wrapper (owner order): THE one entry for breaking a
 * walled natural, delegating per race - the claimed-frame caller
 * (Agent.execute's pre-gate, below tryDodge - NOT a TopPriority
 * dispatch slot; the contract predicates are port-parity docs,
 * see BehaviorContract) enters here, never PvPWallIn
 * directly. The PvP mission's zone gate lives
 * inside PvPWallIn.check (zoneOpen: enemy Protoss, a known
 * completed cannon, past fifty ground tiles from our main,
 * inside fifteen edge tiles of a cannon) - outside it no wall
 * leg executes at all. A claimed frame there is a hard claim,
 * run from the pre-gate above every retreat. PvT walls run
 * the PvTWallIn mission the same way (owner order 2026-12-30:
 * the dedicated dragoon approach, renamed from TerranWallBreak
 * and re-gated on the wall definition itself); the
 * designation-layer breach (BreakTerranWallIn issues its own
 * orders and claims nothing here) stays the fallback outside
 * the mission zone.
 */
object WallIn extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  def act(unit: FriendlyUnitInfo): UnitControl = {
    // Readiness gate (review fix): Action.act and tryDodge skip
    // unready frames; claimed-frame Commander writes and latch
    // votes here must not fire before the hull can take orders.
    if ( ! unit.ready) return UnitControl.Declined

    if (PvPWallIn.check(unit)) return UnitControl.Claimed

    // PvT wall mission (owner order 2026-12-30): the verdict-model
    // breach claims the frame like the PvP mission - the
    // designation-layer breach below stays the fallback outside
    // its zone.
    if (PvTWallIn.check(unit)) return UnitControl.Claimed

    // Calm-decline ownership (review fix): a latched PvT
    // dragoon in-zone whose calm rule declined hands the frame
    // to Combat - the designation fallback below has no calm
    // term and would re-designate the sealed wall piece,
    // negating the decline. Out-of-zone hulls still reach it.
    if (PvTWallIn.latchedFor(unit)) return UnitControl.Declined

    BreakTerranWallIn.run(unit)

    UnitControl.Declined
  }
}
