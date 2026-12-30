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
    assert(BeCorsair.stallFramesRequired == 2)
    assert(BeCorsair.nextStillFrames(previousStillFrames = 0, moved = false) == 1)
    assert(BeCorsair.nextStillFrames(previousStillFrames = 1, moved = false) == 2)
    assert(BeCorsair.nextStillFrames(previousStillFrames = 7, moved = true) == 0)
    assert(BeCorsair.stallApplies(stillFrames = 2))
    assert( ! BeCorsair.stallApplies(stillFrames = 1))
    // Forced relocate (owner order 2026-12-30, GAME_907637C9
    // unit 202 parked in Follow/Spread at the natural for
    // ~10000 frames): the old hunt-gate/metro gates are GONE -
    // standing still two frames is the violation. Exemptions are
    // deliberate work only: the dance hold, AceChill shelter, an
    // ordered target, and targets in range (a stationary attack
    // does not move the hull).
    assert(BeCorsair.forcedRelocateApplies(stillFrames = 2, dancingNow = false))
    assert(BeCorsair.forcedRelocateApplies(stillFrames = 500, dancingNow = false))
    assert( ! BeCorsair.forcedRelocateApplies(stillFrames = 1, dancingNow = false))
    assert( ! BeCorsair.forcedRelocateApplies(stillFrames = 0, dancingNow = false))
    assert( ! BeCorsair.forcedRelocateApplies(stillFrames = 500, dancingNow = true))
    assert( ! BeCorsair.forcedRelocateApplies(stillFrames = 500, dancingNow = false, chilled = true))
    assert( ! BeCorsair.forcedRelocateApplies(stillFrames = 500, dancingNow = false, hasOrderedTarget = true))
    assert( ! BeCorsair.forcedRelocateApplies(stillFrames = 500, dancingNow = false, targetsInRangeEmpty = false))
  }

  test("a stalled corsair hunts real prey first and only relocates when the sky is empty") {
    // Owner order 2026-12-24: the bare relocation flight was only an
    // example of breaking idle - at idle the corsair executes the
    // full hunt behavior (pick prey like the squad hunt legs do,
    // fly it down); searching toward the picked enemy base is the
    // fallback when no prey is known anywhere.
    val prey = Some(Mathematics.Points.Pixel(300, 300))
    val base = Some(Mathematics.Points.Pixel(600, 800))
    assert(BeCorsair.stallDestination(preyPixel = prey, relocatePixel = base) == prey)
    assert(BeCorsair.stallDestination(preyPixel = None, relocatePixel = base) == base)
    assert(BeCorsair.stallDestination(preyPixel = prey, relocatePixel = None) == prey)
    assert(BeCorsair.stallDestination(preyPixel = None, relocatePixel = None).isEmpty)
    // Review fix: parked AT the destination is arrived, not stalled -
    // the leg must not refire its hunt scan + move-to-self forever.
    assert(BeCorsair.stallDestinationMinTiles == 2.0)
    assert( ! BeCorsair.stallDestinationFarEnough(0.0))
    assert( ! BeCorsair.stallDestinationFarEnough(2.0))
    assert(BeCorsair.stallDestinationFarEnough(2.01))
    assert(BeCorsair.stallDestinationFarEnough(40.0))
  }

  test("spore clearance: overlords hugged by a spore colony are covered ground") {
    assert(BeCorsair.sporeClearTiles == 4.0)
    assert(BeCorsair.sporeClear(distToNearestSporeTiles = 4.0))
    assert(BeCorsair.sporeClear(distToNearestSporeTiles = 40.0))
    assert( ! BeCorsair.sporeClear(distToNearestSporeTiles = 3.9))
  }
}
