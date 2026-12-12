package Micro.Actions.Protoss.ReaverShuttle

import org.scalatest.funsuite.AnyFunSuite

class ReaverDropSpotSuite extends AnyFunSuite {

  private def mark(static: Double, mobile: Double, home: Double, berth: Double = 9.0): ReaverDropSpot.Candidate =
    ReaverDropSpot.Candidate(0.0, 0.0, static, mobile, home, berth)

  test("the ring holds eight spots eight and a half tiles out") {
    val spots = ReaverDropSpot.ring((10.0, 10.0))
    assert(spots.size == 8)
    spots.foreach { case (x, y) =>
      val dist = Math.hypot(x - 10.0, y - 10.0)
      assert(dist > 8.49 && dist < 8.51)
    }
  }

  test("a spot needs static floor and mobile margin both") {
    assert(ReaverDropSpot.isValid(7.5, 4.0, 9.0))
    assert(ReaverDropSpot.isValid(9.0, 10.0, 9.0))
    assert( ! ReaverDropSpot.isValid(7.49, 10.0, 9.0))
    assert( ! ReaverDropSpot.isValid(9.0, 3.99, 9.0))
  }

  test("a spot inside any gun's berth never unloads, whatever the anchor says") {
    // Owner order: the unload veto reads every static, so the ring
    // validates the berth against all of them - eight and a half past
    // the anchor still strands the pair inside a second gun's reach.
    assert(ReaverDropSpot.isValid(8.5, 10.0, 8.1))
    assert( ! ReaverDropSpot.isValid(8.5, 10.0, 8.09))
    assert( ! ReaverDropSpot.pick(Seq(mark(8.5, 10.0, 1.0, 7.0))).isDefined)
    assert(ReaverDropSpot.pick(Seq(mark(8.5, 10.0, 1.0, 9.0))).exists(_.distHomeTiles == 1.0))
  }

  test("nearest-home valid spot wins, none when all break a margin") {
    assert(ReaverDropSpot.pick(Seq.empty).isEmpty)
    assert(ReaverDropSpot.pick(Seq(mark(5.0, 1.0, 1.0))).isEmpty)
    assert(ReaverDropSpot.pick(Seq(
      mark(8.5, 5.0, 30.0),
      mark(8.5, 5.0, 10.0),
      mark(8.5, 5.0, 20.0))).exists(_.distHomeTiles == 10.0))
  }
}
