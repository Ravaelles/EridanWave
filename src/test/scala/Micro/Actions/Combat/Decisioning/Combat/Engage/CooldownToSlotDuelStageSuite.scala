package Micro.Actions.Combat.Decisioning.Combat.Engage

import org.scalatest.funsuite.AnyFunSuite

class CooldownToSlotDuelStageSuite extends AnyFunSuite {

  test("a cooling hull ahead of its slot walks home, the rest hold their frame") {
    // Owner order: an empty gun has no business starting a duel ahead
    // of the line - behind hulls advance through the formation instead,
    // loaded hulls spend where they stand. Fifteen-plus frames means
    // truly out: the walk is unconditional there, never outvoted by a
    // fresh designation.
    assert(CooldownToSlotDuelStage.rejoinCooldownFrames == 15)
    assert(CooldownToSlotDuelStage.rejoinSlotTiles == 1.5)
    assert(CooldownToSlotDuelStage.shouldRejoin(ownFoeTiles = 4.0, slotFoeTiles = 6.0, slotDistTiles = 1.5, cooldownLeft = 15))
    assert(CooldownToSlotDuelStage.shouldRejoin(ownFoeTiles = 4.0, slotFoeTiles = 6.0, slotDistTiles = 5.0, cooldownLeft = 30))
    assert( ! CooldownToSlotDuelStage.shouldRejoin(ownFoeTiles = 4.0, slotFoeTiles = 6.0, slotDistTiles = 1.5, cooldownLeft = 14))
    assert( ! CooldownToSlotDuelStage.shouldRejoin(ownFoeTiles = 4.0, slotFoeTiles = 6.0, slotDistTiles = 1.4, cooldownLeft = 15))
    assert( ! CooldownToSlotDuelStage.shouldRejoin(ownFoeTiles = 6.0, slotFoeTiles = 6.0, slotDistTiles = 5.0, cooldownLeft = 15))
    assert( ! CooldownToSlotDuelStage.shouldRejoin(ownFoeTiles = 7.0, slotFoeTiles = 6.0, slotDistTiles = 5.0, cooldownLeft = 15))
  }

  test("only a live non-masonry duel bills the walk home") {
    // Owner order: DesignatedAttack and Attack must never overrule the
    // walk - so the walk only yields to frames with no live non-masonry
    // duel of their own. Masonry keeps chewing, victimless hulls march.
    assert(CooldownToSlotDuelStage.duelsLiveTarget(targetAlive = true, targetIsBuilding = false))
    assert( ! CooldownToSlotDuelStage.duelsLiveTarget(targetAlive = true, targetIsBuilding = true))
    assert( ! CooldownToSlotDuelStage.duelsLiveTarget(targetAlive = false, targetIsBuilding = false))
    assert( ! CooldownToSlotDuelStage.duelsLiveTarget(targetAlive = false, targetIsBuilding = true))
  }

  test("the walk home latches until the slot, a loaded gun, or the line moves on") {
    // No flap with a fresh designation every other frame: once the
    // walk starts it holds through band-breathing and cooldown ticks.
    val id = 424242
    assert( ! CooldownToSlotDuelStage.shouldHoldRejoin(id, ownFoeTiles = 6.0, slotFoeTiles = 6.0, slotDistTiles = 5.0, cooldownLeft = 30))
    assert(CooldownToSlotDuelStage.shouldHoldRejoin(id, ownFoeTiles = 4.0, slotFoeTiles = 6.0, slotDistTiles = 5.0, cooldownLeft = 30))
    assert(CooldownToSlotDuelStage.shouldHoldRejoin(id, ownFoeTiles = 4.0, slotFoeTiles = 6.0, slotDistTiles = 1.0, cooldownLeft = 8))
    assert(CooldownToSlotDuelStage.shouldHoldRejoin(id + 1, ownFoeTiles = 4.0, slotFoeTiles = 6.0, slotDistTiles = 1.0, cooldownLeft = 8) == false)
    assert( ! CooldownToSlotDuelStage.shouldHoldRejoin(id, ownFoeTiles = 4.0, slotFoeTiles = 6.0, slotDistTiles = 0.4, cooldownLeft = 8))
  }
}
