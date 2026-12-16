package Tactic.Squads.Decisions

/**
 * PvP mid-map withdraw (owner order): a handful past the middle choke
 * never trades in the open - at most twelve hulls at or below one-forty
 * skim the line walks home instead of donating itself past the point of
 * no return. Pure numbers; the march terminus and both verdict arms read
 * the same gate.
 */
object PvPMidWithdraw {

  /** At most this many combat units may hold past the middle. */
  val maxWarriors: Int = 12

  /** At or below this army strength the handful cannot hold the open map. */
  val weakArmyUnits: Double = 140.0

  /**
   * Past the choke (pure tiles): further from our main than the middle
   * choke sits, the hull has pushed past the point of no return.
   */
  def pastChoke(distMainTiles: Double, chokeMainTiles: Double): Boolean =
    distMainTiles > chokeMainTiles

  def shouldWithdraw(enemyIsProtoss: Boolean, ourWarriors: Int, armyUnitsScore: Double, pastChoke: Boolean): Boolean =
    enemyIsProtoss && ourWarriors <= maxWarriors && armyUnitsScore <= weakArmyUnits && pastChoke
}
