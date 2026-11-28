package Micro.Actions.Combat.Decisioning.Kiting

import org.scalatest.funsuite.AnyFunSuite

class SteadyGroundSuite extends AnyFunSuite {

  test("fresh shields never move backward, dragoon or blade, alone or packed") {
    assert(SteadyGround.standsFirm(KiteProfiles.Default, isDragoon = true, shieldWound = 0, myHp = 40, mateHpTotal = 0, mateCount = 0))
    assert(SteadyGround.standsFirm(KiteProfiles.Default, isDragoon = true, shieldWound = 14, myHp = 40, mateHpTotal = 0, mateCount = 0))
    assert(SteadyGround.standsFirm(KiteProfiles.Default, isDragoon = false, shieldWound = 14, myHp = 40, mateHpTotal = 0, mateCount = 0))
  }

  test("scratched lone hulls yield") {
    assert( ! SteadyGround.standsFirm(KiteProfiles.Default, isDragoon = true, shieldWound = 15, myHp = 100, mateHpTotal = 0, mateCount = 0))
    assert( ! SteadyGround.standsFirm(KiteProfiles.Default, isDragoon = false, shieldWound = 15, myHp = 100, mateHpTotal = 0, mateCount = 0))
  }

  test("dragoons above their pack average stand, below it yield") {
    assert(SteadyGround.standsFirm(KiteProfiles.Default, isDragoon = true, shieldWound = 80, myHp = 100, mateHpTotal = 150, mateCount = 2))
    assert( ! SteadyGround.standsFirm(KiteProfiles.Default, isDragoon = true, shieldWound = 80, myHp = 60, mateHpTotal = 150, mateCount = 2))
  }

  test("the average clause is dragoons-only") {
    assert( ! SteadyGround.standsFirm(KiteProfiles.Default, isDragoon = false, shieldWound = 80, myHp = 100, mateHpTotal = 150, mateCount = 2))
  }
}
