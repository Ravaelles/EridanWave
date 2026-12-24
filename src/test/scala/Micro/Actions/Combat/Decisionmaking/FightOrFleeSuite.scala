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

  test("a melee warrior inside two and a half tiles of enemy static defense is committed") {
    // Owner order 2026-12-24: melee hulls at the enemy defensive
    // buildings fight to the death instead of approach/retreat
    // oscillation at the static's range edge (trace f13898-13956:
    // Engage/Approach <-> Retreat every few frames). The commit is
    // stateless per frame: inside 2.5 edge tiles of a completed
    // enemy static the hull stays in - judgment and retreat legs
    // stand down until the building falls or the hull does.
    assert(FightOrFlee.staticCommitTiles == 2.5)
    assert(FightOrFlee.staticCommitApplies(isMeleeWarrior = true, nearestStaticTiles = 2.49))
    assert(FightOrFlee.staticCommitApplies(isMeleeWarrior = true, nearestStaticTiles = 0.0))
    assert( ! FightOrFlee.staticCommitApplies(isMeleeWarrior = true, nearestStaticTiles = 2.5))
    assert( ! FightOrFlee.staticCommitApplies(isMeleeWarrior = true, nearestStaticTiles = Double.PositiveInfinity))
    // ranged hulls keep their judgment: kiting is their job
    assert( ! FightOrFlee.staticCommitApplies(isMeleeWarrior = false, nearestStaticTiles = 1.0))
  }

  test("a retreat cannot end inside fifty frames while threats remain and no static commit holds") {
    // Owner order 2026-12-24 (MadMixT trace): early zealots jittered
    // Fight/Retreat every 2-8 frames against a few marines at the
    // range edge, eating free damage without ever escaping or
    // closing. The Flee technique now latches for a 50-frame floor:
    // judgment may flip freely, the hull keeps retreating until the
    // floor elapses - unless the threat dies first or a static
    // commit (inside 2.5 tiles) overrides the retreat entirely.
    assert(FightOrFlee.retreatLatchFrames == 50)
    assert(FightOrFlee.retreatLatched(framesSinceFleeStart = 0, threatsRemain = true, committed = false))
    assert(FightOrFlee.retreatLatched(framesSinceFleeStart = 49, threatsRemain = true, committed = false))
    assert( ! FightOrFlee.retreatLatched(framesSinceFleeStart = 50, threatsRemain = true, committed = false))
    assert( ! FightOrFlee.retreatLatched(framesSinceFleeStart = 10, threatsRemain = false, committed = false))
    assert( ! FightOrFlee.retreatLatched(framesSinceFleeStart = 10, threatsRemain = true, committed = true))
  }

  test("melee warriors stand at local parity instead of judgment-retreating into a loss") {
    // UMS 2Zeal_v_LingUp (owner order 2026-12-24): judgment fled
    // 2v3 upgraded lings frame after frame - each zealot alone in
    // retreat, never trading. Melee-vs-melee at near parity is a
    // straight fight the zealots win together; only a real swarm
    // (more than one extra) keeps the judgment retreat.
    assert(FightOrFlee.meleeStandApplies(isMeleeWarrior = true, friendlyMelee = 2, enemyMelee = 3))
    assert(FightOrFlee.meleeStandApplies(isMeleeWarrior = true, friendlyMelee = 1, enemyMelee = 2))
    assert(FightOrFlee.meleeStandApplies(isMeleeWarrior = true, friendlyMelee = 2, enemyMelee = 2))
    assert( ! FightOrFlee.meleeStandApplies(isMeleeWarrior = true, friendlyMelee = 2, enemyMelee = 4))
    assert( ! FightOrFlee.meleeStandApplies(isMeleeWarrior = true, friendlyMelee = 1, enemyMelee = 3))
    assert( ! FightOrFlee.meleeStandApplies(isMeleeWarrior = true, friendlyMelee = 2, enemyMelee = 0))
    assert( ! FightOrFlee.meleeStandApplies(isMeleeWarrior = false, friendlyMelee = 2, enemyMelee = 2))
  }

  test("a melee hull that cannot outrun slower... faster melee stands and trades instead of fleeing in place") {
    // UMS 2Zeal_v_LingUp waves (owner order 2026-12-24): at 2v6 the
    // parity stand never holds, and judgment retreat vs faster
    // lings is pure attrition - the hull takes every hit anyway
    // while dealing none. When every local melee threat is faster
    // than us, fleeing gains nothing: stand and swing (UMS-gated
    // at the seam; ladder judgment keeps its retreats).
    assert(FightOrFlee.meleeOutrunApplies(isMeleeWarrior = true, enemyMelee = 6, threatsFaster = true))
    assert(FightOrFlee.meleeOutrunApplies(isMeleeWarrior = true, enemyMelee = 1, threatsFaster = true))
    assert( ! FightOrFlee.meleeOutrunApplies(isMeleeWarrior = true, enemyMelee = 6, threatsFaster = false))
    assert( ! FightOrFlee.meleeOutrunApplies(isMeleeWarrior = true, enemyMelee = 0, threatsFaster = true))
    assert( ! FightOrFlee.meleeOutrunApplies(isMeleeWarrior = false, enemyMelee = 6, threatsFaster = true))
  }

  test("a dragoon outranging its deepest threat kites instead of judgment-fleeing") {
    // UMS 3Drag_v_HydraUpg: dragoon range 6 beats hydra 5, but the
    // judgment verdict fled whenever hydras closed in - and hydras
    // are faster, so fleeing dragoons died caught. One full tile of
    // range advantage is the kite line (Reaver-hold shape): Combat's
    // Reposition cycle owns the hull from there.
    assert(FightOrFlee.dragoonKiteApplies(isDragoon = true, rangeAdvantageTiles = 1.0))
    assert(FightOrFlee.dragoonKiteApplies(isDragoon = true, rangeAdvantageTiles = 2.5))
    assert( ! FightOrFlee.dragoonKiteApplies(isDragoon = true, rangeAdvantageTiles = 0.99))
    assert( ! FightOrFlee.dragoonKiteApplies(isDragoon = true, rangeAdvantageTiles = -1.0))
    assert( ! FightOrFlee.dragoonKiteApplies(isDragoon = false, rangeAdvantageTiles = 3.0))
  }
}
