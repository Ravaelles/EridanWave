package Debugging

import ProxyBwapi.Orders
import org.scalatest.funsuite.AnyFunSuite

/**
 * Wasted-volley ledger (kite discipline, owner direction: never yield
 * ground for free): frames where a warrior's gun is loaded and an enemy
 * stands inside gun range plus the four-tile band, yet the frame ends
 * moving. The plant holds the last cooldown frames for the volley
 * instead of donating them; the ledger must fall while kills do not.
 * Counted per unit, reported once - the Motion audit and the Act chain
 * bracket the frames, the summary names the units.
 */
class VolleyWasteSuite extends AnyFunSuite {

  test("bonus reach spans exactly four tiles past the gun") {
    assert(VolleyWaste.bonusReachTiles == 4.0)
    assert(VolleyWaste.inBonusReach(-10.0))
    assert(VolleyWaste.inBonusReach(0.0))
    assert(VolleyWaste.inBonusReach(4.0 * 32.0))
    assert( ! VolleyWaste.inBonusReach(4.0 * 32.0 + 1.0))
  }

  test("clean ledger reports the all-clear") {
    VolleyWaste.reset()
    assert(VolleyWaste.summary().contains("none"))
    assert(VolleyWaste.worstTotal == 0)
  }

  test("a loaded standing gun silent past its period with an enemy at the edge is stuck") {
    assert(VolleyWaste.isStuckGun(cooldownLeft = 0, hasHittableNear = true, standingStill = true, framesSinceAttack = 40, periodFrames = 30, latencyFrames = 2, isWarrior = true))
    assert( ! VolleyWaste.isStuckGun(cooldownLeft = 0, hasHittableNear = true, standingStill = true, framesSinceAttack = 32, periodFrames = 30, latencyFrames = 2, isWarrior = true))
    assert( ! VolleyWaste.isStuckGun(cooldownLeft = 5, hasHittableNear = true, standingStill = true, framesSinceAttack = 40, periodFrames = 30, latencyFrames = 2, isWarrior = true))
    assert( ! VolleyWaste.isStuckGun(cooldownLeft = 0, hasHittableNear = true, standingStill = false, framesSinceAttack = 40, periodFrames = 30, latencyFrames = 2, isWarrior = true))
    assert( ! VolleyWaste.isStuckGun(cooldownLeft = 0, hasHittableNear = false, standingStill = true, framesSinceAttack = 40, periodFrames = 30, latencyFrames = 2, isWarrior = true))
    assert( ! VolleyWaste.isStuckGun(cooldownLeft = 0, hasHittableNear = true, standingStill = true, framesSinceAttack = 40, periodFrames = 30, latencyFrames = 2, isWarrior = false))
  }

