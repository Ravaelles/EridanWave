package Micro.Actions.Combat.Decisioning.Kiting

/**
 * Crowded slowlot hold (owner order, Drag_v_Zeal): more than three slow
 * blades inside three tiles keeps the hull yielding. Band plus latch;
 * split from KiteEngine so the crowd question has one home.
 */
object KiteCrowd {
  /**
   * Crowded slowlot hold (owner order, Drag_v_Zeal): more than three
   * slow blades inside three tiles keep the hull yielding until at
   * most two stay inside three-two. Pure flags for the suite: entry
   * and release are a band, never a line.
   */
  def nextCrowdedHold(held: Boolean, near3: Int, near32: Int): Boolean =
    if (near3 > 3) true
    else if (near32 <= 2) false
    else held
  private val crowdedHoldLatch = new Utilities.Latch
  /**
   * Crowded hold (unit-keyed latch, one writer per frame vintage):
   * the pack dictates - a third blade walking in starts the yield,
   * thinning to two ends it. KiteSituation.read owns the single
   * update per frame, like the slowlot margin beside it. The band
   * itself lives in nextCrowdedHold above - one decision, never two.
   */
  def updateCrowdedHold(key: Int, near3: Int, near32: Int, boxed: Boolean = false): Boolean =
    crowdedHoldLatch(
      key,
      fires = nextCrowdedHold(held = false, near3, near32) && ! boxed,
      releases = ! nextCrowdedHold(held = true, near3, near32) || boxed)
}
