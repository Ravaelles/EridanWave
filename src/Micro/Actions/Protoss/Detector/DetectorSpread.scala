package Micro.Actions.Protoss.Detector

import Mathematics.Points.Pixel
import Utilities.Latch

/**
 * Pure detector spread (no game access): Atlantis SpreadOutDetectors keeps
 * same-type eyes nine tiles apart, and only the newer unit moves - the
 * older holds its watch. Tiles in, tiles out; pixels only convert to call
 * the engine project (rule 12).
 */
object DetectorSpread {

  // Eye spacing lives in BeDetector.spreadMinTiles (review fix: the
  // duplicate minDistTiles here had no reader - one home).

  /** Margin past a mobile detector's own sight, in tiles (owner order):
    * the eye holds outside what can see it - a fixed six-tile ring parks
    * it revealed under Overlord eyes (seven) while the escorts close in.
    * Static detectors keep the gun legs below, never this ring: a cannon
    * cannot chase, so standing seen-but-out-of-range costs nothing. */
  val detectorSightMarginTiles: Double = 2.0

  /** Release past the sight-relative keep-off, in tiles: same latched
    * shape as the Vessel ring, so the escort pull cannot flap the eye
    * on the edge. */
  val detectorReleaseTiles: Double = 2.0

  /** Inside the detector's sight plus the margin the eye backs away. */
  def shouldYieldToDetector(distTiles: Double, detectorSightTiles: Double): Boolean =
    distTiles < detectorSightTiles + detectorSightMarginTiles

  /** Past the sight plus both margins the eye resumes instead of backing. */
  def standOffReleaseTiles(detectorSightTiles: Double): Double =
    detectorSightTiles + detectorSightMarginTiles + detectorReleaseTiles

  /**
   * Science Vessels keep-off, in tiles: a Vessel sees eleven out, so an
   * eye inside eleven is already compromised - six would skim inside
   * the sight ring while the escort still pulls the eye in. Same
   * latched shape as the generic standoff, wider band.
   */
  val vesselKeepOffTiles: Double = 11.0

  /** Inside the Vessel ring the eye backs away instead of closing. */
  def shouldYieldToVessel(distTiles: Double): Boolean =
    distTiles < vesselKeepOffTiles

  /**
   * Yield latch, per eye: enter sharp at the sight-relative edge, hold
   * inside the band, release past both margins - the escort pull cannot
   * flap the eye on the edge. Per-eye, reset per game.
   */
  private val yielding = new Latch

  def reset(): Unit = { yielding.reset(); yieldingVessel.reset() }

  def standOffLatched(eyeId: Int, distTiles: Double, detectorSightTiles: Double, detectorVisible: Boolean = true): Boolean =
    yielding(
      eyeId,
      fires    = detectorVisible && shouldYieldToDetector(distTiles, detectorSightTiles),
      releases = ! detectorVisible || distTiles > standOffReleaseTiles(detectorSightTiles),
      initial  = detectorVisible && shouldYieldToDetector(distTiles, detectorSightTiles))

  /** Full standoff past the detector's sight plus the margin. */
  def standOff(us: Pixel, them: Pixel, keepOffTiles: Double): Pixel =
    them.project(us, keepOffTiles * 32.0)

  /**
   * Vessel standoff release, in tiles: same latched shape as the generic
   * ring - enter sharp at eleven, hold inside the band, release past
   * thirteen - so the escort pull cannot flap the eye on the edge.
   */
  val vesselReleaseTiles: Double = 2.0

  def vesselReleaseDistTiles: Double = vesselKeepOffTiles + vesselReleaseTiles

  private val yieldingVessel = new Latch

  def standOffVesselLatched(eyeId: Int, distTiles: Double, detectorVisible: Boolean = true): Boolean =
    yieldingVessel(
      eyeId,
      fires    = detectorVisible && shouldYieldToVessel(distTiles),
      releases = ! detectorVisible || distTiles > vesselReleaseDistTiles,
      initial  = detectorVisible && shouldYieldToVessel(distTiles))

  /** Full standoff from a Vessel along the ray past us. */
  def standOffVessel(us: Pixel, them: Pixel): Pixel =
    them.project(us, vesselKeepOffTiles * 32.0)

  /**
   * Detected-eye margin, in tiles: a compromised eye never sits inside
   * the guns - it holds this clear of the centroid of everything that
   * can hit it. Small on purpose: detection already costs the watch,
   * the margin only buys the walk-out instead of donating the hull.
   */
  val detectedMarginTiles: Double = 4.0

  /** Step past the margin, in tiles: the fallback lands outside, not on it. */
  val detectedPastLineTiles: Double = 1.0

  /** Inside the detected margin the eye steps out instead of holding. */
  def shouldYieldToCentroid(distTiles: Double): Boolean =
    distTiles < detectedMarginTiles

  /** Full step-out from the gun centroid along the ray past us. */
  def stepOutFromCentroid(us: Pixel, centroid: Pixel): Pixel =
    centroid.project(us, (detectedMarginTiles + detectedPastLineTiles) * 32.0)
}
