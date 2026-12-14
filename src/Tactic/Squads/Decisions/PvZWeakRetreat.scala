package Tactic.Squads.Decisions

/**
 * Weak PvZ retreat (owner order): a handful with almost no Dragoons
 * never trades in the open - below two Dragoons, a hundred ninety skim
 * and a dozen warriors the line walks home instead of donating itself,
 * unless it already stands at home (inside six tiles of one of our
 * buildings it defends where it stands). Pure numbers for the suite;
 * both verdict arms read the same gate.
 */
object PvZWeakRetreat {

  /** At most this many Dragoons may march out. */
  val maxDragoons: Int = 1

  /** Below this backbone skim the handful cannot hold the open map. */
  val weakArmyUnits: Double = 190.0

  /** Fewer combat units than this is a handful, not a line. */
  val maxWarriors: Int = 12

  /** Inside this, in tiles, of one of our buildings the handful defends instead of leaving. */
  val homeTiles: Double = 6.0

  /**
   * Sunken shadow, in tiles (owner order): the sightless walk-home
   * below fires only with a live Sunken Colony inside this of the hull -
   * without one there is nothing to retreat from and the line marches
   * instead of walking home blind. Same fifteen the choke hold reads.
   */
  val sunkenRetreatTiles: Double = 15.0

  /** A live Sunken inside fifteen tiles owns the weak line's feet. */
  def sunkenNear(nearestSunkenTiles: Double): Boolean =
    nearestSunkenTiles <= sunkenRetreatTiles

  def shouldRetreat(
    enemyIsZerg: Boolean,
    dragoons: Int,
    armyUnits: Double,
    warriors: Int,
    nearestHomeTiles: Double,
    nearestSunkenTiles: Double): Boolean =
    enemyIsZerg &&
      dragoons <= maxDragoons &&
      armyUnits < weakArmyUnits &&
      warriors < maxWarriors &&
      nearestHomeTiles > homeTiles &&
      sunkenNear(nearestSunkenTiles)
}
