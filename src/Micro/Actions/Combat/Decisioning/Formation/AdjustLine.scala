package Micro.Actions.Combat.Decisioning.Formation

/**
 * AdjustLine (owner order: never pose ahead of the pack): while the
 * line is still forming, every hull measures its own distance to the
 * nearest foe against the squad average. A hull more than a tolerance
 * ahead of the average walks straight back to average-minus-tolerance
 * instead of posing out front alone - the line converges instead of
 * donating its vanguard, and the drill still owns hulls that are
 * behind. Pure numbers for the suite; the formation behavior feeds it
 * live gaps and walks the step it answers.
 */
object AdjustLine {

  /** Line tolerance, in tiles: inside this of the average a hull holds its ground. */
  val toleranceTiles: Double = 0.2

  /**
   * Anchor reach, in tiles (owner order): a tracked foe inside this
   * still binds the line - the vanguard aligns to the pack the moment
   * the enemy is tracked, never only once it walks into sight. Past it
   * the march owns the walk; hulls at map distance never dress to
   * ghosts.
   */
  val anchorTiles: Double = 20.0

  /** Vanguard gate (owner order, 15Drag_v_16Drag): a hull must stand
    * over half a tile ahead of its average to yield - posing inside
    * half a tile is the line breathing, not a donation. Six guns never
    * back from one blade again. Narrower than the step below, so one
    * step always clears the gate and the fallback self-terminates
    * instead of moonwalking the chase. */
  val vanguardGateTiles: Double = 0.5

  /**
   * Frame ownership (pure flags for the suite, owner order,
   * architectural ban): the fallback dresses a forming line, never a
   * fighting one. Drilling with a quiet pack owns the frame; the
   * moment any mate fights, the duel owns every frame and no
   * positioning leg may step, whatever the lead. No per-hull
   * exception - a fighting vanguard duels instead of dressing.
   */
  def ownsFormingFrame(drilling: Boolean, packFighting: Boolean): Boolean =
    drilling && ! packFighting

  /** Vanguard fallback ratio (owner order, 15Drag_v_16Drag): an ahead
    * hull yields this share of its lead, never more - the line keeps
    * marching at fifteen percent while the vanguard rejoins it, so
    * falling back never grows the average gap to the enemy. Small
    * leads clear in one step, huge ones decay geometrically instead
    * of moonwalking the chase.
    */
  val vanguardFallbackRatio: Double = 0.85

  /** Vanguard forward nudge, in tiles: a hull walking up to the line
    * overshoots its excess by this, so the line breathes instead of
    * sticking a tile out. */
  val vanguardForwardTiles: Double = 0.1

  /**
   * Vanguard step (pure tiles for the suite, owner order,
   * 15Drag_v_16Drag): the line forms a crescent around the enemy
   * centroid, never a blob around the nearest foe - hulls over half
   * a tile ahead yield eighty-five percent of their lead, the rest
   * walk forward their excess plus a tenth.
   */
  def vanguardStep(ownTiles: Double, avgTiles: Double): Double =
    if (ownTiles < avgTiles - vanguardGateTiles) -vanguardFallbackRatio * (avgTiles - ownTiles)
    else (ownTiles - avgTiles) + vanguardForwardTiles

  /**
   * In anchor reach (pure tiles for the suite): the tracked gap that
   * still binds the hull. Past twenty tiles the leg stands down.
   */
  def inAnchorReach(ownTiles: Double): Boolean = ownTiles <= anchorTiles

  /** Outranges (pure pixels for the suite): strictly greater - equal
    * guns still dress, only a longer gun plants. */
  def outranges(ownRangePx: Double, foeRangePx: Double): Boolean =
    ownRangePx > foeRangePx

  /** Winning margin (owner order): plant only duels we bill at
    * three-to-two or better - a won trade stood still, a coin flip
    * still dresses. */
  val winMargin: Double = 1.5

  /**
   * Plants its duel (pure numbers for the suite): the bill for deleting
   * this foe, split nobody's way (an ahead hull duels alone - no pack
   * splits its fire yet), covered half again by our hull. Delegates the
   * arithmetic to the shared trade sense; the suite pins the margin and
   * the lone-hull pessimism here.
   */
  def standsWinning(myHp: Double, foeHp: Double, myDps: Double, foeDps: Double): Boolean =
    Micro.Targeting.TradeSense.worthDuel(myHp, foeHp, myDps, foeDps, ourEngaged = 1, margin = winMargin)

  /** Outnumbered-line hold (owner order): a pack forty percent stronger
    * holds instead of dressing the vanguard back - an Attack/AdjustLine
    * flap every other frame trades a won line for footwork. Only sturdy
    * hulls (80hp or more): a marked blade still falls back. */
  val outmatchAdvantage: Double = 1.4
  val sturdyHullHp: Int = 80

  def holdsOutnumbered(usSkim: Double, foeSkim: Double, totalHp: Int): Boolean =
    totalHp >= sturdyHullHp && usSkim >= outmatchAdvantage * foeSkim

  /** Threat margin, in tiles (owner order): a foe able to attack inside
    * this past its own range still binds the line - past it the hull
    * is safe and rallies to the pack instead of dressing. */
  val threatMarginTiles: Double = 6.0

  /** Lone-mate band, in tiles (owner order): no friendly combat unit
    * inside this means the hull stands alone - it walks to the
    * nearest mate instead of posing the line for nobody. */
  val loneMateTiles: Double = 2.0

  /** Binds the line (pure tiles for the suite): the foe gap still
    * inside its own range plus the margin - past it the duel owns no
    * frame and the hull is free to rally. */
  def threatensWithMargin(gapTiles: Double, foeRangeTiles: Double, marginTiles: Double = threatMarginTiles): Boolean =
    gapTiles <= foeRangeTiles + marginTiles

  /** Stands alone (pure tiles for the suite): the nearest mate past
    * the band - at the band the dress still holds, past it the rally
    * owns the frame. */
  def alonePastMates(nearestMateTiles: Double, loneTiles: Double = loneMateTiles): Boolean =
    nearestMateTiles > loneTiles

  /** Rallies to the pack (pure flags for the suite): safe and alone
    * walks to the nearest mate - either held keeps the dress. */
  def ralliesToPack(safe: Boolean, nearestMateTiles: Double, loneTiles: Double = loneMateTiles): Boolean =
    safe && alonePastMates(nearestMateTiles, loneTiles)

  /**
   * Backward step, in tiles (pure tiles for the suite): land exactly on
   * average-minus-tolerance, never forward. A hull exactly at tolerance
   * steps zero; anything behind steps zero too.
   */
  def fallbackTiles(ownTiles: Double, avgTiles: Double, toleranceTiles: Double = AdjustLine.toleranceTiles): Double =
    math.max(0.0, avgTiles - ownTiles - toleranceTiles)
}
