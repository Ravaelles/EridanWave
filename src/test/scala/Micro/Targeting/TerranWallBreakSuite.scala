package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class TerranWallBreakSuite extends AnyFunSuite {

  test("the bunker stand floor is 5.4 tiles inside a fifteen-tile trigger") {
    // Owner order: copy the PvP wall-in solution, Cannons become
    // Bunkers and the stand distance drops 7.0 to 5.4 (bunker
    // reach is shorter than the cannon's) - dragoons never chew
    // inside 5.4 edge tiles of a live bunker.
    assert(TerranWallBreak.bunkerStandTiles == 5.4)
    assert(TerranWallBreak.bunkerTriggerTiles == 15.0)
    assert(TerranWallBreak.insideBunkerFloor(distTiles = 5.39))
    assert( ! TerranWallBreak.insideBunkerFloor(distTiles = 5.4))
    assert( ! TerranWallBreak.insideBunkerFloor(distTiles = 12.0))
  }

  test("a sieged tank inside fifteen tiles ends the mission") {
    // Owner order: any sieged tank within fifteen tiles of the
    // wall ground ends the breach - shells outrank masonry, the
    // generic tank game owns the hull from there.
    assert(TerranWallBreak.tankEndTiles == 15.0)
    assert(TerranWallBreak.tankEndsMission(distToChokeTiles = 15.0))
    assert(TerranWallBreak.tankEndsMission(distToChokeTiles = 3.0))
    assert( ! TerranWallBreak.tankEndsMission(distToChokeTiles = 15.01))
    assert( ! TerranWallBreak.tankEndsMission(distToChokeTiles = Double.PositiveInfinity))
  }

  test("the wrapper zone mirrors PvP: Terran, completed bunker known, deep, close") {
    assert(TerranWallBreak.zoneOpen(
      enemyIsTerran = true, knownCompletedBunker = true,
      groundTilesFromMain = 60.0, edgeToBunkerTiles = 14.9))
    assert( ! TerranWallBreak.zoneOpen(
      enemyIsTerran = false, knownCompletedBunker = true,
      groundTilesFromMain = 60.0, edgeToBunkerTiles = 10.0))
    assert( ! TerranWallBreak.zoneOpen(
      enemyIsTerran = true, knownCompletedBunker = false,
      groundTilesFromMain = 60.0, edgeToBunkerTiles = 10.0))
    assert( ! TerranWallBreak.zoneOpen(
      enemyIsTerran = true, knownCompletedBunker = true,
      groundTilesFromMain = 50.0, edgeToBunkerTiles = 10.0))
    assert( ! TerranWallBreak.zoneOpen(
      enemyIsTerran = true, knownCompletedBunker = true,
      groundTilesFromMain = 60.0, edgeToBunkerTiles = 15.0))
    assert(TerranWallBreak.kiteZoneMainTiles == 50.0)
  }

  private def decide(
      underAttack: Boolean = false,
      edgeTiles: Double = 8.0,
      shields: Int = 80,
      cooldown: Int = 0,
      canFight: Boolean = true,
      worker: Boolean = false,
      warrior: Boolean = false,
      pieceInRange: Boolean = false,
      foeClose: Boolean = false,
      shieldsUpNow: Boolean = true,
      insideTrigger: Boolean = true,
      hasPieces: Boolean = true,
      quietReady: Boolean = false,
      hasAdvancePick: Boolean = true): TerranWallBreak.Verdict =
    TerranWallBreak.decide(underAttack, edgeTiles, shields, cooldown, canFight,
      worker, warrior, pieceInRange, foeClose,
      shieldsUpNow, insideTrigger, hasPieces, quietReady, hasAdvancePick)

  test("one verdict owns the hull: survival, kite, shoot, creep, advance, decline") {
    import TerranWallBreak.Verdict._
    // Survival first, even with a victim in reach.
    assert(decide(underAttack = true, edgeTiles = 4.0, warrior = true) == StepBackAttacked)
    assert(decide(edgeTiles = 4.0, warrior = true) == StepOutOfBunker)
    assert(decide(edgeTiles = 5.4, warrior = true) == Shoot)
    // Kite-away only vs melee inside three (the seam reads melee).
    assert(decide(warrior = true, foeClose = true) == KiteAway)
    assert(decide(warrior = true, edgeTiles = 20.0) == Shoot)
    // Healthy with a target stands and shoots - above every gate.
    assert(decide(worker = true, shieldsUpNow = false) == Shoot)
    assert(decide(warrior = true, insideTrigger = false) == Shoot)
    // Nothing hittable: stripped, out of trigger, or pieceless declines.
    assert(decide(shieldsUpNow = false) == Decline)
    assert(decide(insideTrigger = false) == Decline)
    assert(decide(hasPieces = false) == Decline)
    // Loaded gun creeps inside the creep zone, advances past it.
    assert(decide() == CreepForward)
    assert(decide(cooldown = 1) == Advance)
    assert(decide(cooldown = 1, hasAdvancePick = false) == CreepForward)
    assert(decide(quietReady = true, edgeTiles = 10.0) == Advance)
  }
}
