package Micro.Actions.Basic

import org.scalatest.funsuite.AnyFunSuite

class WorkerCombatSupportSuite extends AnyFunSuite {

  test("a fighting warrior anchors the miner") {
    assert(WorkerCombatSupport.mayFight(1, 45))
    assert(WorkerCombatSupport.mayFight(3, 60))
  }

  test("no fighting warrior means no fight") {
    assert( ! WorkerCombatSupport.mayFight(0, 45))
  }

  test("a dying worker rotates home instead of trading the line") {
    assert( ! WorkerCombatSupport.mayFight(2, 20))
    assert( ! WorkerCombatSupport.mayFight(2, 5))
    assert(WorkerCombatSupport.mayFight(2, 21))
  }

  test("support radius is ten tiles") {
    assert(WorkerCombatSupport.supportTiles == 10)
    assert(WorkerCombatSupport.supportPixels == 320.0)
  }

  test("miners join a fight already at the blades, never a duel of their own") {
    assert(WorkerCombatSupport.zealotAnchorTiles == 3.0)
    assert(WorkerCombatSupport.anchoredFight(3.0))
    assert(WorkerCombatSupport.anchoredFight(0.0))
    assert( ! WorkerCombatSupport.anchoredFight(3.1))
    assert( ! WorkerCombatSupport.anchoredFight(Double.PositiveInfinity))
  }

  test("miners never walk past the pack") {
    assert(WorkerCombatSupport.holdsLine(30.0, 30.0))
    assert(WorkerCombatSupport.holdsLine(5.0, 50.0))
    assert( ! WorkerCombatSupport.holdsLine(50.1, 50.0))
    assert( ! WorkerCombatSupport.holdsLine(Double.PositiveInfinity, 50.0))
  }

  test("a miner past the line and alone yields instead of trading") {
    // Owner order (Crona scatter): further out from our base than every
    // warrior holding near it, and further than a tile and a half from
    // any of them, the miner is the vanguard - it yields. Shoulder to
    // shoulder with a blade it supports, never leads.
    assert(WorkerCombatSupport.lineWindowTiles == 20.0)
    assert(WorkerCombatSupport.lineIsolateTiles == 1.5)
    assert(WorkerCombatSupport.pastLine(workerBaseTiles = 10.0, combatBaseTiles = 5.0, gapTiles = 1.51))
    assert(WorkerCombatSupport.pastLine(workerBaseTiles = 10.0, combatBaseTiles = 9.9, gapTiles = 30.0))
    assert( ! WorkerCombatSupport.pastLine(workerBaseTiles = 5.0, combatBaseTiles = 5.0, gapTiles = 30.0))
    assert( ! WorkerCombatSupport.pastLine(workerBaseTiles = 5.0, combatBaseTiles = 10.0, gapTiles = 30.0))
    assert( ! WorkerCombatSupport.pastLine(workerBaseTiles = 10.0, combatBaseTiles = 5.0, gapTiles = 1.5))
    assert( ! WorkerCombatSupport.pastLine(workerBaseTiles = 10.0, combatBaseTiles = 5.0, gapTiles = 0.0))
    assert( ! WorkerCombatSupport.pastLine(workerBaseTiles = 10.0, combatBaseTiles = Double.PositiveInfinity, gapTiles = 30.0))
  }
}
