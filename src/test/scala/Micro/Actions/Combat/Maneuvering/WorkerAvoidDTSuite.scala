package Micro.Actions.Combat.Maneuvering

import Utilities.Latches
import org.scalatest.funsuite.AnyFunSuite

class WorkerAvoidDTSuite extends AnyFunSuite {

  test("worker avoid triggers inside three and a half tiles and holds until the blade is gone") {
    Latches.resetAll()
    assert(WorkerAvoidDT.avoidTiles == 3.5)
    assert(WorkerAvoidDT.inAvoidRange(distTiles = 3.5))
    assert(WorkerAvoidDT.inAvoidRange(distTiles = 0.0))
    assert( ! WorkerAvoidDT.inAvoidRange(distTiles = 3.51))
    val u = 902101
    assert(WorkerAvoidDT.fleeLatched(u, fires = WorkerAvoidDT.inAvoidRange(3.0), releases = false))
    assert(WorkerAvoidDT.fleeLatched(u, fires = false, releases = false))
    assert(WorkerAvoidDT.fleeLatched(u, fires = false, releases = false))
    assert( ! WorkerAvoidDT.fleeLatched(u, fires = false, releases = true))
    assert( ! WorkerAvoidDT.fleeLatched(u, fires = false, releases = false))
  }

  test("damaged workers flee a remembered blade from eight tiles, and unseen damage to safety") {
    Latches.resetAll()
    assert(WorkerAvoidDT.damageFleeTiles == 8.0)
    assert(WorkerAvoidDT.damageFleeRange(distTiles = 8.0, damagedRecently = true))
    assert( ! WorkerAvoidDT.damageFleeRange(distTiles = 8.01, damagedRecently = true))
    assert( ! WorkerAvoidDT.damageFleeRange(distTiles = 3.0, damagedRecently = false))
    assert(WorkerAvoidDT.unseenDamageFlee(damagedRecently = true, visibleFoeNear = false))
    assert( ! WorkerAvoidDT.unseenDamageFlee(damagedRecently = true, visibleFoeNear = true))
    assert( ! WorkerAvoidDT.unseenDamageFlee(damagedRecently = false, visibleFoeNear = false))
    val u = 902201
    assert(WorkerAvoidDT.fleeLatched(u, fires = WorkerAvoidDT.damageFleeRange(8.0, damagedRecently = true), releases = false))
    assert(WorkerAvoidDT.fleeLatched(u, fires = false, releases = false))
    assert( ! WorkerAvoidDT.fleeLatched(u, fires = false, releases = true))
  }
}
