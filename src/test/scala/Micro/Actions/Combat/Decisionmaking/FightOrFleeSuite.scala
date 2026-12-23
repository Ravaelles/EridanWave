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
}
