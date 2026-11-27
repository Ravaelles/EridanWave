package Micro.Targeting

/**
 * Trade sense (pure numbers): whether walking into this duel pays.
 * Three guns on me deal triple damage, eight deal octuple - unless
 * they split onto my other engaged hulls, which the even split below
 * assumes. A duel I cannot finish (no damage on the victim) is never
 * worth it; a duel that bills more than my hull is a donation.
 * Unanimous math, no game access: the caller feeds the numbers, so
 * the verdict tests on rows instead of live games.
 */
object TradeSense {

  /** Frames I need to delete the target at my damage rate. Infinite when
    * I cannot hurt it - walking in anyway donates the hull for nothing. */
  def killFrames(targetHp: Double, myDps: Double): Double =
    if (myDps <= 0) Double.PositiveInfinity else targetHp / myDps

  /** Expected incoming rate when every listed gun splits evenly over
    * our engaged hulls, me included. */
  def expectedDps(enemyDpsOnMe: Double, ourEngaged: Int): Double =
    enemyDpsOnMe / math.max(1, ourEngaged)

  /** Survive iff my hull covers the bill with margin to spare. */
  def survives(myHp: Double, bill: Double, margin: Double = 1.0): Boolean =
    bill < Double.PositiveInfinity && myHp > bill * margin

  /** One verdict for the duel: finishable and survivable, or walk away. */
  def worthDuel(
    myHp: Double,
    targetHp: Double,
    myDps: Double,
    enemyDpsOnMe: Double,
    ourEngaged: Int,
    margin: Double = 1.0): Boolean = {
    val frames = killFrames(targetHp, myDps)
    if ( ! (frames < Double.PositiveInfinity)) return false

    survives(myHp, expectedDps(enemyDpsOnMe, ourEngaged) * frames, margin)
  }
}
