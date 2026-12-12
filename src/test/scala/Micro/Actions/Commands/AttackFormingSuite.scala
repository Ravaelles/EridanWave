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

  test("no unsupported solo chase past eight from the pack") {
    // Owner order: past eight tiles from the centroid AND past three
    // from its own slot with no friendly warrior inside one tile, the
    // hull never chases a designation out. Slotted hulls spend where
    // they stand, hulls with company are not alone, squadless hulls
    // keep today's duel.
    assert(Attack.alonePackTiles == 8.0)
    assert(Attack.aloneSlotTiles == 3.0)
    assert(Attack.aloneMateTiles == 1.0)
    // AB-old-10-tiles (temporary): blanket ban for the ZealDrag A/B.
    assert( ! Attack.holdsAloneFarFromPack(hasSquad = true, distCentroidTiles = 8.01, distSlotTiles = 3.01, mateTiles = 1.01))
    assert(Attack.holdsAloneFarFromPack(hasSquad = true, distCentroidTiles = 20.0, distSlotTiles = 20.0, mateTiles = 99.0))
    assert( ! Attack.holdsAloneFarFromPack(hasSquad = true, distCentroidTiles = 8.0, distSlotTiles = 20.0, mateTiles = 99.0))
    assert(Attack.holdsAloneFarFromPack(hasSquad = true, distCentroidTiles = 20.0, distSlotTiles = 3.0, mateTiles = 99.0))
    assert(Attack.holdsAloneFarFromPack(hasSquad = true, distCentroidTiles = 20.0, distSlotTiles = 20.0, mateTiles = 1.0))
    assert(Attack.holdsAloneFarFromPack(hasSquad = true, distCentroidTiles = 20.0, distSlotTiles = 20.0, mateTiles = 0.0))
    assert( ! Attack.holdsAloneFarFromPack(hasSquad = false, distCentroidTiles = 99.0, distSlotTiles = 99.0, mateTiles = 99.0))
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
