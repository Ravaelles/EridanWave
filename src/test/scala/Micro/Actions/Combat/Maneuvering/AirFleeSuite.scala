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

  test("focus and flee point are the shipped centroid reads") {
    assert(AirFlee.focus(Seq.empty).isEmpty)
    assert(AirFlee.focus(Seq(Pixel(100, 100), Pixel(300, 100))).contains(Pixel(200, 100)))
    assert(AirFlee.fleeFrom(Pixel(200, 200), Pixel(200, 100), marginTiles = 3.0) == Pixel(200, 296))
  }
}
