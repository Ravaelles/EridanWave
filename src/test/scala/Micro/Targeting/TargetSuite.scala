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
             asu: Double = 500.0, eval: Double = 5.0): Boolean =
      Target.zealotStaticBandApplies(isZealot, isStatic, workerInRange, asu, eval)
    assert(band())
    assert( ! band(workerInRange = true))
    assert( ! band(isZealot = false))
    assert( ! band(isStatic = false))
    // Weak-army ban (owner order 2026-12-31): ASU at most 130
    // AND local eval at most 3 - zealots stop suiciding into
    // static defense on a losing line (mass-death traces).
    assert( ! band(asu = 130.0, eval = 3.0))
    assert(band(asu = 130.1, eval = 3.0))
    assert(band(asu = 130.0, eval = 3.1))
    assert( ! band(asu = 10.0, eval = 0.5))
  }

  test("a zealot already shelling a static drops it under the weak-army ban (owner order 2026-12-31)") {
    def ban(isZealot: Boolean = true, isStatic: Boolean = true, asu: Double = 130.0, eval: Double = 3.0): Boolean =
      Target.zealotStaticBanInterruptApplies(isZealot, isStatic, asu, eval)
    assert(Target.zealotStaticBanMaxArmyStrengthUnits == 130.0)
    assert(Target.zealotStaticBanMaxCombatEval == 3.0)
    assert(ban())
    assert( ! ban(isZealot = false))
    assert( ! ban(isStatic = false))
    assert( ! ban(asu = 130.1))
    assert( ! ban(eval = 3.1))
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

  test("weak zealots retreat from statics unless dragoons carry the contain (owner order 2026-12-31)") {
    // Under the static ban (ASU<=130, eval<=3) near a priority
    // static: dragoon share under forty percent retreats -
    // zealots cannot shoot back through ranged fire; at forty
    // percent the pack contains (dragoons shell, blades screen)
    // and the zealot holds its non-static pick instead.
    def retreat(isZealot: Boolean = true, asu: Double = 130.0, eval: Double = 3.0,
                share: Double = 0.39, staticTiles: Double = 10.0): Boolean =
      Target.zealotStaticRetreatApplies(isZealot, asu, eval, share, staticTiles)
    assert(Target.zealotStaticRetreatDragoonShare == 0.40)
    assert(Target.zealotStaticRetreatTiles == 10.0)
    assert(retreat())
    assert(retreat(share = 0.0))
    assert( ! retreat(share = 0.40))
    assert( ! retreat(share = 0.80))
    assert( ! retreat(isZealot = false))
    assert( ! retreat(asu = 130.1))
    assert( ! retreat(eval = 3.1))
    assert(retreat(staticTiles = 10.0))
    assert( ! retreat(staticTiles = 10.1))
    assert( ! retreat(staticTiles = Double.PositiveInfinity))
  }
}
