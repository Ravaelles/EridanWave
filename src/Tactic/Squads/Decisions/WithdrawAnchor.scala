package Tactic.Squads.Decisions

/**
 * Withdrawal anchors (no game access): a withdrawing cluster
 * reforms down a fallback chain - middle choke, then our natural
 * choke, then home - instead of bleeding through the open map.
 * Each anchor holds until the next threshold takes over, and an
 * anchor the ground path cannot reach (or the map never showed)
 * is skipped, never walked into: sealed in means reforming
 * inside, not walking into the seal. The caller orders the
 * chain (weak PvZ handfuls lead with the natural) and feeds
 * per-anchor reachability from live paths.
 */
object WithdrawAnchor {

  /** First reachable anchor in chain order, home when none reach. */
  def anchor(
    home: (Double, Double),
    chain: Seq[(Option[(Double, Double)], Boolean)]): (Double, Double) =
    chain.collectFirst { case (Some(point), true) => point }.getOrElse(home)

  /** Hold deploy distance, in tiles (owner order): the line
    * stands in formation seven tiles off the choke center -
    * never on it, where the first attacker through owns the
    * narrow ground. */
  val deployTiles: Double = 7.0

  /** Choke tripwire, in tiles (owner order): a hull closer than
    * this to the choke center is a detected fault and walks
    * back to the deploy ground. The half-tile gap to the deploy
    * line keeps the boundary flicker-free. */
  val tripwireTiles: Double = 6.5

  /** Inside the tripwire (pure tiles for the suite). */
  def insideTripwire(distTiles: Double): Boolean =
    distTiles < tripwireTiles

  /** Drastically-weak bar, in combat-eval score (owner order):
    * at or below this in both scores the line defends its
    * natural choke only - walking the middle while outmatched
    * donates the game for nothing (BetaStar 50/47 walk-out). */
  val weakHoldScore: Double = 110.0

  /** Natural-choke hold (pure scores for the suite): drastically
    * weaker in both unit and total strength. */
  def holdChokeIsNatural(unitsScore: Double, totalScore: Double): Boolean =
    unitsScore <= weakHoldScore && totalScore <= weakHoldScore

  /** Deploy point (pure geometry for the suite): deployTiles
    * from the choke center toward home. Home on the choke
    * itself names no direction - the choke center stands. */
  def deployPoint(choke: (Double, Double), home: (Double, Double)): (Double, Double) = {
    val dx = home._1 - choke._1
    val dy = home._2 - choke._2
    val dist = math.sqrt(dx * dx + dy * dy)
    if (dist <= 0.0) choke
    else (choke._1 + dx / dist * deployTiles * 32.0, choke._2 + dy / dist * deployTiles * 32.0)
  }
}
