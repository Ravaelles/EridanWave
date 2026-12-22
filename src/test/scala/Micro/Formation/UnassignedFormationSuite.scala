package Micro.Formation

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class UnassignedFormationSuite extends AnyFunSuite {

  test("every unit gets a distinct slot when slots cover the pack") {
    val units = Seq(Pixel(0, 0), Pixel(32, 0), Pixel(64, 0))
    val slots = Seq(Pixel(0, 32), Pixel(32, 32), Pixel(64, 32))
    val assigned = UnassignedFormation.assign(units, slots)
    assert(assigned.keySet == Set(0, 1, 2))
    assert(assigned.values.toSet == slots.toSet)
    // nearest-slot matching: each unit takes the slot beside it
    assert(assigned(0) == Pixel(0, 32))
    assert(assigned(1) == Pixel(32, 32))
    assert(assigned(2) == Pixel(64, 32))
  }

  test("outermost slots are claimed first (ancestor order preserved)") {
    val units = Seq(Pixel(0, 0), Pixel(1000, 0))
    val slots = Seq(Pixel(500, 0), Pixel(0, 100), Pixel(1000, 100))
    val assigned = UnassignedFormation.assign(units, slots)
    assert(assigned.keySet == Set(0, 1))
    // flank slots are farthest from the centroid and claim first;
    // each flank unit must end with a flank-side slot, never the center
    assert(assigned(0).y == 100 && assigned(0).x < 500)
    assert(assigned(1).y == 100 && assigned(1).x > 500)
  }

  test("nearestPlacement picks the closest produced slot, duplicate allowed") {
    val placements = Seq(Pixel(0, 0), Pixel(100, 0), Pixel(0, 100))
    assert(UnassignedFormation.nearestPlacement(Pixel(90, 10), placements).contains(Pixel(100, 0)))
    assert(UnassignedFormation.nearestPlacement(Pixel(0, 90), placements).contains(Pixel(0, 100)))
    assert(UnassignedFormation.nearestPlacement(Pixel(5, 5), Seq.empty).isEmpty)
  }

  test("when slots run out, leftover units stay unplaced at build time") {
    val units = Seq(Pixel(0, 0), Pixel(32, 0), Pixel(5000, 0))
    val slots = Seq(Pixel(0, 32), Pixel(32, 32))
    val assigned = UnassignedFormation.assign(units, slots)
    // build-time assignments cover only what the arc produced;
    // the leftover far unit is flagged read-side (slotError) and
    // glues to its nearest mate there - never a duplicated slot
    assert(assigned.keySet == Set(0, 1))
    assert(assigned.values.toSet == slots.toSet)
    assert( ! assigned.contains(2))
  }

  test("no slots produced assigns nobody; no units assigns nothing") {
    assert(UnassignedFormation.assign(Seq(Pixel(0, 0)), Seq.empty).isEmpty)
    assert(UnassignedFormation.assign(Seq.empty, Seq(Pixel(0, 0))).isEmpty)
    assert(UnassignedFormation.assign(Seq.empty, Seq.empty).isEmpty)
  }

  test("a single unit takes a single slot") {
    assert(UnassignedFormation.assign(Seq(Pixel(10, 10)), Seq(Pixel(20, 20))).get(0).contains(Pixel(20, 20)))
  }
}
