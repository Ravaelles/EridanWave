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

  test("miners join a fight already at our warriors, never a duel of their own") {
    assert(WorkerCombatSupport.warriorAnchorTiles == 3.0)
    assert(WorkerCombatSupport.anchoredFight(3.0))
    assert(WorkerCombatSupport.anchoredFight(0.0))
    assert( ! WorkerCombatSupport.anchoredFight(3.1))
    assert( ! WorkerCombatSupport.anchoredFight(Double.PositiveInfinity))
  }

  test("any warrior anchors, whichever race: zealot, marine, zergling - never a worker or a non-warrior") {
    assert(WorkerCombatSupport.isAnchorWarrior(isWarrior = true, isWorker = false))
    assert( ! WorkerCombatSupport.isAnchorWarrior(isWarrior = true, isWorker = true))
    assert( ! WorkerCombatSupport.isAnchorWarrior(isWarrior = false, isWorker = false))
    assert( ! WorkerCombatSupport.isAnchorWarrior(isWarrior = false, isWorker = true))
  }

  test("miners never walk past the pack") {
    assert(WorkerCombatSupport.holdsLine(30.0, 30.0))
    assert(WorkerCombatSupport.holdsLine(5.0, 50.0))
    assert( ! WorkerCombatSupport.holdsLine(50.1, 50.0))
    assert( ! WorkerCombatSupport.holdsLine(Double.PositiveInfinity, 50.0))
  }

  test("a miner past the farthest warrior yields instead of trading") {
    // Owner order (Steamhammer scatter): further out from our base
    // than the farthest combat unit we have, the miner is the
    // vanguard - it yields. The reference is the maximum warrior
    // distance, never a windowed minimum: with the army marched
    // out past a near-base window the old minimum went infinite
    // and miners ran twenty tiles past a five-tile line.
    assert(WorkerCombatSupport.pastLine(workerBaseTiles = 10.0, combatBaseTiles = 5.0))
    assert(WorkerCombatSupport.pastLine(workerBaseTiles = 10.0, combatBaseTiles = 9.9))
    assert( ! WorkerCombatSupport.pastLine(workerBaseTiles = 5.0, combatBaseTiles = 5.0))
    assert( ! WorkerCombatSupport.pastLine(workerBaseTiles = 5.0, combatBaseTiles = 10.0))
    assert( ! WorkerCombatSupport.pastLine(workerBaseTiles = 0.0, combatBaseTiles = 0.0))
  }
}
