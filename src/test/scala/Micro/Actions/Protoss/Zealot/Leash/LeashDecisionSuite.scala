package Micro.Actions.Protoss.Zealot.Leash

import Mathematics.Points.Pixel
import Micro.Actions.Protoss.Zealot.ZealotLeash
import org.scalatest.funsuite.AnyFunSuite

class LeashDecisionSuite extends AnyFunSuite {

  private def base: LeashSituation = LeashSituation(
    isZealot = true,
    canMove = true,
    isScout = false,
    yolo = false,
    suicide = false,
    retreatHeld = false,
    hasOwnHittable = false,
    tankHugHold = false,
    staticVetoed = false,
    anchor = Some(Pixel(100, 0)),
    anchorTiles = 3.0,
    vsProtoss = true,
    meleeToGunsTiles = Double.PositiveInfinity,
    walkdownFoe = None,
    structureToGunsTiles = Double.PositiveInfinity,
    structureFoe = None,
    screenFoe = None,
    avgDragoonGapTiles = 4.0,
    pressDragoons = false,
    ownPixel = Pixel(0, 0))

  test("melee on the guns breaks the screen and gets walked down") {
    // Owner order (ZDZD grind): enemy melee inside the trigger band of
    // a dragoon - attack instead of holding while the pack's guns are
    // already in range. First answer wins over screen and leash.
    val f = base.copy(
      meleeToGunsTiles = 2.0,
      walkdownFoe = Some(Pixel(50, 0)),
      screenFoe = Some(Pixel(0, 200)))
    assert(LeashDecision.decide(f, latched = true) == LeashWalkdown(Pixel(50, 0)))
  }

  test("buildings near the guns get chewed instead of screened past") {
    val f = base.copy(
      structureToGunsTiles = 6.0,
      structureFoe = Some(Pixel(60, 0)),
      screenFoe = Some(Pixel(0, 200)))
    assert(LeashDecision.decide(f, latched = true) == LeashWalkdown(Pixel(60, 0)))
  }

  test("no melee on the guns holds the line a tile ahead of them") {
    // The screen owns the frame: hold at the dragoons' average gap
    // minus one tile, on our own ray - ahead hulls fall back through
    // it instead of posing, trailing hulls advance to it. Only glued
    // blades screen: past a tile and a half the blade stands down and
    // rejoins instead of screening from afar.
    val f = base.copy(anchorTiles = 1.0, screenFoe = Some(Pixel(0, 200)))
    assert(LeashDecision.decide(f, latched = false) == LeashScreen(Pixel(0, 104)))
  }

  test("a blade off its guns stands down instead of screening from afar") {
    assert(LeashDecision.decide(base.copy(screenFoe = Some(Pixel(0, 200))), latched = false) == LeashStandDown)
    assert(LeashDecision.decide(base.copy(anchorTiles = 1.5, screenFoe = Some(Pixel(0, 200))), latched = false) == LeashScreen(Pixel(0, 104)))
    assert(ZealotLeash.screenAnchorTiles == 1.5)
    assert(ZealotLeash.holdsScreenAnchor(1.5))
    assert( ! ZealotLeash.holdsScreenAnchor(1.6))
  }

  test("pressing blades join the dragoon duel instead of screening home") {
    // Owner order: in a PvP dragoon duel the blades press with the
    // guns instead of holding the screen - a screening blade donates
    // the grind while the pack fights shorthanded. Walkdowns keep
    // theirs; the screen and the latched walk home stand down.
    val screen = base.copy(anchorTiles = 1.0, screenFoe = Some(Pixel(0, 200)), pressDragoons = true)
    assert(LeashDecision.decide(screen, latched = false) == LeashStandDown)
    assert(LeashDecision.decide(screen, latched = true) == LeashStandDown)
    assert(LeashDecision.decide(base.copy(pressDragoons = true), latched = true) == LeashStandDown)
  }

  test("a latched hull walks home only with nothing to fight or screen") {
    assert(LeashDecision.decide(base, latched = true) == LeashHome(Pixel(100, 0)))
    assert(LeashDecision.decide(base, latched = false) == LeashStandDown)
  }

  test("engaged, vetoed and non-zealot hulls stand down") {
    assert(LeashDecision.decide(base.copy(isZealot = false), latched = false) == LeashStandDown)
    assert(LeashDecision.decide(base.copy(hasOwnHittable = true), latched = false) == LeashStandDown)
    assert(LeashDecision.decide(base.copy(retreatHeld = true), latched = false) == LeashStandDown)
    assert(LeashDecision.decide(base.copy(staticVetoed = true), latched = false) == LeashStandDown)
    assert(LeashDecision.decide(base.copy(vsProtoss = false), latched = false) == LeashStandDown)
  }

  test("no dragoon inside ten tiles means no leash at all") {
    // Owner order: the leash guards the zealot's own guns, never a
    // march across the map - past ten tiles every verdict stands down
    // and the hull rejoins through the pack instead.
    val far = base.copy(anchorTiles = 10.1)
    assert(LeashDecision.decide(far.copy(
      meleeToGunsTiles = 2.0,
      walkdownFoe = Some(Pixel(50, 0)),
      screenFoe = Some(Pixel(0, 200))), latched = true) == LeashStandDown)
    assert(LeashDecision.decide(far.copy(screenFoe = Some(Pixel(0, 200))), latched = false) == LeashStandDown)
    assert(LeashDecision.decide(far, latched = true) == LeashStandDown)
    val edge = base.copy(anchorTiles = 10.0, screenFoe = Some(Pixel(0, 200)))
    assert(LeashDecision.decide(edge, latched = false) == LeashStandDown)
  }
}
