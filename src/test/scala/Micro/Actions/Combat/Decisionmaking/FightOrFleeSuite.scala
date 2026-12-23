package Micro.Actions.Combat.Decisionmaking

import org.scalatest.funsuite.AnyFunSuite

class FightOrFleeSuite extends AnyFunSuite {

  test("fight HP floors: 33 against Protoss, 22 against Zerg (owner order 2026-12-23)") {
    assert(FightOrFlee.fightHpVsProtoss == 33)
    assert(FightOrFlee.fightHpVsZerg == 22)
    // below the floor the warrior stands down; at the floor it fights
    assert(FightOrFlee.tooHurtToFight(isWarrior = true, totalHealth = 32, enemyIsProtoss = true, enemyIsZerg = false))
    assert( ! FightOrFlee.tooHurtToFight(isWarrior = true, totalHealth = 33, enemyIsProtoss = true, enemyIsZerg = false))
    assert(FightOrFlee.tooHurtToFight(isWarrior = true, totalHealth = 21, enemyIsProtoss = false, enemyIsZerg = true))
    assert( ! FightOrFlee.tooHurtToFight(isWarrior = true, totalHealth = 22, enemyIsProtoss = false, enemyIsZerg = true))
    // non-warriors are Gather's business (supported() gates them there)
    assert( ! FightOrFlee.tooHurtToFight(isWarrior = false, totalHealth = 1, enemyIsProtoss = true, enemyIsZerg = false))
    // Terran enemy: no floor from this rule
    assert( ! FightOrFlee.tooHurtToFight(isWarrior = true, totalHealth = 1, enemyIsProtoss = false, enemyIsZerg = false))
  }

  test("a healthy reaver beside our warriors holds against statics-only opposition") {
    // Owner order 2026-12-23: reaver within 4 tiles of a friendly
    // combat unit, no enemy ground unit (buildings excluded)
    // within 15 tiles, shields whole - it does not retreat.
    assert(FightOrFlee.reaverHoldFriendlyTiles == 4.0)
    assert(FightOrFlee.reaverHoldEnemyTiles == 15.0)
    assert(FightOrFlee.reaverHoldApplies(shieldsHealthy = true, nearestFriendlyCombatTiles = 4.0, nearestEnemyGroundTiles = 15.1))
    assert(FightOrFlee.reaverHoldApplies(shieldsHealthy = true, nearestFriendlyCombatTiles = 0.0, nearestEnemyGroundTiles = Double.PositiveInfinity))
    // each condition failing releases the hold
    assert( ! FightOrFlee.reaverHoldApplies(shieldsHealthy = true, nearestFriendlyCombatTiles = 4.1, nearestEnemyGroundTiles = Double.PositiveInfinity))
    assert( ! FightOrFlee.reaverHoldApplies(shieldsHealthy = true, nearestFriendlyCombatTiles = 0.0, nearestEnemyGroundTiles = 15.0))
    assert( ! FightOrFlee.reaverHoldApplies(shieldsHealthy = false, nearestFriendlyCombatTiles = 0.0, nearestEnemyGroundTiles = Double.PositiveInfinity))
  }
}
