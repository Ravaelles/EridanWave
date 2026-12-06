package Micro.Actions.Combat.Decisioning

import Micro.Actions.Combat.Decisioning.Combat.Engage.PursuitLatch
import org.scalatest.funsuite.AnyFunSuite

class PursuitLatchSuite extends AnyFunSuite {

  test("pursuit fires past the horizon with a placed pack and no pack-ward press") {
    assert(PursuitLatch.vote(
      beyondPursuit = true, packPlaced = true, pressingPack = false,
      inRelease = false, threatsCooling = false, engagedUpon = false) == (true, false))
    assert(PursuitLatch.vote(
      beyondPursuit = false, packPlaced = true, pressingPack = false,
      inRelease = false, threatsCooling = false, engagedUpon = false) == (false, false))
    assert(PursuitLatch.vote(
      beyondPursuit = true, packPlaced = false, pressingPack = false,
      inRelease = false, threatsCooling = false, engagedUpon = false) == (false, false))
    assert(PursuitLatch.vote(
      beyondPursuit = true, packPlaced = true, pressingPack = true,
      inRelease = false, threatsCooling = false, engagedUpon = false) == (false, false))
  }

  test("release, cooling threats and contact each release the pursuit") {
    assert(PursuitLatch.vote(
      beyondPursuit = true, packPlaced = true, pressingPack = false,
      inRelease = true, threatsCooling = false, engagedUpon = false) == (true, true))
    assert(PursuitLatch.vote(
      beyondPursuit = true, packPlaced = true, pressingPack = false,
      inRelease = false, threatsCooling = true, engagedUpon = false) == (true, true))
    assert(PursuitLatch.vote(
      beyondPursuit = true, packPlaced = true, pressingPack = false,
      inRelease = false, threatsCooling = false, engagedUpon = true) == (true, true))
  }
}
