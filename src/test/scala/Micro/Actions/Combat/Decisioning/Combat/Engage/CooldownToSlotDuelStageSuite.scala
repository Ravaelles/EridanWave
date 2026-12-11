package Micro.Actions.Combat.Decisioning.Combat.Engage

import org.scalatest.funsuite.AnyFunSuite

class CooldownToSlotDuelStageSuite extends AnyFunSuite {

  test("a cooling hull ahead of its slot walks home, the rest hold their frame") {
    // Owner order: an empty gun has no business starting a duel ahead
    // of the line - behind hulls advance through the formation instead,
    // loaded hulls spend where they stand.
    assert(CooldownToSlotDuelStage.rejoinCooldownFrames == 10)
    assert(CooldownToSlotDuelStage.rejoinSlotTiles == 1.5)
    assert(CooldownToSlotDuelStage.shouldRejoin(ownFoeTiles = 4.0, slotFoeTiles = 6.0, slotDistTiles = 1.5, cooldownLeft = 10))
    assert(CooldownToSlotDuelStage.shouldRejoin(ownFoeTiles = 4.0, slotFoeTiles = 6.0, slotDistTiles = 5.0, cooldownLeft = 30))
    assert( ! CooldownToSlotDuelStage.shouldRejoin(ownFoeTiles = 4.0, slotFoeTiles = 6.0, slotDistTiles = 1.5, cooldownLeft = 9))
    assert( ! CooldownToSlotDuelStage.shouldRejoin(ownFoeTiles = 4.0, slotFoeTiles = 6.0, slotDistTiles = 1.4, cooldownLeft = 10))
    assert( ! CooldownToSlotDuelStage.shouldRejoin(ownFoeTiles = 6.0, slotFoeTiles = 6.0, slotDistTiles = 5.0, cooldownLeft = 10))
    assert( ! CooldownToSlotDuelStage.shouldRejoin(ownFoeTiles = 7.0, slotFoeTiles = 6.0, slotDistTiles = 5.0, cooldownLeft = 10))
  }
}
