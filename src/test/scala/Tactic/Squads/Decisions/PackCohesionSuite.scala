package Tactic.Squads.Decisions

import Mathematics.Points.Pixel
import bwapi.UnitType
import org.scalatest.funsuite.AnyFunSuite
import testkit.TestKit

class PackCohesionSuite extends AnyFunSuite {

  test("the rally anchor is the fighting front, the centroid only when nobody fights") {
    // Owner order: hulls with a cooling gun are at the fight, so the
    // walk leads to their median instead of the centroid behind the
    // line. Upper middle on even counts, deterministic either way.
    assert(PackCohesion.medianPixel(Seq(Pixel(0, 0))) == Pixel(0, 0))
    assert(PackCohesion.medianPixel(Seq(Pixel(0, 0), Pixel(320, 0), Pixel(160, 320))) == Pixel(160, 0))
    assert(PackCohesion.medianPixel(Seq(Pixel(0, 0), Pixel(100, 200), Pixel(200, 0), Pixel(300, 400))) == Pixel(200, 200))
    // No pixels, no median: the anchor owns the empty side instead.
    intercept[IllegalArgumentException] { PackCohesion.medianPixel(Seq.empty) }
  }

  test("a hull past five tiles of the anchor walks it, company or not") {
    // Owner order (the squad never splits): past five tiles of the
    // fighting-front anchor any warrior walks it - a detached pair is
    // still detached, so no company veto outranks this row. The local
    // odds never excuse distance: distance is physical truth.
    assert(PackCohesion.supremeCentroidTiles == 5.0)
    assert(PackCohesion.row(retreating = false, inSlot = false, 5.01, 0.0, 100.0).contains(PackCohesion.Row.Centroid))
    assert(PackCohesion.row(retreating = false, inSlot = false, 30.0, 0.0, 300.0).contains(PackCohesion.Row.Centroid))
    assert(PackCohesion.row(retreating = false, inSlot = false, 5.0, 0.0, 100.0).isEmpty)
    assert(PackCohesion.row(retreating = false, inSlot = false, 0.0, 0.0, 100.0).isEmpty)
    // Retreating reinforcements rejoin the median first: past the
    // band the centroid row walks even under a retreat verdict
    // (Steamhammer f6423 - fresh hulls marched home past the army
    // they were sent to join). Distance is physical truth.
    assert(PackCohesion.row(retreating = true, inSlot = false, 30.0, 9.0, 100.0).contains(PackCohesion.Row.Centroid))
  }

  test("a mateless hull walks the anchor unless the local duel runs fifty hot") {
    // Owner order (the squad never splits): with no mate inside one
    // tile the hull walks the anchor - unless the local duel runs at
    // least fifty percent hot, in which case the won fight owns the
    // spread, the chase and the surround.
    assert(PackCohesion.supremeMateTiles == 1.0)
    assert(PackCohesion.supremeLocalAdvantage == 150.0)
    assert(PackCohesion.row(retreating = false, inSlot = false, 0.0, 1.01, 100.0).contains(PackCohesion.Row.Mate))
    assert(PackCohesion.row(retreating = false, inSlot = false, 4.0, 9.0, 149.9).contains(PackCohesion.Row.Mate))
    assert(PackCohesion.row(retreating = false, inSlot = false, 0.0, 9.0, 150.0).isEmpty)
    assert(PackCohesion.row(retreating = false, inSlot = false, 0.0, 1.0, 100.0).isEmpty)
    assert(PackCohesion.row(retreating = false, inSlot = false, 5.0, 1.0, 100.0).isEmpty)
    assert(PackCohesion.row(retreating = true, inSlot = false, 0.0, 9.0, 100.0).isEmpty)
  }

  test("a hull inside its formation station is in formation, no walk") {
    // Owner order (BetaStar ball): inside two tiles of its formation
    // station the hull is in formation by definition - no row fires
    // while a squadmate stands within a tile of it. Two tiles, not
    // the old seven tenths: a posed line at slot edges in natural
    // spacing must not read as lost and get dragged onto the anchor.
    // Hulls with no station never read as in slot.
    assert(PackCohesion.slotExemptTiles == 2.0)
    assert(PackCohesion.row(retreating = false, inSlot = true, 30.0, 1.0, 100.0).isEmpty)
    assert(PackCohesion.row(retreating = false, inSlot = true, 0.0, 0.5, 100.0).isEmpty)
    assert(PackCohesion.row(retreating = false, inSlot = false, 30.0, 0.0, 300.0).contains(PackCohesion.Row.Centroid))
    // Mateless beats the slot (owner order, Steamhammer trailing
    // zealot): a hull posed alone on a rear slot, nine tiles from
    // its nearest mate, walks to that mate - the slot never poses
    // it alone behind the line.
    assert(PackCohesion.row(retreating = false, inSlot = true, 30.0, 9.0, 100.0).contains(PackCohesion.Row.Mate))
  }

