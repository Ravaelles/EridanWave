package Micro.Actions.Protoss.DarkTemplar

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

/**
 * Pins for the detector-evade + cannon-ring kernels ported from
 * EriWave2 (owner order 2026-12-24): a Dark Templar that walks
 * into detector sight (Overlord included) or a completed Photon
 * Cannon's ground must leave latched - enter sharp, release a
 * margin past - instead of trading Approach/Retreat frames on
 * the boundary (Stardust trace f10536+: DuelCommit/Stealth
 * Approach <-> Retreat every 12 frames, nothing connected).
 */
class DarkTemplarEvadeSuite extends AnyFunSuite {

  test("the two-tile avoidance band evades before the sight touches") {
    assert(DarkTemplarEvade.shouldEvade(255.0, 256.0))
    assert(DarkTemplarEvade.shouldEvade(256.0 + 63.0, 256.0))
    assert(!DarkTemplarEvade.shouldEvade(256.0 + 64.0, 256.0))
    assert(!DarkTemplarEvade.shouldEvade(256.0 + 200.0, 256.0))
  }

  test("the evade latch enters sharp and releases past the margin") {
    DarkTemplarEvade.reset()
    val sight = 256.0
    val enter = DarkTemplarEvade.evadeRadiusPixels(sight)
    val release = DarkTemplarEvade.evadeReleasePixels(sight)
    assert(release == enter + 2.0 * 32.0)
    assert(DarkTemplarEvade.evadeLatched(1, enter - 1.0, sight))
    assert(DarkTemplarEvade.evadeLatched(1, enter + 1.0, sight))
    assert(!DarkTemplarEvade.evadeLatched(1, release + 1.0, sight))
    assert(!DarkTemplarEvade.evadeLatched(1, enter + 1.0, sight))
  }

  test("a fresh unit only evades past the sharp edge") {
    DarkTemplarEvade.reset()
    val sight = 256.0
    val enter = DarkTemplarEvade.evadeRadiusPixels(sight)
    assert(DarkTemplarEvade.evadeLatched(7, enter - 1.0, sight))
    assert(!DarkTemplarEvade.evadeLatched(8, enter + 1.0, sight))
  }

  test("a lone harmless detector never moves a fresh hunt, a punishable one does") {
    assert(DarkTemplarEvade.shouldHoldVsDetector(shieldsDown = 0, attackerNear = false))
    assert(!DarkTemplarEvade.shouldHoldVsDetector(shieldsDown = 1, attackerNear = false))
    assert(!DarkTemplarEvade.shouldHoldVsDetector(shieldsDown = 0, attackerNear = true))
  }

  test("overlords are remembered fifteen seconds back, not just when seen") {
    assert(DarkTemplarEvade.remembersOverlord(visible = false, framesSinceSeen = 0, shields = 40))
    assert(DarkTemplarEvade.remembersOverlord(visible = false, framesSinceSeen = 360, shields = 40))
    assert(!DarkTemplarEvade.remembersOverlord(visible = false, framesSinceSeen = 361, shields = 40))
    assert(!DarkTemplarEvade.remembersOverlord(visible = true, framesSinceSeen = 0, shields = 40))
  }

  test("a shield-battered blade remembers overlords twenty seconds back (owner order 2026-12-31)") {
    // DTs died walking into fogged Overlords whose last sighting
    // was 15-20s old. At shields<=20 the memory window widens
    // to twenty seconds; the extra evade distance rides the
    // woundPercentBonus(0,7) the seam feeds in.
    assert(DarkTemplarEvade.overlordAvoidMaxShields == 20)
    assert(DarkTemplarEvade.overlordWoundedMemoryFrames == 480)
    assert(DarkTemplarEvade.remembersOverlord(visible = false, framesSinceSeen = 480, shields = 20))
    assert(!DarkTemplarEvade.remembersOverlord(visible = false, framesSinceSeen = 481, shields = 20))
    assert(!DarkTemplarEvade.remembersOverlord(visible = false, framesSinceSeen = 480, shields = 21))
    assert(!DarkTemplarEvade.remembersOverlord(visible = true, framesSinceSeen = 0, shields = 20))
    assert(DarkTemplarEvade.overlordEvadeExtraTiles(shields = 20, woundBonusTiles = 5.0) == 5.0)
    assert(DarkTemplarEvade.overlordEvadeExtraTiles(shields = 0, woundBonusTiles = 7.0) == 7.0)
    assert(DarkTemplarEvade.overlordEvadeExtraTiles(shields = 21, woundBonusTiles = 5.0) == 0.0)
  }

  test("the evade latch widens by the overlord extra tiles while it holds") {
    DarkTemplarEvade.reset()
    val sight = 256.0
    val extraPx = 7.0 * 32.0
    val enter = DarkTemplarEvade.evadeRadiusPixels(sight) + extraPx
    val release = DarkTemplarEvade.evadeReleasePixels(sight) + extraPx
    assert(DarkTemplarEvade.evadeLatched(3, enter - 1.0, sight, extraTiles = 7.0))
    assert(DarkTemplarEvade.evadeLatched(3, enter + 1.0, sight, extraTiles = 7.0))
    assert(!DarkTemplarEvade.evadeLatched(3, release + 1.0, sight, extraTiles = 7.0))
  }

