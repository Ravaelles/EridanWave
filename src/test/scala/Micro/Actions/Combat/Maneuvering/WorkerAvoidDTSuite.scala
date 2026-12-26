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

  test("damaged workers flee a remembered blade from the gate edge, and unseen damage to safety") {
    Latches.resetAll()
    // Review fix: damage radius EQUALS the 7-tile hard gate - the
    // old 8.0 was unreachable past the gate while pinned here as
    // if effective. One number, one truth.
    assert(WorkerAvoidDT.damageFleeTiles == 7.0)
    assert(WorkerAvoidDT.damageFleeTiles == WorkerAvoidDT.avoidGateTiles)
    assert(WorkerAvoidDT.damageFleeRange(distTiles = 7.0, damagedRecently = true))
    assert( ! WorkerAvoidDT.damageFleeRange(distTiles = 7.01, damagedRecently = true))
    assert( ! WorkerAvoidDT.damageFleeRange(distTiles = 3.0, damagedRecently = false))
    val u = 902201
    assert(WorkerAvoidDT.fleeLatched(u, fires = WorkerAvoidDT.damageFleeRange(7.0, damagedRecently = true), releases = false))
    assert(WorkerAvoidDT.fleeLatched(u, fires = false, releases = false))
    assert( ! WorkerAvoidDT.fleeLatched(u, fires = false, releases = true))
  }

  test("builders turn a tile earlier than miners (4.5 tiles)") {
    // Owner order 2026-12-26: a probe travelling to a build site
    // walks a fixed road past wherever the blade waits - it turns
    // at 4.5 edge tiles; miners keep the 3.5 line.
    assert(WorkerAvoidDT.builderAvoidTiles == 4.5)
    assert(WorkerAvoidDT.inAvoidRangeFor(distTiles = 4.5, isBuilder = true))
    assert( ! WorkerAvoidDT.inAvoidRangeFor(distTiles = 4.51, isBuilder = true))
    assert( ! WorkerAvoidDT.inAvoidRangeFor(distTiles = 4.5, isBuilder = false))
    assert(WorkerAvoidDT.inAvoidRangeFor(distTiles = 3.5, isBuilder = false))
    assert( ! WorkerAvoidDT.inAvoidRangeFor(distTiles = 3.51, isBuilder = false))
  }

  test("no blade inside seven tiles means no AvoidDT at all (owner order)") {
    // DaQin trace: workers fled the main region on damage alone and
    // drove straight under the enemy army. The hard gate caps every
    // branch - and the latch RELEASE is distance-only (review fix),
    // so a latched worker outside the gate always lets go instead
    // of fleeing on for the whole damage-memory window.
    assert(WorkerAvoidDT.avoidGateTiles == 7.0)
    assert(WorkerAvoidDT.avoidGateApplies(distTiles = 7.0))
    assert(WorkerAvoidDT.avoidGateApplies(distTiles = 0.0))
    assert( ! WorkerAvoidDT.avoidGateApplies(distTiles = 7.01))
    assert( ! WorkerAvoidDT.avoidGateApplies(distTiles = Double.PositiveInfinity))
  }

  test("the flee rallies to the nearest base heart, never along the raw away-ray") {
    val own = Mathematics.Points.Pixel(1000, 1000)
    val blade = Mathematics.Points.Pixel(900, 1000)
    val nearHeart = Mathematics.Points.Pixel(1100, 1100)
    val farHeart = Mathematics.Points.Pixel(3000, 1000)
    // blade west of the worker: the old away-ray ran EAST, out of
    // the base toward the enemy; the rally dest is the near heart
    assert(WorkerAvoidDT.fleeDest(own, blade, Seq(farHeart, nearHeart)) == nearHeart)
    // a heart the blade camps on is disqualified (review fix): the
    // improving far heart wins over the camped near one
    val campedHeart = Mathematics.Points.Pixel(950, 1000)
    assert(WorkerAvoidDT.fleeDest(own, blade, Seq(campedHeart, farHeart)) == farHeart)
    // no improving heart at all: away-ray fallback stands
    assert(WorkerAvoidDT.fleeDest(own, blade, Seq(campedHeart)) == Mathematics.Points.Pixel(1320, 1000))
    // no base known (baseless maps): away-ray fallback stands
    assert(WorkerAvoidDT.fleeDest(own, blade, Seq.empty) == Mathematics.Points.Pixel(1320, 1000))
  }
}
