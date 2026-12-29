package Micro.Actions.Combat.Maneuvering

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class AirFleeSuite extends AnyFunSuite {

  private val mapW = 4096
  private val mapH = 4096

  test("the wound band never parks inside the longest answering gun") {
    // Owner order: a fresh eye fleeing a cannon to six tiles sits inside
    // its seven-tile reach and dies standing - the margin clears the
    // worst reach plus the buffer instead.
    assert(AirFlee.reachMarginTiles(0.0, 6.0, 12.0, 7.0) == 9.0)
    assert(AirFlee.reachMarginTiles(0.0, 6.0, 12.0, 4.0) == 6.0)
    assert(AirFlee.reachMarginTiles(1.0, 6.0, 12.0, 7.0) == 12.0)
    assert(AirFlee.reachMarginTiles(1.0, 6.0, 12.0, 11.0) == 13.0)
  }

  test("no score or no latch means no scored flee") {
    assert(AirFlee.fleeScored(Pixel(2000, 2000), Seq.empty, _ => true, 128.0, mapW, mapH).isEmpty)
    assert(AirFlee.fleeScored(Pixel(2000, 2000), Seq((Pixel(2100, 2000), 5.0)), _ => false, 128.0, mapW, mapH).isEmpty)
  }

  test("a scored flee runs straight away from the worst threat") {
    val away = AirFlee.fleeScored(
      Pixel(2000, 2000),
      Seq((Pixel(2100, 2000), 5.0), (Pixel(2000, 2100), 9.0)),
      _ => true,
      128.0, mapW, mapH)
    assert(away.contains(Pixel(2000, 2000 - 128)))
  }

  test("blended flee dest: no anchors is the pure away-ray, anchors bend the run") {
    // Owner order 2026-12-26: observer flee blend 3 away : 3 squad : 1 natural.
    val own = Pixel(1000, 1000)
    val foe = Pixel(800, 1000)
    // no anchors: exactly the old projection, margin east
    assert(AirFlee.blendDest(own, foe, 320.0, awayWeight = 3.0, Seq.empty) == Pixel(1320, 1000))
    // squad anchor due west at equal weight: opposed blend falls
    // back to the pure away-ray, never a stand-still claim
    assert(AirFlee.blendDest(own, foe, 320.0, awayWeight = 3.0, Seq((Pixel(0, 1000), 3.0))) == Pixel(1320, 1000))
    // squad anchor south-west: dest bends squad-ward (far less east
    // than the pure 1320 ray, pulled south) while keeping clear of the foe
    val bent = AirFlee.blendDest(own, foe, 320.0, awayWeight = 3.0, Seq((Pixel(200, 1400), 3.0)))
    assert(bent.x < 1320 && bent.y > own.y && bent.x > foe.x, s"blend did not bend squad-ward: $bent")
    // natural anchor due south at weight 1 tilts the run south-east
    val tilted = AirFlee.blendDest(own, foe, 320.0, awayWeight = 3.0, Seq((Pixel(1000, 2000), 1.0)))
    assert(tilted.x > own.x && tilted.y > own.y, s"natural weight did not tilt the run: $tilted")
  }

  test("clearance is signed distance to the standoff, not travel from own ground (owner order 2026-12-28)") {
    // PvT observer traces: travel-margin flees ended a full margin
    // behind own army. Clearance-based flight ends AT the target
    // distance from the foe: travel = positive part only.
    assert(AirFlee.clearancePx(14.0, 11.0) == 96.0)
    assert(AirFlee.clearancePx(14.0, 14.0) == 0.0)
    assert(AirFlee.clearancePx(14.0, 20.0) == -192.0)
    assert(AirFlee.clearancePx(6.0, 3.0) == 96.0)
  }

  test("focus and flee point are the shipped centroid reads") {
    assert(AirFlee.focus(Seq.empty).isEmpty)
    assert(AirFlee.focus(Seq(Pixel(100, 100), Pixel(300, 100))).contains(Pixel(200, 100)))
    assert(AirFlee.fleeFrom(Pixel(200, 200), Pixel(200, 100), marginTiles = 3.0) == Pixel(200, 296))
  }
}
