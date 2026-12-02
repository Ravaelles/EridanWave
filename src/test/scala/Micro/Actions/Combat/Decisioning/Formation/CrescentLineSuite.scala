package Micro.Actions.Combat.Decisioning.Formation

import org.scalatest.funsuite.AnyFunSuite

class CrescentLineSuite extends AnyFunSuite {

  test("the band reads ten to fifteen, rank at twelve and a half") {
    assert(CrescentLine.innerTiles == 10.0)
    assert(CrescentLine.radiusTiles == 12.5)
    assert(CrescentLine.outerTiles == 15.0)
  }

  test("five slots share one circle around the anchor") {
    val slots = CrescentLine.slots(anchor = (0.0, 0.0), facing = (320.0, 0.0), count = 5)
    assert(slots.size == 5)
    slots.foreach { case (x, y) =>
      assert(math.abs(math.hypot(x, y) - CrescentLine.radiusTiles * 32.0) < 0.01)
    }
  }

  test("neighbors step one spacing of arc, symmetric around the bearing") {
    val slots = CrescentLine.slots(anchor = (0.0, 0.0), facing = (320.0, 0.0), count = 5)
    val gaps = slots.sliding(2).map { case Seq(a, b) => math.hypot(a._1 - b._1, a._2 - b._2) / 32.0 }.toSeq
    assert(gaps.forall(g => math.abs(g - CrescentLine.spacingTiles) < 0.05))
    val mid = slots(2)
    assert(math.abs(mid._2) < 0.01)
    assert(mid._1 > 0.0)
  }

  test("one hull takes the bearing, facing on the anchor never crashes") {
    val single = CrescentLine.slots(anchor = (100.0, 100.0), facing = (500.0, 100.0), count = 1)
    assert(single.size == 1)
    val stacked = CrescentLine.slots(anchor = (100.0, 100.0), facing = (100.0, 100.0), count = 3)
    assert(stacked.size == 3)
    assert(CrescentLine.slots(anchor = (0.0, 0.0), facing = (1.0, 1.0), count = 0).isEmpty)
  }
}
