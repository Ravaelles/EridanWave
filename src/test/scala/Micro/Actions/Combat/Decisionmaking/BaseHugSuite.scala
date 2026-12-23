package Micro.Actions.Combat.Decisionmaking

import org.scalatest.funsuite.AnyFunSuite

class BaseHugSuite extends AnyFunSuite {

  test("hug fires under seven combat units at ASU at or below 110, macro only") {
    assert(BaseHug.maxCombatUnits == 7)
    assert(BaseHug.maxArmyStrengthUnits == 110.0)
    assert(BaseHug.anchorRadiusTiles == 5.0)
    assert(BaseHug.firesAndReleases(combatUnits = 6, armyStrengthUnits = 110.0, macroGame = true) == ((true, false)))
    assert(BaseHug.firesAndReleases(combatUnits = 0, armyStrengthUnits = 0.0, macroGame = true) == ((true, false)))
  }

  test("hug releases at eight combat units or ASU 120, and holds its side inside the band") {
    assert(BaseHug.releaseCombatUnits == 8)
    assert(BaseHug.releaseArmyStrengthUnits == 120.0)
    // seven warriors / ASU in (110, 120): neither edge - the latch keeps its side
    assert(BaseHug.firesAndReleases(combatUnits = 7, armyStrengthUnits = 100.0, macroGame = true) == ((false, false)))
    assert(BaseHug.firesAndReleases(combatUnits = 3, armyStrengthUnits = 110.1, macroGame = true) == ((false, false)))
    assert(BaseHug.firesAndReleases(combatUnits = 6, armyStrengthUnits = 119.0, macroGame = true) == ((false, false)))
    // releases: grown past either line
    assert(BaseHug.firesAndReleases(combatUnits = 8, armyStrengthUnits = 100.0, macroGame = true) == ((false, true)))
    assert(BaseHug.firesAndReleases(combatUnits = 3, armyStrengthUnits = 120.0, macroGame = true) == ((false, true)))
    assert(BaseHug.firesAndReleases(combatUnits = 7, armyStrengthUnits = 120.0, macroGame = true) == ((false, true)))
    // UMS maps never hug (duel maps have no base texture to hold): fires off, releases on
    assert(BaseHug.firesAndReleases(combatUnits = 0, armyStrengthUnits = 0.0, macroGame = false) == ((false, true)))
  }

  test("five tiles from the main-base anchor is the hug boundary, inclusive") {
    assert( ! BaseHug.farFromAnchor(distTiles = 5.0))
    assert( ! BaseHug.farFromAnchor(distTiles = 0.0))
    assert(BaseHug.farFromAnchor(distTiles = 5.1))
    assert(BaseHug.farFromAnchor(distTiles = Double.PositiveInfinity))
  }
}
