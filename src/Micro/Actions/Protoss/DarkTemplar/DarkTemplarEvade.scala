package Micro.Actions.Protoss.DarkTemplar

import Mathematics.Points.Pixel
import Utilities.Latch
import Utilities.Time.Seconds

/**
 * Pure detector evasion for a hunting Dark Templar (no game
 * access; ported from EriWave2, owner order 2026-12-24): a
 * detector that can see the Templar unmakes it, so the hunt
 * never leads through detection. Inside the detector's sight
 * plus a two-tile avoidance band the Templar breaks off
 * everything and runs; the latch holds until clear past the
 * band plus two more tiles, so boundary breathing never trades
 * Approach/Retreat frames (Stardust trace f10536+: DuelCommit/
 * Stealth metronome every 12 frames). Distances in pixels
 * unless named tiles. The thin game seams live in BeDarkTemplar.
 */
object DarkTemplarEvade {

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
   * the Templar, so waiting to see the detector means standing revealed
   * under closing guns; withdrawing on the tile flag instead keeps the
   * decision on ground truth, not on eyesight.
   */
  def shouldWithdrawRevealed(enemyDetected: Boolean, underAttack: Boolean): Boolean =
    enemyDetected || underAttack

  /**
   * Overlord memory window, in frames (owner order, Crona): the hunt
   * walks into overlords last seen seconds ago, so a slow eye owns its
   * ground fifteen seconds back - not just while visible. Faster
   * detectors keep today's eyesight-only rule: their ghosts lie.
   */
  val overlordMemoryFrames: Int = Seconds(15)()

  /** Wounded-blade overlord memory, in frames (owner order
    * 2026-12-31): a shield-battered Templar (shields at or
    * under the line below) remembers overlords twenty seconds
    * back - fogged eyes at fifteen-to-twenty seconds killed
    * blades that walked their ground blind. */
  val overlordWoundedMemoryFrames: Int = Seconds(20)()

  /** Shield line for the wounded overlord rules, in shield
    * points (owner order 2026-12-31). */
  val overlordAvoidMaxShields: Int = 20

  /** A non-visible overlord seen inside the window still owns the ground. */
  def remembersOverlord(visible: Boolean, framesSinceSeen: Int, shields: Int): Boolean =
    !visible && framesSinceSeen <=
      (if (shields <= overlordAvoidMaxShields) overlordWoundedMemoryFrames else overlordMemoryFrames)

  /** Wounded overlord evade extra (pure tiles for the suite):
    * the seam feeds unit.woundPercentBonus(0, 7); healthy
    * blades pay no extra distance. */
  def overlordEvadeExtraTiles(shields: Int, woundBonusTiles: Double): Double =
    if (shields <= overlordAvoidMaxShields) woundBonusTiles else 0.0

  /**
   * Unfinished (pure completion flag for the suite, owner order,
   * fourth attempt on the old branch): a building under construction
   * neither shoots nor detects, so the hunt ATTACKS it - morphing
   * enemy cannons are prey, never keep-out ground. Completion is the
   * BWAPI isCompleted flag (`complete`) and nothing else.
   */
  def isUnfinished(complete: Boolean): Boolean =
    !complete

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
    * none. */
  val woundEscapeTiles: Double = 3.0

  /** Wound-scaled escape margin (pure numbers for the suite):
    * loss fraction of total health times the cap, clamped. */
  def woundEscapeMarginTiles(totalHp: Int, maxTotalHp: Int): Double =
    if (maxTotalHp <= 0) 0.0
    else Mathematics.Maff.clamp((1.0 - totalHp.toDouble / maxTotalHp) * woundEscapeTiles, 0.0, woundEscapeTiles)

  def shouldFleeAttacker(distTiles: Double): Boolean =
    distTiles <= attackerFleeTiles

  /**
   * Scanner-sweep flee radius, in edge tiles (owner order
   * 2026-12-31, Iron trace f9455): an enemy Scanner Sweep this
   * close reveals the blade - the shelling legs kept shelving
   * the detector building under it (Fight(No)/
   * DTDetectorBuilding) while the cloak burned away. The flee to
   * the main base outranks every other DT leg.
   */
  val scannerFleeTiles: Double = 10.0

  /** Scanner-flee entry (pure tiles for the suite). */
  def shouldFleeScannerSweep(distTiles: Double): Boolean =
    distTiles <= scannerFleeTiles

