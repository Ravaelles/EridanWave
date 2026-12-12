package Micro.Actions.Commands

import org.scalatest.funsuite.AnyFunSuite

class AttackFormingSuite extends AnyFunSuite {

  test("no Attack walks out of a forming line without something hittable") {
    // Owner order (15Drag_v_16Drag): while the squad drills or holds
    // formed, a hull with nothing hittable never walks a far
    // designation out - the feet stay with the line instead of trading
    // the concave. Hulls with something hittable keep their duel
    // outright; lone hulls keep theirs (nothing to form with).
    assert(Attack.holdsForForming(isForming = true, isLone = false, hasHittable = false))
    assert( ! Attack.holdsForForming(isForming = true, isLone = false, hasHittable = true))
    assert( ! Attack.holdsForForming(isForming = true, isLone = true, hasHittable = false))
    assert( ! Attack.holdsForForming(isForming = false, isLone = false, hasHittable = false))
  }

  test("no Attack past ten tiles from the pack centroid") {
    // Owner order: a hull further than ten tiles from its squad centroid
    // never chases a designation out - it rallies home through the march
    // instead, shooting only what is already in reach. Squadless hulls
    // have no centroid to measure and keep today's duel, like lone hulls
    // whose centroid is themselves.
    assert(Attack.farPackTiles == 10.0)
    assert(Attack.holdsFarFromPack(hasSquad = true, distTiles = 10.1))
    assert( ! Attack.holdsFarFromPack(hasSquad = true, distTiles = 10.0))
    assert( ! Attack.holdsFarFromPack(hasSquad = true, distTiles = 9.9))
    assert( ! Attack.holdsFarFromPack(hasSquad = false, distTiles = 99.0))
  }

  test("no Attack without the squad's engage consensus") {
    // Owner order: a squad that voted not to fight rallies instead of
    // dueling - a straggler chasing a designation out while the pack
    // rallies home donates itself alone (Steamhammer 1v10). Squadless
    // hulls keep today's duel: no consensus to read.
    assert(Attack.holdsWithoutConsensus(hasSquad = true, consensus = false))
    assert( ! Attack.holdsWithoutConsensus(hasSquad = true, consensus = true))
    assert( ! Attack.holdsWithoutConsensus(hasSquad = false, consensus = false))
  }
}
