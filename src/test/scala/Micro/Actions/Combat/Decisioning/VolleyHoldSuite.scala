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
    assert(VolleyHold.isAllowedToVolley(retreating = false, cooldownLeft = 0, designatedInRange = true, oneTouchVeto = false))
  }

  test("either veto alone forbids the volley") {
    // Owner order (rule 11): one-touch forbids the loaded designated
    // volley whatever the other flags say. Retreating and cooling keep
    // today's gates below. (A scratched-vs-slowlot veto was A/B-tested
    // here and reverted: withholding loaded volleys stretched kills
    // +~270f at flat hits - the record lives in the queue, not the tree.)
    assert( ! VolleyHold.isAllowedToVolley(retreating = false, cooldownLeft = 0, designatedInRange = true, oneTouchVeto = true))
    assert( ! VolleyHold.isAllowedToVolley(retreating = true, cooldownLeft = 0, designatedInRange = true, oneTouchVeto = false))
    assert( ! VolleyHold.isAllowedToVolley(retreating = false, cooldownLeft = 5, designatedInRange = true, oneTouchVeto = false))
    assert( ! VolleyHold.isAllowedToVolley(retreating = false, cooldownLeft = 0, designatedInRange = false, oneTouchVeto = false))
  }
}
