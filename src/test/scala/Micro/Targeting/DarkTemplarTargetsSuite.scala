package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite
import ProxyBwapi.Races.{Protoss, Terran, Zerg}

class DarkTemplarTargetsSuite extends AnyFunSuite {

  private def mark(dist: Double, hp: Int, tank: Boolean = false, warrior: Boolean = true, unfinished: Boolean = false,
      building: Boolean = false, detection: Boolean = false, pylon: Boolean = false): DarkTemplarTargets.Mark =
    DarkTemplarTargets.Mark(dist, hp, tank, warrior, unfinished,
      isBuilding = building, isDetectionBuilding = detection, isPylon = pylon)

  test("weak targets go first even when farther") {
    assert(DarkTemplarTargets.pick(Seq(mark(5.0, 100), mark(9.0, 39))).contains(1))
    assert(DarkTemplarTargets.pick(Seq(mark(5.0, 100), mark(9.0, 40))).contains(1))
    assert(DarkTemplarTargets.pick(Seq(mark(5.0, 100), mark(9.0, 41))).contains(0))
  }

  test("tanks outrank warriors outrank the rest") {
    assert(DarkTemplarTargets.pick(Seq(mark(1.0, 200, warrior = true), mark(9.0, 200, tank = true))).contains(1))
    assert(DarkTemplarTargets.pick(Seq(mark(1.0, 200, warrior = false), mark(5.0, 200, warrior = true))).contains(1))
  }

  test("nearest inside the tier wins, nothing means nothing") {
    assert(DarkTemplarTargets.pick(Seq(mark(9.0, 35), mark(2.0, 35))).contains(1))
    assert(DarkTemplarTargets.pick(Seq.empty).isEmpty)
  }

  test("unfinished statics outrank everything at any distance") {
    assert(DarkTemplarTargets.isUnfinishedStatic(isStaticDefense = true, complete = false))
    assert( ! DarkTemplarTargets.isUnfinishedStatic(isStaticDefense = true, complete = true))
    assert( ! DarkTemplarTargets.isUnfinishedStatic(isStaticDefense = false, complete = false))
    val cannon = mark(9.0, 300, tank = false, warrior = false, unfinished = true)
    val weak = mark(1.0, 20)
    val tank = mark(2.0, 200, tank = true)
    assert(DarkTemplarTargets.tier(cannon) < DarkTemplarTargets.tier(weak))
    assert(DarkTemplarTargets.pick(Seq(mark(1.0, 20, warrior = true), cannon)).contains(1))
  }

  test("pickUnfinished takes the nearest unfinished static, nothing when none") {
    val far = mark(9.0, 300, tank = false, warrior = false, unfinished = true)
    val near = mark(4.0, 300, tank = false, warrior = false, unfinished = true)
    assert(DarkTemplarTargets.pickUnfinished(Seq(mark(1.0, 20), far, near)).contains(2))
    assert(DarkTemplarTargets.pickUnfinished(Seq(mark(1.0, 20))).isEmpty)
    assert(DarkTemplarTargets.pickUnfinished(Seq.empty).isEmpty)
  }

  test("detection buildings outrank pylons outrank buildings outrank units") {
    // Owner order: Robotics/Observatory first (they enable seeing the
    // Templar at all), then pylons (power), then any building in
    // reach, and only then the old unit ladder.
    val detection = mark(9.0, 850, warrior = false, building = true, detection = true)
    val pylon = mark(1.0, 200, warrior = false, building = true, pylon = true)
    val building = mark(1.0, 600, warrior = false, building = true)
    val weak = mark(0.5, 20)
    val tank = mark(0.5, 200, tank = true)
    assert(DarkTemplarTargets.tier(detection) < DarkTemplarTargets.tier(pylon))
    assert(DarkTemplarTargets.tier(pylon) < DarkTemplarTargets.tier(building))
    assert(DarkTemplarTargets.tier(building) < DarkTemplarTargets.tier(weak))
    assert(DarkTemplarTargets.tier(weak) < DarkTemplarTargets.tier(tank))
    assert(DarkTemplarTargets.pick(Seq(pylon, detection)).contains(1))
    assert(DarkTemplarTargets.pick(Seq(weak, building)).contains(1))
    assert(DarkTemplarTargets.pick(Seq(building, pylon)).contains(1))
    // Unfinished statics still outrank even detection buildings.
    val unfinished = mark(12.0, 300, warrior = false, unfinished = true)
    assert(DarkTemplarTargets.tier(unfinished) < DarkTemplarTargets.tier(detection))
  }

