package Micro.Actions.Protoss.DarkTemplar

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class DarkTemplarRaidSuite extends AnyFunSuite {

  test("workers inside a tile and a twentieth always die first") {
    assert(DarkTemplarRaid.workerDefaultTiles == 1.05)
    assert(DarkTemplarRaid.shouldTakeWorker(0.0))
    assert(DarkTemplarRaid.shouldTakeWorker(1.05))
    assert( ! DarkTemplarRaid.shouldTakeWorker(1.06))
  }

  test("guns are avoided inside the gun-relative band, never dived") {
    // Cannon reach 7: a whole hull avoids to the edge hair plus
    // the latch gap (7.25), the wound term rides on top - the
    // shared standoff math, so the raid never disagrees with
    // the brain about the edge.
    assert(DarkTemplarRaid.shouldAvoidCannon(distTiles = 7.25, gunRangeTiles = 7.0, woundBonusTiles = 0.0))
    assert(DarkTemplarRaid.shouldAvoidCannon(distTiles = 4.0, gunRangeTiles = 7.0, woundBonusTiles = 0.0))
    assert( ! DarkTemplarRaid.shouldAvoidCannon(distTiles = 7.26, gunRangeTiles = 7.0, woundBonusTiles = 0.0))
    assert(DarkTemplarRaid.shouldAvoidCannon(distTiles = 14.25, gunRangeTiles = 7.0, woundBonusTiles = 7.0))
    assert( ! DarkTemplarRaid.shouldAvoidCannon(distTiles = 14.26, gunRangeTiles = 7.0, woundBonusTiles = 7.0))
  }

  test("the escape lands past the release band, on the away ray") {
    val release = DarkTemplarRaid.releaseDistTiles(gunRangeTiles = 7.0, woundBonusTiles = 0.0)
    assert(math.abs(release - 7.25) < 1e-9)
    val out = DarkTemplarRaid.escapeFrom(Pixel(0, 0), Pixel(96, 0), release)
    assert(out.x < 0 && out.y == 0)
    val distTiles = Pixel(0, 0).pixelDistance(out) / 32.0
    assert(distTiles > release)
    assert(Math.abs(distTiles - (release + 1.0)) < 0.1)
  }
}
