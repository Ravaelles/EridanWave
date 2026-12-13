package Micro.Actions.Combat.Decisioning.Formation

import org.scalatest.funsuite.AnyFunSuite

class CrescentLineSuite extends AnyFunSuite {

  test("the band reads ten to fifteen, rank at twelve and a half") {
    assert(CrescentLine.innerTiles == 10.0)
    assert(CrescentLine.radiusTiles == 12.5)
    assert(CrescentLine.outerTiles == 15.0)
  }

  test("the rank walks down at the enemy while far, closes inside it near") {
    // Owner order: a dressed line with no contact walks its arc down
    // at the enemy instead of posing - the arc is the advance while
    // the squad forms, so banning duel-walks out of the forming line
    // never strands it. A tile inside the pack gap, floored at the
    // ranged/melee anchor floor instead of the duel ring.
    assert(CrescentLine.closingRadius(avgGapTiles = 20.0) == 12.5)
    assert(CrescentLine.closingRadius(avgGapTiles = 13.0) == 12.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 12.5) == 11.5)
    assert(CrescentLine.closingRadius(avgGapTiles = 11.0) == 11.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 7.0) == 11.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 7.0, floorTiles = 2.0) == 6.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 2.5) == 11.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 2.5, floorTiles = 2.0) == 2.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 1.0) == 11.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 20.0, radiusTiles = CrescentLine.siegeRadiusTiles) == 15.5)
    assert(CrescentLine.closingRadius(avgGapTiles = 16.0, radiusTiles = CrescentLine.siegeRadiusTiles) == 15.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 14.0, radiusTiles = CrescentLine.siegeRadiusTiles) == 13.0)
  }

  test("the rank never dresses inside the anchor floor") {
    // Owner order (16Drag, override of the ZealDrag-kept nine): guns
    // never stand their rank inside eleven tiles of the anchor - the
    // nine-tile line dressed under reaching fire and lost the mirror
    // grind, so the rank moves two tiles out. Blades never inside
    // four - a smaller rank stands under fire or balls up instead of
    // lining out. Contact itself still belongs to the duel, never
    // to the dress. Watch: ZealDrag verdict kept nine (ten donated).
    assert(CrescentLine.rangedFloorTiles == 11.0)
    assert(CrescentLine.meleeFloorTiles == 4.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 11.0, floorTiles = CrescentLine.rangedFloorTiles) == 11.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 7.0, floorTiles = CrescentLine.rangedFloorTiles) == 11.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 5.0, floorTiles = CrescentLine.meleeFloorTiles) == 4.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 2.5, floorTiles = CrescentLine.meleeFloorTiles) == 4.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 9.0) == 11.0)
  }

  test("the rank stands off siege range, twelve and a half elsewhere") {
    // Owner order (race split): a rank at twelve and a half sits
    // inside siege shells, so against sieged tanks the arc moves out
    // past them - same crescent, different radius per enemy.
    assert(CrescentLine.rankRadius(enemySiegedTanks = false) == 12.5)
    assert(CrescentLine.rankRadius(enemySiegedTanks = true) == 15.5)
  }

  test("five slots share one circle around the anchor") {
    val slots = CrescentLine.slots(anchor = (0.0, 0.0), facing = (320.0, 0.0), count = 5)
    assert(slots.size == 5)
    slots.foreach { case (x, y) =>
      assert(math.abs(math.hypot(x, y) - CrescentLine.radiusTiles * 32.0) < 0.01)
    }
  }

  test("the gap reads to the anchor, never the pack spread") {
    // Owner order (closing-rank bug): mates two tiles apart twenty
    // tiles from the anchor read a twenty gap, not a one - the arc
    // walks down at the enemy instead of pinning to the floor.
    val mates = Seq((0.0, 0.0), (64.0, 0.0))
    assert(CrescentLine.packGapToAnchor(mates, anchor = (640.0, 0.0)) == 19.0)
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