  test("rows read in table order, mate before centroid") {
    // A far lonely hull names the mate row: its destination is the
    // nearest mate himself, so the mate rule owns the frame before
    // the centroid band is even consulted.
    assert(PackCohesion.row(retreating = false, inSlot = false, 30.0, 9.0, 100.0).contains(PackCohesion.Row.Mate))
    assert(PackCohesion.shouldRejoin(retreating = false, inSlot = false, 30.0, 9.0, 100.0))
    assert( ! PackCohesion.shouldRejoin(retreating = false, inSlot = false, 1.0, 1.0, 100.0))
    // With company at hand the centroid band still owns far hulls.
    assert(PackCohesion.row(retreating = false, inSlot = false, 30.0, 0.5, 100.0).contains(PackCohesion.Row.Centroid))
  }

  test("the rally anchor is a real hull: the medoid of all squad warriors") {
    // Owner order (Steamhammer fresh dragoon): never a bare centroid
    // pixel behind the base - the living warrior closest to the
    // component-wise median of ALL squad warriors.
    assert(PackCohesion.medoid(Seq(Pixel(0, 0), Pixel(160, 0), Pixel(320, 10))) == Pixel(160, 0))
    assert(PackCohesion.medoid(Seq(Pixel(0, 0), Pixel(100, 0), Pixel(200, 0), Pixel(900, 0))) == Pixel(200, 0))
    assert(PackCohesion.medoid(Seq(Pixel(50, 50))) == Pixel(50, 50))
    assert(PackCohesion.medoidHoldFrames == 20)
  }

  test("company counts read one loop with one convention") {
    // The hull counts as its own closest company: the callers read the
    // nearest mate off the same loop, so no caller drifts into its own
    // radius or membership.
    TestKit.seedWorld()
    val a = TestKit.friendly(UnitType.Protoss_Zealot, 1, x = 0, y = 0)
    val b = TestKit.friendly(UnitType.Protoss_Zealot, 2, x = 32, y = 0)
    val c = TestKit.friendly(UnitType.Protoss_Zealot, 3, x = 320, y = 0)
    assert(PackCohesion.countNear(a, Seq(a, b, c), 1.0) == 2)
    assert(PackCohesion.countNear(a, Seq(a, b, c), 0.5) == 1)
    assert(PackCohesion.countNear(a, Seq(b, c), 1.0) == 1)
    assert(PackCohesion.countNear(a, Seq(c), 1.0) == 0)
  }

  test("two or more dragoons own the medoid pool exclusively") {
    // Owner order (Steamhammer split-snake): with 2+ dragoons in
    // the squad the medoid is computed from dragoon positions
    // only - zealots rally to the dragoon core, never to a
    // median their own vanguard dragged forward. Below two the
    // whole warrior pool stands.
    assert(PackCohesion.useDragoonPool(squadDragoons = 2, dragoonMates = 1))
    assert(PackCohesion.useDragoonPool(squadDragoons = 5, dragoonMates = 4))
    assert( ! PackCohesion.useDragoonPool(squadDragoons = 1, dragoonMates = 0))
    assert( ! PackCohesion.useDragoonPool(squadDragoons = 2, dragoonMates = 0))
    assert( ! PackCohesion.useDragoonPool(squadDragoons = 0, dragoonMates = 0))
  }

  test("special hulls never rally: reavers, observers, flyers") {
    // Owner order: no Rallying to pack medoid AT ALL for Reavers,
    // Observers or any flying hull - ground warriors only.
    assert(PackCohesion.rallyExempt(isReaver = true, isObserver = false, flying = false))
    assert(PackCohesion.rallyExempt(isReaver = false, isObserver = true, flying = false))
    assert(PackCohesion.rallyExempt(isReaver = false, isObserver = false, flying = true))
    assert(PackCohesion.rallyExempt(isReaver = true, isObserver = true, flying = true))
    assert( ! PackCohesion.rallyExempt(isReaver = false, isObserver = false, flying = false))
  }