  private val scannerFleeing = new Latch

  /**
   * Latched scanner flee: enters sharp inside the ten-tile
   * radius and holds until the sweep itself is gone - releasing
   * at the radius edge would walk the blade straight back into
   * the still-live reveal on the hunt's way in. The seam votes
   * this every frame (nearest sweep distance feeds entry;
   * no live sweep feeds release).
   */
  /** Scanner release margin, in tiles past the entry ring
    * (review fix 2027-01-01): the flee holds until the nearest
    * sweep stands this far past ten tiles - releasing only
    * when no sweep exists anywhere pinned the blade at home
    * under normal late-game scan cadence. */
  val scannerReleaseMarginTiles: Double = 2.0

  def scannerFleeLatched(unitId: Int, nearestSweepTiles: Double): Boolean =
    scannerFleeing(
      unitId,
      fires    = shouldFleeScannerSweep(nearestSweepTiles),
      releases = nearestSweepTiles > scannerFleeTiles + scannerReleaseMarginTiles,
      initial  = shouldFleeScannerSweep(nearestSweepTiles))

  /** Pixels below which a detector owns the Templar's position. */
  def evadeRadiusPixels(sightPixels: Double, extraTiles: Double = 0.0): Double =
    sightPixels + avoidBandTiles * 32.0 + extraTiles * 32.0

  def shouldEvade(distPixels: Double, sightPixels: Double, extraTiles: Double = 0.0): Boolean =
    distPixels < evadeRadiusPixels(sightPixels, extraTiles)

  /**
   * Exit margin beyond the avoidance band, in tiles: an evading Templar
   * keeps running until the detector is this far past the band. The hunt
   * destination (toward the enemy, often past the detector) directly
   * opposes the evade destination (away), so a sharp release re-triggers
   * on the next approach: live games show Hunt/Evade alternating times
   * until the Templar dies without connecting. Latched shape: enter
   * sharp, hold inside the band, release past the margin.
   */
  val exitMarginTiles: Double = 2.0

  def evadeReleasePixels(sightPixels: Double, extraTiles: Double = 0.0): Double =
    evadeRadiusPixels(sightPixels, extraTiles) + exitMarginTiles * 32.0

  private val evading = new Latch

  def reset(): Unit = {
    evading.reset()
    scannerFleeing.reset()
  }

  def evadeLatched(unitId: Int, distPixels: Double, sightPixels: Double, extraTiles: Double = 0.0): Boolean =
    evading(
      unitId,
      fires    = shouldEvade(distPixels, sightPixels, extraTiles),
      releases = distPixels > evadeReleasePixels(sightPixels, extraTiles),
      initial  = shouldEvade(distPixels, sightPixels, extraTiles))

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

  /**
   * Lone-detector hold (pure flags for the suite): full shields plus no
   * attacker near means the detector cannot punish the reveal, so the
   * hunt holds instead of running from an Overlord that cannot hit it.
   */
  def shouldHoldVsDetector(shieldsDown: Int, attackerNear: Boolean): Boolean =
    shieldsDown == 0 && !attackerNear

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
    underAttack || (enemyDetected && !shouldHoldVsDetector(shieldsDown, attackerNear))

  /** Detector-flee homeward line, in ground tiles from main
    * (owner order 2027-01-01): past this distance a blown
    * blade flees toward the main base instead of away from
    * the threat - away-circles inside an enemy base keep it
    * under the guns that revealed it. */
  val detectorFleeHomeTiles: Double = 15.0

  /** Homeward-flee read (pure tiles for the suite). */
  def detectorFleeHomeApplies(distToMainTiles: Double): Boolean =
    distToMainTiles > detectorFleeHomeTiles

  /**
   * Protected target list radius, in tiles (owner order): inside this of
   * the hull, a target covered by a completed enemy cannon is struck
   * from the list instead of walked to - the blade picks a building it
   * can actually swing at from safe ground (outside the gun's reach).
   */
  val protectedListTiles: Double = 15.0

  /**
   * Protected target (pure tiles for the suite): the target stands
   * inside the completed gun's own reach, so the blade would have
   * to enter that reach to swing at it. Distances caller-fed, fogged
   * guns included by the caller.
   */
  def isProtected(distToTargetTiles: Double, targetToGunTiles: Double, gunRangeTiles: Double): Boolean =
    distToTargetTiles <= protectedListTiles && targetToGunTiles <= gunRangeTiles
}
