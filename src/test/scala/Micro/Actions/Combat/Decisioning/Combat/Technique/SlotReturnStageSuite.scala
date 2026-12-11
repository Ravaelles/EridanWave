package Micro.Actions.Combat.Decisioning.Combat.Technique

import org.scalatest.funsuite.AnyFunSuite

class SlotReturnStageSuite extends AnyFunSuite {

  test("a cooling dragoon with a live non-masonry duel walks its slot home") {
    // Owner order (15Drag_v_16Drag): one predicate, no band-aid walk -
    // the same bar the Dress gate reads, so the forced walk and the
    // dressed walk never disagree about whose frame it is. Masonry
    // never earns a walk home; victimless hulls belong to the march.
    assert(SlotReturnStage.shouldReturn(isDragoon = true, canMove = true, cooldownLeft = 15, hasLiveDuel = true))
    assert(SlotReturnStage.shouldReturn(isDragoon = true, canMove = true, cooldownLeft = 40, hasLiveDuel = true))
    assert( ! SlotReturnStage.shouldReturn(isDragoon = true, canMove = true, cooldownLeft = 14, hasLiveDuel = true))
    assert( ! SlotReturnStage.shouldReturn(isDragoon = false, canMove = true, cooldownLeft = 40, hasLiveDuel = true))
    assert( ! SlotReturnStage.shouldReturn(isDragoon = true, canMove = false, cooldownLeft = 40, hasLiveDuel = true))
    assert( ! SlotReturnStage.shouldReturn(isDragoon = true, canMove = true, cooldownLeft = 40, hasLiveDuel = false))
  }
}
