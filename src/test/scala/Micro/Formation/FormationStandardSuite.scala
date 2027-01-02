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
    // p67 of the sample is 352px, below the 480px(15t) floor:
    // the floor dominates a spread-out pack, the percentile a
    // wider one (sampled below at 2x spread: p67 = 704px > floor).
    assert(FormationStandard.slotDressRadiusPx(dists) == 480.0)
    assert(FormationStandard.slotDressRadiusPx(dists.map(_ * 2.0)) == 704.0)
    // Floor (owner order 2027-01-02, second pass): fifteen
    // tiles of standoff - a tight pack still dresses with a
    // real buffer from the foe, never on top of him.
    assert(FormationStandard.slotDressRadiusPx(Seq(32.0, 32.0, 32.0)) == 480.0)
    // Empty input reads as the floor.
    assert(FormationStandard.slotDressRadiusPx(Seq.empty) == 480.0)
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
    // Owner order 2027-01-02, second pass: five times slower
    // than the first velocity cap (0.05 -> 0.01 t/f) - slots
    // creep in a smooth glide, never wave-jump forward.
    assert(FormationStandard.apexVelocityCapTilesPerFrame == 0.01)
    val step1 = FormationStandard.apexCappedStep(prev, next, elapsedFrames = 1)
    // Pixel grid rounds 1.6px to 1px (int pixels): at most the
    // budget, never more.
    assert(step1.pixelDistance(Pixel(0, 0)) <= 0.32)
    assert(step1.pixelDistance(Pixel(100, 0)) >= 99.0)
    assert(FormationStandard.apexCappedStep(prev, next, elapsedFrames = 25).pixelDistance(Pixel(0, 0)) <= 8.0)
    assert(FormationStandard.apexCappedStep(prev, next, elapsedFrames = 25).pixelDistance(Pixel(0, 0)) >= 7.0)
    // inside budget: stands on the computed point (4 frames
    // budget 1.28px covers the 1px step)
    assert(FormationStandard.apexCappedStep(prev, Pixel(1, 0), elapsedFrames = 4) == Pixel(1, 0))
    // nonpositive elapsed: no movement budgeted
    assert(FormationStandard.apexCappedStep(prev, next, elapsedFrames = 0) == prev)
    assert(FormationStandard.apexCappedStep(prev, next, elapsedFrames = -5) == prev)
    // already there: stands
    assert(FormationStandard.apexCappedStep(prev, prev, elapsedFrames = 10) == prev)
  }

  test("marching apex: ten tiles ahead of our median toward the foe centroid (owner order 2027-01-02 second pass)") {
    // The anchored branch keyed the apex off the ENEMY anchor,
    // so every enemy shuffle teleported the arc (station jumps
    // p99 145px/f after the velocity cap). The march apex is a
    // point of OUR army: our median pushed marchTiles toward
    // the foe centroid - smooth by construction (the median
    // moves at hull speed, never teleports), the slot carpet
    // glides with the pack.
    assert(FormationStandard.marchApexTiles == 10.0)
    val own = Pixel(0, 0)
    val foe = Pixel(640, 0) // 20 tiles away: march lead is 10
    val apex = FormationStandard.marchApexPoint(own, foe)
    assert(math.abs(apex.pixelDistance(own) - 320.0) < 2.0)
    assert(apex.x > own.x && apex.x < foe.x)
    assert(math.abs(apex.pixelDistance(foe) - 320.0) < 2.0)
    // Foeman exactly behind: the point stays at own (no bearing).
    assert(FormationStandard.marchApexPoint(own, own) == own)
    // Foeman closer than the march distance: point stands at own
    // (never past the foe centroid).
    val near = FormationStandard.marchApexPoint(own, Pixel(32, 0))
    assert(near.pixelDistance(own) <= 32.0)
  }
}