  test("a retreat regroups to the medoid until inside eight tiles") {
    // Owner order (BetaStar f16561): while retreating, hulls walk
    // the squad center first - rear hulls forward, front hulls
    // back in - and only inside eight tiles of the medoid may the
    // retreat continue toward the base. One retreating hull
    // regroups the whole pack through the army bus.
    assert(PackCohesion.retreatRegroupTiles == 8.0)
    assert(PackCohesion.retreatRegroups(retreating = true, distToMedoidTiles = 20.0))
    assert(PackCohesion.retreatRegroups(retreating = true, distToMedoidTiles = 8.0))
    assert( ! PackCohesion.retreatRegroups(retreating = true, distToMedoidTiles = 7.99))
    assert( ! PackCohesion.retreatRegroups(retreating = true, distToMedoidTiles = 0.0))
    assert( ! PackCohesion.retreatRegroups(retreating = false, distToMedoidTiles = 20.0))
  }

  test("the walk holds past the entry edge and releases at home") {
    // Rule 11: one latch for both phases - a hull breathing on an entry
    // edge walks through instead of trading the walk every other frame.
    // The five-tile entry with a tile-and-a-half release is the Stardust
    // hysteresis shape (480 in, 600 out): no flicker on the boundary.
    assert(PackCohesion.rejoinArriveTiles == 1.5)
    val id = 77001
    assert(PackCohesion.holdRejoin(id, retreating = false, inSlot = false, 5.01, 0.0, 100.0))
    assert(PackCohesion.holdRejoin(id, retreating = false, inSlot = false, 4.9, 0.0, 100.0))
    assert( ! PackCohesion.holdRejoin(id, retreating = false, inSlot = false, 1.4, 0.0, 100.0))
    assert( ! PackCohesion.holdRejoin(id, retreating = false, inSlot = false, 0.0, 0.0, 100.0))
    val mated = 77002
    assert(PackCohesion.holdRejoin(mated, retreating = false, inSlot = false, 2.0, 1.01, 100.0))
    // Arrived (owner order, BetaStar f8718): inside the arrival
    // band of the destination (packed hulls sit ~1-1.5 tiles
    // center-to-center) the walk executes NOTHING - even when the
    // mate row would fire at 1.01 tiles of mate distance, the old
    // rally label kept replacing the retreat duel every tick.
    assert(PackCohesion.arrived(1.49))
    assert( ! PackCohesion.arrived(1.5))
    assert(PackCohesion.arrived(0.0))
    assert( ! PackCohesion.holdRejoin(mated, retreating = false, inSlot = false, 1.4, 1.01, 100.0))
    assert( ! PackCohesion.holdRejoin(mated, retreating = false, inSlot = false, 1.4, 9.0, 100.0))
    assert( ! PackCohesion.holdRejoin(mated, retreating = false, inSlot = false, 0.0, 9.0, 100.0))
  }

  test("a hittable enemy inside weapon reach stands every row down") {
    // Owner order (BetaStar): a Zealot standing beside a Dragoon
    // swings instead of rally-walking with its back turned - the
    // recall verdict reads no-target as its premise, both rows.
    assert(PackCohesion.row(retreating = false, inSlot = false, 30.0, 9.0, 100.0, hasTargetInRange = true).isEmpty)
    assert(PackCohesion.row(retreating = false, inSlot = false, 0.0, 9.0, 100.0, hasTargetInRange = true).isEmpty)
    assert(PackCohesion.row(retreating = true, inSlot = false, 30.0, 9.0, 100.0, hasTargetInRange = true).isEmpty)
    assert( ! PackCohesion.shouldRejoin(retreating = false, inSlot = false, 30.0, 9.0, 100.0, hasTargetInRange = true))
    // Without the flag the same reads still fire (default premise) -
    // the mate row now names first (owner order, trailing zealot).
    assert(PackCohesion.row(retreating = false, inSlot = false, 30.0, 9.0, 100.0).contains(PackCohesion.Row.Mate))
  }

  test("the latch releases on an in-range target and re-enters when the reach clears") {
    // The walk must not hold through a standing victim: release on
    // the flag, then the same entry edges re-arm the walk once the
    // reach is clear again - no arrival required.
    val id = 77003
    assert(PackCohesion.holdRejoin(id, retreating = false, inSlot = false, 5.01, 0.0, 100.0))
    assert( ! PackCohesion.holdRejoin(id, retreating = false, inSlot = false, 5.01, 0.0, 100.0, hasTargetInRange = true))
    assert( ! PackCohesion.holdRejoin(id, retreating = false, inSlot = false, 4.9, 0.0, 100.0, hasTargetInRange = true))
    assert(PackCohesion.holdRejoin(id, retreating = false, inSlot = false, 5.01, 0.0, 100.0))
  }

