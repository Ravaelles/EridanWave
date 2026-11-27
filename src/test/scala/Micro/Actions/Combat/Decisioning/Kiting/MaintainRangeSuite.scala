package Micro.Actions.Combat.Decisioning.Kiting

import org.scalatest.funsuite.AnyFunSuite

class MaintainRangeSuite extends AnyFunSuite {

  test("dragoons stand off against everything") {
    assert(MaintainRangeFromYourTarget.stance(isDragoon = true, foeIsZergling = false) == MaintainRangeFromYourTarget.StandOff)
    assert(MaintainRangeFromYourTarget.stance(isDragoon = true, foeIsZergling = true) == MaintainRangeFromYourTarget.StandOff)
    assert(MaintainRangeFromYourTarget.keepsRange(MaintainRangeFromYourTarget.StandOff))
  }

  test("blades stick close to guns - the only yield is lings") {
    assert(MaintainRangeFromYourTarget.stance(isDragoon = false, foeIsZergling = false) == MaintainRangeFromYourTarget.StickClose)
    assert( ! MaintainRangeFromYourTarget.mayYield(MaintainRangeFromYourTarget.StickClose))
    assert(MaintainRangeFromYourTarget.stance(isDragoon = false, foeIsZergling = true) == MaintainRangeFromYourTarget.YieldGround)
    assert(MaintainRangeFromYourTarget.mayYield(MaintainRangeFromYourTarget.YieldGround))
  }
}
