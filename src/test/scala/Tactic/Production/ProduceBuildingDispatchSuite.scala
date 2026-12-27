package Tactic.Production

import org.scalatest.funsuite.AnyFunSuite

// Pins the extracted dispatch kernels (MacroLite harness arc):
// formulas unchanged from the class getters they were extracted
// from - hysteresis 24 fresh / 48 existing (+480 far-base),
// multiplier 1.2 / 1.35, window = expected inside max and
// advance covering expected.
class ProduceBuildingDispatchSuite extends AnyFunSuite {

  test("builder advance is hysteresis plus multiplier-scaled travel") {
    // fresh builder, own-base tile: 24 + 1.2 * travel
    assert(ProduceBuilding.builderAdvanceFrames(24.0, 1.2, 100.0) == 144.0)
    // existing builder: 48 + 1.35 * travel
    assert(ProduceBuilding.builderAdvanceFrames(48.0, 1.35, 100.0) == 183.0)
    // far-base surcharge rides the hysteresis input unchanged
    assert(ProduceBuilding.builderAdvanceFrames(24.0 + 480.0, 1.2, 0.0) == 504.0)
    assert(ProduceBuilding.builderAdvanceFrames(24.0, 1.2, 0.0) == 24.0)
  }

  test("the dispatch window needs expected inside max and advance covering it") {
    assert(ProduceBuilding.needBuilderWindow(advanceFrames = 144.0, expectedFrames = 100.0, maxFrames = 1200.0))
    // advance exactly at the projection dispatches (inclusive)
    assert(ProduceBuilding.needBuilderWindow(advanceFrames = 100.0, expectedFrames = 100.0, maxFrames = 1200.0))
    // builder cannot arrive before the money is projected
    assert( ! ProduceBuilding.needBuilderWindow(advanceFrames = 99.0, expectedFrames = 100.0, maxFrames = 1200.0))
    // projection past the travel window never dispatches
    assert( ! ProduceBuilding.needBuilderWindow(advanceFrames = 5000.0, expectedFrames = 1201.0, maxFrames = 1200.0))
    assert(ProduceBuilding.needBuilderWindow(advanceFrames = 1200.0, expectedFrames = 1200.0, maxFrames = 1200.0))
  }
}