  test("rally labels name the medoid, not a centroid") {
    // Owner order (trace honesty): both rally writers walk the
    // medoid anchor - the labels say so, no centroid anywhere
    // in the rally vocabulary. True centroid reads (reinforcement,
    // alone-far-from-pack) keep their own names elsewhere.
    assert(MarchLabel.RallyingToPack(7).toString == "Rallying to pack medoid (7)")
    assert(MarchLabel.RallyingToPack(0).toString == "Rallying to pack medoid (0)")
    assert(PackCohesion.Row.Centroid.label == "supreme-medoid")
  }

  test("the soft-clear row holds its side: release on contact or arrival, never on breathing") {
    // Owner order (walk-stop-walk march flap): once soft-rallying,
    // the hull keeps walking home until an enemy warrior closes
    // inside fifteen or it arrives inside six of the centroid - a
    // breathing destination never trades the walk for a slot
    // mid-stride. (Moved here from SquadRally.rallyHeld with the
    // latch; numbers unchanged.)
    assert(SquadRally.rallyArriveTiles == 6.0)
    assert(SquadRally.rallyFoeReleaseTiles == 15.0)
    val u = 901001
    assert(PackCohesion.softLatched(u, distMedoidTiles = 40.0, matesNear = 0, distSlotTiles = 40.0, nearestFoeTiles = Double.PositiveInfinity, targetsInRangeEmpty = true))
    assert(PackCohesion.softLatched(u, distMedoidTiles = 7.0, matesNear = 0, distSlotTiles = 40.0, nearestFoeTiles = Double.PositiveInfinity, targetsInRangeEmpty = true))
    assert( ! PackCohesion.softLatched(u, distMedoidTiles = 5.9, matesNear = 0, distSlotTiles = 0.0, nearestFoeTiles = Double.PositiveInfinity, targetsInRangeEmpty = true))
    val v = 901002
    assert( ! PackCohesion.softLatched(v, distMedoidTiles = 6.0, matesNear = 0, distSlotTiles = 40.0, nearestFoeTiles = Double.PositiveInfinity, targetsInRangeEmpty = true))
    assert(PackCohesion.softLatched(v, distMedoidTiles = 40.0, matesNear = 0, distSlotTiles = 40.0, nearestFoeTiles = 15.1, targetsInRangeEmpty = true))
    assert( ! PackCohesion.softLatched(v, distMedoidTiles = 40.0, matesNear = 0, distSlotTiles = 40.0, nearestFoeTiles = 14.9, targetsInRangeEmpty = true))
    assert( ! PackCohesion.softLatched(v, distMedoidTiles = 40.0, matesNear = 0, distSlotTiles = 40.0, nearestFoeTiles = 14.9, targetsInRangeEmpty = true))
  }

  test("past fifteen tiles of the medoid a ready hull always walks home") {
    // Owner order: farther than fifteen tiles from the rally
    // anchor (the medoid) the hull returns unconditionally -
    // company, slot and main-ground stand-downs do not apply
    // that far out. Retreat and a cooling gun are the only
    // exemptions.
    assert(PackCohesion.farMedoidTiles == 15.0)
    assert(PackCohesion.farEnough(15.01))
    assert( ! PackCohesion.farEnough(15.0))
    assert(PackCohesion.gunReady(0))
    assert( ! PackCohesion.gunReady(1))
    assert(PackCohesion.farReturn(distTiles = 20.0, retreating = false, cooldownLeft = 0))
    assert( ! PackCohesion.farReturn(distTiles = 20.0, retreating = true, cooldownLeft = 0))
    assert( ! PackCohesion.farReturn(distTiles = 20.0, retreating = false, cooldownLeft = 1))
    assert( ! PackCohesion.farReturn(distTiles = 15.0, retreating = false, cooldownLeft = 0))
    assert(PackCohesion.Row.Far.label == "far-medoid")
  }

  test("cohesion needs a pack: below two living warriors every verdict stands down") {
    // Owner order: CoherePack only from two combat units up - a lone
    // hull has no pack to cohere with, and its anchor is itself.
    assert(PackCohesion.minCombatUnits == 2)
    assert( ! PackCohesion.hasPack(0))
    assert( ! PackCohesion.hasPack(1))
    assert(PackCohesion.hasPack(2))
    assert(PackCohesion.hasPack(9))
  }

