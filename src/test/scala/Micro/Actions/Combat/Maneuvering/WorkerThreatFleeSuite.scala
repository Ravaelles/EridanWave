package Micro.Actions.Combat.Maneuvering

import org.scalatest.funsuite.AnyFunSuite

class WorkerThreatFleeSuite extends AnyFunSuite {

  test("three mutalisks make the pack") {
    assert(WorkerThreatFlee.mutaPack(3))
    assert(WorkerThreatFlee.mutaPack(9))
    assert( ! WorkerThreatFlee.mutaPack(2))
  }

  test("shelling counts inside tank range plus margin") {
    assert(WorkerThreatFlee.tankShelling(distTiles = 13.0, tankRangeTiles = 12.0))
    assert(WorkerThreatFlee.tankShelling(distTiles = 5.0, tankRangeTiles = 12.0))
    assert( ! WorkerThreatFlee.tankShelling(distTiles = 14.01, tankRangeTiles = 12.0))
    assert( ! WorkerThreatFlee.tankShelling(distTiles = 20.0, tankRangeTiles = 12.0))
  }

  test("a hurt miner flees a melee pack it cannot beat alone") {
    assert(WorkerThreatFlee.doomedVsMelee(totalHealth = 37, meleeNearby = 2, supported = false))
    assert(WorkerThreatFlee.doomedVsMelee(totalHealth = 1, meleeNearby = 5, supported = false))
  }

  test("a healthy miner holds, one rival is not a pack") {
    assert( ! WorkerThreatFlee.doomedVsMelee(totalHealth = 38, meleeNearby = 2, supported = false))
    assert( ! WorkerThreatFlee.doomedVsMelee(totalHealth = 37, meleeNearby = 1, supported = false))
  }

  test("a supported miner still swarms with the army") {
    assert( ! WorkerThreatFlee.doomedVsMelee(totalHealth = 37, meleeNearby = 2, supported = true))
    assert( ! WorkerThreatFlee.doomedVsMelee(totalHealth = 1, meleeNearby = 9, supported = true))
  }

  test("a dying miner runs from a single closing fighter") {
    assert(WorkerThreatFlee.doomedVsLoneFighter(totalHealth = 30, fighterClosing = true, supported = false))
    assert(WorkerThreatFlee.doomedVsLoneFighter(totalHealth = 1, fighterClosing = true, supported = false))
  }

  test("a healthier miner holds, a distant fighter does not count") {
    assert( ! WorkerThreatFlee.doomedVsLoneFighter(totalHealth = 31, fighterClosing = true, supported = false))
    assert( ! WorkerThreatFlee.doomedVsLoneFighter(totalHealth = 30, fighterClosing = false, supported = false))
    assert( ! WorkerThreatFlee.doomedVsLoneFighter(totalHealth = 30, fighterClosing = true, supported = true))
  }

  test("a Dark Templar on top of a worker means run straight") {
    assert(WorkerThreatFlee.fleeDarkTemplarStraight(distTiles = 0.0))
    assert(WorkerThreatFlee.fleeDarkTemplarStraight(distTiles = 3.0))
    assert( ! WorkerThreatFlee.fleeDarkTemplarStraight(distTiles = 3.01))
  }

  test("the templar run holds to four tiles, then releases") {
    assert( ! WorkerThreatFlee.releasedDarkTemplar(distTiles = 3.0))
    assert( ! WorkerThreatFlee.releasedDarkTemplar(distTiles = 4.0))
    assert(WorkerThreatFlee.releasedDarkTemplar(distTiles = 4.01))
  }

  test("cargo returns only with clear ground") {
    assert(WorkerThreatFlee.safeToReturnCargo(nearestEnemyTiles = 12.01))
    assert(WorkerThreatFlee.safeToReturnCargo(nearestEnemyTiles = 100.0))
    assert( ! WorkerThreatFlee.safeToReturnCargo(nearestEnemyTiles = 12.0))
    assert( ! WorkerThreatFlee.safeToReturnCargo(nearestEnemyTiles = 0.0))
  }

  test("only hot templar memories steer, stale ones evacuate on damage instead") {
    assert(WorkerThreatFlee.freshTemplarMemory(0))
    assert(WorkerThreatFlee.freshTemplarMemory(WorkerThreatFlee.templarMemoryFrames))
    assert( ! WorkerThreatFlee.freshTemplarMemory(WorkerThreatFlee.templarMemoryFrames + 1))
    assert(WorkerThreatFlee.visibleEnemyTiles == 5.0)
  }

