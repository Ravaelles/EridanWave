package Micro.Actions.Combat.Decisioning.Kiting

/**
 * Slowlot margins (owner order, 1Drag_v_1Zeal port): the walk-in plus tile,
 * the required margin growing with wounds, the hold band. The latch owns
 * the frame vintage beside the pure band; split from KiteEngine so the
 * slowlot question has one home.
 */
object KiteSlowlot {
  val slowlotBaseTiles: Double = 1.0
  val slowlotTargetTiles: Double = 0.5
  val slowlotClosingTiles: Double = 0.5
  def slowlotMarginTiles(walkTiles: Double, targeted: Boolean, closingDot: Double): Double =
    walkTiles + slowlotBaseTiles - (if (targeted) slowlotTargetTiles else 0.0) - slowlotClosingTiles * closingDot

  /** Required margin, in tiles (owner order, same port): two tiles
    * whole, growing a quarter tile per 14 hp lost - healthy hulls
    * yield before blades connect, bleeding hulls walk before the
    * blades arrive. The floor is the 1v1 bar: never take the swing. */
  val slowlotRequiredMaxTiles: Double = 4.0
  val slowlotRequiredStepTiles: Double = 0.25
  val slowlotHitsDivisor: Int = 14
  def slowlotRequiredTiles(totalHealth: Int): Double = {
    val hitsLeft = totalHealth / slowlotHitsDivisor
    math.max(2.0, slowlotRequiredMaxTiles - slowlotRequiredStepTiles * hitsLeft)
  }

  /** Slowlot release band, in tiles (rule 10): the hold releases past
    * the required margin plus this, never on the line - a hard edge
    * here flap-flops exactly like the veto band did. */
  val slowlotReleaseTiles: Double = 0.5
  /**
   * Slowlot hold (pure flags for the suite): yield while the margin is
   * blown, hold the side inside the release band, spend once past it.
   * No slowlot in reach reads as infinitely far, so fast blades bill
   * the volley now, never later.
   */
  def nextSlowlotHold(held: Boolean, marginTiles: Double, totalHealth: Int): Boolean = {
    val required = slowlotRequiredTiles(totalHealth)
    if (marginTiles < required) true
    else if (marginTiles >= required + slowlotReleaseTiles) false
    else held
  }
  private val slowlotHoldLatch = new Utilities.Latch
  /**
   * Slowlot hold (unit-keyed latch, one writer per frame vintage): the
   * nearest slow blade dictates - a fast one mixed in bills the volley
   * now, never later. KiteSituation.read owns the single update per
   * frame; the verdict, the Volley stage and every other shooting leg
   * read the held side through VolleyHold.isAllowedToVolley. The band
   * itself lives in nextSlowlotHold above - one decision, never two.
   */
  def updateSlowlotHold(key: Int, marginTiles: Double, totalHealth: Int, boxed: Boolean = false): Boolean =
    slowlotHoldLatch(
      key,
      fires = nextSlowlotHold(held = false, marginTiles, totalHealth) && ! boxed,
      releases = ! nextSlowlotHold(held = true, marginTiles, totalHealth) || boxed)
}