  test("the summary splits move-past from stuck-hold frames") {
    VolleyWaste.reset()
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 100)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 103)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 104)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.HoldPosition, isWarrior = true, frame = 110,
      hasHittableNear = true, standingStill = true, framesSinceAttack = 40, periodFrames = 30, latencyFrames = 2)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.HoldPosition, isWarrior = true, frame = 113,
      hasHittableNear = true, standingStill = true, framesSinceAttack = 43, periodFrames = 30, latencyFrames = 2)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.HoldPosition, isWarrior = true, frame = 114,
      hasHittableNear = true, standingStill = true, framesSinceAttack = 44, periodFrames = 30, latencyFrames = 2)
    val report = VolleyWaste.summary()
    assert(report.contains("move 1f") && report.contains("stuck 1f"), report)
  }

  test("stuck holds accumulate past the application window") {    VolleyWaste.reset()
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.HoldPosition, isWarrior = true, frame = 100,
      hasHittableNear = true, standingStill = true, framesSinceAttack = 40, periodFrames = 30, latencyFrames = 2)
    assert(VolleyWaste.worstTotal == 0)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.HoldPosition, isWarrior = true, frame = 104,
      hasHittableNear = true, standingStill = true, framesSinceAttack = 44, periodFrames = 30, latencyFrames = 2)
    assert(VolleyWaste.worstTotal == 0)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.HoldPosition, isWarrior = true, frame = 105,
      hasHittableNear = true, standingStill = true, framesSinceAttack = 45, periodFrames = 30, latencyFrames = 2)
    assert(VolleyWaste.worstTotal == 1)
  }

  test("a loaded gun walking past a hittable enemy is a forgone volley") {
    assert(VolleyWaste.isForgone(cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, retreating = false))
    assert(VolleyWaste.isForgone(cooldownLeft = 0, hasHittable = true, order = Orders.MoveToGas, isWarrior = true, retreating = false))
  }

  test("a leaving hull never wastes the volley it walks past") {
    assert( ! VolleyWaste.isForgone(cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, retreating = true))
    assert( ! VolleyWaste.isForgone(cooldownLeft = 0, hasHittable = true, order = Orders.MoveToGas, isWarrior = true, retreating = true))
    VolleyWaste.reset()
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 100, retreating = true)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 104, retreating = true)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 105, retreating = true)
    assert(VolleyWaste.worstTotal == 0)
    assert(VolleyWaste.summary().contains("none"))
  }

  test("cooling guns, empty reach, shooting and holding hulls are never waste") {
    assert( ! VolleyWaste.isForgone(cooldownLeft = 5, hasHittable = true, order = Orders.Move, isWarrior = true))
    assert( ! VolleyWaste.isForgone(cooldownLeft = 0, hasHittable = false, order = Orders.Move, isWarrior = true))
    assert( ! VolleyWaste.isForgone(cooldownLeft = 0, hasHittable = true, order = Orders.AttackUnit, isWarrior = true))
    assert( ! VolleyWaste.isForgone(cooldownLeft = 0, hasHittable = true, order = Orders.AttackMove, isWarrior = true))
    assert( ! VolleyWaste.isForgone(cooldownLeft = 0, hasHittable = true, order = Orders.HoldPosition, isWarrior = true))
    assert( ! VolleyWaste.isForgone(cooldownLeft = 0, hasHittable = true, order = Orders.Stop, isWarrior = true))
  }

  test("unwarmed hulls never count") {
    assert( ! VolleyWaste.isForgone(cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = false))
  }

  test("the summary names the totals beside the top offenders") {
    VolleyWaste.reset()
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 100)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 104)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 105)
    VolleyWaste.bump(9, "Zealot", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 104)
    VolleyWaste.bump(9, "Zealot", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 107)
    VolleyWaste.bump(9, "Zealot", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 108)
    val report = VolleyWaste.summary()
    assert(report.contains("2 hulls") && report.contains("2f total"), report)
  }

  test("bumps accumulate per unit and name the worst") {
    VolleyWaste.reset()
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 0)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 0)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 100)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 101)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 8, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 102)
    VolleyWaste.bump(9, "Zealot", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 0)
    val report = VolleyWaste.summary()
    assert(report.contains("Dragoon #7"))
    assert(report.contains("1f"))
    assert(VolleyWaste.worstTotal == 1)
  }

  test("lone flickers never count, only repeated stale moves") {
    VolleyWaste.reset()
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 100)
    assert(VolleyWaste.worstTotal == 0)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 103)
    assert(VolleyWaste.worstTotal == 0)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 104)
    assert(VolleyWaste.worstTotal == 1)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.HoldPosition, isWarrior = true, frame = 105)
    VolleyWaste.bump(7, "Dragoon", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 106)
    assert(VolleyWaste.worstTotal == 1)
  }

  test("fresh orders are forgiven until the application window lapses") {
    assert( ! VolleyWaste.isStaleOrder(sinceFrame = 0, nowFrame = 0, staleFrames = 3))
    assert( ! VolleyWaste.isStaleOrder(sinceFrame = 0, nowFrame = 2, staleFrames = 3))
    assert(VolleyWaste.isStaleOrder(sinceFrame = 0, nowFrame = 3, staleFrames = 3))
    assert(VolleyWaste.isStaleOrder(sinceFrame = 10, nowFrame = 100, staleFrames = 3))
  }

  test("the idle window is thirty frames") {
    assert(VolleyWaste.meleeIdleWindowFrames == 30)
  }

  test("a melee blade silent on one spot while its pack fights is idle") {
    assert(VolleyWaste.isIdleBlade(isMelee = true, isWarrior = true, squadFoughtRecently = true,
      movedTilesLookback = 0.2, framesSinceAttack = 40, periodFrames = 22, latencyFrames = 3))
    assert( ! VolleyWaste.isIdleBlade(isMelee = false, isWarrior = true, squadFoughtRecently = true,
      movedTilesLookback = 0.2, framesSinceAttack = 40, periodFrames = 22, latencyFrames = 3))
    assert( ! VolleyWaste.isIdleBlade(isMelee = true, isWarrior = true, squadFoughtRecently = false,
      movedTilesLookback = 0.2, framesSinceAttack = 40, periodFrames = 22, latencyFrames = 3))
    assert( ! VolleyWaste.isIdleBlade(isMelee = true, isWarrior = true, squadFoughtRecently = true,
      movedTilesLookback = 2.0, framesSinceAttack = 40, periodFrames = 22, latencyFrames = 3))
    assert( ! VolleyWaste.isIdleBlade(isMelee = true, isWarrior = true, squadFoughtRecently = true,
      movedTilesLookback = 0.2, framesSinceAttack = 10, periodFrames = 22, latencyFrames = 3))
    assert( ! VolleyWaste.isIdleBlade(isMelee = true, isWarrior = true, squadFoughtRecently = true,
      movedTilesLookback = 0.2, framesSinceAttack = 40, periodFrames = 22, latencyFrames = 3, retreating = true))
    assert(VolleyWaste.idleDriftTiles == 0.5)
    assert(VolleyWaste.idleLookbackFrames == 24)
  }

  test("idle blades land in their own bucket") {
    VolleyWaste.reset()
    VolleyWaste.bump(7, "Zealot", cooldownLeft = 0, hasHittable = false, order = Orders.Move, isWarrior = true, frame = 100,
      isMelee = true, squadFought = true, movedTilesLookback = 0.2, framesSinceAttack = 40, periodFrames = 22, latencyFrames = 3)
    VolleyWaste.bump(7, "Zealot", cooldownLeft = 0, hasHittable = false, order = Orders.Move, isWarrior = true, frame = 104,
      isMelee = true, squadFought = true, movedTilesLookback = 0.2, framesSinceAttack = 44, periodFrames = 22, latencyFrames = 3)
    VolleyWaste.bump(7, "Zealot", cooldownLeft = 0, hasHittable = false, order = Orders.Move, isWarrior = true, frame = 105,
      isMelee = true, squadFought = true, movedTilesLookback = 0.2, framesSinceAttack = 45, periodFrames = 22, latencyFrames = 3)
    val report = VolleyWaste.summary()
    assert(report.contains("idle 1f"), report)
  }

  test("nearly dead hulls never bill volleys - they flee, never duel (4+3Zeal)") {
    // Owner order: totalHp at or under forty means running, so a loaded
    // gun, a stuck hold or an idle stand counts nowhere - not as waste.
    assert(VolleyWaste.fleeingHp == 40)
    VolleyWaste.reset()
    VolleyWaste.bump(7, "Zealot", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 100, totalHealth = 40)
    VolleyWaste.bump(7, "Zealot", cooldownLeft = 0, hasHittable = true, order = Orders.HoldPosition, isWarrior = true, frame = 104,
      hasHittableNear = true, standingStill = true, framesSinceAttack = 40, periodFrames = 22, latencyFrames = 3, totalHealth = 3)
    VolleyWaste.bump(7, "Zealot", cooldownLeft = 0, hasHittable = false, order = Orders.Move, isWarrior = true, frame = 105,
      isMelee = true, squadFought = true, movedTilesLookback = 0.2, framesSinceAttack = 45, periodFrames = 22, latencyFrames = 3, totalHealth = 35)
    VolleyWaste.bump(9, "Zealot", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 106, totalHealth = 41)
    VolleyWaste.bump(9, "Zealot", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 110, totalHealth = 41)
    VolleyWaste.bump(9, "Zealot", cooldownLeft = 0, hasHittable = true, order = Orders.Move, isWarrior = true, frame = 111, totalHealth = 41)
    val report = VolleyWaste.summary()
    assert( ! report.contains("#7"), report)
    assert(report.contains("Zealot #9 1f"), report)
  }
}
