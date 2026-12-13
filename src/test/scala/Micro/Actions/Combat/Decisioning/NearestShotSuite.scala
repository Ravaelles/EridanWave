package Micro.Actions.Combat.Decisioning

import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Micro.Actions.Combat.Decisioning.Combat.Shared.{NearestShot}
import bwapi.UnitType
import org.scalatest.funsuite.AnyFunSuite
import testkit.TestKit

class NearestShotSuite extends AnyFunSuite {

  private def dragoon(id: Int, x: Int): UnitInfo =
    TestKit.friendly(UnitType.Protoss_Dragoon, id, x, 0)

  private def foe(unitType: UnitType, id: Int, x: Int, hitPoints: Int): UnitInfo = {
    val unit = new FriendlyUnitInfo(TestKit.mockUnit(unitType, x, 0, hitPoints), id)
    unit.changeUnitType(ProxyBwapi.UnitClasses.UnitClasses.get(unitType))
    unit.readProxy()
    unit
  }

  test("empty candidates pick nothing") {
    TestKit.seedWorld()
    assert(NearestShot.pick(Seq.empty, _.id) == None)
  }

  test("lowest rank wins") {
    TestKit.seedWorld()
    val first = dragoon(1, 32)
    val second = dragoon(2, 320)
    assert(NearestShot.pick(Seq(second, first), _.id).contains(first))
  }

  test("a custom rank overrides insertion order") {
    TestKit.seedWorld()
    val weak = dragoon(1, 32)
    val strong = dragoon(2, 320)
    assert(NearestShot.pick(Seq(weak, strong), -_.id).contains(strong))
    assert(NearestShot.pick(Seq(weak, strong), _.id).contains(weak))
  }

  test("units outrank guns, guns outrank masonry, weakest gun falls first") {
    // Owner order: contact answers contact even past nearer guns, the
    // most wounded gun falls first, plain masonry waits while anything
    // else answers - chewing past guns donates the hull.
    TestKit.seedWorld()
    val pylon = foe(UnitType.Protoss_Pylon, 0, 0, 100)
    val cannonNear = foe(UnitType.Protoss_Photon_Cannon, 1, 32, 100)
    val cannonWeak = foe(UnitType.Protoss_Photon_Cannon, 2, 64, 50)
    val ling = foe(UnitType.Zerg_Zergling, 5, 320, 35)
    assert(NearestShot.pickStaticFight(Seq(pylon, cannonNear, cannonWeak, ling), _.id).contains(ling))
    assert(NearestShot.pickStaticFight(Seq(pylon, cannonNear, cannonWeak), _.id).contains(cannonWeak))
    assert(NearestShot.pickStaticFight(Seq(pylon, cannonNear), _.id).contains(cannonNear))
    assert(NearestShot.pickStaticFight(Seq(pylon), _.id).contains(pylon))
    assert(NearestShot.pickStaticFight(Seq.empty, _.id) == None)
    assert(NearestShot.weakestGun(Seq(cannonNear, cannonWeak)).contains(cannonWeak))
    assert(NearestShot.weakestGun(Seq(pylon)) == None)
    assert(NearestShot.weakestGun(Seq.empty) == None)
  }

  test("a suicide charge fights the army and the guns, never the nearest Gateway") {
    // Owner order (Beta base race): a base assault walks at Dragoons
    // and Cannons before harmless production - chewing the nearest
    // Gateway past a firing Cannon while Dragoons answer for free
    // donates the won game. Same tiers as the wall chew, one home.
    TestKit.seedWorld()
    val gateway = foe(UnitType.Protoss_Gateway, 10, 0, 500)
    val cannon = foe(UnitType.Protoss_Photon_Cannon, 11, 96, 100)
    val dragoon = foe(UnitType.Protoss_Dragoon, 12, 160, 100)
    assert(NearestShot.pickStaticFight(Seq(gateway, cannon, dragoon), _.id).contains(dragoon))
    assert(NearestShot.pickStaticFight(Seq(gateway, cannon), _.id).contains(cannon))
    assert(NearestShot.pickStaticFight(Seq(gateway), _.id).contains(gateway))
  }
}
