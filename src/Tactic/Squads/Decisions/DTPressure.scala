package Tactic.Squads.Decisions

/**
 * DT pressure follow (owner order vs BetaStar): while the enemy
 * fields no Observer, our army follows the Dark Templar nearest
 * their main and never strays farther than five tiles from it -
 * maximum pressure at the enemy's blindest moment, before the
 * Robo chain can even exist. Pure numbers, suite-pinned; the
 * march leg reads it (MarchLegs.dtFollowLeg is the thin seam).
 */
object DTPressure {

  /** Follow radius cap, in tiles (owner order): the army stays
    * inside this of the followed blade. */
  val followRadiusTiles: Double = 5.0

  def active(vsProtoss: Boolean, enemyObserversComplete: Int, ourCompleteDTs: Int): Boolean =
    vsProtoss && enemyObserversComplete == 0 && ourCompleteDTs > 0
}
