package Micro.Actions.Protoss.Zealot

import Mathematics.Maff

/**
 * Zealot focus fire (owner order, 4+3Zeal): which foe the blade
 * designates, as pure rows. A cooling gun (twelve frames or more)
 * joins the pack on time-to-kill - hit points split over the guns
 * already on it, so the duel the pack deletes first owns the pick
 * and the line stops spreading volleys it cannot finish. A nearly
 * loaded gun spends its own volley first (most wounded inside a tile
 * and a fifth), else nothing - past the band the caller falls back
 * to the nearest foe, so the duel bills the far victim instead of a
 * focus pick that cannot join the pack.
 * Only the duel's own pick travels here: the brain feeds live rows,
 * the ladder owns every other pick, and no second scoring ladder
 * grows beside Target (rule 19).
 */
object ZealotFocus {

  /** Duel row (plain values for the suite): who, how far in tiles,
   * how many hit points left, how many of ours already bill it. */
  final case class FocusRow(
    foeId: Int,
    distTiles: Double,
    totalHp: Double,
    focusedBy: Int)

  /** Focus band, in tiles: only duels inside it join the pack - a
   * focus pick past the band would walk the line across the map
   * instead of fighting it. */
  val focusBandTiles: Double = 2.0

  /** Volley band, in tiles: the nearly loaded gun plants inside it
   * instead of donating a paid volley to the walk-up. */
  val coolingBandTiles: Double = 1.2

  /** Cooling gun, in frames: twelve or more on the clock joins the
   * pack, fewer spends its own volley first. */
  val coolingCooldownFrames: Int = 12

  /** Time-to-kill rank (pure numbers for the suite): hit points over
   * the guns already billing it, plus the blade's own swing - the
   * lowest bill dies first. Mirrors the duel's obviousTarget
   * arithmetic, widened from sixteen pixels to the band above. */
  def score(totalHp: Double, focusedBy: Int): Double =
    totalHp / (1.0 + focusedBy)

  /** Cooling split (pure flags for the suite): a gun twelve frames or
   * more from firing cannot spend anything yet, so it joins the
   * pack - below that it shoots its own duel first. */
  def coolsDown(cooldownLeft: Int): Boolean =
    cooldownLeft >= coolingCooldownFrames

  /** Focus pick (pure rows for the suite): the lowest bill inside
   * two tiles, never a ghost past the band. */
  def pickFocus(rows: Seq[FocusRow]): Option[FocusRow] =
    Maff.minBy(rows.view.filter(_.distTiles <= focusBandTiles))(r => score(r.totalHp, r.focusedBy))

  /** Volley pick (pure rows for the suite): the most wounded hull
   * inside a tile and a fifth, else nothing - past the band the caller
   * falls back to the nearest foe instead of designating across the
   * map (same target, honest owner: the duel bills the far victim,
   * never a focus pick that cannot join the pack). */
  def pickCooling(rows: Seq[FocusRow]): Option[FocusRow] =
    Maff.minBy(rows.view.filter(_.distTiles <= coolingBandTiles))(_.totalHp)

  /** Designated victim (pure rows for the suite): cooling guns join
   * the pack, nearly loaded ones spend first. Nothing picked means
   * nothing qualified - the duel below owns the frame instead. */
  def pickBest(rows: Seq[FocusRow], cooldownLeft: Int): Option[FocusRow] =
    if (coolsDown(cooldownLeft)) pickFocus(rows) else pickCooling(rows)
}
