package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class TargetSuite extends AnyFunSuite {

  test("overlords are shot only in range with no combat enemy near") {
    assert(OverlordSnipe.combatNearTiles == 8.0)
    // lone overlord in range: still dies
    assert(OverlordSnipe.allowed(overlordInRange = true, combatNear = false))
    // overlord out of range: never chased for its own sake
    assert( ! OverlordSnipe.allowed(overlordInRange = false, combatNear = false))
    assert( ! OverlordSnipe.allowed(overlordInRange = false, combatNear = true))
    // a combat enemy within eight tiles outranks the overlord
    assert( ! OverlordSnipe.allowed(overlordInRange = true, combatNear = true))
  }

  test("overlord suppressor range is eight edge tiles, inclusive") {
    assert(OverlordSnipe.withinSuppressorTiles(distPx = OverlordSnipe.combatNearTiles * 32.0))
    assert(OverlordSnipe.withinSuppressorTiles(distPx = 0.0))
    assert( ! OverlordSnipe.withinSuppressorTiles(distPx = OverlordSnipe.combatNearTiles * 32.0 + 1.0))
  }

  test("point-blank anti-ground defense outranks workers within two edge tiles, inclusive") {
    assert(Target.pointBlankDefenseTiles == 2.0)
    assert(Target.pointBlankDefense(distPx = 64.0, isPointBlankDefense = true))
    assert(Target.pointBlankDefense(distPx = 63.0, isPointBlankDefense = true))
    assert(Target.pointBlankDefense(distPx = 0.0, isPointBlankDefense = true))
    assert( ! Target.pointBlankDefense(distPx = 65.0, isPointBlankDefense = true))
    assert( ! Target.pointBlankDefense(distPx = 10.0, isPointBlankDefense = false))
  }

  test("melee attackers take nearby warriors before workers (owner order 2027-01-01)") {
    // BetaStar f10698: zealots at the enemy base charged past
    // defenders at workers. A melee hull designates a warrior
    // inside sight first; a worker is designated only inside
    // weapon range (or when no warrior is near).
    def gate(isMelee: Boolean = true, workerInWeaponRange: Boolean = false,
             nearestWarriorEdgePx: Double = 256.0, sightPx: Double = 256.0): Boolean =
      Target.meleeCombatBeforeWorkerApplies(isMelee, workerInWeaponRange, nearestWarriorEdgePx, sightPx)
    assert(gate())
    assert( ! gate(workerInWeaponRange = true))
    assert( ! gate(nearestWarriorEdgePx = 257.0))
    assert( ! gate(isMelee = false))
    assert( ! gate(nearestWarriorEdgePx = Double.PositiveInfinity))
  }

  test("healthy dragoons always prioritize air targets inside range plus half a tile (owner order 2026-12-30)") {
    // Air units are the dangerous, expensive kills: a dragoon at
    // 40+ total HP designates the nearest/best air target inside
    // weapon range + 0.5 tiles before any ground stratum.
    // Interceptors and Overlords are excluded from the set
    // (cheap chaff / detection economy, owned by other filters).
    def prio(isDragoon: Boolean = true, totalHp: Int = 40, isAir: Boolean = true,
             isExcludedAir: Boolean = false, edgeDistPx: Double = 208.0, rangePx: Double = 192.0): Boolean =
      Target.dragoonAirPriorityApplies(isDragoon, totalHp, isAir, isExcludedAir, edgeDistPx, rangePx)
    assert(Target.dragoonAirPriorityMinTotalHp == 40)
    assert(Target.dragoonAirPriorityBonusPx == 16.0)
    assert(prio())
    assert(prio(totalHp = 180, edgeDistPx = 100.0))
    // band edge: range + 0.5 tile inclusive, one pixel past is out
    assert(prio(edgeDistPx = 208.0))
    assert( ! prio(edgeDistPx = 209.0))
    // hurt dragoons keep the normal strata
    assert( ! prio(totalHp = 39))
    // ground targets, excluded air, and non-dragoons never claim the stratum
    assert( ! prio(isAir = false))
    assert( ! prio(isExcludedAir = true))
    assert( ! prio(isDragoon = false))
  }

  test("building stickiness holds only for a valid hittable building with no combat near") {
    assert(Target.buildingStickinessTiles == 15.0)
    assert(Target.buildingStickinessApplies(isBuilding = true, isEnemy = true, valid = true, canAttack = true, targetWithinRadius = true, combatNear = false))
    // combat or defense buildings inside fifteen tiles: duel owns it, no stick
    assert( ! Target.buildingStickinessApplies(isBuilding = true, isEnemy = true, valid = true, canAttack = true, targetWithinRadius = true, combatNear = true))
    // only enemy buildings stick, and the previous target must still be valid and hittable
    assert( ! Target.buildingStickinessApplies(isBuilding = false, isEnemy = true, valid = true, canAttack = true, targetWithinRadius = true, combatNear = false))
    assert( ! Target.buildingStickinessApplies(isBuilding = true, isEnemy = false, valid = true, canAttack = true, targetWithinRadius = true, combatNear = false))
    assert( ! Target.buildingStickinessApplies(isBuilding = true, isEnemy = true, valid = false, canAttack = true, targetWithinRadius = true, combatNear = false))
    assert( ! Target.buildingStickinessApplies(isBuilding = true, isEnemy = true, valid = true, canAttack = false, targetWithinRadius = true, combatNear = false))
    // a previous building left far behind does not stick across the map
    assert( ! Target.buildingStickinessApplies(isBuilding = true, isEnemy = true, valid = true, canAttack = true, targetWithinRadius = false, combatNear = false))
  }

  test("point-blank threat is attacker-relative: buildings that threaten this altitude") {
    // ground attacker: anti-ground buildings only (colonies included)
    assert(Target.isPointBlankThreat(ProxyBwapi.Races.Zerg.CreepColony, attackerFlying = false))
    assert(Target.isPointBlankThreat(ProxyBwapi.Races.Zerg.SunkenColony, attackerFlying = false))
    assert(Target.isPointBlankThreat(ProxyBwapi.Races.Protoss.PhotonCannon, attackerFlying = false))
    assert( ! Target.isPointBlankThreat(ProxyBwapi.Races.Terran.MissileTurret, attackerFlying = false))
    assert( ! Target.isPointBlankThreat(ProxyBwapi.Races.Zerg.SporeColony, attackerFlying = false))
    // air attacker: anti-air buildings only (photon cannons attack both)
    assert(Target.isPointBlankThreat(ProxyBwapi.Races.Terran.MissileTurret, attackerFlying = true))
    assert(Target.isPointBlankThreat(ProxyBwapi.Races.Zerg.SporeColony, attackerFlying = true))
    assert(Target.isPointBlankThreat(ProxyBwapi.Races.Protoss.PhotonCannon, attackerFlying = true))
    assert( ! Target.isPointBlankThreat(ProxyBwapi.Races.Zerg.SunkenColony, attackerFlying = true))
    assert( ! Target.isPointBlankThreat(ProxyBwapi.Races.Zerg.CreepColony, attackerFlying = true))
    // shield batteries threaten nobody at point blank
    assert( ! Target.isPointBlankThreat(ProxyBwapi.Races.Protoss.ShieldBattery, attackerFlying = false))
    assert( ! Target.isPointBlankThreat(ProxyBwapi.Races.Protoss.ShieldBattery, attackerFlying = true))
  }

  test("anti-ground defense classes include creep colonies, exclude air-only and support buildings") {
    assert(ProxyBwapi.Races.Zerg.CreepColony.isAntiGroundDefense)
    assert(ProxyBwapi.Races.Zerg.SunkenColony.isAntiGroundDefense)
    assert(ProxyBwapi.Races.Protoss.PhotonCannon.isAntiGroundDefense)
    assert(ProxyBwapi.Races.Terran.Bunker.isAntiGroundDefense)
    // Missile Turret is air-only in the BWAPI data model (no ground damage)
    assert( ! ProxyBwapi.Races.Terran.MissileTurret.isAntiGroundDefense)
    assert( ! ProxyBwapi.Races.Zerg.SporeColony.isAntiGroundDefense)
    assert( ! ProxyBwapi.Races.Protoss.ShieldBattery.isAntiGroundDefense)
    assert( ! ProxyBwapi.Races.Protoss.Pylon.isAntiGroundDefense)
  }

  test("zealots designate static defense before workers - unless a worker is already in swing range (owner order 2026-12-31)") {
    // Sunken Colony / Photon Cannon / Creep Colony (unfinished
    // included) outrank workers in zealot designation; a worker
    // already inside weapon range keeps its swing (the in-range
    // strata handle it) and the static band stands down.
    def band(isZealot: Boolean = true, isStatic: Boolean = true, workerInRange: Boolean = false,
             banned: Boolean = false): Boolean =
      Target.zealotStaticBandApplies(isZealot, isStatic, workerInRange, banned)
    assert(band())
    assert( ! band(workerInRange = true))
    assert( ! band(isZealot = false))
    assert( ! band(isStatic = false))
    // Weak-army ban (owner order 2026-12-31): the latched ban
    // verdict stands the band down entirely.
    assert( ! band(banned = true))
    // Ban exit band (review fix): releases at ASU 145+ or
    // eval 3.5+ - hovering at the enter line cannot strobe.
    assert(Target.zealotStaticBanExitArmyStrengthUnits == 145.0)
    assert(Target.zealotStaticBanExitCombatEval == 3.5)
    assert(Target.zealotStaticBanExitApplies(145.0, 0.0))
    assert(Target.zealotStaticBanExitApplies(0.0, 3.5))
    assert( ! Target.zealotStaticBanExitApplies(144.9, 3.49))
  }

  test("weak zealots ban static designation at ASU 130 or less and eval 3.0 or less (owner order 2026-12-31)") {
    // Enter kernel of the latched weak-army ban (the exit and
    // interrupt kernels are pinned above/below): at/below both
    // lines the ban latches; one hair past either releases the
    // enter. Review fix: this kernel had no direct test reference.
    def ban(asu: Double = 130.0, eval: Double = 3.0): Boolean =
      Target.zealotStaticBanApplies(asu, eval)
    assert(ban())
    assert(ban(asu = 0.0, eval = 0.0))
    assert(ban(asu = 100.0, eval = 2.5))
    assert( ! ban(asu = 130.1, eval = 3.0))
    assert( ! ban(asu = 130.0, eval = 3.01))
    assert( ! ban(asu = 130.1, eval = 3.01))
  }

  test("a zealot already shelling a static drops it under the weak-army ban (owner order 2026-12-31)") {
    def ban(isZealot: Boolean = true, isStatic: Boolean = true, bannedFlag: Boolean = true,
            shouldFight: Boolean = true, committed: Boolean = false): Boolean =
      Target.zealotStaticBanInterruptApplies(isZealot, isStatic, bannedFlag, shouldFight, committed)
    assert(Target.zealotStaticBanMaxArmyStrengthUnits == 130.0)
    assert(Target.zealotStaticBanMaxCombatEval == 3.0)
    assert(ban())
    assert( ! ban(isZealot = false))
    assert( ! ban(isStatic = false))
    assert( ! ban(bannedFlag = false))
    assert( ! ban(shouldFight = false))
    assert( ! ban(committed = true))
  }

  test("a zealot shelling a building re-picks when a combat unit reaches its blades (owner order 2026-12-31)") {
    def interrupt(isZealot: Boolean = true, shouldFight: Boolean = true, building: Boolean = true, combatInRange: Boolean = true): Boolean =
      Target.zealotBuildingInterruptApplies(isZealot, shouldFight, building, combatInRange)
    assert(interrupt())
    assert( ! interrupt(isZealot = false))
    assert( ! interrupt(shouldFight = false))
    assert( ! interrupt(building = false))
    assert( ! interrupt(combatInRange = false))
  }

}
