package Micro.Actions.Combat.Decisioning.Combat.Dress

import org.scalatest.funsuite.AnyFunSuite

class DressSnapshotSuite extends AnyFunSuite {

  test("a drilling pack dresses toward a tracked foe past the latch") {
    // Owner order: slots own the drill approach instead of the terminus
    // walk - the line arrives formed instead of as a terminus blob. Blind packs
    // keep the march: with no tracked foe there is no arc to dress on.
    assert(DressSnapshot.dressesDrillApproach(dressLatched = true, drilling = false, trackedFoe = false))
    // AB-no-drill-approach (temporary): (false, true, true) must read
    // false on the WITHOUT arm; the revert restores the true below.
    assert( ! DressSnapshot.dressesDrillApproach(dressLatched = false, drilling = true, trackedFoe = true))
    assert(DressSnapshot.dressesDrillApproach(dressLatched = true, drilling = true, trackedFoe = true))
    assert( ! DressSnapshot.dressesDrillApproach(dressLatched = false, drilling = false, trackedFoe = true))
    assert( ! DressSnapshot.dressesDrillApproach(dressLatched = false, drilling = true, trackedFoe = false))
    assert( ! DressSnapshot.dressesDrillApproach(dressLatched = false, drilling = false, trackedFoe = false))
  }

  test("the pack walk latches through the leash instead of trading destinations") {
    // No pack<->slot flap on centroid breathing: the walk holds past
    // the six-tile leash and releases half a tile inside it.
    assert(DressSnapshot.rejoinBandTiles == 1.0)
    val id = 777001
    assert( ! DressSnapshot.farFromPackHeld(id, distTiles = 6.0, bandTiles = 6.0))
    assert(DressSnapshot.farFromPackHeld(id, distTiles = 6.6, bandTiles = 6.0))
    assert(DressSnapshot.farFromPackHeld(id, distTiles = 6.0, bandTiles = 6.0))
    assert(DressSnapshot.farFromPackHeld(id + 1, distTiles = 6.0, bandTiles = 6.0) == false)
    assert( ! DressSnapshot.farFromPackHeld(id, distTiles = 5.4, bandTiles = 6.0))
  }

  test("a cooling dragoon always dresses, never duels empty (15Drag_v_16Drag)") {
    // Owner order: a dragoon with an emptying gun and a live
    // non-masonry duel belongs in its slot - the line volleys, cools
    // home, and volleys again instead of dueling empty. Masonry never
    // earns a walk home; victimless hulls belong to the march.
    assert(DressSnapshot.formationCooldownFrames == 15)
    assert(DressSnapshot.coolsInFormation(isDragoon = true, cooldownLeft = 15, hasLiveDuel = true))
    assert(DressSnapshot.coolsInFormation(isDragoon = true, cooldownLeft = 40, hasLiveDuel = true))
    assert( ! DressSnapshot.coolsInFormation(isDragoon = true, cooldownLeft = 14, hasLiveDuel = true))
    assert( ! DressSnapshot.coolsInFormation(isDragoon = false, cooldownLeft = 40, hasLiveDuel = true))
    assert( ! DressSnapshot.coolsInFormation(isDragoon = true, cooldownLeft = 40, hasLiveDuel = false))
  }
}
