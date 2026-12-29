package Micro.Actions.Combat.Maneuvering

import Mathematics.{Maff, WoundMargin}
import Mathematics.Points.Pixel

/**
 * Air flee from anything that can hit us (no game access): flyers run from
 * the centroid of every live enemy that can attack them instead of standing
 * inside firing range, on a wound-scaled margin - a fresh hull skates, a
 * dying one turns early. The band is the caller's: Corsairs and Shuttles
 * skate at 3->10, eyes hold wider at 6->12. The flee destination never
 * lands in a map corner: CornerAntiStuckGuard slides a destination out of
 * the trap squares instead of diving deeper. Pure pixels in, pixels out; the caller gathers threats (any enemy that can attack the victim),
 * passes map bounds, and issues the order. One home for the flee rule so
 * air doctrines cannot drift apart on where safety ends.
 */
object AirFlee {

  /** Only enemies inside this radius, in tiles, trigger the flee. */
  val triggerTiles: Double = 12.0

  /** Safe margin, in tiles, for a fresh hull. */
  val marginLowTiles: Double = 3.0

  /** Safe margin, in tiles, for a dying hull. */
  val marginHighTiles: Double = 10.0

  def marginTiles(wound01: Double, lowTiles: Double, highTiles: Double): Double =
    WoundMargin(lowTiles, highTiles).tiles(wound01)

  /**
   * Reach-aware margin, in tiles (owner order): the wound band never
   * parks a hull inside the longest gun answering it - a fresh eye
   * fleeing a cannon to six tiles sits inside its seven-tile reach
   * and dies standing, so the margin clears the worst reach plus the
   * buffer instead. Pure numbers for the suite.
   */
  def reachMarginTiles(
    wound01: Double,
    lowTiles: Double,
    highTiles: Double,
    worstReachTiles: Double,
    bufferTiles: Double = 2.0): Double =
    math.max(marginTiles(wound01, lowTiles, highTiles), worstReachTiles + bufferTiles)

  /** Signed clearance to a standoff distance, in pixels (pure
    * numbers for the suite, owner order 2026-12-28): positive =
    * inside the standoff (flee trigger and travel needed),
    * negative = already clear. Callers score penetration with it
    * and fly exactly the positive part - the hull ends AT the
    * standoff from the foe, not a full margin beyond where it
    * stood (travel-margin destinations flung eyes far behind
    * their own army in PvT traces). */
  def clearancePx(targetTiles: Double, distTiles: Double): Double =
    (targetTiles - distTiles) * 32.0

  /** Centroid of the threats, single or many: one answer, no convergence split. */
  def focus(threats: Seq[Pixel]): Option[Pixel] =
    if (threats.isEmpty) None else Some(Maff.centroid(threats))

  /** Raw flee point, past the margin on the own-focus line. */
  def fleeFrom(own: Pixel, focus: Pixel, marginTiles: Double): Pixel =
    own.project(focus, -marginTiles * 32)

  /**
   * Scored flee, one mechanism for every air doctrine: the caller scores
   * each threat (penetration past its trigger, or plain distance) and owns
   * the latch, AirFlee runs from the worst one with corner-guarded legs.
   * The Shuttle passes penetration scores through its exit latch; a plain
   * distance score with a sharp edge keeps the old unlatched behavior.
   * `snap` adapts the projected leg (the Shuttle snaps it walkable);
   * suites pass identity and pin exact pixels.
   *
   * `anchors` blend the run direction (owner order 2026-12-26,
   * observer fleeing through its own army): weights are caller-owned
   * doctrine (BeDetector passes squad 3 / natural choke 1 against
   * away-weight 3). Empty anchors keep the pure away-ray.
   */
  def fleeScored(
    own: Pixel,
    scored: Seq[(Pixel, Double)],
    fires: Double => Boolean,
    marginPixels: Double,
    mapWpx: Int,
    mapHpx: Int,
    cornerTiles: Double = CornerAntiStuckGuard.defaultTiles,
    snap: Pixel => Pixel = identity,
    awayWeight: Double = 1.0,
    anchors: => Seq[(Pixel, Double)] = Seq.empty): Option[Pixel] = {
    val worst = scored.view.map(_._2).reduceOption(_ max _).getOrElse(Double.NegativeInfinity)
    if ( ! fires(worst)) None
    else scored.reduceOption((a, b) => if (a._2 >= b._2) a else b)
      .map(focus => CornerAntiStuckGuard.guard(snap(blendDest(own, focus._1, marginPixels, awayWeight, anchors)), mapWpx, mapHpx, cornerTiles))
  }

  /**
   * Blended flee destination (pure pixels for the suite): unit
   * away-vector from the focus at `awayWeight`, plus unit vectors
   * toward each anchor at its weight; the destination sits the
   * margin along the normalized sum. A perfectly opposed blend
   * (enemy exactly between hull and squad at equal weights) falls
   * back to the pure away-ray - never a stand-still claim. No
   * anchors: exactly the old away projection.
   */
  def blendDest(own: Pixel, focus: Pixel, marginPixels: Double, awayWeight: Double, anchors: Seq[(Pixel, Double)]): Pixel = {
    def unitTo(from: Pixel, to: Pixel): (Double, Double) = {
      val dx = (to.x - from.x).toDouble
      val dy = (to.y - from.y).toDouble
      val len = math.hypot(dx, dy)
      if (len <= 0.0) (0.0, 0.0) else (dx / len, dy / len)
    }
    val away = unitTo(focus, own)
    val (sx, sy) = anchors.foldLeft((away._1 * awayWeight, away._2 * awayWeight)) { case ((ax, ay), (anchor, weight)) =>
      val u = unitTo(own, anchor)
      (ax + u._1 * weight, ay + u._2 * weight)
    }
    val len = math.hypot(sx, sy)
    if (len <= 1e-9) own.project(focus, -marginPixels)
    else Pixel(
      (own.x + sx / len * marginPixels).toInt,
      (own.y + sy / len * marginPixels).toInt)
  }
}
