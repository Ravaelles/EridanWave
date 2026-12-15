package Micro.Actions.Combat.Decisioning.Combat.Shared

/**
 * Loaded-volley hold (owner order: never yield ground for free): one
 * verdict for loaded guns, shared by every mover that could walk past
 * a volley. Not to be confused with the DPS algebra in
 * Micro.Matchups.VolleyDiscipline, which answers whether a volley is
 * worth firing at all - this answers only the last mile: hold or walk. A warrior whose gun is loaded with something hittable in
 * reach holds the volley instead of walking - attack if the shot is
 * ready, hold if it is still aiming. Retreating hulls keep their way
 * out: the fallback owns their shots, never this gate. Pure flags
 * for the suite; each caller keeps its own movement math and its own
 * attack-vs-hold split, but the question "shoot or walk" has exactly
 * one answer now - the dance rung, the charge, the terminal, the
 * scavenge leg, the dress step and the dying hold all ask here, so
 * no two classes can disagree about a loaded volley again.
 */
object VolleyHold {

  /**
   * Loaded volley owns the frame (pure flags for the suite): not
   * retreating, gun loaded, something hittable in reach. Cooldown and
   * contact still gate the callers; this answers only the last mile.
   */
  def shouldVolley(retreating: Boolean, cooldownLeft: Int, hasHittable: Boolean): Boolean =
    ! retreating && cooldownLeft <= 0 && hasHittable

  /**
   * The single volley-permission gate (owner order, rule 11): a loaded,
   * designated volley fires unless a veto owns the frame - one-touch
   * (a dying hull never trades), a blown slowlot margin (yield while
   * the nearest slow blade walks inside the HP-scaled required) or a
   * slowlot crowd (yield while more than three slow blades press
   * inside three tiles). Every leg that can produce a shot - the
   * Volley stage, the loaded shot, the plant, the hold-shot, the
   * early hold, the winners in Abuse, the march volley, the charge -
   * reads this (or the hold flags for non-volley questions like
   * approach) and nothing else for permission; each keeps its own
   * vintage (designated grids, victim picks) and its own feet. Pure
   * flags for the suite.
   */
  def isAllowedToVolley(
    retreating: Boolean,
    cooldownLeft: Int,
    designatedInRange: Boolean,
    oneTouchVeto: Boolean,
    marginHold: Boolean,
    crowdedHold: Boolean = false): Boolean =
    shouldVolley(retreating, cooldownLeft, designatedInRange) && ! oneTouchVeto && ! marginHold && ! crowdedHold

  /**
   * Geometric epsilon, in tiles: a target exactly at max range reads
   * hittable to the matchup grids while the gun cannot truly speak -
   * holding that volley parks the hull in silence. Inside the epsilon
   * the shot is real; on the line the hull closes instead of holding.
   */
  val rangeEpsilonTiles: Double = 0.05

  /**
   * Truly in range (pure pixels for the suite): edge distance inside
   * the gun minus the epsilon. Callers plant volleys only past this -
   * anything farther out is closed, never held.
   */
  def geometricallyInRange(distPixels: Double, rangePixels: Double): Boolean =
    distPixels <= rangePixels - rangeEpsilonTiles * 32.0

  /** Late-volley engage, in tiles (owner order, 1Drag_v_1Zeal volley
    * timing): a slow blade (no legs, no metabolic) past this gap turns
    * the wait on - rushing the volley lets it close during our cooldown
    * and swing for free. SPEC ONLY, not wired (rule 11): the 1v1 A/B
    * showed wait-plus-kite outruns its own release (first Volley-act
    * attack f187-240 vs f26-41, kills +~100f at flat hits) - the wait
    * needs still feet, never a rewire of these three readers. The band
    * stays latched (rule 10): engage past 2.0, release inside 1.5, hold
    * the side between so no future reader flaps on the edge.
    */
  val lateVolleyEngageTiles: Double = 2.0

  /** Late-volley release, in tiles: the wait ends once the slow blade
    * closes inside this - the volley lands point-blank instead of at
    * max reach. Fast blades never engage the wait at all.
    */
  val lateVolleyReleaseTiles: Double = 1.5

  /**
   * Point-blank band, in tiles (owner order, 16Drag vanguard): a loaded
   * gun this close past its victim owns the frame outright - one step
   * finishes the firing solution, so no leash, sleep or close-in walk
   * may spend it. Scarab and interceptor flows keep their own frames;
   * callers exclude them beside the live-target read.
   */
  val pointBlankTiles: Double = 0.5

  /**
   * Point-blank force (pure flags for the suite): a loaded gun with a
   * live victim inside the band above attacks now - the drill leash
   * stands down for it, a stale move sleep never covers it, and no
   * close-in walk re-aims it. A rallying lone vanguard still rallies
   * (pack coherence owns lone frames), and dodges keep their
   * interrupt - the force spends volleys, never survival.
   */
  def forcesPointBlankShot(
    beyondTiles: Double,
    cooldownLeft: Int,
    hasLiveTarget: Boolean,
    outlierYield: Boolean,
    dodging: Boolean): Boolean =
    hasLiveTarget && cooldownLeft <= 0 && beyondTiles <= pointBlankTiles && ! outlierYield && ! dodging

  /**
   * Late-volley next side (pure flags for the suite): slow blades past
   * the engage hold the volley, slow blades inside the release spend
   * it, the band between keeps its side, fast blades always spend.
   */
  def nextLateVolleyHold(held: Boolean, gapTiles: Double, slowBlade: Boolean): Boolean =
    if ( ! slowBlade) false
    else if (gapTiles > lateVolleyEngageTiles) true
    else if (gapTiles < lateVolleyReleaseTiles) false
    else held

  private val lateVolley = new Utilities.Latch

  /**
   * Late-volley hold (unit-keyed latch, one writer per frame vintage):
   * the nearest blade dictates - a fast one mixed in bills the volley
   * now, never later. KiteSituation.read owns the single update per
   * frame; the kite verdict, the Volley stage and the forced window
   * only read the held side, so no two legs can disagree about a slow
   * volley again.
   */
  def updateLateVolley(key: Int, gapTiles: Double, slowBlade: Boolean): Boolean =
    lateVolley(
      key,
      fires = slowBlade && gapTiles > lateVolleyEngageTiles,
      releases = ! slowBlade || gapTiles < lateVolleyReleaseTiles)

  /** Held late volley (read-only peek): spend or wait this frame. */
  def holdsLateVolley(key: Int): Boolean =
    lateVolley.peek(key)
}
