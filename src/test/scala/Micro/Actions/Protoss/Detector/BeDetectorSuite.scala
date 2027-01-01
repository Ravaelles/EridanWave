package Micro.Actions.Protoss.Detector

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class BeDetectorSuite extends AnyFunSuite {

  test("fast hunters turn a seen eye: detector inside eleven, hunter inside twenty") {
    // EriWave2 fleeFastHunters gate: the eye must actually be SEEN
    // (a detector within 11 tiles) for the hunter warning to count -
    // an unseen eye does not donate its scout post to every passerby.
    assert(BeDetector.hunterFleeDetectorTiles == 11.0)
    assert(BeDetector.hunterFleeThreatTiles == 20.0)
    assert(BeDetector.shouldFleeHunters(detectorTiles = 11.0, hunterTiles = 20.0))
    assert(BeDetector.shouldFleeHunters(detectorTiles = 2.0, hunterTiles = 2.0))
    assert( ! BeDetector.shouldFleeHunters(detectorTiles = 11.1, hunterTiles = 2.0))
    assert( ! BeDetector.shouldFleeHunters(detectorTiles = 2.0, hunterTiles = 20.1))
    assert( ! BeDetector.shouldFleeHunters(detectorTiles = 2.0, hunterTiles = 2.0, detectorVisible = false))
  }

  test("observer standoff needs an anti-air gun inside ten tiles") {
    // Owner order 2026-12-26: with no enemy anti-air weapon within
    // ten tiles the mobile-detector standoff never claims the eye.
    assert(BeDetector.standoffAntiAirTiles == 10.0)
    assert(BeDetector.antiAirNearApplies(nearestAntiAirTiles = 10.0))
    assert(BeDetector.antiAirNearApplies(nearestAntiAirTiles = 0.0))
    assert( ! BeDetector.antiAirNearApplies(nearestAntiAirTiles = 10.1))
    assert( ! BeDetector.antiAirNearApplies(nearestAntiAirTiles = Double.PositiveInfinity))
  }

  test("extra eyes take overwatch roles instead of all following the main army (owner order 2026-12-30)") {
    // Rank 0 (senior): main army duties as before. Rank 1: enemy
    // natural overwatch. Rank 2: enemy main overwatch. Ranks 3+
    // alternate main/natural so no two extra eyes stack one post.
    assert(BeDetector.overwatchRole(rank = 0) == 0)
    assert(BeDetector.overwatchRole(rank = 1) == 1)
    assert(BeDetector.overwatchRole(rank = 2) == 2)
    // Rank 3+ returns to the main army (owner order 2026-12-30):
    // only the second and third eyes overwatch; every further
    // eye reinforces the main-army duties instead of stacking
    // or cycling posts.
    assert(BeDetector.overwatchRole(rank = 3) == 0)
    assert(BeDetector.overwatchRole(rank = 4) == 0)
    assert(BeDetector.overwatchRole(rank = 5) == 0)
    assert(BeDetector.overwatchRole(rank = 10) == 0)
    // Threat floor: 5.5 tiles base + wound bonus 0..7.
    assert(BeDetector.overwatchThreatFloor(woundBonusTiles = 0.0) == 5.5)
    assert(BeDetector.overwatchThreatFloor(woundBonusTiles = 3.5) == 9.0)
    assert(BeDetector.overwatchThreatFloor(woundBonusTiles = 7.0) == 12.5)
    assert(BeDetector.overwatchBandTiles == 8.0)
  }

  test("overwatch post prefers unwalkable ground, then threat distance, inside the choke band") {
    // Candidates: (pixel, unwalkableTerrain, chokeDistTiles, nearestThreatTiles).
    val walkableNear = (Pixel(100, 0), false, 1.0, 20.0)
    val cliffFarther = (Pixel(200, 0), true, 6.0, 12.0)
    val cliffSafer = (Pixel(300, 0), true, 7.0, 15.0)
    val cliffNearChoke = (Pixel(400, 0), true, 2.0, 15.0)
    val outsideBand = (Pixel(500, 0), true, 8.1, 30.0)
    val insideThreatFloor = (Pixel(600, 0), true, 1.0, 9.9)
    val floor = BeDetector.overwatchThreatFloor(woundBonusTiles = 4.5) // 10.0
    // unwalkable beats walkable even at far smaller threat distance
    assert(BeDetector.overwatchPost(Seq(walkableNear, cliffFarther), floor).contains(Pixel(200, 0)))
    // among unwalkable: safest (max threat dist) wins; tie -> nearer choke
    assert(BeDetector.overwatchPost(Seq(cliffFarther, cliffSafer, cliffNearChoke), floor).contains(Pixel(400, 0)))
    // outside the 8-tile band and inside the threat floor are both excluded
    assert(BeDetector.overwatchPost(Seq(outsideBand, insideThreatFloor), floor).isEmpty)
    assert(BeDetector.overwatchPost(Seq.empty, floor).isEmpty)
    // band edge itself is allowed
    assert(BeDetector.overwatchPost(Seq((Pixel(700, 0), false, 8.0, 10.0)), floor).contains(Pixel(700, 0)))
    // threat exactly at the floor is allowed
    assert(BeDetector.overwatchPost(Seq((Pixel(800, 0), false, 4.0, 10.0)), floor).contains(Pixel(800, 0)))
  }

  test("scout post sits ten past the foremost hull, leashed to seven of the pack centroid vs Zerg") {
    val foremost = Pixel(0, 0)
    val foeCentroid = Pixel(3200, 0)
    val packCentroid = Pixel(0, 0)
    // non-Zerg: full ten-tile post toward the foe centroid
    assert(BeDetector.scoutPost(foremost, foeCentroid, packCentroid, vsZerg = false) == Pixel(320, 0))
    // vs Zerg: clamped to seven tiles from the pack centroid
    assert(BeDetector.scoutPost(foremost, foeCentroid, packCentroid, vsZerg = true) == Pixel(224, 0))
    // post already inside the leash (pack centroid near it): unclamped
    assert(BeDetector.scoutPost(foremost, foeCentroid, Pixel(300, 0), vsZerg = true) == Pixel(320, 0))
  }

  test("templar watch follows inside twenty ground tiles, releases past twenty-six") {
    assert(BeDetector.templarFollowTiles == 20.0)
    assert(BeDetector.templarReleaseTiles == 26.0)
    assert(BeDetector.templarInRange(distTiles = 20.0))
    assert( ! BeDetector.templarInRange(distTiles = 20.1))
    assert(BeDetector.templarReleased(distTiles = 26.1))
    assert( ! BeDetector.templarReleased(distTiles = 26.0))
  }

  test("eyes spread at eighteen tiles - stacked eyes die together") {
    // Owner order 2026-12-30: +3 tiles over the previous 15.0.
    assert(BeDetector.spreadMinTiles == 18.0)
  }

  test("overmind trigger: no known enemies, or maxed with no building position") {
    assert(BeDetector.overmindSupply == 150)
    assert(BeDetector.oversees(isObserver = true, hasKnownEnemies = false, supplyUsed200 = 0, hasBuildingPosition = false))
    assert(BeDetector.oversees(isObserver = true, hasKnownEnemies = false, supplyUsed200 = 200, hasBuildingPosition = true))
    assert(BeDetector.oversees(isObserver = true, hasKnownEnemies = true, supplyUsed200 = 151, hasBuildingPosition = false))
    assert( ! BeDetector.oversees(isObserver = true, hasKnownEnemies = true, supplyUsed200 = 150, hasBuildingPosition = false))
    assert( ! BeDetector.oversees(isObserver = true, hasKnownEnemies = true, supplyUsed200 = 200, hasBuildingPosition = true))
    assert( ! BeDetector.oversees(isObserver = false, hasKnownEnemies = false, supplyUsed200 = 0, hasBuildingPosition = false))
  }

  test("overmind arrival releases the spot so the next frame re-picks") {
    assert(BeDetector.arriveTiles == 3.0)
    assert(BeDetector.arrived(distTiles = 3.0))
    assert( ! BeDetector.arrived(distTiles = 3.1))
  }

  test("overmind picks the freshest trail, else a roam tile in bounds") {
    assert(BeDetector.lastSeenSpot(Seq((10, 10, 100), (20, 20, 500), (30, 30, 300))).contains((20, 20)))
    assert(BeDetector.lastSeenSpot(Seq.empty).isEmpty)
    assert(BeDetector.roamTile(randX = 0.5, randY = 0.25, mapTilesW = 128, mapTilesH = 96) == Mathematics.Points.Tile(64, 24))
    assert(BeDetector.roamTile(randX = 1.0, randY = 1.0, mapTilesW = 128, mapTilesH = 96) == Mathematics.Points.Tile(127, 95))
  }

  test("scout tail picks the nearest UNEXPLORED scout tile, none when the squad wrote none") {
    // Review fix: the tail used to pick the nearest tile regardless
    // of explored state - the eye arrived, the tile under it turned
    // explored, and it parked there forever instead of sweeping.
    // (Pixel, explored) pairs feed the pure kernel; all-explored
    // falls back to nearest overall.
    val near = Mathematics.Points.Pixel(64, 96)
    val mid = Mathematics.Points.Pixel(640, 640)
    val far = Mathematics.Points.Pixel(960, 1280)
    assert(BeDetector.nearestScoutPixel(Mathematics.Points.Pixel(0, 0), Seq((far, false), (near, true), (mid, false))).contains(mid))
    assert(BeDetector.nearestScoutPixel(Mathematics.Points.Pixel(0, 0), Seq((far, true), (near, true))).contains(near))
    assert(BeDetector.nearestScoutPixel(Mathematics.Points.Pixel(0, 0), Seq.empty).isEmpty)
  }

  test("the eye holds post inside two tiles instead of re-issuing") {
    assert(BeDetector.postHoldTiles == 2.0)
    assert(BeDetector.holdsPost(distTiles = 2.0))
    assert(BeDetector.holdsPost(distTiles = 0.0))
    assert( ! BeDetector.holdsPost(distTiles = 2.1))
  }

  test("overmind trails re-pick only live units seen since the last check (owner order 2027-01-01)") {
    // Monster trace f18239-19294: the eye camped an expansion
    // long after its hidden ling was killed - the dead unit's
    // trail stayed freshest forever and won every re-pick.
    def eligible(believedAlive: Boolean = true, trailLastSeen: Int = 100, checkedFrame: Int = Int.MinValue): Boolean =
      BeDetector.overmindTrailEligible(believedAlive, trailLastSeen, checkedFrame)
    assert(eligible())
    assert( ! eligible(believedAlive = false))
    assert(eligible(trailLastSeen = 101, checkedFrame = 100))
    assert( ! eligible(trailLastSeen = 100, checkedFrame = 100))
    assert( ! eligible(trailLastSeen = 99, checkedFrame = 100))
  }
}
