package Micro.Actions.Combat.Maneuvering

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class AirFleeSuite extends AnyFunSuite {

  private val mapW = 4096
  private val mapH = 4096

  test("nothing in trigger means no flee") {
    assert(AirFlee.fleePixel(Pixel(0, 0), Seq(Pixel(13 * 32, 0)), wound01 = 1.0, mapW, mapH).isEmpty)
    assert(AirFlee.fleePixel(Pixel(0, 0), Seq.empty, wound01 = 1.0, mapW, mapH).isEmpty)
  }

  test("a custom trigger reaches past the shared twelve") {
    val at13 = Seq(Pixel(13 * 32, 0))
    assert(AirFlee.fleePixel(Pixel(0, 0), at13, wound01 = 0.0, mapW, mapH).isEmpty)
    assert(AirFlee.fleePixel(
      Pixel(0, 0), at13, wound01 = 0.0, mapW, mapH,
      AirFlee.marginLowTiles, AirFlee.marginHighTiles, triggerTiles = 14.0).isDefined)
    assert(AirFlee.fleePixel(
      Pixel(0, 0), Seq(Pixel(15 * 32, 0)), wound01 = 0.0, mapW, mapH,
      AirFlee.marginLowTiles, AirFlee.marginHighTiles, triggerTiles = 14.0).isEmpty)
  }

  test("a threat on the edge still triggers") {
    assert(AirFlee.fleePixel(Pixel(2000, 2000), Seq(Pixel(2000 + 12 * 32, 2000)), wound01 = 0.0, mapW, mapH).isDefined)
  }

  test("one threat flees straight away from it") {
    val away = AirFlee.fleePixel(Pixel(2000, 2320), Seq(Pixel(2000, 2000)), wound01 = 0.0, mapW, mapH)
    assert(away.exists(p => p.y > 2320 && p.x == 2000))
  }

  test("dying hulls keep the full ten tiles") {
    val fresh = AirFlee.fleePixel(Pixel(2000, 2320), Seq(Pixel(2000, 2000)), wound01 = 0.0, mapW, mapH)
    val dying = AirFlee.fleePixel(Pixel(2000, 2320), Seq(Pixel(2000, 2000)), wound01 = 1.0, mapW, mapH)
    assert(fresh.isDefined && dying.isDefined)
    assert(dying.get.y - 2320 > fresh.get.y - 2320)
  }

  test("many threats flee their centroid") {
    val away = AirFlee.fleePixel(Pixel(2160, 2320), Seq(Pixel(2000, 2000), Pixel(2320, 2000)), wound01 = 0.0, mapW, mapH)
    assert(away.exists(p => p.y > 2320 && p.x == 2160))
  }

  test("ground answers reach fifteen tiles for the sail that cannot shoot back") {
    // Owner order: rifles answer a Corsair from fifteen - inside it the
    // sail runs, past it the sky is free.
    assert(AirFlee.groundTriggerTiles == 15.0)
    assert(AirFlee.fleePixel(
      Pixel(0, 0), Seq(Pixel(15 * 32, 0)), wound01 = 0.0, mapW, mapH,
      AirFlee.marginLowTiles, AirFlee.marginHighTiles, AirFlee.groundTriggerTiles).isDefined)
    assert(AirFlee.fleePixel(
      Pixel(0, 0), Seq(Pixel(16 * 32, 0)), wound01 = 0.0, mapW, mapH,
      AirFlee.marginLowTiles, AirFlee.marginHighTiles, AirFlee.groundTriggerTiles).isEmpty)
  }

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
}
