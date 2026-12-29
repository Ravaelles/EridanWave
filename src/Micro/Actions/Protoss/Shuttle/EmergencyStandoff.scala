package Micro.Actions.Protoss.Shuttle

import Mathematics.Points.Pixel
import Mathematics.WoundMargin
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Wound-scaled emergency standoff (owner order 2026-12-29): a
 * wounded shuttle/reaver pair boards and drops at a greater
 * distance from the nearest enemy than a healthy pair - up to
 * five extra tiles at death's door. ONE home for the value so
 * pickup staging, dropoff goals and hop targets cannot drift
 * apart per caller: every consumer reads pairBonusTiles (the
 * worse wound of the two hulls drives the berth).
 */
object EmergencyStandoff {

  /** Maximum wound bonus, in tiles: a fully healthy pair adds 0. */
  val maxBonusTiles: Double = 5.0

  /** Wound bonus curve (pure numbers for the suite): linear in the
    * wound fraction, 0 at whole hull, maxBonusTiles at death. */
  def bonusTiles(wound01: Double): Double =
    WoundMargin(0.0, maxBonusTiles).tiles(wound01)

  /** Pair bonus (game read over the pure curve): the worse wound
    * of the two hulls drives the berth. */
  def pairBonusTiles(a: FriendlyUnitInfo, b: FriendlyUnitInfo): Double =
    bonusTiles(math.max(a.woundPercent(), b.woundPercent()))

  /** Staging point (pure pixels for the suite): from the passenger,
    * away from the nearest enemy, by base staging plus the wound
    * bonus - the shuttle hovers there and the passenger walks out
    * of danger to board it. */
  val stagingBaseTiles: Double = 2.0

  def stagingPixel(passenger: Pixel, nearestEnemy: Pixel, bonusTiles: Double): Pixel =
    passenger.project(nearestEnemy, -((stagingBaseTiles + bonusTiles) * 32.0))

  /** Dropoff shift (pure pixels for the suite): the goal pushed
    * away from the nearest enemy by the wound bonus. */
  def shiftedGoal(goal: Pixel, nearestEnemy: Pixel, bonusTiles: Double): Pixel =
    goal.project(nearestEnemy, -(bonusTiles * 32.0))
}