  test("targets inside a completed gun's reach are protected, outside the list they are not") {
    assert(DarkTemplarTargets.protectedListTiles == 15.0)
    // Cannon reach 7 tiles: a target at 5 from the gun is covered.
    assert(DarkTemplarTargets.isProtected(distToTargetTiles = 3.0, targetToGunTiles = 5.0, gunRangeTiles = 7.0))
    assert(DarkTemplarTargets.isProtected(distToTargetTiles = 15.0, targetToGunTiles = 7.0, gunRangeTiles = 7.0))
    // Past the gun's reach the target is safe ground again.
    assert( ! DarkTemplarTargets.isProtected(distToTargetTiles = 3.0, targetToGunTiles = 7.01, gunRangeTiles = 7.0))
    // Beyond the fifteen-tile list the filter does not apply (the
    // approach re-evaluates when the hull actually closes in).
    assert( ! DarkTemplarTargets.isProtected(distToTargetTiles = 15.01, targetToGunTiles = 5.0, gunRangeTiles = 7.0))
  }

  test("prey is combat buildings, combat units, bases, detection buildings and pylons - never masonry or workers") {
    assert(DarkTemplarTargets.isPrey(Terran.SiegeTankSieged))
    assert(DarkTemplarTargets.isPrey(Terran.Marine))
    assert(DarkTemplarTargets.isPrey(Terran.MissileTurret))
    assert(DarkTemplarTargets.isPrey(Terran.Bunker))
    assert(DarkTemplarTargets.isPrey(Protoss.Nexus))
    assert(DarkTemplarTargets.isPrey(Protoss.Pylon))
    assert(DarkTemplarTargets.isPrey(Protoss.RoboticsFacility))
    assert(DarkTemplarTargets.isPrey(Protoss.Observatory))
    assert(DarkTemplarTargets.isDetectionBuilding(Protoss.RoboticsFacility))
    assert(DarkTemplarTargets.isDetectionBuilding(Protoss.Observatory))
    assert( ! DarkTemplarTargets.isDetectionBuilding(Protoss.Pylon))
    assert( ! DarkTemplarTargets.isDetectionBuilding(Protoss.Gateway))
    assert(DarkTemplarTargets.isPylon(Protoss.Pylon))
    assert( ! DarkTemplarTargets.isPylon(Protoss.Observatory))
    assert(DarkTemplarTargets.isPrey(Terran.SupplyDepot) == false)
    assert(DarkTemplarTargets.isPrey(Protoss.Probe) == false)
    assert(DarkTemplarTargets.isPrey(Zerg.Drone) == false)
    assert(DarkTemplarTargets.isPrey(Terran.SCV) == false)
  }

  test("picks name only living units: totalHp at least one") {
    // Owner order (BetaStar f19129): a Dark Templar target must
    // hold at least one hit point - zero-health husks and stale
    // memories of the dead are ghosts the blade cannot swing at,
    // and naming one walked the raid into empty ground.
    assert(DarkTemplarTargets.isLiving(totalHealth = 1))
    assert(DarkTemplarTargets.isLiving(totalHealth = 80))
    assert( ! DarkTemplarTargets.isLiving(totalHealth = 0))
    assert( ! DarkTemplarTargets.isLiving(totalHealth = -5))
  }
}
