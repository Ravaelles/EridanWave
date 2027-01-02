package Micro.Formation

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class FormationStandardSuite extends AnyFunSuite {

  test("tiered median anchor: five nearest enemies, first containing tier, median beats the outlier (owner order 2026-12-29)") {
    val origin = Pixel(0, 0)
    // nobody inside fifteen tiles: no anchor
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(600, 0))).isEmpty)
    assert(FormationStandard.tieredAnchorPixel(origin, Seq.empty).isEmpty)
    // tier 8: one close enemy is its own anchor, far ones ignored
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(200, 0), Pixel(1000, 0))).contains(Pixel(200, 0)))
    // tier 12 when 8 is empty
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(300, 0), Pixel(350, 0), Pixel(2000, 0))).contains(Pixel(350, 0)))
    // tier 15 median of the nearest five (upper median per axis)
    val five = Seq(Pixel(400, 0), Pixel(420, 10), Pixel(440, -10), Pixel(460, 5), Pixel(470, -5), Pixel(2000, 0))
    assert(FormationStandard.tieredAnchorPixel(origin, five).contains(Pixel(440, 0)))
    // one outlier hull cannot drag the anchor: median ignores it
    val withOutlier = Seq(Pixel(400, 0), Pixel(410, 0), Pixel(420, 0), Pixel(430, 0), Pixel(440, 900))
    assert(FormationStandard.tieredAnchorPixel(origin, withOutlier).contains(Pixel(420, 0)))
    // median pixel: component-wise, upper middle on even counts
    assert(FormationStandard.medianPixel(Seq(Pixel(0, 0), Pixel(100, 50)), Pixel(0, 0)) == Pixel(100, 50))
    assert(FormationStandard.medianPixel(Seq(Pixel(10, 30), Pixel(20, 10), Pixel(30, 20)), Pixel(0, 0)) == Pixel(20, 20))
    // empty group (frame-0 formations): fallback, never a crash
    assert(FormationStandard.medianPixel(Seq.empty, Pixel(7, 9)) == Pixel(7, 9))
    // tier boundaries are inclusive pixels (review fix): exactly
    // 8/12/15 tiles counts in that tier, one pixel past does not
    assert(FormationStandard.anchorTierTiles == Seq(8.0, 12.0, 15.0))
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(256, 0))).contains(Pixel(256, 0)))
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(257, 0), Pixel(300, 0))).contains(Pixel(300, 0)))
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(384, 0))).contains(Pixel(384, 0)))
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(385, 0))).contains(Pixel(385, 0)))
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(480, 0))).contains(Pixel(480, 0)))
    assert(FormationStandard.tieredAnchorPixel(origin, Seq(Pixel(481, 0))).isEmpty)
  }

  test("slot advance is capped at a quarter tile per 24 frames while ASU<=130 and the squad is large (owner order 2026-12-29)") {
    // 15Drag_v_16Drag: slots recede at pack march speed, so hulls
    // never sit on them at contact. The cap slows the apex (and
    // with it the slot carpet) to a defined creep - an order of
    // magnitude under march pace - while we are not clearly ahead
    // (ArmyStrengthUnits <= 130, the slow-approach line) and the
    // medoid's local fight is no measured crush; a crushing eval
    // (>= 7) or a clear army lead marches uncapped. Small squads
    // (duels) never cap: closing speed is their duel.
    // (The anchor/frozen variant measured worse on wide maps -
    // slots at spawn sit outside weapon range of the approaching
    // enemy - and was reverted the same day.)
    assert(FormationStandard.slotAdvanceCappedApplies(armyStrengthUnits = 130.0, medoidCombatEval = 1.0, squadSize = 10))
    assert(FormationStandard.slotAdvanceCappedApplies(armyStrengthUnits = 100.0, medoidCombatEval = 6.9, squadSize = 25))
    assert( ! FormationStandard.slotAdvanceCappedApplies(armyStrengthUnits = 130.1, medoidCombatEval = 1.0, squadSize = 10))
    assert( ! FormationStandard.slotAdvanceCappedApplies(armyStrengthUnits = 100.0, medoidCombatEval = 7.0, squadSize = 10))
    assert( ! FormationStandard.slotAdvanceCappedApplies(armyStrengthUnits = 100.0, medoidCombatEval = 1.0, squadSize = 9))
    assert(FormationStandard.slotAdvanceCapTilesPer24 == 0.25)
    // advance budget accrues with elapsed frames: 24f buys 8px,
    // 240f buys 80px, inside budget the computed apex stands
    assert(FormationStandard.cappedApexAdvance(Pixel(0, 0), Pixel(320, 0), elapsedFrames = 24, capTilesPer24 = 0.25) == Pixel(8, 0))
    assert(FormationStandard.cappedApexAdvance(Pixel(0, 0), Pixel(320, 0), elapsedFrames = 240, capTilesPer24 = 0.25) == Pixel(80, 0))
    assert(FormationStandard.cappedApexAdvance(Pixel(0, 0), Pixel(7, 0), elapsedFrames = 24, capTilesPer24 = 0.25) == Pixel(7, 0))
    assert(FormationStandard.cappedApexAdvance(Pixel(100, 100), Pixel(100, 100), elapsedFrames = 0, capTilesPer24 = 0.25) == Pixel(100, 100))
  }

  test("slot rect overlap: exclusive far edges, floor-divided negatives, early hit") {
    // Rect [0,64)x[0,32) covers tiles (0,0),(1,0) only - a blocked
    // tile at x=2 (past the exclusive edge) does not count.
    assert( ! FormationStandard.rectBlocked(0, 64, 0, 32, (tx, ty) => tx == 2 && ty == 0))
    assert(FormationStandard.rectBlocked(0, 64, 0, 32, (tx, ty) => tx == 1 && ty == 0))
    assert(FormationStandard.rectBlocked(0, 64, 0, 32, (tx, ty) => tx == 0 && ty == 0))
    // single-tile rect in the middle of a tile
    assert(FormationStandard.rectBlocked(40, 48, 40, 48, (tx, ty) => tx == 1 && ty == 1))
    assert( ! FormationStandard.rectBlocked(40, 48, 40, 48, (tx, ty) => tx == 0 && ty == 0))
    // negative coords floor into their true tile (-1), not toward zero
    assert(FormationStandard.rectBlocked(-10, 10, 0, 32, (tx, ty) => tx == -1 && ty == 0))
    // empty rect never blocks
    assert( ! FormationStandard.rectBlocked(64, 64, 0, 32, (_, _) => true))
  }

  test("main-choke destinations clamp out of the four-tile keep-out ring (owner order 2027-01-01)") {
    // BetaStar trace f8023+: a guard zealot at the main choke
    // center (0 tiles) while dragoons held ~5 tiles out - the
    // keep-out clamp projects any destination inside the ring
    // radially out to four tiles on the hull's own side;
    // destinations at/past the ring pass through untouched
    // (transit crossings keep crossing).
    val center = Pixel(1000, 1000)
    val unitWest = Pixel(700, 1000)
    assert(FormationStandard.mainChokeKeepOutTiles == 4.0)
    assert(FormationStandard.mainChokeClamp(Pixel(1000, 1000), unitWest, center) == Pixel(872, 1000))
    assert(FormationStandard.mainChokeClamp(Pixel(1100, 1000), unitWest, center) == Pixel(872, 1000))
    // Far-side destinations pass the plain-move clamp untouched
    // (transits/scours still cross); the attack-conversion line
    // clamp below is what holds chasers at the ring.
    assert(FormationStandard.mainChokeClamp(Pixel(1200, 1000), unitWest, center) == Pixel(1200, 1000))
    assert(FormationStandard.mainChokeLineClamp(Pixel(1200, 1000), unitWest, center) == Pixel(872, 1000))
    assert(FormationStandard.mainChokeLineClamp(Pixel(700, 1000), unitWest, center) == Pixel(700, 1000))
    // Degenerate: hull at the center - the line clamp pulls
    // opposite the destination (west when the foe is east).
    assert(FormationStandard.mainChokeLineClamp(Pixel(1200, 1000), center, center) == Pixel(872, 1000))
    assert(FormationStandard.mainChokeClamp(Pixel(700, 1000), unitWest, center) == Pixel(700, 1000))
    assert(FormationStandard.mainChokeClamp(Pixel(872, 1000), unitWest, center) == Pixel(872, 1000))
    val diag = FormationStandard.mainChokeClamp(Pixel(1050, 1050), unitWest, center)
    assert(math.abs(diag.pixelDistance(center) - 128.0) < 2.0 && diag.x <= 1000)
  }

  test("retreat destinations never land inside 1.1 tiles of a mineral field (owner order 2027-01-01)") {
    // BetaStar trace f11346: a dragoon retreating at the natural
    // rallied onto the mineral line and died there. The clamp
    // projects any destination inside the ring radially out
    // to 1.1 tiles from the mineral center (unit side when the
    // destination sits on the mineral itself).
    val mineral = Pixel(1000, 1000)
    val unitWest = Pixel(700, 1000)
    assert(FormationStandard.retreatMineralKeepOutTiles == 1.1)
    val onMineral = FormationStandard.retreatMineralClamp(mineral, unitWest, mineral)
    assert(math.abs(onMineral.pixelDistance(mineral) - 35.2) < 2.0 && onMineral.x < 1000)
    val inside = FormationStandard.retreatMineralClamp(Pixel(1010, 1000), unitWest, mineral)
    assert(inside.pixelDistance(mineral) >= 34.0 && inside.x > 1000)
    assert(FormationStandard.retreatMineralClamp(Pixel(1200, 1000), unitWest, mineral) == Pixel(1200, 1000))
    assert(FormationStandard.retreatMineralClamp(Pixel(900, 1000), unitWest, mineral) == Pixel(900, 1000))
  }

  test("the apex sits at the exact radius on the anchor-to-pack bearing") {
    assert(FormationStandard.apexPointAtRadius(Pixel(0, 0), Pixel(320, 0), radiusPx = 320.0) == Pixel(320, 0))
    assert(FormationStandard.apexPointAtRadius(Pixel(320, 0), Pixel(0, 0), radiusPx = 320.0) == Pixel(0, 0))
    assert(FormationStandard.apexPointAtRadius(Pixel(0, 320), Pixel(0, 0), radiusPx = 320.0) == Pixel(0, 0))
    val diagonal = FormationStandard.apexPointAtRadius(Pixel(0, 0), Pixel(300, 400), radiusPx = 500.0)
    // fastAtan2 is approximate: allow a few percent of radius
    assert(math.abs(diagonal.pixelDistance(Pixel(0, 0)) - 500.0) < 25.0)
    assert(diagonal.x > 0 && diagonal.y > 0)
  }

  test("baseless opening freeze holds the first computed anchors inside the window (15Drag trace 2027-01-01)") {
    // Dress-check FAIL: live anchors slide stations at march
    // speed, hulls chased the carpet through contact (85px
    // median, 0% inside 16px). The freeze stands the first
    // (apex, face) pair for the opening window only.
    def frz(frame: Int = 100, cachedFrame: Int = 0, alive: Int = 15): Boolean =
      FormationStandard.openingFreezeApplies(frame, cachedFrame, alive)
    assert(FormationStandard.openingFreezeFrames == 240)
    assert(FormationStandard.openingFreezeMinSquad == 8)
    assert(frz())
    assert(frz(frame = 239))
    assert( ! frz(frame = 240))
    assert( ! frz(cachedFrame = -1))
    assert( ! frz(alive = 7))
    assert(frz(alive = 8))
  }

  test("slot dress radius is the far-third hull distance (owner order 2027-01-02)") {
    // 15Drag temp-log diagnosis: the arc radius ran off the
    // enemy anchor minus the apex gap, planting the front slot
    // row ~1 tile in front of the apex - hulls dressed into
    // weapon reach of a closing enemy (0% inside 16px at f150
    // scans, centroid 13t from foe). The dress radius now lies
    // where the army stands: the 67th percentile of hull
    // distances from the pack median, so two thirds of the
    // pack already stand inside the arc when it is laid.
    // Distances in pixels from the origin to 15 hulls at
    // 32px (1t) .. 480px (15t): p67 index = 10 (0-based) of the
    // sorted eleven -- 11t = 352px without the floor.
    val dists = (1 to 15).map(_ * 32.0).toSeq
    assert(FormationStandard.slotDressRadiusPx(dists) == 352.0)
    // Floor: a tight pack still dresses at least 3t out.
    assert(FormationStandard.slotDressRadiusPx(Seq(32.0, 32.0, 32.0)) == 96.0)
    // Empty input reads as the floor.
    assert(FormationStandard.slotDressRadiusPx(Seq.empty) == 96.0)
    // Percentile line constant.
    assert(FormationStandard.slotDressPercentile == 0.67)
  }

  test("apex velocity cap: at most 0.05 tiles per frame, every direction (owner order 2027-01-02)") {
    // 15Drag temp-log diagnosis: the computed apex could jump
    // ~20 tiles between two frame samples (mirror walk, goal
    // switch, carrier shuffle) and the whole slot arc teleported
    // with it - hulls chased stations that had moved a screen
    // away. The apex is now a moving point: at most 0.05 tiles
    // (1.6px) per frame toward the computed position, in ANY
    // direction (the older slot-advance cap only creeped forward
    // under the slow-approach gate and never armed on 15v16).
    // 100px in 1 frame -> 1.6px step; in 25 frames -> 40px.
    val prev = Pixel(0, 0)
    val next = Pixel(100, 0)
    assert(FormationStandard.apexVelocityCapTilesPerFrame == 0.05)
    val step1 = FormationStandard.apexCappedStep(prev, next, elapsedFrames = 1)
    // Pixel grid rounds 1.6px to 1px (int pixels): at most the
    // budget, never more.
    assert(step1.pixelDistance(Pixel(0, 0)) <= 1.6)
    assert(step1.pixelDistance(Pixel(100, 0)) >= 98.4 - 0.6)
    assert(FormationStandard.apexCappedStep(prev, next, elapsedFrames = 25).pixelDistance(Pixel(0, 0)) <= 40.0)
    assert(FormationStandard.apexCappedStep(prev, next, elapsedFrames = 25).pixelDistance(Pixel(0, 0)) >= 39.0)
    // inside budget: stands on the computed point
    assert(FormationStandard.apexCappedStep(prev, Pixel(1, 0), elapsedFrames = 24) == Pixel(1, 0))
    // nonpositive elapsed: no movement budgeted
    assert(FormationStandard.apexCappedStep(prev, next, elapsedFrames = 0) == prev)
    assert(FormationStandard.apexCappedStep(prev, next, elapsedFrames = -5) == prev)
    // already there: stands
    assert(FormationStandard.apexCappedStep(prev, prev, elapsedFrames = 10) == prev)
  }
  test("no foe in reach: the slot pull marches to the pack terminus instead of grinding (owner order 2027-01-02)") {
    // Iron trace f15902-16221: zealots in a wrecked enemy base
    // cycled Push<->Unstick for 300+ frames - slot pull aimed
    // at a station inside rubble (forces sum ~0, moveForcefully
    // shuffles in place), Unstick only stops, Push resumes.
    // With no attackable foe within the no-foe band the hull
    // marches the tile path to the pack terminus instead.
    assert(Micro.Actions.Combat.Decisionmaking.Combat.pushMarchNoFoeTiles == 12.0)
    assert( ! Micro.Actions.Combat.Decisionmaking.Combat.pushMarchApplies(nearestEnemyTiles = 12.0))
    assert( ! Micro.Actions.Combat.Decisionmaking.Combat.pushMarchApplies(nearestEnemyTiles = 0.0))
    assert(Micro.Actions.Combat.Decisionmaking.Combat.pushMarchApplies(nearestEnemyTiles = 12.01))
    assert(Micro.Actions.Combat.Decisionmaking.Combat.pushMarchApplies(nearestEnemyTiles = Double.PositiveInfinity))
  }

  test("apex never moves: the first computed point stands for the whole game (owner order 2027-01-02)") {
    // 15Drag measurement series: every apex-moving mechanism
    // (velocity cap 0.05, then 0.01, march apex) still let the
    // carpet gallop - the owner asks for the extreme: apex
    // does not move AT ALL after its first computation. The
    // pack dresses on a standing carpet; the closing enemy
    // owns contact. Frozen-apex kernel: previous point always
    // wins over computed once one exists.
    val first = Pixel(100, 100)
    assert(FormationStandard.frozenApexStep(previous = None, computed = Pixel(320, 100)) == Pixel(320, 100))
    assert(FormationStandard.frozenApexStep(previous = Some(first), computed = Pixel(320, 100)) == first)
    assert(FormationStandard.frozenApexStep(previous = Some(first), computed = Pixel(100, 100)) == first)
    assert(FormationStandard.frozenApexStep(previous = Some(first), computed = Pixel(0, 0)) == first)
  }

  test("arc slots come from a fixed candidate grid: rebuild jitter cannot re-deal geometry (owner order 2027-01-02)") {
    // Frozen-apex measurement: station jumps persisted
    // (p90 22px/f) with a standing apex - the arc generator's
    // first-fit walk over a per-frame occupancy grid re-deals
    // every slot pixel per rebuild when ONE candidate flips
    // walkable/occupied. Candidates now come from a fixed
    // angular grid off the frozen anchors (row, angle index);
    // occupancy only FILTERS the fixed list - a flipped
    // candidate removes exactly its own slot, never reshuffles
    // the rest.
    assert(FormationStandard.arcGridAngleSteps == 24)
    assert(FormationStandard.arcGridRadiusRows == 6)
    val grid = FormationStandard.arcCandidateGrid(
      face = Pixel(1000, 0), apex = Pixel(0, 0), radiusInitialPx = 480.0)
    assert(grid.size == 24 * 6)
    // every candidate sits at its row radius from face
    assert(grid.forall { case (_, r, _) => math.abs(r - 480.0) < 1.0 || r > 480.0 })
    // a candidate faces the apex bearing within one angular step
    val nearestAngle = grid.map(_._3).map(math.abs).min
    assert(nearestAngle < math.Pi / 22.0)
    // deterministic: same anchors, same grid, bit for bit
    assert(grid == FormationStandard.arcCandidateGrid(Pixel(1000, 0), Pixel(0, 0), 480.0))
  }

  test("acceptance: frozen apex never yields to a moved computation (2027-01-02)") {
    val frozen = Pixel(500, 300)
    assert(FormationStandard.frozenApexStep(previous = Some(frozen), computed = Pixel(0, 0)) == frozen)
    assert(FormationStandard.frozenApexStep(previous = Some(frozen), computed = Pixel(9999, 9999)) == frozen)
    assert(FormationStandard.frozenApexStep(previous = None, computed = Pixel(64, 64)) == Pixel(64, 64))
  }
}
