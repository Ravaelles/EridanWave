package Debugging

import Lifecycle.PerGame

import scala.collection.mutable

/**
 * Duel-starvation tripwire (one integer per unit per frame, reported once
 * per game): counts the frames where the technique dispatch voted for the
 * duel (nothing claimed, should engage, advance allowed) but the legs
 * never ran because the unit was not ready. A healthy duel never starves;
 * a sleeping march or a legacy brain issuing orders ahead of the
 * technique does - the 1DragWounded investigation needed three hours of
 * log forensics for exactly this shape, the counter names it in one run.
 * Per-game state (reset with the rest); read the summary, not the frames.
 */
object DuelStarvation extends PerGame {

  private val starvedFrames = new mutable.HashMap[Int, Int]()
  private val loadedStarved = new mutable.HashMap[Int, Int]()
  private val lostVolleys   = new mutable.HashMap[Int, Int]()
  private val classById     = new mutable.HashMap[Int, String]()

  override def reset(): Unit = {
    starvedFrames.clear()
    loadedStarved.clear()
    lostVolleys.clear()
    classById.clear()
  }

  /**
   * One voted-but-slept frame (owner order): the dispatch claimed the
   * duel and the legs never ran - a sleeping march or a legacy brain
   * issuing ahead of the technique. Unclaimed sleep is rhythm, never
   * starvation - the old unconditional bump measured the sleep cadence
   * (15Drag: 200f+ per hull) instead of the voted hole. The lost split
   * names the hunt: a hot gun slept through WITH something hittable in
   * reach is a lost volley (who ordered the sleep?) - a hot gun slept
   * through with an empty sky is the march-out walk, and a cooling gun
   * slept through is rhythm no verdict can shoot. Only lost volleys
   * report; the rest stays quiet by design.
   */
  def bump(unitId: Int, unitClass: String, claimed: Boolean, loadedGun: Boolean, firable: Boolean, totalHealth: Int = Int.MaxValue): Unit = {
    if ( ! claimed) return
    // Fleeing hulls bill nothing (owner order): nearly dead means
    // running, not dueling - same floor as the wasted-volley ledger.
    if (totalHealth <= VolleyWaste.fleeingHp) return

    starvedFrames(unitId) = starvedFrames.getOrElse(unitId, 0) + 1
    if (loadedGun) loadedStarved(unitId) = loadedStarved.getOrElse(unitId, 0) + 1
    if (loadedGun && firable) lostVolleys(unitId) = lostVolleys.getOrElse(unitId, 0) + 1
    classById(unitId) = unitClass
  }

  /** Top offenders for the end-of-game box, or the all-clear. Only
   * lost volleys report - slept rhythm never cries starvation. */
  def summary(maxRows: Int = 3): String = {
    if (lostVolleys.isEmpty) return "### Duel starvation: none"

    val top = lostVolleys.toSeq.sortBy(-_._2).take(maxRows)
      .map { case (id, lost) =>
        val loaded = loadedStarved.getOrElse(id, 0)
        val starved = starvedFrames.getOrElse(id, 0)
        s"${classById.getOrElse(id, "?")} #$id ${lost}f lost (loaded ${loaded}f, cooling ${starved - loaded}f)"
      }
      .mkString(", ")
    f"### Duel starvation: $top"
  }

  /** Worst single-unit lost-volley total, for suites. */
  def worstTotal: Int =
    if (lostVolleys.isEmpty) 0 else lostVolleys.values.max
}
