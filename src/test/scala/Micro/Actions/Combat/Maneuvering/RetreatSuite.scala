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

  test("retreat destinations never land inside 1.1 tiles of a mineral field (owner order 2027-01-01)") {
    // BetaStar trace f11346: a dragoon retreating at the natural
    // rallied onto the mineral line and died there. The clamp
    // projects any destination inside the ring radially out
    // to 1.1 tiles from the mineral center (unit side when the
    // destination sits on the mineral itself).
    val mineral = Pixel(1000, 1000)
    val unitWest = Pixel(700, 1000)
    assert(Retreat.retreatMineralKeepOutTiles == 1.1)
    val onMineral = Retreat.retreatMineralClamp(mineral, unitWest, mineral)
    assert(math.abs(onMineral.pixelDistance(mineral) - 35.2) < 2.0 && onMineral.x < 1000)
    val inside = Retreat.retreatMineralClamp(Pixel(1010, 1000), unitWest, mineral)
    assert(inside.pixelDistance(mineral) >= 34.0 && inside.x > 1000)
    assert(Retreat.retreatMineralClamp(Pixel(1200, 1000), unitWest, mineral) == Pixel(1200, 1000))
    assert(Retreat.retreatMineralClamp(Pixel(900, 1000), unitWest, mineral) == Pixel(900, 1000))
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
