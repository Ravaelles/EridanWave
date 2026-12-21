package Micro.Formation

import org.scalatest.funsuite.AnyFunSuite

class CrescentLineSuite extends AnyFunSuite {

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
    // lining out. Contact itself still belongs to the duel, never to
    // the dress. Watch: ZealDrag verdict kept nine (ten donated).
    assert(CrescentLine.rangedFloorTiles == 11.0)
    assert(CrescentLine.meleeFloorTiles == 10.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 11.0, floorTiles = CrescentLine.rangedFloorTiles) == 11.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 7.0, floorTiles = CrescentLine.rangedFloorTiles) == 11.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 5.0, floorTiles = CrescentLine.meleeFloorTiles) == 10.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 2.5, floorTiles = CrescentLine.meleeFloorTiles) == 10.0)
    assert(CrescentLine.closingRadius(avgGapTiles = 9.0) == 11.0)
  }

  test("the rank stands off siege range, twelve and a half elsewhere") {
    assert(CrescentLine.rankRadius(enemySiegedTanks = false) == 12.5)
    assert(CrescentLine.rankRadius(enemySiegedTanks = true) == 15.5)
    assert(CrescentLine.formationRangeTiles(terranSieged = false) == 12.0)
    assert(CrescentLine.formationRangeTiles(terranSieged = true) == 15.0)
  }

  test("the gap reads to the anchor, never the pack spread") {
    // Owner order (closing-rank bug): mates two tiles apart twenty
    // tiles from the anchor read a twenty gap, not a one - the arc
    // walks down at the enemy instead of pinning to the floor.
    val mates = Seq((0.0, 0.0), (64.0, 0.0))
    assert(CrescentLine.packGapToAnchor(mates, anchor = (640.0, 0.0)) == 19.0)
  }
}
