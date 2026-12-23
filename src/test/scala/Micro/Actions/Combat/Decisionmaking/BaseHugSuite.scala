package Micro.Actions.Combat.Decisionmaking

import org.scalatest.funsuite.AnyFunSuite

class BaseHugSuite extends AnyFunSuite {

  test("hug engages under seven combat units at ASU at or below 110, macro only") {
    assert(BaseHug.maxCombatUnits == 7)
    assert(BaseHug.maxArmyStrengthUnits == 110.0)
    assert(BaseHug.anchorRadiusTiles == 5.0)
    assert(BaseHug.applies(combatUnits = 6, armyStrengthUnits = 110.0, macroGame = true))
    assert(BaseHug.applies(combatUnits = 0, armyStrengthUnits = 0.0, macroGame = true))
    // seven combat units: the army can hold forward posts again
    assert( ! BaseHug.applies(combatUnits = 7, armyStrengthUnits = 100.0, macroGame = true))
    // stronger than the hug line: no hug
    assert( ! BaseHug.applies(combatUnits = 3, armyStrengthUnits = 110.1, macroGame = true))
    // UMS maps never hug (duel maps have no base texture to hold)
    assert( ! BaseHug.applies(combatUnits = 0, armyStrengthUnits = 0.0, macroGame = false))
  }

  test("five tiles from the main-base anchor is the hug boundary, inclusive") {
    assert( ! BaseHug.farFromAnchor(distTiles = 5.0))
    assert( ! BaseHug.farFromAnchor(distTiles = 0.0))
    assert(BaseHug.farFromAnchor(distTiles = 5.1))
    assert(BaseHug.farFromAnchor(distTiles = Double.PositiveInfinity))
  }
}
