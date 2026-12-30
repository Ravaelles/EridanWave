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
    assert(WorkerCombatSupport.mayFight(2, 25))
  }

  test("workers fight only at totalHp 25 or more, else they retreat (owner order 2026-12-29)") {
    // Steamhammer PvZ trace GAME_D9280E88 f4258-4262: miners in
    // the gather-and-potshot limbo under ling hits - neither
    // fighting nor mining. Binary rule now: at/above the floor
    // a supported worker fights; below it, in battle with
    // threats present, it retreats outright.
    assert(WorkerCombatSupport.fightHp == 24)
    assert( ! WorkerCombatSupport.mayFight(2, 24))
    assert(WorkerCombatSupport.mayFight(2, 25))
    assert(WorkerCombatSupport.workerRetreatApplies(totalHealth = 24, inBattle = true, hasThreats = true))
    assert( ! WorkerCombatSupport.workerRetreatApplies(totalHealth = 25, inBattle = true, hasThreats = true))
    assert( ! WorkerCombatSupport.workerRetreatApplies(totalHealth = 24, inBattle = false, hasThreats = true))
    assert( ! WorkerCombatSupport.workerRetreatApplies(totalHealth = 24, inBattle = true, hasThreats = false))
  }

  test("overwhelming worker numbers swarm token combat presence (owner order 2026-12-30)") {
    // Steamhammer trace GAME_0777D1F9: 21 workers at the gas
    // line retreated f7663+ while a token ling presence hit
    // them - no warrior anchor nearby, so supported() never
    // let them fight and judgment skimmed them into Flee.
    // Workers at 2:1 over enemy combat units, above the fight
    // floor, swarm instead: strict > on the doubling.
    def swarm(workers: Int = 20, enemyCombat: Int = 1, totalHealth: Int = 45): Boolean =
      WorkerCombatSupport.swarmApplies(workers, enemyCombat, totalHealth)
    assert(swarm())
    assert(swarm(workers = 2, enemyCombat = 3))
    assert(swarm(workers = 3, enemyCombat = 5, totalHealth = 25))
    assert( ! swarm(workers = 2, enemyCombat = 4))
    assert( ! swarm(workers = 1, enemyCombat = 2))
    assert( ! swarm(workers = 20, enemyCombat = 40))
    assert( ! swarm(totalHealth = 24))
    assert( ! swarm(totalHealth = 10))
    assert( ! swarm(workers = 0, enemyCombat = 0))
  }

  test("three or more enemy Dragoons bar worker fights beyond ten tiles from base (owner order 2026-12-30)") {
    // Workers sent at 3+ Dragoons trade probes for range-6
    // fire from across the map (Gather/Potshot flicker in the
    // Steamhammer trace): swarm numbers do not fix range.
    // Inside ten tiles of base the defense still fights
    // (cannons, home ground); beyond it, no.
    def barred(enemyDragoons: Int = 3, workerToBaseTiles: Double = 10.1): Boolean =
      WorkerCombatSupport.dragoonOvermatchApplies(enemyDragoons, workerToBaseTiles)
    assert(WorkerCombatSupport.dragoonOvermatchMinDragoons == 3)
    assert(WorkerCombatSupport.dragoonOvermatchBaseTiles == 10.0)
    assert(barred())
    assert(barred(enemyDragoons = 8, workerToBaseTiles = 40.0))
    assert( ! barred(enemyDragoons = 2, workerToBaseTiles = 40.0))
    assert( ! barred(workerToBaseTiles = 10.0))
    assert( ! barred(workerToBaseTiles = 0.0))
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

  test("a cannon at the base leashes its miners to four tiles (owner order 2026-12-28)") {
    // Steamhammer trace: main held with two Photon Cannons while
    // workers chased fights far outside their range and fed the
    // game. Past the leash the miner does not fight, unless the
    // local fight is winning by +30% combat eval AND the miner
    // still holds at least five shield points.
    assert(WorkerCombatSupport.cannonLeashTiles == 4.0)
    assert(WorkerCombatSupport.cannonLeashCombatEvalMin == 1.3)
    assert(WorkerCombatSupport.cannonLeashMinShields == 5)
    def binds(hasCannon: Boolean = true, dist: Double = 10.0, eval: Double = 1.0, shields: Int = 20): Boolean =
      WorkerCombatSupport.cannonLeashApplies(hasCannon, dist, eval, shields)
    assert(binds())
    assert(binds(dist = 4.1))
    assert( ! binds(dist = 4.0))
    assert( ! binds(dist = 0.0))
    assert( ! binds(hasCannon = false))
    // winning exception needs BOTH terms at their lines
    assert( ! binds(eval = 1.3, shields = 5))
    assert( ! binds(eval = 2.0, shields = 20))
    assert(binds(eval = 1.29, shields = 20))
    assert(binds(eval = 1.3, shields = 4))
    assert(binds(eval = 1.0, shields = 5))
  }
}
