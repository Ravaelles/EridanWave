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

  test("slotless whisker station holds a 0.7-tile gap from the mate, never his pixel") {
    // Owner order 2026-12-24: a slotless hull follows its nearest
    // mate but stations on the point 0.7 edge-tiles from him -
    // approach to cohesion distance, then stop. The old glue
    // targeted the mate's exact pixel (gap 0): two slotless hulls
    // chased each other into a mutual wedge (Stardust dragoons),
    // and a slotless follower pushed its seated mate off-station.
    assert(UnassignedFormation.whiskerGapTiles == 0.7)
    // mate 100px east, both hulls 32px wide: gap point sits
    // 32 (half-widths) + 22.4 (0.7 tiles) = 54.4px west of him,
    // slightly toward us on the own-mate line
    val station = UnassignedFormation.whiskerStation(own = Pixel(0, 0), mate = Pixel(100, 0),
      ownDimMax = 32, mateDimMax = 32)
    assert(math.abs(station.x - 45.6) < 1.0 && station.y == 0)
    // already closer than the gap: the station backs off to the gap point
    val backed = UnassignedFormation.whiskerStation(own = Pixel(90, 0), mate = Pixel(100, 0),
      ownDimMax = 32, mateDimMax = 32)
    assert(math.abs(backed.x - 100.0 + 54.4) < 1.0)
    // diagonal mate: station stays on the own-mate ray at gap distance
    val diag = UnassignedFormation.whiskerStation(own = Pixel(0, 0), mate = Pixel(60, 80),
      ownDimMax = 32, mateDimMax = 32)
    assert(math.abs(diag.pixelDistance(Pixel(60, 80)) - 54.4) < 1.0)
  }

  test("dark templars station on their intent terminus, never on a mate or a slot") {
    // DaQin incident (trace f8183-9011): both blades glued their
    // station to the nearest mate - each other - and walked into
    // each other for thousands of frames (Unstick loops, no shelling).
    // DTs raid on intent termini and are exempt from formations/slots:
    // the fallback chain (mate glue included) is not even consulted.
    val terminus = Pixel(500, 0)
    val mate = Pixel(16, 0)
    assert(UnassignedFormation.stationFor(formationExempt = true, intentTerminus = Some(terminus), fallback = Some(mate)).contains(terminus))
    assert(UnassignedFormation.stationFor(formationExempt = true, intentTerminus = None, fallback = Some(mate)).isEmpty)
    assert(UnassignedFormation.stationFor(formationExempt = false, intentTerminus = Some(terminus), fallback = Some(mate)).contains(mate))
    assert(UnassignedFormation.stationFor(formationExempt = true, intentTerminus = Some(terminus),
      fallback = throw new RuntimeException("fallback must not be consulted for DTs")).contains(terminus))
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

  test("loyalty is a bounded bonus: a distant unit cannot steal a slot at zero cost") {
    // unit 1's previous slot is the outer slot, but unit 1 stands
    // 112px away while unit 0 stands on it - unit 0 must keep it
    val units = Seq(Pixel(0, 0), Pixel(50, 0))
    val slots = Seq(Pixel(0, 100), Pixel(50, 10))
    val previous = Seq(Some(Pixel(500, 500)), Some(Pixel(0, 100)))
    val assigned = UnassignedFormation.assign(units, slots, previous)
    assert(assigned(0) == Pixel(0, 100))
    assert(assigned(1) == Pixel(50, 10))
  }

  test("loyalty ties break by proximity to the candidate, not by index") {
    // both previous slots sit within the loyalty radius of the
    // candidate: the hull actually closer to it (index 1) wins
    val units = Seq(Pixel(5, 0), Pixel(0, 0))
    val slots = Seq(Pixel(0, 100), Pixel(5, 90))
    val previous = Seq(Some(Pixel(0, 100)), Some(Pixel(0, 131)))
    val assigned = UnassignedFormation.assign(units, slots, previous)
    assert(assigned(1) == Pixel(0, 100))
    assert(assigned(0) == Pixel(5, 90))
  }

  test("loyalty flips a marginal greedy steal back to the previous owner") {
    // the outer slot (claimed first) is unit 0's previous slot;
    // plain greedy gives it to the marginally closer unit 1,
    // bounded loyalty returns it to unit 0
    val units = Seq(Pixel(40, 0), Pixel(62, 0))
    val slots = Seq(Pixel(60, 100), Pixel(40, 10))
    val previous = Seq(Some(Pixel(60, 100)), Some(Pixel(500, 500)))
    val assigned = UnassignedFormation.assign(units, slots, previous)
    assert(assigned(0) == Pixel(60, 100))
    assert(assigned(1) == Pixel(40, 10))
    val plain = UnassignedFormation.assign(units, slots)
    assert(plain(1) == Pixel(60, 100))
  }

  test("loyalty reaches a slot the moving pack carried past the old radius") {
    // Live-measured 2026-12-23 (8Drag audit): the pack advances ~72px
    // between formation rebuilds, so the previous slot pixel sits
    // farther than the old 32px radius from its new position and the
    // bonus never fired during marches. Same marginal-steal geometry
    // as the flip test, but unit 0's previous slot is shifted 72px.
    val units = Seq(Pixel(40, 0), Pixel(62, 0))
    val slots = Seq(Pixel(60, 100), Pixel(40, 10))
    val previous = Seq(Some(Pixel(60, 28)), Some(Pixel(500, 500)))
    val assigned = UnassignedFormation.assign(units, slots, previous)
    assert(assigned(0) == Pixel(60, 100))
    assert(assigned(1) == Pixel(40, 10))
  }

  test("a single unit takes a single slot") {
    assert(UnassignedFormation.assign(Seq(Pixel(10, 10)), Seq(Pixel(20, 20))).get(0).contains(Pixel(20, 20)))
  }

  test("tangent assignment is the default (promoted 2026-12-27)") {
    // Env unset in the test JVM: default-on pin (review fix - the
    // flip previously failed nothing when reverted by accident).
    assert(UnassignedFormation.tangentEnabled)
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
    // coincident centroids: greedy claims the input-first slot for
    // the nearer hull; zero-projection tangent pairing would cross
    val units = Seq(Pixel(0, 0), Pixel(100, 0))
    val slots = Seq(Pixel(100, 50), Pixel(0, -50))
    val greedy = UnassignedFormation.assign(units, slots)
    assert(greedy == Map(0 -> Pixel(0, -50), 1 -> Pixel(100, 50)))
    assert(UnassignedFormation.assign(units, slots, Seq.empty, tangent = true) == greedy)
  }

  test("tangent windows break plain-cost ties by previous-slot loyalty") {
    // one hull, two equidistant slots: without previous the first
    // window wins the tie; with previous the loyal slot wins
    val units = Seq(Pixel(0, 0))
    val slots = Seq(Pixel(-100, 100), Pixel(100, 100))
    assert(UnassignedFormation.assign(units, slots, Seq.empty, tangent = true)(0) == Pixel(100, 100))
    assert(UnassignedFormation.assign(units, slots, Seq(Some(Pixel(-100, 100))), tangent = true)(0) == Pixel(-100, 100))
  }

  test("tangent ties on lateral projection pair by depth, not input order") {
    val units = Seq(Pixel(0, 0), Pixel(100, 100))
    val slots = Seq(Pixel(160, 160), Pixel(140, 140))
    val assigned = UnassignedFormation.assign(units, slots, Seq.empty, tangent = true)
    assert(assigned(0) == Pixel(140, 140))
    assert(assigned(1) == Pixel(160, 160))
  }

  test("tangent assignment assigns nobody without hulls or slots") {
    assert(UnassignedFormation.assign(Seq(Pixel(0, 0)), Seq.empty, Seq.empty, tangent = true).isEmpty)
    assert(UnassignedFormation.assign(Seq.empty, Seq(Pixel(0, 0)), Seq.empty, tangent = true).isEmpty)
  }

  test("slot loyalty hysteresis: the previous slot holds until it is far (owner order 2027-01-02)") {
    // 15Drag station-jump meter: p99 station velocity still
    // 140-206px/frame after the apex cap - the arc rebuilds
    // slightly differently every frame and the greedy assign
    // re-deals slots to hulls each rebuild (loyalty only a
    // -1024px^2 nudge inside 96px), so stations teleport hull
    // to hull. The previous slot now HOLDS while it still
    // exists in the produced set and the hull stands inside
    // the hysteresis band; fresh assignment runs for the rest.
    assert(UnassignedFormation.slotLoyaltyHoldPx == 128.0)
    // hold: previous slot present, hull near it
    assert(UnassignedFormation.slotLoyaltyHolds(
      previousSlotPx = Some(Pixel(100, 0)), producedSlots = Seq(Pixel(100, 0), Pixel(500, 0)),
      hullPx = Pixel(210, 0)))
    // hull walked out of the band: release (fresh assign may move it)
    assert( ! UnassignedFormation.slotLoyaltyHolds(
      previousSlotPx = Some(Pixel(100, 0)), producedSlots = Seq(Pixel(100, 0), Pixel(500, 0)),
      hullPx = Pixel(300, 0)))
    // previous slot no longer produced (arc moved on): release
    assert( ! UnassignedFormation.slotLoyaltyHolds(
      previousSlotPx = Some(Pixel(100, 0)), producedSlots = Seq(Pixel(500, 0)),
      hullPx = Pixel(110, 0)))
    // no previous slot: fresh assignment owns it
    assert( ! UnassignedFormation.slotLoyaltyHolds(
      previousSlotPx = None, producedSlots = Seq(Pixel(100, 0)),
      hullPx = Pixel(100, 0)))
  }
}
