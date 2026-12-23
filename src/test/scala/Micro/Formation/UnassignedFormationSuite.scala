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

  test("station fallback chain: own placement, then mate glue, then produced placements") {
    val own = Pixel(0, 0)
    val mate = Pixel(16, 0)
    val engage = Seq(Pixel(200, 0), Pixel(300, 0))
    val disengage = Seq(Pixel(400, 0))
    val at = Pixel(10, 0)
    // own placement always wins
    assert(UnassignedFormation.stationFallback(Some(own), Some(mate), engage, disengage, at).contains(own))
    // slotless: nearest mate pixel (glue) beats any produced slot
    assert(UnassignedFormation.stationFallback(None, Some(mate), engage, disengage, at).contains(mate))
    // no mates: nearest engage placement, then disengage
    assert(UnassignedFormation.stationFallback(None, None, engage, disengage, at).contains(Pixel(200, 0)))
    assert(UnassignedFormation.stationFallback(None, None, Seq.empty, disengage, at).contains(Pixel(400, 0)))
    assert(UnassignedFormation.stationFallback(None, None, Seq.empty, Seq.empty, at).isEmpty)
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

  test("loyalty keeps a previous nearby slot instead of churning to a marginally closer one") {
    // two units, two slots: greedy alone swaps when units cross;
    // with previous slots recorded, each keeps its nearby slot
    val units = Seq(Pixel(0, 0), Pixel(100, 0))
    val slots = Seq(Pixel(0, 50), Pixel(100, 50))
    val previous = Seq(Some(Pixel(0, 40)), Some(Pixel(100, 40)))
    val assigned = UnassignedFormation.assign(units, slots, previous)
    assert(assigned(0) == Pixel(0, 50))
    assert(assigned(1) == Pixel(100, 50))
    // without loyalty the same geometry still assigns sanely
    val plain = UnassignedFormation.assign(units, slots)
    assert(plain(0) == Pixel(0, 50) && plain(1) == Pixel(100, 50))
  }

  test("a single unit takes a single slot") {
    assert(UnassignedFormation.assign(Seq(Pixel(10, 10)), Seq(Pixel(20, 20))).get(0).contains(Pixel(20, 20)))
  }

  test("tangent assignment pairs hulls and slots in the same tangent order (no crossing)") {
    // slots shifted one step right of the hulls: left-to-right
    // order is preserved, never crossed pairings
    val units = Seq(Pixel(0, 0), Pixel(100, 0), Pixel(200, 0))
    val slots = Seq(Pixel(150, 100), Pixel(250, 100), Pixel(350, 100))
    val assigned = UnassignedFormation.assign(units, slots, Seq.empty, tangent = true)
    assert(assigned(0) == Pixel(150, 100))
    assert(assigned(1) == Pixel(250, 100))
    assert(assigned(2) == Pixel(350, 100))
  }

  test("tangent order follows the rank when the whole arc slides a little") {
    val units = Seq(Pixel(0, 0), Pixel(100, 0), Pixel(200, 0))
    val before = UnassignedFormation.assign(units, Seq(Pixel(0, 100), Pixel(100, 100), Pixel(200, 100)), Seq.empty, tangent = true)
    val after = UnassignedFormation.assign(units, Seq(Pixel(30, 100), Pixel(110, 100), Pixel(190, 100)), Seq.empty, tangent = true)
    // every hull keeps its rank neighbour slot under the slide
    assert(before.keySet == after.keySet)
    assert(after(0).x < after(1).x && after(1).x < after(2).x)
    assert(after(0) == Pixel(30, 100) && after(1) == Pixel(110, 100) && after(2) == Pixel(190, 100))
  }

  test("tangent assignment picks the cheapest contiguous window when slots outnumber hulls") {
    val units = Seq(Pixel(0, 0), Pixel(100, 0))
    val slots = Seq(Pixel(-100, 100), Pixel(0, 100), Pixel(100, 100), Pixel(200, 100))
    val assigned = UnassignedFormation.assign(units, slots, Seq.empty, tangent = true)
    assert(assigned(0) == Pixel(0, 100))
    assert(assigned(1) == Pixel(100, 100))
  }

  test("tangent assignment leaves extreme hulls unplaced when hulls outnumber slots") {
    val units = Seq(Pixel(-100, 0), Pixel(0, 0), Pixel(100, 0), Pixel(200, 0))
    val slots = Seq(Pixel(0, 100), Pixel(100, 100))
    val assigned = UnassignedFormation.assign(units, slots, Seq.empty, tangent = true)
    assert(assigned.keySet == Set(1, 2))
    assert(assigned(1) == Pixel(0, 100))
    assert(assigned(2) == Pixel(100, 100))
  }

  test("tangent assignment falls back to greedy when the pack stands among its slots") {
    val units = Seq(Pixel(0, 0), Pixel(100, 0))
    val slots = Seq(Pixel(50, -50), Pixel(50, 50))
    assert(UnassignedFormation.assign(units, slots, Seq.empty, tangent = true) == UnassignedFormation.assign(units, slots))
  }

  test("tangent assignment assigns nobody without hulls or slots") {
    assert(UnassignedFormation.assign(Seq(Pixel(0, 0)), Seq.empty, Seq.empty, tangent = true).isEmpty)
    assert(UnassignedFormation.assign(Seq.empty, Seq(Pixel(0, 0)), Seq.empty, tangent = true).isEmpty)
  }
}
