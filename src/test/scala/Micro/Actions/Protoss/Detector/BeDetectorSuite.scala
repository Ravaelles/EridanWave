package Micro.Actions.Protoss.Detector

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class BeDetectorSuite extends AnyFunSuite {

  test("static-gun keep-off latches at eight tiles and releases at twelve") {
    assert(BeDetector.gunKeepOffTiles == 8.0)
    assert(BeDetector.gunReleaseTiles == 12.0)
    assert(BeDetector.gunFires(distTiles = 7.9))
    assert(BeDetector.gunFires(distTiles = 0.0))
    assert( ! BeDetector.gunFires(distTiles = 8.0))
    assert(BeDetector.gunReleases(distTiles = 12.0))
    assert( ! BeDetector.gunReleases(distTiles = 11.9))
  }

  test("fast hunters inside eleven tiles turn the eye") {
    assert(BeDetector.hunterFleeTiles == 11.0)
    assert(BeDetector.hunterFleeApplies(distTiles = 11.0))
    assert(BeDetector.hunterFleeApplies(distTiles = 2.0))
    assert( ! BeDetector.hunterFleeApplies(distTiles = 11.1))
  }

  test("hunter flee latch releases at sixteen tiles (band, not edge)") {
    assert(BeDetector.hunterReleaseTiles == 16.0)
    assert(BeDetector.hunterReleases(distTiles = 16.0))
    assert( ! BeDetector.hunterReleases(distTiles = 15.9))
  }

  test("escort claims only with a friendly warrior within twelve tiles") {
    assert(BeDetector.escortTiles == 12.0)
    assert(BeDetector.escortApplies(nearestWarriorTiles = 12.0))
    assert(BeDetector.escortApplies(nearestWarriorTiles = 0.0))
    assert( ! BeDetector.escortApplies(nearestWarriorTiles = 12.1))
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

  test("forward push: glued behind dragoons, shield-whole, long unattacked, front not yet engaged") {
    assert(BeDetector.forwardPushMaxDragoonTiles == 2.0)
    assert(BeDetector.forwardPushQuietFrames == 300)
    assert(BeDetector.forwardPushEngagedTiles == 4.0)
    assert(BeDetector.forwardPushApplies(nearestDragoonTiles = 1.9, shieldHealthy = true, framesSinceDamaged = 301, nearestFriendlyToEnemyTiles = 4.1))
    // observer already out ahead of the dragoons: not the glued-behind case
    assert( ! BeDetector.forwardPushApplies(nearestDragoonTiles = 2.0, shieldHealthy = true, framesSinceDamaged = 301, nearestFriendlyToEnemyTiles = 9.0))
    // shields dented or recently shot at: stay with the pack
    assert( ! BeDetector.forwardPushApplies(nearestDragoonTiles = 1.0, shieldHealthy = false, framesSinceDamaged = 301, nearestFriendlyToEnemyTiles = 9.0))
    assert( ! BeDetector.forwardPushApplies(nearestDragoonTiles = 1.0, shieldHealthy = true, framesSinceDamaged = 300, nearestFriendlyToEnemyTiles = 9.0))
    // front already engaged: escort resumes, no push
    assert( ! BeDetector.forwardPushApplies(nearestDragoonTiles = 1.0, shieldHealthy = true, framesSinceDamaged = 301, nearestFriendlyToEnemyTiles = 4.0))
  }

  test("detector standoff yields inside sight plus margin, releases past both") {
    assert(BeDetector.detectorSightMarginTiles == 2.0)
    assert(BeDetector.shouldYieldToDetector(distTiles = 8.9, detectorSightTiles = 7.0))
    assert( ! BeDetector.shouldYieldToDetector(distTiles = 9.0, detectorSightTiles = 7.0))
    assert(BeDetector.standOffReleaseTiles(detectorSightTiles = 7.0) == 11.0)
  }

  test("templar watch follows inside twenty ground tiles, releases past twenty-six") {
    assert(BeDetector.templarFollowTiles == 20.0)
    assert(BeDetector.templarReleaseTiles == 26.0)
    assert(BeDetector.templarInRange(distTiles = 20.0))
    assert( ! BeDetector.templarInRange(distTiles = 20.1))
    assert(BeDetector.templarReleased(distTiles = 26.1))
    assert( ! BeDetector.templarReleased(distTiles = 26.0))
  }

  test("eyes spread at fifteen tiles - stacked eyes die together") {
    assert(BeDetector.spreadMinTiles == 15.0)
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

  test("flee margin scales with the wound and never parks inside the longest gun's reach") {
    assert(BeDetector.fleeMarginLowTiles == 6.0)
    assert(BeDetector.fleeMarginHighTiles == 12.0)
    // fresh eye, no gun answers: the low band edge
    assert(BeDetector.fleeMarginTiles(wound01 = 0.0, worstReachTiles = 0.0) == 6.0)
    // dying eye: the high band edge
    assert(BeDetector.fleeMarginTiles(wound01 = 1.0, worstReachTiles = 0.0) == 12.0)
    // a seven-tile cannon reach beats the fresh band: 7 + 2 buffer
    assert(BeDetector.fleeMarginTiles(wound01 = 0.0, worstReachTiles = 7.0) == 9.0)
    // mid wound lerps inside the band when reach is short
    val mid = BeDetector.fleeMarginTiles(wound01 = 0.5, worstReachTiles = 0.0)
    assert(mid > 6.0 && mid < 12.0)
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

  test("mobile-gun flee dest sits on the attacker's own margin ring, away from it") {
    // Review fix: the dest used to be a fixed stride from the eye's
    // current pixel away from the attacker centroid (margins
    // inflated by the farthest gun in the battle). Now absolute
    // like the static-gun leg: attacker at origin, eye ten tiles
    // east, margin twelve - dest lands two tiles past the eye, on
    // the twelve-tile ring around the attacker.
    val dest = BeDetector.mobileGunDest(
      attacker = Mathematics.Points.Pixel(0, 0),
      own = Mathematics.Points.Pixel(320, 0),
      marginTiles = 12.0, distTiles = 10.0)
    assert(dest == Mathematics.Points.Pixel(384, 0))
  }

  test("the eye holds post inside two tiles instead of re-issuing") {
    assert(BeDetector.postHoldTiles == 2.0)
    assert(BeDetector.holdsPost(distTiles = 2.0))
    assert(BeDetector.holdsPost(distTiles = 0.0))
    assert( ! BeDetector.holdsPost(distTiles = 2.1))
  }
}
