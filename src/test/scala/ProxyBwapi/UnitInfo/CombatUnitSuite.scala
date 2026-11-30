package ProxyBwapi.UnitInfo

import bwapi.UnitType
import org.scalatest.funsuite.AnyFunSuite
import testkit.TestKit

class CombatUnitSuite extends AnyFunSuite {

  test("mocked units resolve their static class after update") {
    TestKit.seedWorld()
    val dragoon = TestKit.friendly(UnitType.Protoss_Dragoon, id = 1)
    assert(dragoon.unitClass == ProxyBwapi.Races.Protoss.Dragoon)
    assert(dragoon.pixelRangeMin == ProxyBwapi.Races.Protoss.Dragoon.groundMinRangeRaw)
  }

  test("melee range reads zero") {
    TestKit.seedWorld()
    val zealot = TestKit.friendly(UnitType.Protoss_Zealot, id = 2)
    assert(zealot.pixelRangeMin == 0)
  }

  test("unclassified units match nothing instead of throwing") {
    TestKit.seedWorld()
    val unit = new FriendlyUnitInfo(TestKit.mockUnit(UnitType.Protoss_Zealot), 3)
    assert(unit.unitClass == ProxyBwapi.UnitClasses.UnitClasses.None)
    assert( ! ProxyBwapi.Races.Protoss.Zealot(unit))
    assert( ! unit.unitClass.isBuilding)
  }

  test("shield wound fraction reads zero without shields, never NaN") {
    TestKit.seedWorld()
    // Zerg grows no shields: the zero-max guard must answer 0.0, not NaN.
    val zergling = TestKit.friendly(UnitType.Zerg_Zergling, id = 10)
    assert(zergling.shieldWoundPercent == 0.0)
  }

  test("shield and total wound bonuses scale linearly") {
    TestKit.seedWorld()
    // A fresh mock never ran update(), so its shields read full wound:
    // the bonus then sits exactly on the high end of the band.
    val dragoon = TestKit.friendly(UnitType.Protoss_Dragoon, id = 11)
    assert(dragoon.shieldWoundPercent == 1.0)
    assert(dragoon.shieldWoundBonus(0.0, 0.8) == 0.8)
    assert(dragoon.shieldWoundBonus(7.05, 7.85) == 7.85)
    // Fresh hull, full wound: the bonus band collapses onto the wound.
    assert(dragoon.woundBonus(0.0, 1.0) == dragoon.woundPercent())
    assert(dragoon.woundPercentBonus(0.0, 1.5) == dragoon.woundBonus(0.0, 1.5))
  }

  test("reach with a bonus still needs the right gun") {
    TestKit.seedWorld()
    // Zealots never hit air, bonus or not.
    val zealot = TestKit.friendly(UnitType.Protoss_Zealot, id = 20, x = 0, y = 0)
    val wraith = TestKit.friendly(UnitType.Terran_Wraith, id = 21, x = 32, y = 0)
    assert( ! zealot.canAttack(wraith, bonusTiles = 1.9))
  }

  test("reach with a bonus counts a short walk as hittable") {
    TestKit.seedWorld()
    // Dragoon range is 4 tiles: a foe at 5 edge tiles out is inside the
    // 1.9 bonus, one at 7 is not.
    val ours = TestKit.friendly(UnitType.Protoss_Dragoon, id = 22, x = 0, y = 0)
    val near = TestKit.friendly(UnitType.Protoss_Dragoon, id = 23, x = 5 * 32, y = 0)
    val far = TestKit.friendly(UnitType.Protoss_Dragoon, id = 24, x = 7 * 32, y = 0)
    assert(ours.canAttack(near, bonusTiles = 1.9))
    assert( ! ours.canAttack(far, bonusTiles = 1.9))
    assert( ! ours.canAttack(far, bonusTiles = 0.0))
  }

  test("corpses are never hittable, bonus or not") {
    TestKit.seedWorld()
    val ours = TestKit.friendly(UnitType.Protoss_Dragoon, id = 25, x = 0, y = 0)
    val corpse = new FriendlyUnitInfo(TestKit.mockUnit(UnitType.Protoss_Dragoon, 32, 0, hitPoints = 0, shields = 0), 26)
    assert(corpse.hitPoints == 0)
    assert( ! ours.canAttack(corpse, bonusTiles = 1.9))
  }

  test("zero bonus is exactly inRangeToAttack when the gun fits") {
    TestKit.seedWorld()
    val ours = TestKit.friendly(UnitType.Protoss_Dragoon, id = 27, x = 0, y = 0)
    val inPix = (ours.pixelRangeAgainst(TestKit.friendly(UnitType.Protoss_Dragoon, id = 90, x = 0, y = 0)) - 8).toInt
    val in = TestKit.friendly(UnitType.Protoss_Dragoon, id = 28, x = inPix, y = 0)
    val out = TestKit.friendly(UnitType.Protoss_Dragoon, id = 29, x = inPix + 64, y = 0)
    assert(ours.inRangeToAttack(in))
    assert(ours.canAttack(in, bonusTiles = 0.0))
    assert( ! ours.inRangeToAttack(out))
    assert( ! ours.canAttack(out, bonusTiles = 0.0))
    // Same out-of-range foe turns hittable once the bonus covers the walk.
    val need = ours.pixelsToGetInRange(out) / 32.0
    assert(ours.canAttack(out, bonusTiles = need))
    assert( ! ours.canAttack(out, bonusTiles = need - 0.1))
  }

