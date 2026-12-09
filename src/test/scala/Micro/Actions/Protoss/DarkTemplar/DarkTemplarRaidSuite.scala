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

  test("guns are avoided inside the fixed band, never dived") {
    assert(DarkTemplarRaid.shouldAvoidCannon(distTiles = 7.35))
    assert(DarkTemplarRaid.shouldAvoidCannon(distTiles = 4.0))
    assert( ! DarkTemplarRaid.shouldAvoidCannon(distTiles = 7.36))
  }

  test("the escape lands past the release band, on the away ray") {
    val out = DarkTemplarRaid.escapeFrom(Pixel(0, 0), Pixel(96, 0))
    assert(out.x < 0 && out.y == 0)
    val distTiles = Pixel(0, 0).pixelDistance(out) / 32.0
    assert(distTiles > DarkTemplarRaid.releaseDistTiles())
    assert(Math.abs(distTiles - (DarkTemplarStaticStandoff.releaseTiles + 1.0)) < 0.1)
    assert(Math.abs(DarkTemplarRaid.releaseDistTiles() - 7.35) < 1e-9)
  }
}
