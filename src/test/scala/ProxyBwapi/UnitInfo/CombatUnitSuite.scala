package ProxyBwapi.UnitInfo

import org.scalatest.funsuite.AnyFunSuite

class CombatUnitSuite extends AnyFunSuite {

  test("critically wounded means shields nearly gone by both measures") {
    // Owner order: shields() <= 30 AND shieldWound >= 40
    assert(CombatUnit.criticallyWounded(shields = 30, shieldWound = 40))
    assert(CombatUnit.criticallyWounded(shields = 0, shieldWound = 100))
    assert( ! CombatUnit.criticallyWounded(shields = 31, shieldWound = 40))
    assert( ! CombatUnit.criticallyWounded(shields = 30, shieldWound = 39))
    assert( ! CombatUnit.criticallyWounded(shields = 60, shieldWound = 0))
  }

  test("a whole pair, unattacked lately, skips reaver pickup (owner order 2026-12-23)") {
    assert(CombatUnit.pickupSkipMaxShieldWound == 9)
    assert(CombatUnit.pickupSkipRecentFrames == 60)
    // both shield wounds within nine, neither attacked within sixty frames
    assert(CombatUnit.skipsReaverPickup(reaverShieldWound = 9, shuttleShieldWound = 9, reaverAttackedRecently = false, shuttleAttackedRecently = false, reaverTargetedByScarab = false))
    assert(CombatUnit.skipsReaverPickup(reaverShieldWound = 0, shuttleShieldWound = 0, reaverAttackedRecently = false, shuttleAttackedRecently = false, reaverTargetedByScarab = false))
    // either hull wounded past nine shields: load as before
    assert( ! CombatUnit.skipsReaverPickup(reaverShieldWound = 10, shuttleShieldWound = 0, reaverAttackedRecently = false, shuttleAttackedRecently = false, reaverTargetedByScarab = false))
    assert( ! CombatUnit.skipsReaverPickup(reaverShieldWound = 0, shuttleShieldWound = 10, reaverAttackedRecently = false, shuttleAttackedRecently = false, reaverTargetedByScarab = false))
    // either hull attacked within sixty frames: load as before
    assert( ! CombatUnit.skipsReaverPickup(reaverShieldWound = 0, shuttleShieldWound = 0, reaverAttackedRecently = true, shuttleAttackedRecently = false, reaverTargetedByScarab = false))
    assert( ! CombatUnit.skipsReaverPickup(reaverShieldWound = 0, shuttleShieldWound = 0, reaverAttackedRecently = false, shuttleAttackedRecently = true, reaverTargetedByScarab = false))
    // a scarab already in flight at the reaver: load for the hop-dodge
    assert( ! CombatUnit.skipsReaverPickup(reaverShieldWound = 0, shuttleShieldWound = 0, reaverAttackedRecently = false, shuttleAttackedRecently = false, reaverTargetedByScarab = true))
  }

  test("a reservation lapses only off-mission (mission assignments are orders)") {
    assert(CombatUnit.lapsesReservation(skipsPickup = true, missionAssigned = false))
    assert( ! CombatUnit.lapsesReservation(skipsPickup = true, missionAssigned = true))
    assert( ! CombatUnit.lapsesReservation(skipsPickup = false, missionAssigned = false))
    assert( ! CombatUnit.lapsesReservation(skipsPickup = false, missionAssigned = true))
  }

  test("an enemy hits within the bonus band only when its gap fits") {
    // pixelsToGetInRange <= 0: already in range; 160px = 5 tiles of slack
    assert(CombatUnit.canHitWithin(pixelsToGetInRange = -64.0, extraTiles = 0.0))
    assert(CombatUnit.canHitWithin(pixelsToGetInRange = 0.0, extraTiles = 0.0))
    assert(CombatUnit.canHitWithin(pixelsToGetInRange = 160.0, extraTiles = 5.0))
    assert( ! CombatUnit.canHitWithin(pixelsToGetInRange = 161.0, extraTiles = 5.0))
    assert( ! CombatUnit.canHitWithin(pixelsToGetInRange = 1.0, extraTiles = 0.0))
  }

  test("formations stand down against vultures only while not outmatched (owner order 2026-12-30)") {
    // Land combat enemies inside thirteen tiles are only
    // Vultures (Spider Mines never count) and the hull's local
    // eval is at least 0.4: no slot dressing, fight them direct.
    def ban(eval: Double = 0.4, vultures: Int = 2, others: Int = 0, latched: Boolean = false): Boolean =
      CombatUnit.onlyVulturesNearbyApplies(eval, vultures, others, latched)
    assert(CombatUnit.vultureFormationBanRadiusTiles == 13.0)
    assert(CombatUnit.vultureFormationBanMinCombatEval == 0.4)
    assert(ban())
    assert(ban(eval = 1.5, vultures = 1))
    assert( ! ban(eval = 0.39))
    assert( ! ban(vultures = 0))
    assert( ! ban(others = 1))
    assert( ! ban(others = 3))
    // Hysteresis (review fix): latched holds to the release
    // line, unlatched still needs the enter floor.
    assert(CombatUnit.vultureFormationBanReleaseEval == 0.3)
    assert(ban(eval = 0.35, latched = true))
    assert(ban(eval = 0.3, latched = true))
    assert( ! ban(eval = 0.35))
    assert( ! ban(eval = 0.29, latched = true))
    assert( ! ban(eval = 0.35, vultures = 0, latched = true))
    assert( ! ban(eval = 0.35, others = 1, latched = true))
  }
}
