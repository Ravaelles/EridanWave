package Micro.Actions.Protoss.DarkTemplar

import Mathematics.Points.Pixel
import Micro.Actions.BehaviorContract
import Micro.Actions.Combat.Maneuvering.RangedReach
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Latch
import Utilities.Time.Seconds

/**
 * Pure detector evasion for a hunting Dark Templar (no game access): a
 * detector that can see the Templar unmakes it, so the hunt never leads
 * through detection. Inside the detector's sight plus a two-tile avoidance
 * band the Templar breaks off everything - sniping, hunting, holding -
 * and runs; the caller steers directly away. Distances in pixels.
 */
object DarkTemplarEvade extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Avoidance band outside the detector's sight that still evades, in tiles. */
  val avoidBandTiles: Double = 2.0

  /**
   * Lone-detector radius, in tiles: with full shields and no attacker
   * this close, the reveal costs nothing yet - running just wastes
   * the hunt.
   */
  val holdVsDetectorTiles: Double = 10.0

  /**
    * Revealed withdraw (pure flags for the suite): the tile sits under
    * enemy detection, or shots have already landed - either way the hide
    * is blown, whether the eyes are seen or not. An Observer outranges
    * the Templar by two tiles, so waiting to see the detector means
    * standing revealed under closing guns; withdrawing on the tile flag
    * instead keeps the decision on ground truth, not on eyesight.
    */
  def shouldWithdrawRevealed(enemyDetected: Boolean, underAttack: Boolean): Boolean =
    enemyDetected || underAttack

  /** Hold-the-hide band beyond a ranged threat's own reach, in tiles. */
  val hideBandTiles: Double = 2.0

  /**
   * Overlord memory window, in frames (owner order, Crona): the hunt
   * walks into overlords last seen seconds ago, so a slow eye owns its
   * ground fifteen seconds back - not just while visible. Faster
   * detectors keep today's eyesight-only rule: their ghosts lie.
   */
  val overlordMemoryFrames: Int = Seconds(15)()

  /** A non-visible overlord seen inside the window still owns the ground. */
  def remembersOverlord(visible: Boolean, framesSinceSeen: Int): Boolean =
    ! visible && framesSinceSeen <= overlordMemoryFrames

  /** Unfinished-building bar, in build percent (owner order,
    * BetaStar loss): below this a building is not yet a gun or an
    * eye - a Photon Cannon under construction neither shoots nor
    * detects, so the hunt attacks it instead of standoff-fleeing
    * a shell that cannot fire. Blades fled a freshly started
    * cannon as if it were live and threw the whole raid away. */
  val unfinishedBelowPercent: Double = 97.0

  /** Unfinished cannon snipe range, in tiles (owner order): inside
    * this of a seen unfinished Photon Cannon the blade destroys
    * it first - top attack priority, ahead of hunt and standoff. */
  val cannonSnipeTiles: Double = 10.0

  /** Unfinished (pure percent for the suite). */
  def isUnfinished(buildPercent: Double): Boolean =
    buildPercent < unfinishedBelowPercent

  /** Construction progress, in percent (thin game seam shared by
    * every DT leg that prices unfinished buildings): frames
    * remaining against the type's build time; no build time
    * reads complete. */
  def constructionPercent(e: UnitInfo): Double = {
    val total = e.bwapiUnit.getType.buildTime()
    if (total <= 0) 100.0
    else 100.0 * (1.0 - e.bwapiUnit.getRemainingBuildTime.toDouble / total)
  }

  /** In cannon-snipe range (pure tiles for the suite). */
  def inCannonSnipeRange(distTiles: Double): Boolean =
    distTiles <= cannonSnipeTiles

  /** Cannon cover radius, in tiles (owner order): an unfinished
    * cannon whose nearest COMPLETED cannon stands farther than
    * this (edge-to-edge) is exposed prey - no live gun covers
    * its warp, so the blade rushes it from any range instead
    * of walking past a shell that cannot fire yet. */
  val cannonCoverTiles: Double = 8.0

  /** Exposed unfinished cannon (pure tiles for the suite):
    * nearest completed cannon beyond the cover radius (or none
    * at all - infinity reads exposed). */
  def cannonExposed(nearestCompletedCannonTiles: Double): Boolean =
    nearestCompletedCannonTiles > cannonCoverTiles

  /**
   * Attacker-flee radius, in tiles: a visible enemy that can actually hit
   * the Templar this close outranks the detector - flee the guns, not
   * the eyes. Overlords and Observers cannot hit back, so the reveal
   * alone never triggers this; Marines and Hydras do.
   */
  val attackerFleeTiles: Double = 13.0

  /** Wound escape margin cap, in tiles (owner order vs Sunken
    * Colonies): the more wounded the blade, the farther it flees
    * attackers - a dying hull gets the full margin, a fresh one
    * none. Repeatedly shot while skirting a Sunken until nearly
    * dead (f15331 series) is the shape this kills. */
  val woundEscapeTiles: Double = 3.0

  /** Wound-scaled escape margin (pure numbers for the suite):
    * loss fraction of total health times the cap, clamped. */
  def woundEscapeMarginTiles(totalHp: Int, maxTotalHp: Int): Double =
    if (maxTotalHp <= 0) 0.0
    else Mathematics.Maff.clamp((1.0 - totalHp.toDouble / maxTotalHp) * woundEscapeTiles, 0.0, woundEscapeTiles)

  def shouldFleeAttacker(distTiles: Double): Boolean =
    distTiles <= attackerFleeTiles

  /** Pixels below which a detector owns the Templar's position. */
  def evadeRadiusPixels(sightPixels: Double): Double =
    sightPixels + avoidBandTiles * 32.0

  def shouldEvade(distPixels: Double, sightPixels: Double): Boolean =
    distPixels < evadeRadiusPixels(sightPixels)

  /**
   * Exit margin beyond the avoidance band, in tiles: an evading Templar
   * keeps running until the detector is this far past the band. The hunt
   * destination (toward the enemy, often past the detector) directly
   * opposes the evade destination (away), so a sharp release re-triggers
   * on the next approach: live games show Hunt/Evade alternating ~150
   * times until the Templar dies without connecting. Latched LoneMarch
   * shape: enter sharp, hold inside the band, release past the margin.
   */
  val exitMarginTiles: Double = 2.0

  def evadeReleasePixels(sightPixels: Double): Double =
    evadeRadiusPixels(sightPixels) + exitMarginTiles * 32.0

  private val evading = new Latch

  def reset(): Unit = { evading.reset() }

  def evadeLatched(unitId: Int, distPixels: Double, sightPixels: Double): Boolean =
    evading(
      unitId,
      fires    = shouldEvade(distPixels, sightPixels),
      releases = distPixels > evadeReleasePixels(sightPixels),
      initial  = shouldEvade(distPixels, sightPixels))

  /**
   * Covered-target filter (pure pixels for the suite): a hunt target
   * standing inside a likely detector's evade radius re-arms the evade
   * on arrival, so the hunt skips it and holds instead of feeding the
   * same loop the latch just broke. The caller passes likely detectors
   * only; the band matches the evade above, so release and hunt agree.
   */
  def underDetection(target: Pixel, detectors: Seq[(Pixel, Double)]): Boolean =
    detectors.exists { case (detectorPixel, sightPixels) =>
      target.pixelDistance(detectorPixel) < evadeRadiusPixels(sightPixels)
    }

  def isRanged(rangePixels: Double): Boolean =
    RangedReach.isRanged(rangePixels)

  /**
   * Lone-detector hold (pure flags for the suite): full shields plus no
   * attacker near means the detector cannot punish the reveal, so the
   * hunt holds instead of running from an Overlord that cannot hit it.
   */
  def shouldHoldVsDetector(shieldsDown: Int, attackerNear: Boolean): Boolean =
    shieldsDown == 0 && ! attackerNear

  /**
   * Revealed-hide hold (pure numbers for the suite): a shot Templar is a
   * seen Templar, so while any ranged threat's reach plus the hide band
   * touches it, the hunt stays off - no re-attack into the guns that
   * just found it.
   */
  def shouldHide(distPixels: Double, rangePixels: Double): Boolean =
    isRanged(rangePixels) && distPixels < rangePixels + hideBandTiles * 32.0

  /**
   * Artillery yield (pure flags for the suite): an undetected Templar
   * never yields the guns - cloak is the armor, and leaving free kills
   * to dodge shells that cannot see it donates the hunt for nothing.
   * Only a hurt hull under live detection with a vessel answer or fresh
   * shots incoming walks out; everyone else keeps sniping.
   */
  val yieldHp: Int = 120

  /** Fresh shots count as detection for this long, in frames. */
  val yieldAttackedFrames: Int = Seconds(15)()

  def shouldYieldGuns(totalHp: Int, enemyDetected: Boolean, hasVessel: Boolean, attackedRecently: Boolean): Boolean =
    totalHp <= yieldHp && enemyDetected && (hasVessel || attackedRecently)

  /**
   * Detected retreat (pure flags for the suite, owner order, Steamhammer
   * grind): a revealed or shot Templar whose cloak no longer protects it
   * runs for safety instead of stepping around the guns - the hide is
   * blown, so the duel math below no longer prices anything. Shots always
   * blow the hide, even on full shields; the lone-detector hold stays for
   * eyes only: full shields with no attacker near cost nothing yet, so
   * the hunt holds instead of donating the map.
   */
  def shouldRetreatDetected(enemyDetected: Boolean, underAttack: Boolean, shieldsDown: Int, attackerNear: Boolean): Boolean =
    underAttack || (enemyDetected && ! shouldHoldVsDetector(shieldsDown, attackerNear))

  /**
   * Ghost-push gate (pure flags for the suite, owner order, Steamhammer
   * f17746): the stale-fog walk owns only dark unshot ground with no
   * detector on it - pushing toward a remembered gun through a live eye
   * walks the hull into the army that killed the memory. Detectors outrank
   * the push, so the evade owns those frames instead.
   */
  def shouldGhostPush(enemyDetected: Boolean, underAttack: Boolean, detectorNear: Boolean): Boolean =
    ! enemyDetected && ! underAttack && ! detectorNear

  /** Expansion-snipe eye clearance, in tiles (owner order): a slow eye
    * owns far more ground than its sight - the snipe needs the whole
    * approach dark, not just the target pixel outside the sight band. */
  val overlordClearTiles: Double = 15.0

  /**
   * Expansion-snipe gate (pure flags for the suite, owner order): a fully
   * healthy cloaked PvZ blade with no eye inside fifteen tiles takes the
   * expansion Sunken instead of chewing the base past it - the gun never
   * shoots back while the eye stays away.
   */
  def shouldSnipeExpansionSunken(isZerg: Boolean, fullHealth: Boolean, enemyDetected: Boolean, underAttack: Boolean, overlordNear: Boolean): Boolean =
    isZerg && fullHealth && ! enemyDetected && ! underAttack && ! overlordNear
}
