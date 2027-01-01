package Micro.Actions.Combat.Maneuvering

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class RetreatSuite extends AnyFunSuite {

  test("every retreat label carries Army Strength and Combat Eval (owner order 2027-01-01)") {
    // BetaStar trace f10852+: Fight(Yes/No)/Retreat frames said
    // nothing about WHY - display AS 150% while hulls fled.
    // The label now always names both driving values.
    assert(Retreat.retreatLabel(armyStrength = 141, combatEval = 0.86) == "Retreat/AS:141/CE:0.86")
    assert(Retreat.retreatLabel(armyStrength = 600, combatEval = 1.5) == "Retreat/AS:600/CE:1.50")
    assert(Retreat.retreatLabel(armyStrength = 0, combatEval = 0.0) == "Retreat/AS:0/CE:0.00")
    assert(Retreat.retreatLabel(armyStrength = 374, combatEval = 0.856) == "Retreat/AS:374/CE:0.86")
  }

  test("retreat destinations clamp to fifteen tiles of the choke center") {
    assert(Retreat.retreatChokeRadiusTiles == 15.0)
    val center = Pixel(0, 0)
    // inside the ring: unchanged
    assert(Retreat.clampToChoke(Pixel(100, 0), center) == Pixel(100, 0))
    assert(Retreat.clampToChoke(Pixel(480, 0), center) == Pixel(480, 0))
    assert(Retreat.clampToChoke(center, center) == center)
    // outside: pulled onto the ring along the way to the destination
    assert(Retreat.clampToChoke(Pixel(1000, 0), center) == Pixel(480, 0))
    assert(Retreat.clampToChoke(Pixel(0, -960), center) == Pixel(0, -480))
  }
}
