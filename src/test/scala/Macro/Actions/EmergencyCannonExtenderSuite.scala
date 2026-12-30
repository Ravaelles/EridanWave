package Macro.Actions

import Mathematics.Points.Tile
import org.scalatest.funsuite.AnyFunSuite

class EmergencyCannonExtenderSuite extends AnyFunSuite {

  test("a remembered blade inside fifteen tiles of a base is a camper, not a passer-by") {
    assert(EmergencyCannonExtender.dtThreatTiles == 15.0)
    assert(EmergencyCannonExtender.dtThreatensBase(distToNearestBaseTiles = 14.9))
    assert(EmergencyCannonExtender.dtThreatensBase(distToNearestBaseTiles = 0.0))
    assert( ! EmergencyCannonExtender.dtThreatensBase(distToNearestBaseTiles = 15.0))
    assert( ! EmergencyCannonExtender.dtThreatensBase(distToNearestBaseTiles = 40.0))
  }

  test("recent attacks are remembered for ten seconds") {
    assert(EmergencyCannonExtender.attackWindowFrames == 240)
    assert(EmergencyCannonExtender.attackedRecently(framesSinceDamage = 0))
    assert(EmergencyCannonExtender.attackedRecently(framesSinceDamage = 240))
    assert( ! EmergencyCannonExtender.attackedRecently(framesSinceDamage = 241))
  }

  test("the cannon ring sits between 4 and 5.5 tiles from the blade") {
    assert(EmergencyCannonExtender.cannonRingMinTiles == 4.0)
    assert(EmergencyCannonExtender.cannonRingMaxTiles == 5.5)
    assert(EmergencyCannonExtender.inCannonRing(distToDtTiles = 4.0))
    assert(EmergencyCannonExtender.inCannonRing(distToDtTiles = 5.5))
    assert(EmergencyCannonExtender.inCannonRing(distToDtTiles = 4.75))
    assert( ! EmergencyCannonExtender.inCannonRing(distToDtTiles = 3.99))
    assert( ! EmergencyCannonExtender.inCannonRing(distToDtTiles = 5.51))
  }

  test("affordability: 150 banked per cannon in production plus the next one") {
    assert(EmergencyCannonExtender.cannonMineralPrice == 150)
    assert(EmergencyCannonExtender.affordable(minerals = 150, cannonsInProduction = 0))
    assert( ! EmergencyCannonExtender.affordable(minerals = 149, cannonsInProduction = 0))
    assert(EmergencyCannonExtender.affordable(minerals = 300, cannonsInProduction = 1))
    assert( ! EmergencyCannonExtender.affordable(minerals = 299, cannonsInProduction = 1))
    assert(EmergencyCannonExtender.affordable(minerals = 600, cannonsInProduction = 3))
    assert( ! EmergencyCannonExtender.affordable(minerals = 599, cannonsInProduction = 3))
  }

  test("the pick stays in the ring and hugs the attack average") {
    val near = Tile(10, 10)
    val far = Tile(20, 20)
    val inside = Tile(12, 10)
    val candidates = Seq(
      (near, 3.0, 1.0),    // closest to attacks but inside the ring floor
      (far, 5.0, 9.0),     // in ring, far from attacks
      (inside, 5.5, 2.0))  // in ring, nearest the average
    assert(EmergencyCannonExtender.pickCannonTile(candidates).contains(inside))
    assert(EmergencyCannonExtender.pickCannonTile(Seq((near, 3.0, 1.0))).isEmpty)
    assert(EmergencyCannonExtender.pickCannonTile(Seq.empty).isEmpty)
  }

  test("a worker shot by enemy air inside fifteen tiles of a base calls the cannon (owner order 2026-12-30)") {
    assert(EmergencyCannonExtender.airAttackThreatTiles == 15.0)
    assert(EmergencyCannonExtender.airAttackThreatensBase(14.9))
    assert( ! EmergencyCannonExtender.airAttackThreatensBase(15.0))
    def applies(damaged: Boolean = true, airInRange: Boolean = true, dist: Double = 10.0): Boolean =
      EmergencyCannonExtender.airAttackApplies(damaged, airInRange, dist)
    assert(applies())
    assert( ! applies(damaged = false))
    assert( ! applies(airInRange = false))
    assert( ! applies(dist = 15.0))
    assert( ! applies(dist = 40.0))
  }

  test("the air-response pick hugs the attacked spot") {
    val a = Tile(10, 10)
    val b = Tile(20, 20)
    val c = Tile(12, 10)
    val candidates = Seq((a, 3.0), (b, 9.0), (c, 1.0))
    assert(EmergencyCannonExtender.pickClosestTile(candidates).contains(c))
    assert(EmergencyCannonExtender.pickClosestTile(Seq.empty).isEmpty)
  }
}