  test("guns outrank eyes inside thirteen tiles") {
    assert(DarkTemplarEvade.shouldFleeAttacker(distTiles = 0.0))
    assert(DarkTemplarEvade.shouldFleeAttacker(distTiles = 13.0))
    assert(!DarkTemplarEvade.shouldFleeAttacker(distTiles = 13.01))
  }

  test("a revealed or shot blade runs, a hidden one hunts") {
    assert(DarkTemplarEvade.shouldRetreatDetected(enemyDetected = true, underAttack = false, shieldsDown = 10, attackerNear = true))
    assert(DarkTemplarEvade.shouldRetreatDetected(enemyDetected = false, underAttack = true, shieldsDown = 0, attackerNear = false))
    assert(DarkTemplarEvade.shouldRetreatDetected(enemyDetected = true, underAttack = true, shieldsDown = 59, attackerNear = false))
    assert(!DarkTemplarEvade.shouldRetreatDetected(enemyDetected = true, underAttack = false, shieldsDown = 0, attackerNear = false))
    assert(!DarkTemplarEvade.shouldRetreatDetected(enemyDetected = false, underAttack = false, shieldsDown = 59, attackerNear = true))
  }

  test("the escape margin grows with wounds, capped at three tiles") {
    assert(DarkTemplarEvade.woundEscapeMarginTiles(totalHp = 160, maxTotalHp = 160) == 0.0)
    assert(math.abs(DarkTemplarEvade.woundEscapeMarginTiles(totalHp = 80, maxTotalHp = 160) - 1.5) < 0.01)
    assert(math.abs(DarkTemplarEvade.woundEscapeMarginTiles(totalHp = 0, maxTotalHp = 160) - 3.0) < 0.01)
    assert(DarkTemplarEvade.woundEscapeMarginTiles(totalHp = 10, maxTotalHp = 0) == 0.0)
  }

  test("unfinished cannons are prey, exposed ones first") {
    // Owner order (BetaStar loss): a morphing Photon Cannon is
    // neither gun nor eye - completion is the BWAPI flag and
    // nothing else. Exposed means the nearest COMPLETED cannon
    // stands over eight tiles away (no live gun covers its warp).
    assert(DarkTemplarEvade.isUnfinished(complete = false))
    assert(!DarkTemplarEvade.isUnfinished(complete = true))
    assert(DarkTemplarEvade.cannonCoverTiles == 8.0)
    assert(DarkTemplarEvade.cannonExposed(8.01))
    assert(!DarkTemplarEvade.cannonExposed(8.0))
    assert(DarkTemplarEvade.cannonExposed(Double.PositiveInfinity))
  }

  test("a scanner sweep within ten tiles sends the blade home until it clears the release band (owner order 2026-12-31, hysteresis review 2027-01-01)") {
    assert(DarkTemplarEvade.scannerFleeTiles == 10.0)
    assert(DarkTemplarEvade.scannerReleaseMarginTiles == 2.0)
    assert(DarkTemplarEvade.shouldFleeScannerSweep(0.0))
    assert(DarkTemplarEvade.shouldFleeScannerSweep(10.0))
    assert(!DarkTemplarEvade.shouldFleeScannerSweep(10.01))
    DarkTemplarEvade.reset()
    def latched(unitId: Int, nearestSweepTiles: Double): Boolean =
      DarkTemplarEvade.scannerFleeLatched(unitId, nearestSweepTiles)
    assert(latched(11, nearestSweepTiles = 9.0))
    assert(latched(11, nearestSweepTiles = 11.0))
    assert(latched(11, nearestSweepTiles = 12.0))
    assert(!latched(11, nearestSweepTiles = 12.01))
    assert(!latched(11, nearestSweepTiles = 15.0))
    assert(!latched(12, nearestSweepTiles = 11.0))
  }

  test("far from main, a blown blade flees home instead of away (owner order 2027-01-01)") {
    // Steamhammer trace f17666-17726: DT died shelling a sunken
    // under an overlord far from home - away-from-threat
    // circles inside the enemy base; past fifteen ground
    // tiles from main the evade runs home.
    def home(distToMainTiles: Double = 15.01): Boolean =
      DarkTemplarEvade.detectorFleeHomeApplies(distToMainTiles)
    assert(DarkTemplarEvade.detectorFleeHomeTiles == 15.0)
    assert(home())
    assert(home(distToMainTiles = 60.0))
    assert( ! home(distToMainTiles = 15.0))
    assert( ! home(distToMainTiles = 0.0))
  }

  test("covered targets are skipped, open ones hunt") {
    val detector = Pixel(0, 0)
    val sight = 256.0
    assert(DarkTemplarEvade.underDetection(Pixel(100, 0), Seq((detector, sight))))
    assert(!DarkTemplarEvade.underDetection(Pixel(10000, 0), Seq((detector, sight))))
    assert(!DarkTemplarEvade.underDetection(Pixel(100, 0), Seq.empty))
  }

}
