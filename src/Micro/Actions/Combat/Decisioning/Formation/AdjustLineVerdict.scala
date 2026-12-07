package Micro.Actions.Combat.Decisioning.Formation

import Utilities.Latch

/**
 * Vanguard snapshot (one read for the yield/plant question): the
 * forming state, the local odds, both guns, both duels and the gaps
 * to the anchor - every number the verdict below reads, no game
 * access past this line.
 */
case class VanguardSnapshot(
  drilling: Boolean,
  packFighting: Boolean,
  wallUs: Double,
  wallFoe: Double,
  totalHp: Int,
  ownRangePx: Double,
  foeRangePx: Double,
  myHp: Double,
  foeHp: Double,
  myDps: Double,
  foeDps: Double,
  ownTiles: Double,
  avgTiles: Double)

/**
 * Vanguard verdict (owner order: one class, one decision place,
 * decision apart from execution): whether the ahead hull rallies,
 * yields, plants or dresses - every gate the dress legs, the leash
 * and the plant legs read, so no two readers disagree about who the
 * vanguard is. Read top-down: appliesRally, appliesPlant,
 * appliesYield - everything below is their detail. Pure numbers in,
 * one answer out; the legs only walk it. Geometry (steps, slots,
 * bands that pace feet) stays in AdjustLineBack/Forward - this object
 * owns whether, never how far.
 */
object AdjustLineVerdict {

  /** Threat margin, in tiles (owner order): a foe able to attack inside
   * this past its own range still binds the line - past it the hull
   * is safe and rallies to the pack instead of dressing. */
  val threatMarginTiles: Double = 6.0

  /** Lone-mate band, in tiles (owner order): no friendly combat unit
   * inside this means the hull stands alone - it walks to the
   * nearest mate instead of posing the line for nobody. */
  val loneMateTiles: Double = 2.0

  /** Rally release, in tiles (owner order): enter past two, release a
   * half tile inside - the same band shape the march rally reads, so
   * a breathing pack never flip-flops the walk. Threat releases the
   * same frame, band or not. */
  val rallyReleaseTiles: Double = 1.5

  private val rallying = new Latch

  /** Applies: the rally leg walks (owner order) - safe and alone, see
   * the rally gate. */
  def appliesRally(safe: Boolean, nearestMateTiles: Double): Boolean =
    ralliesToPack(safe, nearestMateTiles)

  /**
   * Latched rally (one hysteresis home for the rally question): the
   * pure gate above decides, this holds the walk through the band.
   * Per-unit state, cleared every game with the rest.
   */
  def rallyLatched(unitId: Int, safe: Boolean, nearestMateTiles: Double): Boolean =
    rallying(
      unitId,
      fires    = appliesRally(safe, nearestMateTiles),
      releases = ! safe || nearestMateTiles < rallyReleaseTiles)

  /** Applies: the won outranging duel plants (owner order) - a longer
   * gun billing three-to-two never yields the line one step at a
   * time. */
  def appliesPlant(s: VanguardSnapshot): Boolean =
    outranges(s.ownRangePx, s.foeRangePx) && standsWinning(s.myHp, s.foeHp, s.myDps, s.foeDps)

  /** Applies: the vanguard yields (owner order) - a forming quiet
   * line, an open duel, the anchor in reach and a real lead past the
   * step gate. The gate width rides the step (one step always clears
   * it), so the caller passes the step's own knob. The rear twin
   * below reads the same frame through ownsDressFrame, opposite gap.
   * A locally outnumbering sturdy line never yields its vanguard back
   * (outnumbered-line hold below): an Attack/AdjustLine flap every
   * other frame trades a won line for footwork. The hold binds the
   * yield only - a behind hull still advances into the line, or split
   * clusters read local odds and never merge (4+3Zeal: the rear held
   * at own=17 avg=13 while the vanguard dressed alone). */
  def appliesYield(s: VanguardSnapshot, gateTiles: Double): Boolean =
    ownsDressFrame(s) &&
      ! holdsOutnumbered(s.wallUs, s.wallFoe, s.totalHp) &&
      s.ownTiles < s.avgTiles - gateTiles

  /** Applies: the rear hull advances (owner order, Drag_v_HydraUpg) -
   * the forward twin of the yield above: the same forming quiet
   * frame and the same gate, opposite gap. One advance step lands a
   * tenth past the average, inside the dead band, so the advance
   * self-terminates instead of marching through the line. */
  def appliesAdvance(s: VanguardSnapshot, gateTiles: Double): Boolean =
    ownsDressFrame(s) &&
      s.ownTiles > s.avgTiles + gateTiles

  /** Mate-close band, in tiles of edge distance (owner order,
   * 4+3Zeal): packs touch - past a tenth the hull steps to its nearest
   * mate. Edge distance already subtracts both hulls' bodies, so the
   * band reads touching, never overlapping - at zero the hulls truly
   * stand shoulder-to-shoulder. The line first, then the pack: dress
   * owns the frame above this, this only tightens a formed one. */
  val mateCloseBandTiles: Double = 0.1

  /** Mate closeness (pure tiles for the suite): a hull past the band
   * from its nearest mate steps in - never a substitute for the dress
   * above, only the tightening after it. */
  def appliesMateClose(nearestMateEdgeTiles: Double, bandTiles: Double = mateCloseBandTiles): Boolean =
    nearestMateEdgeTiles > bandTiles

  /** Dress frame (shared read for the yield above and its forward
   * twin): a forming quiet line, an open duel and the anchor in
   * reach - everything except the gap direction and the yield-only
   * outnumbered hold, so both legs never disagree about who owns
   * the frame. */
  private def ownsDressFrame(s: VanguardSnapshot): Boolean =
    ownsFormingFrame(s.drilling, s.packFighting) &&
      ! appliesPlant(s) &&
      inAnchorReach(s.ownTiles)

  /** Outnumbered-line hold (owner order, yield only): a pack forty
    * percent stronger with a sturdy hull never dresses its vanguard
    * back - an Attack/AdjustLine flap every other frame trades a won
    * line for footwork. Only sturdy hulls (80hp or more): a marked
    * blade still falls back. Read by the yield above, never by the
    * advance: a behind hull catching up is not a vanguard donation. */
  val outmatchAdvantage: Double = 1.4
  val sturdyHullHp: Int = 80

  def holdsOutnumbered(usSkim: Double, foeSkim: Double, totalHp: Int): Boolean =
    totalHp >= sturdyHullHp && usSkim >= outmatchAdvantage * foeSkim

  /** Winning margin (owner order): plant only duels billed at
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

  /** Outranges (pure pixels for the suite): strictly greater - equal
   * guns still dress, only a longer gun plants. */
  def outranges(ownRangePx: Double, foeRangePx: Double): Boolean =
    ownRangePx > foeRangePx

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

  /**
   * Anchor reach, in tiles (owner order): a tracked foe inside this
   * still binds the line - the vanguard aligns to the pack the moment
   * the enemy is tracked, never only once it walks into sight. Past it
   * the march owns the walk; hulls at map distance never dress to
   * ghosts.
   */
  val anchorTiles: Double = 20.0

  /** In anchor reach (pure tiles for the suite): the tracked gap that
   * still binds the hull. Past twenty tiles the leg stands down. */
  def inAnchorReach(ownTiles: Double): Boolean = ownTiles <= anchorTiles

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
}