  test("margin reach agrees with bonus reach on every failure mode") {
    TestKit.seedWorld()
    val ours = TestKit.friendly(UnitType.Protoss_Dragoon, id = 40, x = 0, y = 0)
    val near = TestKit.friendly(UnitType.Protoss_Dragoon, id = 41, x = 5 * 32, y = 0)
    val far = TestKit.friendly(UnitType.Protoss_Dragoon, id = 42, x = 9 * 32, y = 0)
    val wraith = TestKit.friendly(UnitType.Terran_Wraith, id = 43, x = 32, y = 0)
    val zealot = TestKit.friendly(UnitType.Protoss_Zealot, id = 44, x = 0, y = 0)
    // Same verdict through both seams: walkable, too far, wrong gun.
    assert(ours.canAttackWithBonus(1.9, near) == ours.canAttack(near, 1.9))
    assert(ours.canAttackWithBonus(1.9, far) == ours.canAttack(far, 1.9))
    assert( ! zealot.canAttackWithBonus(9.0, wraith))
    assert( ! zealot.canAttack(wraith, 9.0))
  }

  test("cloaked hulls are never hittable, bonus or not") {
    TestKit.seedWorld()
    import org.mockito.Mockito.when
    val ours = TestKit.friendly(UnitType.Protoss_Dragoon, id = 45, x = 0, y = 0)
    val bw = TestKit.mockUnit(UnitType.Protoss_Dark_Templar, 32, 0)
    when(bw.isCloaked).thenReturn(true)
    val templar = new FriendlyUnitInfo(bw, 46)
    templar.changeUnitType(ProxyBwapi.UnitClasses.UnitClasses.get(UnitType.Protoss_Dark_Templar))
    templar.readProxy()
    // Sanity: an adjacent visible dragoon is hittable, so the range is fine.
    val visible = TestKit.friendly(UnitType.Protoss_Dragoon, id = 47, x = 32, y = 0)
    assert(ours.canAttack(visible, bonusTiles = 0.0))
    assert(templar.effectivelyCloaked)
    assert( ! ours.canAttack(templar, bonusTiles = 9.0))
  }

  test("shield wound reads points, flags and bands") {
    TestKit.seedWorld()
    // Fresh mock: empty shields on an 80-shield hull.
    val dragoon = TestKit.friendly(UnitType.Protoss_Dragoon, id = 50)
    assert(dragoon.shieldWound == 80)
    assert(dragoon.shieldWounded)
    assert(dragoon.shieldWoundPercent == 1.0)
    // Full shields: no wound anywhere.
    val full = new FriendlyUnitInfo(TestKit.mockUnit(UnitType.Protoss_Dragoon, 0, 0, 100, 80), 51)
    full.changeUnitType(ProxyBwapi.UnitClasses.UnitClasses.get(UnitType.Protoss_Dragoon))
    full.readProxy()
    assert(full.shieldWound == 0)
    assert( ! full.shieldWounded)
    assert(full.shieldWoundPercent == 0.0)
    // Shieldless hulls never NaN: zero wound, zero flag.
    val ling = TestKit.friendly(UnitType.Zerg_Zergling, id = 52)
    assert(ling.shieldWound == 0)
    assert( ! ling.shieldWounded)
  }

  test("total wound stays inside its band") {
    TestKit.seedWorld()
    val dragoon = TestKit.friendly(UnitType.Protoss_Dragoon, id = 53)
    assert(dragoon.woundPercent() >= 0.0 && dragoon.woundPercent() <= 1.0)
    assert(dragoon.woundBonus(0.0, 1.0) == dragoon.woundPercent())
    assert(dragoon.woundBonus(2.0, 5.0) >= 2.0 && dragoon.woundBonus(2.0, 5.0) <= 5.0)
  }

  test("tile distances agree with pixel distances") {
    TestKit.seedWorld()
    val ours = TestKit.friendly(UnitType.Protoss_Dragoon, id = 54, x = 0, y = 0)
    val foe = TestKit.friendly(UnitType.Protoss_Dragoon, id = 55, x = 5 * 32, y = 0)
    assert(Math.abs(ours.tileDistanceEdge(foe) * 32.0 - ours.pixelDistanceEdge(foe)) < 1e-6)
    assert(Math.abs(ours.tileDistanceCenter(foe) * 32.0 - ours.pixelDistanceCenter(foe)) < 1e-6)
    assert(ours.tileDistanceCenter(foe) >= ours.tileDistanceEdge(foe))
  }

  test("empty world presses nothing and faces nowhere") {
    TestKit.seedWorld()
    val ours = TestKit.friendly(UnitType.Protoss_Dragoon, id = 56, x = 0, y = 0)
    val mate = TestKit.friendly(UnitType.Protoss_Dragoon, id = 57, x = 32, y = 0)
    assert( ! ours.underAttack)
    assert(ours.lastChangedPosition >= 0)
    // canAnyEnemyAttackUsWithMargin reads live matchups (battles/groups),
    // which the thin TestKit never seeds - it is covered where it is used
    // (FightOrFlee contact reads, validated by UMS batches), not here.
    // Static mocks approach nothing; the back read matches the kernel.
    assert( ! ours.isOtherUnitFacingUs(mate))
    assert(ours.showingBackTo(mate) ==
      Micro.Actions.Combat.Decisioning.Kiting.FacingAway.showingBack(
        ours.angleRadians, ours.pixel.radiansTo(mate.pixel)))
  }
}
