package Micro.Actions.Combat.Decisionmaking

import org.scalatest.funsuite.AnyFunSuite

class BaseHugSuite extends AnyFunSuite {

  test("hug fires under seven combat units at ASU at or below 110, macro only") {
    assert(BaseHug.maxCombatUnits == 7)
    assert(BaseHug.maxArmyStrengthUnits == 110.0)
    assert(BaseHug.anchorRadiusTiles == 5.0)
    assert(BaseHug.firesAndReleases(combatUnits = 6, armyStrengthUnits = 110.0, macroGame = true, armyStrengthUnitsPvZ = 110.0) == ((true, false)))
    assert(BaseHug.firesAndReleases(combatUnits = 0, armyStrengthUnits = 0.0, macroGame = true, armyStrengthUnitsPvZ = 0.0) == ((true, false)))
  }

  test("hug releases at eight combat units or ASU 120, and holds its side inside the band") {
    assert(BaseHug.releaseCombatUnits == 8)
    assert(BaseHug.releaseArmyStrengthUnits == 120.0)
    // seven warriors / ASU in (110, 120): neither edge - the latch keeps its side
    assert(BaseHug.firesAndReleases(combatUnits = 7, armyStrengthUnits = 100.0, macroGame = true, armyStrengthUnitsPvZ = 100.0) == ((false, false)))
    assert(BaseHug.firesAndReleases(combatUnits = 3, armyStrengthUnits = 110.1, macroGame = true, armyStrengthUnitsPvZ = 110.1) == ((false, false)))
    assert(BaseHug.firesAndReleases(combatUnits = 6, armyStrengthUnits = 119.0, macroGame = true, armyStrengthUnitsPvZ = 119.0) == ((false, false)))
    // releases: grown past either line
    assert(BaseHug.firesAndReleases(combatUnits = 8, armyStrengthUnits = 100.0, macroGame = true, armyStrengthUnitsPvZ = 100.0) == ((false, true)))
    assert(BaseHug.firesAndReleases(combatUnits = 3, armyStrengthUnits = 120.0, macroGame = true, armyStrengthUnitsPvZ = 120.0) == ((false, true)))
    assert(BaseHug.firesAndReleases(combatUnits = 7, armyStrengthUnits = 120.0, macroGame = true, armyStrengthUnitsPvZ = 120.0) == ((false, true)))
    // UMS maps never hug (duel maps have no base texture to hold): fires off, releases on
    assert(BaseHug.firesAndReleases(combatUnits = 0, armyStrengthUnits = 0.0, macroGame = false, armyStrengthUnitsPvZ = 0.0) == ((false, true)))
  }

  test("PvZ tier hugs under ten warriors below ASU 160 and releases at eleven or 170 (owner order 2026-12-27)") {
    assert(BaseHug.pvzMaxCombatUnits == 10)
    assert(BaseHug.pvzMaxArmyStrengthUnits == 160.0)
    assert(BaseHug.pvzReleaseCombatUnits == 11)
    assert(BaseHug.pvzReleaseArmyStrengthUnits == 170.0)
    // Steamhammer early-ling shape: 9 warriors at ASU 150 hugs vs Zerg...
    assert(BaseHug.firesAndReleases(combatUnits = 9, armyStrengthUnits = 150.0, macroGame = true, enemyZerg = true, armyStrengthUnitsPvZ = 150.0) == ((true, false)))
    assert(BaseHug.firesAndReleases(combatUnits = 9, armyStrengthUnits = 159.9, macroGame = true, enemyZerg = true, armyStrengthUnitsPvZ = 159.9) == ((true, false)))
    // ...but the same army vs another race stays on the base tier.
    assert(BaseHug.firesAndReleases(combatUnits = 9, armyStrengthUnits = 150.0, macroGame = true, enemyZerg = false, armyStrengthUnitsPvZ = 150.0) == ((false, true)))
    // Anti-flap band: ten warriors / ASU 165 keeps the latched side.
    assert(BaseHug.firesAndReleases(combatUnits = 10, armyStrengthUnits = 165.0, macroGame = true, enemyZerg = true, armyStrengthUnitsPvZ = 165.0) == ((false, false)))
    // Releases: grown past either PvZ line.
    assert(BaseHug.firesAndReleases(combatUnits = 11, armyStrengthUnits = 150.0, macroGame = true, enemyZerg = true, armyStrengthUnitsPvZ = 150.0) == ((false, true)))
    assert(BaseHug.firesAndReleases(combatUnits = 9, armyStrengthUnits = 170.0, macroGame = true, enemyZerg = true, armyStrengthUnitsPvZ = 170.0) == ((false, true)))
    // UMS never hugs even in the PvZ tier.
    assert(BaseHug.firesAndReleases(combatUnits = 9, armyStrengthUnits = 150.0, macroGame = false, enemyZerg = true, armyStrengthUnitsPvZ = 150.0) == ((false, true)))
    // Vintage split (owner order 2026-12-27, Steamhammer flicker):
    // base read OrInfinity (9876 unseen) must not hold the PvZ tier
    // open - the reliable read (100 unseen) carries it steadily.
    assert(BaseHug.firesAndReleases(combatUnits = 9, armyStrengthUnits = 9876.0, macroGame = true, enemyZerg = true, armyStrengthUnitsPvZ = 100.0) == ((true, false)))
    assert(BaseHug.firesAndReleases(combatUnits = 9, armyStrengthUnits = 9876.0, macroGame = true, enemyZerg = true, armyStrengthUnitsPvZ = 180.0) == ((false, true)))
    // Base tier still reads the OrInfinity vintage alone.
    assert(BaseHug.firesAndReleases(combatUnits = 6, armyStrengthUnits = 9876.0, macroGame = true, enemyZerg = false, armyStrengthUnitsPvZ = 50.0) == ((false, true)))
  }

  test("the hug anchor moves to the natural choke once a second base is held (owner order 2026-12-28)") {
    // ZergHell trace: two bases held, army still hugged at main
    // while the undefended natural burned. One base keeps the
    // main-heart anchor; two or more stand forward at the natural
    // choke, falling back to main when no natural choke is read.
    import Mathematics.Points.Pixel
    val mainHeart = Some(Pixel(100, 100))
    val naturalChoke = Some(Pixel(900, 100))
    assert(BaseHug.naturalAnchorMinBases == 2)
    assert(BaseHug.anchorFor(heldBases = 0, naturalChoke, mainHeart).contains(Pixel(100, 100)))
    assert(BaseHug.anchorFor(heldBases = 1, naturalChoke, mainHeart).contains(Pixel(100, 100)))
    assert(BaseHug.anchorFor(heldBases = 2, naturalChoke, mainHeart).contains(Pixel(900, 100)))
    assert(BaseHug.anchorFor(heldBases = 4, naturalChoke, mainHeart).contains(Pixel(900, 100)))
    assert(BaseHug.anchorFor(heldBases = 2, None, mainHeart).contains(Pixel(100, 100)))
    assert(BaseHug.anchorFor(heldBases = 2, naturalChoke, None).contains(Pixel(900, 100)))
    assert(BaseHug.anchorFor(heldBases = 1, naturalChoke, None).isEmpty)
  }

  test("five tiles from the main-base anchor is the hug boundary, inclusive") {
    assert( ! BaseHug.farFromAnchor(distTiles = 5.0))
    assert( ! BaseHug.farFromAnchor(distTiles = 0.0))
    assert(BaseHug.farFromAnchor(distTiles = 5.1))
    assert(BaseHug.farFromAnchor(distTiles = Double.PositiveInfinity))
  }
}
