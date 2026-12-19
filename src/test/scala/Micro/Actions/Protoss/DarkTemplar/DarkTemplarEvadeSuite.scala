package Micro.Actions.Protoss.DarkTemplar

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class DarkTemplarEvadeSuite extends AnyFunSuite {

  test("a Templar inside detection sight evades") {
    assert(DarkTemplarEvade.shouldEvade(0.0, 256.0))
    assert(DarkTemplarEvade.shouldEvade(255.0, 256.0))
  }

  test("the two-tile avoidance band evades before the sight touches") {
    assert(DarkTemplarEvade.shouldEvade(256.0 + 63.0, 256.0))
    assert( ! DarkTemplarEvade.shouldEvade(256.0 + 64.0, 256.0))
    assert( ! DarkTemplarEvade.shouldEvade(256.0 + 200.0, 256.0))
  }

  test("melee reach never holds the hide") {
    assert( ! DarkTemplarEvade.shouldHide(0.0, 32.0))
    assert( ! DarkTemplarEvade.shouldHide(0.0, 16.0))
  }

  test("a ranged threat inside reach plus two tiles holds the hide") {
    // Marine reach (4 tiles) + 2-tile band: 5 tiles hide, 7 tiles hunt.
    assert(DarkTemplarEvade.shouldHide(5.0 * 32.0, 4.0 * 32.0))
    assert( ! DarkTemplarEvade.shouldHide(7.0 * 32.0, 4.0 * 32.0))
  }

  test("a lone detector never moves a fresh hunt") {
    assert(DarkTemplarEvade.shouldHoldVsDetector(shieldsDown = 0, attackerNear = false))
    assert( ! DarkTemplarEvade.shouldHoldVsDetector(shieldsDown = 1, attackerNear = false))
    assert( ! DarkTemplarEvade.shouldHoldVsDetector(shieldsDown = 0, attackerNear = true))
  }

  test("overlords are avoided fifteen seconds back, not just when seen") {
    // Owner order (Crona): the hunt walks into overlords seen seconds
    // ago - only visible eyes own the evade today. A slow overlord seen
    // inside fifteen seconds still owns its ground; older ghosts do not.
    assert(DarkTemplarEvade.remembersOverlord(visible = false, framesSinceSeen = 0))
    assert(DarkTemplarEvade.remembersOverlord(visible = false, framesSinceSeen = 360))
    assert( ! DarkTemplarEvade.remembersOverlord(visible = false, framesSinceSeen = 361))
    assert( ! DarkTemplarEvade.remembersOverlord(visible = true, framesSinceSeen = 0))
  }

  test("guns outrank eyes inside thirteen tiles") {
    assert(DarkTemplarEvade.shouldFleeAttacker(distTiles = 0.0))
    assert(DarkTemplarEvade.shouldFleeAttacker(distTiles = 13.0))
    assert( ! DarkTemplarEvade.shouldFleeAttacker(distTiles = 13.01))
  }

  test("a revealed or shot Templar withdraws, a hidden one hunts on") {
    assert(DarkTemplarEvade.shouldWithdrawRevealed(enemyDetected = true, underAttack = false))
    assert(DarkTemplarEvade.shouldWithdrawRevealed(enemyDetected = false, underAttack = true))
    assert(DarkTemplarEvade.shouldWithdrawRevealed(enemyDetected = true, underAttack = true))
    assert( ! DarkTemplarEvade.shouldWithdrawRevealed(enemyDetected = false, underAttack = false))
  }

  test("the latch enters sharp and releases past the margin") {
    DarkTemplarEvade.reset()
    val sight = 256.0
    val enter = DarkTemplarEvade.evadeRadiusPixels(sight)
    val release = DarkTemplarEvade.evadeReleasePixels(sight)
    assert(release == enter + 2.0 * 32.0)
    assert(DarkTemplarEvade.evadeLatched(1, enter - 1.0, sight))
    assert(DarkTemplarEvade.evadeLatched(1, enter + 1.0, sight))
    assert( ! DarkTemplarEvade.evadeLatched(1, release + 1.0, sight))
    assert( ! DarkTemplarEvade.evadeLatched(1, enter + 1.0, sight))
  }

  test("a fresh unit only evades past the sharp edge") {
    DarkTemplarEvade.reset()
    val sight = 256.0
    val enter = DarkTemplarEvade.evadeRadiusPixels(sight)
    assert(DarkTemplarEvade.evadeLatched(7, enter - 1.0, sight))
    assert( ! DarkTemplarEvade.evadeLatched(8, enter + 1.0, sight))
    assert( ! DarkTemplarEvade.evadeLatched(8, enter + 1.0, 0.0))
  }

  test("covered targets are skipped, open ones hunt") {
    val detector = Pixel(0, 0)
    val sight = 256.0
    val covered = Pixel(100, 0)
    val open = Pixel(10000, 0)
    assert(DarkTemplarEvade.underDetection(covered, Seq((detector, sight))))
    assert( ! DarkTemplarEvade.underDetection(open, Seq((detector, sight))))
    assert( ! DarkTemplarEvade.underDetection(covered, Seq.empty))
  }

  test("an undetected Templar never yields the guns") {
    assert( ! DarkTemplarEvade.shouldYieldGuns(totalHp = 140, enemyDetected = false, hasVessel = true, attackedRecently = true))
    assert( ! DarkTemplarEvade.shouldYieldGuns(totalHp = 20, enemyDetected = false, hasVessel = true, attackedRecently = true))
  }

  test("a healthy Templar holds through detection") {
    assert(DarkTemplarEvade.yieldHp == 120)
    assert( ! DarkTemplarEvade.shouldYieldGuns(totalHp = 121, enemyDetected = true, hasVessel = true, attackedRecently = true))
    assert( ! DarkTemplarEvade.shouldYieldGuns(totalHp = 200, enemyDetected = true, hasVessel = false, attackedRecently = false))
  }

  test("a hurt Templar yields only to live detection with an answer") {
    assert(DarkTemplarEvade.shouldYieldGuns(totalHp = 120, enemyDetected = true, hasVessel = true, attackedRecently = false))
    assert(DarkTemplarEvade.shouldYieldGuns(totalHp = 50, enemyDetected = true, hasVessel = false, attackedRecently = true))
    assert( ! DarkTemplarEvade.shouldYieldGuns(totalHp = 50, enemyDetected = true, hasVessel = false, attackedRecently = false))
    assert( ! DarkTemplarEvade.shouldYieldGuns(totalHp = 50, enemyDetected = false, hasVessel = true, attackedRecently = false))
  }

  test("a revealed or shot blade with guns on it runs for safety") {
    // Owner order (Steamhammer f17746): the ghost walk died walking
    // into the army that owned the tile - a blown hide runs for safety
    // instead of stepping around the guns. The lone-detector hold stays:
    // full shields with no attacker near cost nothing yet.
    assert(DarkTemplarEvade.shouldRetreatDetected(enemyDetected = true, underAttack = false, shieldsDown = 10, attackerNear = true))
    assert(DarkTemplarEvade.shouldRetreatDetected(enemyDetected = false, underAttack = true, shieldsDown = 0, attackerNear = false))
    assert(DarkTemplarEvade.shouldRetreatDetected(enemyDetected = true, underAttack = true, shieldsDown = 59, attackerNear = false))
    assert( ! DarkTemplarEvade.shouldRetreatDetected(enemyDetected = true, underAttack = false, shieldsDown = 0, attackerNear = false))
    assert( ! DarkTemplarEvade.shouldRetreatDetected(enemyDetected = false, underAttack = false, shieldsDown = 59, attackerNear = true))
  }

  test("the stale-fog walk never leads through a live eye") {
    // Owner order (Steamhammer f17746): pushing toward a remembered gun
    // through detection walks the hull into the army behind the memory.
    assert(DarkTemplarEvade.shouldGhostPush(enemyDetected = false, underAttack = false, detectorNear = false))
    assert( ! DarkTemplarEvade.shouldGhostPush(enemyDetected = true, underAttack = false, detectorNear = false))
    assert( ! DarkTemplarEvade.shouldGhostPush(enemyDetected = false, underAttack = true, detectorNear = false))
    assert( ! DarkTemplarEvade.shouldGhostPush(enemyDetected = false, underAttack = false, detectorNear = true))
  }

  test("a healthy cloaked blade takes the expansion Sunken past far eyes") {
    // Owner order: the gun never shoots back while the eye stays away -
    // fifteen tiles of clearance around hull and gun both.
    assert(DarkTemplarEvade.overlordClearTiles == 15.0)
    assert(DarkTemplarEvade.shouldSnipeExpansionSunken(isZerg = true, fullHealth = true, enemyDetected = false, underAttack = false, overlordNear = false))
    assert( ! DarkTemplarEvade.shouldSnipeExpansionSunken(isZerg = true, fullHealth = true, enemyDetected = false, underAttack = false, overlordNear = true))
    assert( ! DarkTemplarEvade.shouldSnipeExpansionSunken(isZerg = true, fullHealth = false, enemyDetected = false, underAttack = false, overlordNear = false))
    assert( ! DarkTemplarEvade.shouldSnipeExpansionSunken(isZerg = true, fullHealth = true, enemyDetected = true, underAttack = false, overlordNear = false))
    assert( ! DarkTemplarEvade.shouldSnipeExpansionSunken(isZerg = true, fullHealth = true, enemyDetected = false, underAttack = true, overlordNear = false))
    assert( ! DarkTemplarEvade.shouldSnipeExpansionSunken(isZerg = false, fullHealth = true, enemyDetected = false, underAttack = false, overlordNear = false))
  }

  test("the escape margin grows with the wound, capped at three tiles") {
    // Owner order vs Sunken Colonies: repeatedly shot while
    // skirting a Sunken until nearly dead - the more wounded
    // the blade, the farther it flees; a dying hull gets the
    // full three tiles, a fresh one none.
    assert(DarkTemplarEvade.woundEscapeTiles == 3.0)
    assert(DarkTemplarEvade.woundEscapeMarginTiles(totalHp = 160, maxTotalHp = 160) == 0.0)
    assert(math.abs(DarkTemplarEvade.woundEscapeMarginTiles(totalHp = 80, maxTotalHp = 160) - 1.5) < 1e-9)
    assert(math.abs(DarkTemplarEvade.woundEscapeMarginTiles(totalHp = 8, maxTotalHp = 160) - 2.85) < 1e-9)
    assert(DarkTemplarEvade.woundEscapeMarginTiles(totalHp = 0, maxTotalHp = 160) == 3.0)
    assert(DarkTemplarEvade.woundEscapeMarginTiles(totalHp = 100, maxTotalHp = 0) == 0.0)
  }

  test("unfinished buildings are neither guns nor eyes until completed") {
    // Owner order (BetaStar loss, fourth attempt): blades fled a
    // freshly started Photon Cannon as if it were live - percent
    // arithmetic on raw BWAPI remaining-build-time read warp-ins
    // and fogged morphs as completed, so every avoid gate kept
    // the ring and the snipe never fired. Completion is the
    // BWAPI isCompleted flag and nothing else: not complete is
    // prey, complete is gun-and-eye.
    assert(DarkTemplarEvade.cannonSnipeTiles == 10.0)
    assert(DarkTemplarEvade.isUnfinished(complete = false))
    assert( ! DarkTemplarEvade.isUnfinished(complete = true))
    assert(DarkTemplarEvade.inCannonSnipeRange(10.0))
    assert( ! DarkTemplarEvade.inCannonSnipeRange(10.01))
    // Exposed unfinished cannons (owner order): nearest completed
    // cannon more than eight tiles from the unfinished one means
    // no live gun covers its warp - rush it from any range.
    assert(DarkTemplarEvade.cannonCoverTiles == 8.0)
    assert(DarkTemplarEvade.cannonExposed(8.01))
    assert( ! DarkTemplarEvade.cannonExposed(8.0))
    assert(DarkTemplarEvade.cannonExposed(Double.PositiveInfinity))
  }
}
