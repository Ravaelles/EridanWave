package Gameplans.All

/**
 * Per-base cannon floor (owner order, pure minerals for the
 * suite): every base holds at least two Photon Cannons, and a
 * rich bank - a thousand minerals or more - raises every base
 * to three. With six thousand banked no expansion stood
 * cannonless; the floor is unconditional (any matchup, any
 * opening), the bank only raises it.
 */
object BaseCannonFloor {

  /** Cannons per base, always. */
  val floorCannons: Int = 2

  /** Cannons per base once the wallet is rich. */
  val richCannons: Int = 3

  /** Banked minerals that raise the floor, in minerals. */
  val richMinerals: Double = 1000.0

  /** Wanted cannons per base (pure minerals for the suite). */
  def wanted(minerals: Double): Int =
    if (minerals >= richMinerals) richCannons else floorCannons
}
