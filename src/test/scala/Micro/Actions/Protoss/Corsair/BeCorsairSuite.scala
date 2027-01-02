package Micro.Actions.Protoss.Corsair

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class BeCorsairSuite extends AnyFunSuite {

  test("re-hunt spacing: the next overlord must stand twelve tiles from the fled position (owner order 2026-12-29)") {
    // Trace f9165-9317: CorsairFlee <-> Fight/Cast/BeFlier looped
    // on the same gun-covered overlord - each latch release
    // re-picked it and fled again. The pick now prefers prey at
    // least this far from the remembered flee position.
    assert(BeCorsair.rehuntMinTiles == 12.0)
    assert(BeCorsair.rehuntFarEnough(12.0))
    assert(BeCorsair.rehuntFarEnough(20.0))
    assert( ! BeCorsair.rehuntFarEnough(11.9))
    assert( ! BeCorsair.rehuntFarEnough(0.0))
  }

  test("flee trigger is the gun reach plus the wound margin, latched until clear") {
    // Owner order 2026-12-25, widened 2026-12-27: flee from enemy
    // ground units much earlier - at their reach plus a full two
    // tiles plus shieldPercentBonus(0, 6) - instead of the old
    // range-blind 3t-fresh turn line that let a fresh Corsair
    // skate inside hydralisk reach before turning.
    assert(BeCorsair.fleeTriggerTiles(worstThreatRangeTiles = 4.0, shieldMarginTiles = 0.0) == 6.0)
    assert(BeCorsair.fleeTriggerTiles(worstThreatRangeTiles = 4.0, shieldMarginTiles = 6.0) == 12.0)
    assert(BeCorsair.fleeTriggerTiles(worstThreatRangeTiles = 7.0, shieldMarginTiles = 2.5) == 11.5)
    assert(BeCorsair.fleeBaseTiles == 2.0)
    assert(BeCorsair.fleeApplies(nearestThreatTiles = 4.0, triggerTiles = 4.0))
    assert( ! BeCorsair.fleeApplies(nearestThreatTiles = 4.1, triggerTiles = 4.0))
    assert(BeCorsair.fleeApplies(nearestThreatTiles = 13.9, triggerTiles = 14.0))
    // Latch: enters at the trigger, holds inside the band, releases
    // two tiles past it; a fresh hull past the trigger never flees.
    BeCorsair.reset()
    assert(BeCorsair.fleeLatched(unitId = 771, nearestThreatTiles = 4.0, triggerTiles = 4.0))
    assert(BeCorsair.fleeLatched(unitId = 771, nearestThreatTiles = 5.9, triggerTiles = 4.0))
    assert( ! BeCorsair.fleeLatched(unitId = 771, nearestThreatTiles = 6.1, triggerTiles = 4.0))
    assert( ! BeCorsair.fleeLatched(unitId = 771, nearestThreatTiles = 5.0, triggerTiles = 4.0))
    assert( ! BeCorsair.fleeLatched(unitId = 772, nearestThreatTiles = 5.0, triggerTiles = 4.0))
    BeCorsair.reset()
  }

  test("flee focus is the centroid of the three nearest threats inside ten tiles") {
    val own = Pixel(0, 0)
    val foes = Seq(Pixel(320, 0), Pixel(0, 320), Pixel(-320, 0), Pixel(0, -320), Pixel(3200, 0))
    // four equidistant threats: the first three by distance (stable order) centroid
    assert(BeCorsair.fleeFocus(own, foes).contains(Pixel(0, 106)))
    // nothing inside ten tiles: no flee focus
    assert(BeCorsair.fleeFocus(own, Seq(Pixel(3200, 0))).isEmpty)
    assert(BeCorsair.fleeFocus(own, Seq.empty).isEmpty)
  }

  test("the flee orbit exits on the ring and slides toward the goal side (owner order 2026-12-28)") {
    // DT tangent kernel re-centered on the threat focus: own at
    // angle 0 (east of the guns), goal due north past them - the
    // destination must sit on the exit ring (current distance +
    // margin) rotated toward the goal by at most one slide step,
    // gaining angle instead of running radially back in.
    val own = Pixel(352, 0)
    val focus = Pixel(0, 0)
    val goal = Pixel(0, -1000)
    val dest = BeCorsair.orbitDest(own, focus, goal)
    assert(BeCorsair.fleeOrbitMarginPx == 320.0)
    val ringDist = math.hypot(dest.x - focus.x, dest.y - focus.y)
    assert(math.abs(ringDist - (own.pixelDistance(focus) + BeCorsair.fleeOrbitMarginPx)) < 2.0, s"orbit dest left the exit ring: $ringDist")
    val baseAngle = math.atan2(own.y - focus.y, own.x - focus.x)
    val destAngle = math.atan2(dest.y - focus.y, dest.x - focus.x)
    var delta = destAngle - baseAngle
    while (delta > math.Pi) delta -= 2.0 * math.Pi
    while (delta < -math.Pi) delta += 2.0 * math.Pi
    assert(delta < 0, s"orbit must slide toward the north goal side, delta=$delta")
    assert(math.abs(delta) <= Micro.Actions.Protoss.DarkTemplar.DTAvoidCannon.tangentStepRadians + 1e-9)
    // goal on the own ray: no slide, pure radial exit
    val radial = BeCorsair.orbitDest(own, focus, Pixel(2000, 0))
    assert(radial.y == 0 && radial.x > own.x)
    // goal standing on the focus itself: no bearing to orbit
    // toward - pure radial exit point, never the kernel's atan2(0,0)
    assert(BeCorsair.orbitDest(own, focus, focus) == Pixel(own.x + 320, 0))
  }

  test("the overlord dance holds standoff only on long cooldown under spore cover") {
    assert(BeCorsair.danceCooldown == 11)
    // cooling long enough, far enough out, covered by a spore: dance
    assert(BeCorsair.shouldDance(cooldownLeft = 11, distTiles = 5.0, wound01 = 0.0, sporeCover = true))
    assert(BeCorsair.shouldDance(cooldownLeft = 30, distTiles = 4.0, wound01 = 0.5, sporeCover = true))
    // shot nearly ready: go kill instead of holding
    assert( ! BeCorsair.shouldDance(cooldownLeft = 10, distTiles = 5.0, wound01 = 0.0, sporeCover = true))
    // inside the dance ring: close, do not hold
    assert( ! BeCorsair.shouldDance(cooldownLeft = 30, distTiles = 2.9, wound01 = 0.0, sporeCover = true))
    // no spore cover: nothing to hold against, hunt runs it down
    assert( ! BeCorsair.shouldDance(cooldownLeft = 30, distTiles = 5.0, wound01 = 0.0, sporeCover = false))
  }

  test("a duel is on while cooling or within three seconds of the last shot") {
    assert(BeCorsair.dueling(cooldownLeft = 5, framesSinceAttack = 1000))
    assert(BeCorsair.dueling(cooldownLeft = 0, framesSinceAttack = 72))
    assert( ! BeCorsair.dueling(cooldownLeft = 0, framesSinceAttack = 73))
  }

  test("corsair spread keeps wings five tiles apart") {
    assert(BeCorsair.spreadMinTiles == 5.0)
  }

  test("relocate base pick is stable per unit: the same enemy base every frame, never a random walk") {
    val bases = Seq(Pixel(2000, 0), Pixel(600, 800), Pixel(900, 300))
    // id 1 -> index 1 of three; the pick does not depend on the frame (no bucket re-roll)
    assert(BeCorsair.relocateBaseIndex(unitId = 1, baseCount = 3) == 1)
    assert(BeCorsair.relocateDest(1, bases).contains(Pixel(600, 800)))
    // different hulls spread over the bases; every pick stays in range
    val picks = (0 until 12).map(id => BeCorsair.relocateDest(id, bases))
    assert(picks.forall(_.isDefined))
    assert(picks.distinct.size > 1)
    // no known enemy base: no relocation destination (squad machinery owns the hull)
    assert(BeCorsair.relocateDest(7, Seq.empty).isEmpty)
    assert(BeCorsair.relocateBaseIndex(unitId = 7, baseCount = 0) == -1)
  }

  test("anti-stall watchdog: two still frames with nothing to do breaks for the enemy base") {
    // Owner order 2026-12-24 (live incident): corsairs killed their
    // overlord, then idled through Engage/Approach flicker with no
    // movement (trace f10221-10264). Two frames without a pixel
    // change - while nothing is hunted, nothing is in range, the hull
    // is not sheltering under AceChill, and squad intent points
    // enemy-ward - the watchdog flies the hull to its picked enemy
    // base. A home guard hull holding its slot is dressed, not
    // stalled: the terminus read keeps it out.
    assert(BeCorsair.stallFramesRequired == 3)
    assert(BeCorsair.stallApplies(stillFrames = 3))
    assert( ! BeCorsair.stallApplies(stillFrames = 2))
    // Forced relocate (owner order 2026-12-30, repeated request
    // after GAME_907637C9 unit 202 parked ~10000 frames and a
    // later corsair sat at the enemy base until an Overlord
    // happened to spawn): three frames without moving is the
    // whole gate - no chilled/ordered/in-range exemptions (the
    // review-commit exemptions re-parked the fleet: workers in
    // range at the enemy base exempted the hold forever). Only
    // the dance hold is exempt: deliberate standoff work.
    assert(BeCorsair.forcedRelocateApplies(stillFrames = 3, dancingNow = false, orderedFlyingPrey = false))
    assert(BeCorsair.forcedRelocateApplies(stillFrames = 500, dancingNow = false, orderedFlyingPrey = false))
    assert( ! BeCorsair.forcedRelocateApplies(stillFrames = 2, dancingNow = false, orderedFlyingPrey = false))
    assert( ! BeCorsair.forcedRelocateApplies(stillFrames = 0, dancingNow = false, orderedFlyingPrey = false))
    assert( ! BeCorsair.forcedRelocateApplies(stillFrames = 500, dancingNow = true, orderedFlyingPrey = false))
    // Ordered flying prey (review fix): a stationary duel the
    // hunt itself ordered is live work, never yanked.
    assert( ! BeCorsair.forcedRelocateApplies(stillFrames = 500, dancingNow = false, orderedFlyingPrey = true))
  }

  test("forced relocate picks a far base by rotation, never the base we already sit on (owner order 2026-12-30)") {
    // The parked-at-enemy-base loop: the stable per-hull pick
    // was the base the corsair already stood on (within the
    // old 2-tile far-enough gate), so no destination survived
    // to move it. Forced picks rotate per episode among bases
    // at least ten tiles away; all-near picks nothing (roam owns it).
    val here = Mathematics.Points.Pixel(0, 0)
    val nearBase = Mathematics.Points.Pixel(320, 0)
    val farBase = Mathematics.Points.Pixel(640, 0)
    val farBase2 = Mathematics.Points.Pixel(1280, 0)
    val candidates = Seq((here, 0.0), (nearBase, 10.0), (farBase, 20.0), (farBase2, 40.0))
    assert(BeCorsair.forcedRelocateMinTiles == 10.0)
    assert(BeCorsair.forcedRelocatePick(candidates, preferredIndex = 0).contains(nearBase))
    assert(BeCorsair.forcedRelocatePick(candidates, preferredIndex = 1).contains(farBase))
    assert(BeCorsair.forcedRelocatePick(candidates, preferredIndex = 2).contains(farBase2))
    assert(BeCorsair.forcedRelocatePick(candidates, preferredIndex = 3).contains(nearBase))
    assert(BeCorsair.forcedRelocatePick(candidates, preferredIndex = 6).contains(nearBase))
    assert(BeCorsair.forcedRelocatePick(candidates, preferredIndex = 7).contains(farBase))
    // exactly ten tiles counts as far enough
    assert(BeCorsair.forcedRelocatePick(Seq((nearBase, 10.0)), preferredIndex = 0).contains(nearBase))
    // nothing far enough: the farthest base INSIDE the pool wins
    // (owner order 2026-12-31: relocation may only ever change
    // direction among the enemy-main cluster, never roam home)
    assert(BeCorsair.forcedRelocatePick(Seq((here, 0.0), (nearBase, 9.0)), preferredIndex = 0).contains(nearBase))
    assert(BeCorsair.forcedRelocatePick(Seq((here, 0.0)), preferredIndex = 0).isEmpty)
    assert(BeCorsair.forcedRelocatePick(Seq.empty, preferredIndex = 0).isEmpty)
  }

  test("relocation pools only the enemy main and its four nearest bases (owner order 2026-12-31)") {
    // The corsair was sampled-roaming the whole map and kept
    // turning back toward our own main. The pool is five bases:
    // the enemy main plus the four nearest bases to it by
    // ground distance. Nothing else is ever a relocate target.
    val main = Mathematics.Points.Pixel(0, 0)
    def px(x: Int): Mathematics.Points.Pixel = Mathematics.Points.Pixel(x, 0)
    val others = Seq((px(500), 50.0), (px(100), 10.0), (px(400), 40.0), (px(200), 20.0), (px(300), 30.0), (px(50), 5.0))
    assert(BeCorsair.relocateNearbyBaseCount == 4)
    assert(BeCorsair.relocateBasePool(main, others) == Seq(main, px(50), px(100), px(200), px(300)))
    assert(BeCorsair.relocateBasePool(main, Seq.empty) == Seq(main))
  }

  test("spore clearance: overlords hugged by a spore colony are covered ground") {
    assert(BeCorsair.sporeClearTiles == 4.0)
    assert(BeCorsair.sporeClear(distToNearestSporeTiles = 4.0))
    assert(BeCorsair.sporeClear(distToNearestSporeTiles = 40.0))
    assert( ! BeCorsair.sporeClear(distToNearestSporeTiles = 3.9))
  }

  test("overlords covered by ground AA are not hunted (owner order 2027-01-02)") {
    // Steamhammer trace f11168-11711: corsair dueled an
    // overlord while hydralisks shot it down (ChargeHold on
    // the overlord, WalkToTerminus back through the guns) -
    // the hunt only filtered spore colonies, never ground AA.
    // A hunted overlord must also stand clear of enemy ground
    // anti-air (hydralisks) by the cover board.
    assert(BeCorsair.hydraCoverTiles == 12.0)
    assert(BeCorsair.hydraClear(nearestGroundAATiles = 12.0))
    assert(BeCorsair.hydraClear(nearestGroundAATiles = 20.0))
    assert( ! BeCorsair.hydraClear(nearestGroundAATiles = 11.9))
    assert( ! BeCorsair.hydraClear(nearestGroundAATiles = 0.0))
    assert(BeCorsair.hydraClear(nearestGroundAATiles = Double.PositiveInfinity))
  }
}
