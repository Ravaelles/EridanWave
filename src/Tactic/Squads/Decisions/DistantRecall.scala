package Tactic.Squads.Decisions

/**
 * Distant recall (pure numbers, owner order, BetaStar drift): a small
 * healthy force far from home is lost, not posted - below fifteen
 * warriors a hull past fifty ground tiles out with more than eighty
 * hit points walks the main instead of milling where it stands.
 * Dying hulls keep their flee, scouts keep their mission, solo
 * doctrines keep their hunts; baseless maps have no home to walk to.
 */
object DistantRecall {

  /** Below this many warriors the line has no business being far out. */
  val smallArmyUnits: Int = 15

  /** Past this many ground tiles from the main a healthy hull walks home. */
  val farHomeTiles: Double = 50.0

  /** Above this many hit points the walk home is orderly, not a flee. */
  val healthyHp: Int = 80

  /**
   * Walk home instead of milling (pure numbers for the suite): a small
   * healthy army far from the main reclaims its hulls - the wave that
   * drifted out comes home before the next one goes out.
   */
  def shouldRecall(combatUnits: Int, distMainTiles: Double, totalHp: Int): Boolean =
    combatUnits < smallArmyUnits && distMainTiles >= farHomeTiles && totalHp > healthyHp
}
