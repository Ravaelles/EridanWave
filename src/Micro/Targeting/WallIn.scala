package Micro.Targeting

import Mathematics.Points.Pixel
import Micro.Actions.{BehaviorContract, UnitControl}
import Micro.Agency.Commander
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

/**
 * Wall-in wrapper (owner order): THE one entry for breaking a
 * walled natural, delegating per race - the claimed-frame caller
 * (Agent.execute's pre-gate, below tryDodge - NOT a TopPriority
 * dispatch slot; the contract predicates are port-parity docs,
 * see BehaviorContract) enters here, never PvPWallIn
 * directly. The PvP mission's zone gate lives
 * inside PvPWallIn.check (zoneOpen: enemy Protoss, a known
 * completed cannon, inside fifteen edge tiles of a cannon -
 * kite legs keep their own deep-only gate; owner order
 * 2027-01-01) - outside it no wall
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

  /** Shared wall step-off destination (pure pixels): step away from
    * the reference hull to `targetEdgeTiles` (never less than one
    * full kite tile, PvPWallIn.stepOutDelta) - the shape both wall
    * missions use for their stand-floor step-out. */
  def stepOffPixel(unit: FriendlyUnitInfo, ref: UnitInfo, edgeNowTiles: Double, targetEdgeTiles: Double): Pixel =
    ref.pixel.project(unit.pixel,
      unit.pixelDistanceCenter(ref.pixel) + PvPWallIn.stepOutDelta(edgeNowTiles, targetEdgeTiles) * 32.0).walkablePixel

  /** Shared attacked step-back destination (pure pixels): a full kite
    * tile past the reference center - both missions' survival floor. */
  def stepBackPixel(unit: FriendlyUnitInfo, ref: UnitInfo): Pixel =
    ref.pixel.project(unit.pixel,
      unit.pixelDistanceCenter(ref.pixel) + PvPWallIn.attackedStepBackTiles * 32.0).walkablePixel

  /** Shared wall creep step (pure pixels): `stepTiles` from the hull on
    * the bearing to the foe. */
  def stepTowardPixel(unit: FriendlyUnitInfo, foe: UnitInfo, stepTiles: Double): Pixel =
    unit.pixel.project(foe.pixel, stepTiles * 32.0).walkablePixel

  /** Shared wall attack claim: designation plus the concrete act leg. */
  def claimAttack(unit: FriendlyUnitInfo, target: UnitInfo, label: String): Boolean = {
    unit.agent.toAttack = Some(target)
    unit.agent.toAttackSource = "wall-in"
    unit.agent.act(label)
    Commander.attack(unit, target)
    true
  }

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
