package Micro.Actions.Combat.Decisioning

import org.scalatest.funsuite.AnyFunSuite
import Micro.Actions.Combat.Decisioning.Combat.Shared.{VolleyHold}

class VolleyHoldSuite extends AnyFunSuite {

  test("loaded hittable volleys own the frame") {
    assert(VolleyHold.shouldVolley(retreating = false, cooldownLeft = 0, hasHittable = true))
    assert(VolleyHold.shouldVolley(retreating = false, cooldownLeft = -3, hasHittable = true))
  }

  test("cooling guns, empty reach and retreating hulls never hold the volley") {
    assert( ! VolleyHold.shouldVolley(retreating = false, cooldownLeft = 5, hasHittable = true))
    assert( ! VolleyHold.shouldVolley(retreating = false, cooldownLeft = 0, hasHittable = false))
    assert( ! VolleyHold.shouldVolley(retreating = true, cooldownLeft = 0, hasHittable = true))
  }

  test("volleys plant only truly in range, past the epsilon") {
    assert(VolleyHold.geometricallyInRange(distPixels = 100.0, rangePixels = 128.0))
    assert( ! VolleyHold.geometricallyInRange(distPixels = 127.0, rangePixels = 128.0))
    assert( ! VolleyHold.geometricallyInRange(distPixels = 128.0, rangePixels = 128.0))
    assert( ! VolleyHold.geometricallyInRange(distPixels = 200.0, rangePixels = 128.0))
  }

  test("slow volleys wait past two tiles and fire inside one and a half") {
    // Owner order (1Drag_v_1Zeal volley timing): a slow blade beyond
    // arm's reach earns the wait - firing the instant the gun loads
    // lets it close during our cooldown and swing for free. The band
    // is latched (rule 10): engage past 2.0, release inside 1.5, hold
    // the side between so the three readers never flap on the edge.
    assert(VolleyHold.lateVolleyEngageTiles == 2.0)
    assert(VolleyHold.lateVolleyReleaseTiles == 1.5)
    assert(VolleyHold.nextLateVolleyHold(held = false, gapTiles = 2.1, slowBlade = true))
    assert(VolleyHold.nextLateVolleyHold(held = true, gapTiles = 2.1, slowBlade = true))
    assert( ! VolleyHold.nextLateVolleyHold(held = false, gapTiles = 1.4, slowBlade = true))
    assert( ! VolleyHold.nextLateVolleyHold(held = true, gapTiles = 1.4, slowBlade = true))
    assert(VolleyHold.nextLateVolleyHold(held = true, gapTiles = 1.7, slowBlade = true))
    assert( ! VolleyHold.nextLateVolleyHold(held = false, gapTiles = 1.7, slowBlade = true))
    assert( ! VolleyHold.nextLateVolleyHold(held = false, gapTiles = 5.0, slowBlade = false))
    assert( ! VolleyHold.nextLateVolleyHold(held = true, gapTiles = 5.0, slowBlade = false))
    assert( ! VolleyHold.nextLateVolleyHold(held = true, gapTiles = 1.0, slowBlade = false))
  }

  test("a loaded hittable volley is allowed when no veto owns it") {
    assert(VolleyHold.isAllowedToVolley(retreating = false, cooldownLeft = 0, designatedInRange = true, oneTouchVeto = false, marginHold = false))
  }

  test("a blown slowlot margin forbids the volley like one-touch does") {
    // Owner order (1Drag_v_1Zeal, PurpleWave port): a blown margin
    // means the nearest slow blade walks inside the HP-scaled required
    // - firing point-blank donates a swing, so the kite owns the frame
    // until the blade is past the release, exactly like a dying hull.
    assert( ! VolleyHold.isAllowedToVolley(retreating = false, cooldownLeft = 0, designatedInRange = true, oneTouchVeto = false, marginHold = true))
    assert(VolleyHold.isAllowedToVolley(retreating = false, cooldownLeft = -3, designatedInRange = true, oneTouchVeto = false, marginHold = false))
  }

  test("either veto alone forbids the volley") {
    // Owner order (rule 11): one-touch and a blown slowlot margin are
    // the only two reasons a loaded designated volley never leaves -
    // each alone forbids, whatever the other says. Retreating and
    // cooling keep today's gates below.
    assert( ! VolleyHold.isAllowedToVolley(retreating = false, cooldownLeft = 0, designatedInRange = true, oneTouchVeto = true, marginHold = false))
    assert( ! VolleyHold.isAllowedToVolley(retreating = false, cooldownLeft = 0, designatedInRange = true, oneTouchVeto = false, marginHold = true))
    assert( ! VolleyHold.isAllowedToVolley(retreating = true, cooldownLeft = 0, designatedInRange = true, oneTouchVeto = false, marginHold = false))
    assert( ! VolleyHold.isAllowedToVolley(retreating = false, cooldownLeft = 5, designatedInRange = true, oneTouchVeto = false, marginHold = false))
    assert( ! VolleyHold.isAllowedToVolley(retreating = false, cooldownLeft = 0, designatedInRange = false, oneTouchVeto = false, marginHold = false))
    // The crowd veto binds like the margin: a surrounded hull never
    // plants into the pack, loaded or not.
    assert( ! VolleyHold.isAllowedToVolley(retreating = false, cooldownLeft = 0, designatedInRange = true, oneTouchVeto = false, marginHold = false, crowdedHold = true))
    assert(VolleyHold.isAllowedToVolley(retreating = false, cooldownLeft = 0, designatedInRange = true, oneTouchVeto = false, marginHold = false, crowdedHold = false))
  }

  test("a loaded gun half a tile out forces the shot, coherence and dodges excepted") {
    // Owner order (16Drag vanguard): a loaded gun half a tile past its
    // victim owns the frame outright - one step finishes the firing
    // solution, so no leash, sleep or close-in walk may spend it. A
    // rallying lone vanguard still rallies (pack coherence kept), and
    // dodges keep their interrupt.
    assert(VolleyHold.pointBlankTiles == 0.5)
    assert(VolleyHold.forcesPointBlankShot(beyondTiles = 0.5, cooldownLeft = 0, hasLiveTarget = true, outlierYield = false, dodging = false))
    assert(VolleyHold.forcesPointBlankShot(beyondTiles = 0.0, cooldownLeft = 0, hasLiveTarget = true, outlierYield = false, dodging = false))
    assert(VolleyHold.forcesPointBlankShot(beyondTiles = -1.0, cooldownLeft = 0, hasLiveTarget = true, outlierYield = false, dodging = false))
    assert( ! VolleyHold.forcesPointBlankShot(beyondTiles = 0.51, cooldownLeft = 0, hasLiveTarget = true, outlierYield = false, dodging = false))
    assert( ! VolleyHold.forcesPointBlankShot(beyondTiles = 0.5, cooldownLeft = 5, hasLiveTarget = true, outlierYield = false, dodging = false))
    assert( ! VolleyHold.forcesPointBlankShot(beyondTiles = 0.5, cooldownLeft = 0, hasLiveTarget = false, outlierYield = false, dodging = false))
    assert( ! VolleyHold.forcesPointBlankShot(beyondTiles = 0.5, cooldownLeft = 0, hasLiveTarget = true, outlierYield = true, dodging = false))
    assert( ! VolleyHold.forcesPointBlankShot(beyondTiles = 0.5, cooldownLeft = 0, hasLiveTarget = true, outlierYield = false, dodging = true))
  }
}