  test("approach margin: a target inside reach plus two tiles already owns the hull") {
    // Owner order (Steamhammer Sunken oscillation): recall stood
    // down only inside weapon reach, so a melee hull one step from
    // its swing was walked away by cohesion, back, away, forever.
    assert(PackCohesion.approachTiles == 2.0)
    assert(PackCohesion.inApproach(distEdgePx = 15.0, rangePx = 15.0))
    assert(PackCohesion.inApproach(distEdgePx = 79.0, rangePx = 15.0))
    assert( ! PackCohesion.inApproach(distEdgePx = 80.0, rangePx = 15.0))
    assert(PackCohesion.inApproach(distEdgePx = 256.0, rangePx = 192.0))
    assert( ! PackCohesion.inApproach(distEdgePx = 257.0, rangePx = 192.0))
  }

  test("no armed enemy within twenty tiles: no rally to the medoid") {
    // Owner order: rallying to the pack medoid only ever fires
    // with an armed enemy inside twenty tiles of the hull -
    // stragglers on empty ground march the legs instead of
    // trading rally orders nobody is threatening.
    assert(PackCohesion.armedFoeTiles == 20.0)
    assert(PackCohesion.armedFoeNear(distTiles = 20.0))
    assert(PackCohesion.armedFoeNear(distTiles = 0.0))
    assert( ! PackCohesion.armedFoeNear(distTiles = 20.01))
    assert( ! PackCohesion.armedFoeNear(distTiles = Double.PositiveInfinity))
  }

  test("rally walks need distance: past 1.2 tiles, cleared only past 0.3 from a neighbour") {
    // Owner order (BetaStar f15604): Rallying (1) trading against
    // Retreat every tick - a rally fires only when the walk is
    // worth it (>= 1.2 tiles to the destination) and never while
    // a combat unit already packs against the hull (< 0.3 edge).
    assert(PackCohesion.minWalkTiles == 1.2)
    assert( ! PackCohesion.worthWalking(1.19))
    assert(PackCohesion.worthWalking(1.2))
    assert(PackCohesion.worthWalking(9.0))
    assert(PackCohesion.neighbourTiles == 0.3)
    assert(PackCohesion.neighbourWithin(0.29))
    assert(PackCohesion.neighbourWithin(0.0))
    assert( ! PackCohesion.neighbourWithin(0.3))
    assert( ! PackCohesion.neighbourWithin(2.0))
  }

  test("the cohesion radius scales with pack size; company no longer stands it down") {
    // Owner order (Steamhammer split-snake): a five-hull line fits
    // a 3x3 patch - no hull stands past two tiles of the medoid,
    // and a front trio cohering among itself nine tiles out is
    // the split snake, not cohesion. The radius grows with the
    // pack (sqrt shape); near the medoid by that radius is home.
    assert(PackCohesion.cohesionRadiusTiles(0) == 2.0)
    assert(PackCohesion.cohesionRadiusTiles(1) == 2.0)
    assert(math.abs(PackCohesion.cohesionRadiusTiles(5) - 2.012) < 0.01)
    assert(PackCohesion.cohesionRadiusTiles(100) == 9.0)
    assert(PackCohesion.nearCentroid(distTiles = 2.0, warriors = 5))
    assert( ! PackCohesion.nearCentroid(distTiles = 2.1, warriors = 5))
    assert(PackCohesion.nearCentroid(distTiles = 9.0, warriors = 100))
    assert( ! PackCohesion.nearCentroid(distTiles = 9.1, warriors = 100))
    // The centroid row reads the same scaled band: a small pack
    // walks home past two tiles of its destination, not five.
    assert(PackCohesion.row(retreating = false, inSlot = false, 2.1, 0.0, 100.0,
      cohesionTiles = PackCohesion.cohesionRadiusTiles(5)).contains(PackCohesion.Row.Centroid))
    assert(PackCohesion.row(retreating = false, inSlot = false, 2.0, 0.0, 100.0,
      cohesionTiles = PackCohesion.cohesionRadiusTiles(5)).isEmpty)
    assert(PackCohesion.row(retreating = false, inSlot = false, 5.01, 0.0, 100.0,
      cohesionTiles = PackCohesion.cohesionRadiusTiles(100)).isEmpty)
  }

  test("cohesion stands down inside six ground tiles of the main") {
    // Owner order (Steamhammer circle): near home the army poses
    // and defends where it stands; recall walks there only traded
    // destinations with the dress legs while miners fought alone.
    // Baseless maps read infinitely far and keep cohesion.
    assert(PackCohesion.mainGroundTiles == 6.0)
    assert(PackCohesion.insideMainGround(6.0))
    assert(PackCohesion.insideMainGround(0.0))
    assert( ! PackCohesion.insideMainGround(6.01))
    assert( ! PackCohesion.insideMainGround(Double.PositiveInfinity))
  }
}
