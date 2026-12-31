package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class PvTWallInSuite extends AnyFunSuite {

  test("the wall definition watches both home chokes at five tiles (owner order 2026-12-30)") {
    // The old mission only counted buildings at the enemy
    // NATURAL choke inside four tiles, needed three of them,
    // a known completed bunker somewhere, and deep ground past
    // fifty tiles from our main - a main-ramp wall before siege
    // tech failed every gate at once and never fired. The wall
    // is now: Terran buildings within five tiles of the enemy
    // main OR natural choke, three standing or the depot+rax pair.
    assert(PvTWallIn.wallRadiusTiles == 5.0)
    assert(PvTWallIn.enterBuildings == 3)
    assert(PvTWallIn.releaseBuildings == 1)
    assert(PvTWallIn.detected(buildingCount = 3, depotNear = false, raxNear = false))
    assert(PvTWallIn.detected(buildingCount = 0, depotNear = true, raxNear = true))
    assert(PvTWallIn.detected(buildingCount = 5, depotNear = true, raxNear = false))
    assert( ! PvTWallIn.detected(buildingCount = 2, depotNear = false, raxNear = false))
    assert( ! PvTWallIn.detected(buildingCount = 1, depotNear = true, raxNear = false))
    assert(PvTWallIn.released(buildingCount = 1))
    assert(PvTWallIn.released(buildingCount = 0))
    assert( ! PvTWallIn.released(buildingCount = 2))
  }

  test("the zone is enemy Terran plus fifteen tiles of wall ground - nothing else") {
    assert(PvTWallIn.triggerTiles == 15.0)
    assert(PvTWallIn.zoneOpen(enemyIsTerran = true, edgeToWallTiles = 14.9))
    assert(PvTWallIn.zoneOpen(enemyIsTerran = true, edgeToWallTiles = 0.0))
    assert( ! PvTWallIn.zoneOpen(enemyIsTerran = true, edgeToWallTiles = 15.0))
    assert( ! PvTWallIn.zoneOpen(enemyIsTerran = false, edgeToWallTiles = 5.0))
    assert( ! PvTWallIn.zoneOpen(enemyIsTerran = true, edgeToWallTiles = Double.PositiveInfinity))
  }

  test("calm and fresh: no squad dragoon hit inside six seconds, shield wound eighteen or less") {
    assert(PvTWallIn.squadQuietFrames == 144)
    assert(PvTWallIn.calmMaxShieldWound == 18)
    assert(PvTWallIn.calmFreshApplies(squadQuiet = true, shieldWound = 18))
    assert(PvTWallIn.calmFreshApplies(squadQuiet = true, shieldWound = 0))
    assert( ! PvTWallIn.calmFreshApplies(squadQuiet = true, shieldWound = 19))
    assert( ! PvTWallIn.calmFreshApplies(squadQuiet = false, shieldWound = 0))
  }

  test("the bunker stand floor stays 5.4 inside the trigger; a sieged tank near the choke still ends it") {
    assert(PvTWallIn.bunkerStandTiles == 5.4)
    assert(PvTWallIn.insideBunkerFloor(distTiles = 5.39))
    assert( ! PvTWallIn.insideBunkerFloor(distTiles = 5.4))
    assert(PvTWallIn.tankEndTiles == 15.0)
    assert(PvTWallIn.tankEndsMission(distToChokeTiles = 15.0))
    assert( ! PvTWallIn.tankEndsMission(distToChokeTiles = 15.01))
    assert( ! PvTWallIn.tankEndsMission(distToChokeTiles = Double.PositiveInfinity))
  }

  private def decide(
      underAttack: Boolean = false,
      edgeBunker: Double = 8.0,
      edgeWall: Double = 8.0,
      shieldWound: Int = 0,
      cooldown: Int = 0,
      canFight: Boolean = true,
      hittableDepot: Boolean = false,
      hittableUnit: Boolean = false,
      pieceInRange: Boolean = false,
      foeClose: Boolean = false,
      squadQuiet: Boolean = true,
      shieldsUpNow: Boolean = true,
      insideTrigger: Boolean = true,
      hasPieces: Boolean = true,
      quietReady: Boolean = false,
      hasAdvancePick: Boolean = true): PvTWallIn.Verdict =
    PvTWallIn.decide(underAttack, edgeBunker, edgeWall, shieldWound, cooldown, canFight,
      hittableDepot, hittableUnit, pieceInRange, foeClose,
      squadQuiet, shieldsUpNow, insideTrigger, hasPieces, quietReady, hasAdvancePick)

  test("one verdict owns the hull: survival, calm chew, creep, advance, decline to Combat") {
    import PvTWallIn.Verdict._
    // Survival floor first, even calm and fresh.
    assert(decide(underAttack = true, edgeBunker = 4.0, hittableUnit = true) == StepBackAttacked)
    assert(decide(edgeBunker = 4.0, hittableUnit = true) == StepOutOfBunker)
    assert(decide(edgeBunker = 5.4, hittableUnit = true) == Shoot)
    // Calm and fresh chews: depot, units, or any piece in reach.
    assert(decide(hittableDepot = true) == Shoot)
    assert(decide(hittableUnit = true, shieldsUpNow = false) == Shoot)
    assert(decide(pieceInRange = true, insideTrigger = false) == Shoot)
    // Melee hard on the hull still steps off.
    assert(decide(hittableUnit = true, foeClose = true) == KiteAway)
    // Not calm (a squad dragoon was hit inside six seconds) or
    // not fresh (wound past eighteen): the claimed frame yields
    // to Combat's retreat/fight pricing - no depot chew, no
    // Reposition-by-wall either.
    assert(decide(hittableDepot = true, squadQuiet = false) == Decline)
    assert(decide(hittableDepot = true, shieldWound = 19) == Decline)
    assert(decide(hittableUnit = true, squadQuiet = false) == Decline)
    // Nothing hittable: stripped, out of trigger, pieceless declines.
    assert(decide(shieldsUpNow = false) == Decline)
    assert(decide(insideTrigger = false) == Decline)
    assert(decide(hasPieces = false) == Decline)
    // Loaded gun creeps inside the creep zone, advances past it;
    // no advance pick creeps anywhere.
    assert(decide() == CreepForward)
    assert(decide(cooldown = 1) == Advance)
    assert(decide(cooldown = 1, hasAdvancePick = false) == CreepForward)
    assert(decide(quietReady = true, edgeWall = 10.0) == Advance)
    // Not calm also declines the approach verbs.
    assert(decide(squadQuiet = false) == Decline)
    assert(decide(shieldWound = 40) == Decline)
  }

  test("mission latch engages on detection, holds the band, releases on count or tank") {
    // Sequential by construction (the latch is per-choke state;
    // choke key 0 is reserved for this pin). Swapping
    // fires/releases in missionLatched fails the held-band arm.
    assert(PvTWallIn.missionLatched(chokeIndex = 0, buildingCount = 3, depotNear = false, raxNear = false, tankNear = false))
    assert(PvTWallIn.missionLatched(chokeIndex = 0, buildingCount = 2, depotNear = false, raxNear = false, tankNear = false))
    assert( ! PvTWallIn.missionLatched(chokeIndex = 0, buildingCount = 1, depotNear = false, raxNear = false, tankNear = false))
    assert(PvTWallIn.missionLatched(chokeIndex = 0, buildingCount = 0, depotNear = true, raxNear = true, tankNear = false))
    assert( ! PvTWallIn.missionLatched(chokeIndex = 0, buildingCount = 5, depotNear = false, raxNear = false, tankNear = true))
    assert(PvTWallIn.missionLatched(chokeIndex = 0, buildingCount = 5, depotNear = false, raxNear = false, tankNear = false))
  }

  test("a healthy dragoon breaches the depot, never the barracks (owner order 2026-12-31)") {
    // Iron trace f5487+: the dragoon chewed the nearer
    // Barracks while the Supply Depot stood. Full-ish shields
    // exclude Barracks from breach picks while a depot stands;
    // shield wound six or more (or no depot at all) re-admits
    // the nearest piece.
    def eligible(isBarracks: Boolean = true, shieldWound: Int = 0, depotExists: Boolean = true): Boolean =
      PvTWallIn.breachPieceEligible(isBarracks, shieldWound, depotExists)
    assert(PvTWallIn.breachBarracksMinShieldWound == 6)
    assert( ! eligible())
    assert( ! eligible(shieldWound = 5))
    assert(eligible(shieldWound = 6))
    assert(eligible(shieldWound = 40))
    assert(eligible(isBarracks = false))
    assert(eligible(depotExists = false))
    assert(eligible(isBarracks = false, shieldWound = 0, depotExists = false))
  }
}