  test("worker avoid DT triggers inside three and a half tiles, holds until the blade is gone") {
    // Owner order (BetaStar mineral-line massacre): workers
    // flee an enemy Templar inside 3.5 tiles at max priority -
    // remembered blades count while likely still there, not
    // only fresh sightings, so the generic retreat never owns
    // the frame the blade is already swinging through.
    assert(WorkerAvoidDT.avoidTiles == 3.5)
    assert(WorkerAvoidDT.inAvoidRange(distTiles = 3.5))
    assert(WorkerAvoidDT.inAvoidRange(distTiles = 0.0))
    assert( ! WorkerAvoidDT.inAvoidRange(distTiles = 3.51))
    // Latch holds until the blade is GONE (owner order): past
    // the old 4.5 release the flee still owns the worker while
    // the Templar lives - no generic-retreat frames interleave.
    val u = 902101
    assert(WorkerAvoidDT.fleeLatched(u, fires = WorkerAvoidDT.inAvoidRange(3.0), releases = false))
    assert(WorkerAvoidDT.fleeLatched(u, fires = false, releases = false))
    assert(WorkerAvoidDT.fleeLatched(u, fires = false, releases = false))
    assert( ! WorkerAvoidDT.fleeLatched(u, fires = false, releases = true))
    assert( ! WorkerAvoidDT.fleeLatched(u, fires = false, releases = false))
  }

  test("damaged workers flee a remembered blade from eight tiles, and unseen damage to safety") {
    // Owner order (BetaStar natural farm): the flee triggers on
    // recent damage too - a remembered blade inside eight tiles
    // or an unseen killer (damage, nothing visible near) runs
    // the worker out instead of gathering through the swings.
    assert(WorkerAvoidDT.damageFleeTiles == 8.0)
    assert(WorkerAvoidDT.damageFleeRange(distTiles = 8.0, damagedRecently = true))
    assert( ! WorkerAvoidDT.damageFleeRange(distTiles = 8.01, damagedRecently = true))
    assert( ! WorkerAvoidDT.damageFleeRange(distTiles = 3.0, damagedRecently = false))
    assert(WorkerAvoidDT.unseenDamageFlee(damagedRecently = true, visibleFoeNear = false))
    assert( ! WorkerAvoidDT.unseenDamageFlee(damagedRecently = true, visibleFoeNear = true))
    assert( ! WorkerAvoidDT.unseenDamageFlee(damagedRecently = false, visibleFoeNear = false))
    // Latch with the damage read: fired by damage at eight,
    // held while the blade lives, released only when gone+quiet.
    val u = 902201
    assert(WorkerAvoidDT.fleeLatched(u, fires = WorkerAvoidDT.damageFleeRange(8.0, damagedRecently = true), releases = false))
    assert(WorkerAvoidDT.fleeLatched(u, fires = false, releases = false))
    assert( ! WorkerAvoidDT.fleeLatched(u, fires = false, releases = true))
  }

  test("weak-army workers swarm ordinary attackers at our buildings, never DTs") {
    // Owner order (early defense vs ordinary units): at two
    // combat units or fewer, workers drive off the enemy melee
    // working our buildings instead of fleeing past them. DTs
    // keep WorkerAvoidDT - this leg never touches them.
    assert(WorkerDefendBuildings.buildingTiles == 6.0)
    assert(WorkerDefendBuildings.weakArmyMaxCombatUnits == 2)
    assert(WorkerDefendBuildings.shouldDefend(combatUnits = 2, enemyTilesToBuilding = 6.0, targetIsDarkTemplar = false))
    assert(WorkerDefendBuildings.shouldDefend(combatUnits = 0, enemyTilesToBuilding = 0.0, targetIsDarkTemplar = false))
    assert( ! WorkerDefendBuildings.shouldDefend(combatUnits = 3, enemyTilesToBuilding = 6.0, targetIsDarkTemplar = false))
    assert( ! WorkerDefendBuildings.shouldDefend(combatUnits = 2, enemyTilesToBuilding = 6.01, targetIsDarkTemplar = false))
    assert( ! WorkerDefendBuildings.shouldDefend(combatUnits = 2, enemyTilesToBuilding = 3.0, targetIsDarkTemplar = true))
  }

  test("a visible foe anywhere on the line spoils the evacuation") {
    // Owner order (PvZ ling raid): per-worker sight evacuates the far
    // side of the line while lings chew the near side - the line sees
    // its killer as one, so any visible foe near any miner owns every
    // hull through the threat legs instead of the hot line.
    assert(WorkerThreatFlee.lineSeesFoe(nearestFoeTiles = 0.0))
    assert(WorkerThreatFlee.lineSeesFoe(nearestFoeTiles = 5.0))
    assert( ! WorkerThreatFlee.lineSeesFoe(nearestFoeTiles = 5.01))
    assert( ! WorkerThreatFlee.lineSeesFoe(nearestFoeTiles = Double.PositiveInfinity))
  }
}
