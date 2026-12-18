package Micro.Actions.Protoss.Detector

import org.scalatest.funsuite.AnyFunSuite

class ObserverTemplarFollowSuite extends AnyFunSuite {

  test("the senior eye follows a blade inside twenty ground tiles of any base") {
    // Owner order (BetaStar natural farm): the follow range is
    // twenty tiles from ANY of our bases - a blade working the
    // natural mineral line is inside it while the main is not.
    assert(ObserverTemplarFollow.inFollowRange(0.0))
    assert(ObserverTemplarFollow.inFollowRange(20.0))
    assert( ! ObserverTemplarFollow.inFollowRange(20.1))
  }

  test("the follow releases six tiles past the entry") {
    assert( ! ObserverTemplarFollow.released(20.0))
    assert( ! ObserverTemplarFollow.released(26.0))
    assert(ObserverTemplarFollow.released(26.1))
  }

  test("the latch holds inside the band and drops past it") {
    val eye = 900101
    assert(ObserverTemplarFollow.followLatched(eye, 15.0))
    assert(ObserverTemplarFollow.followLatched(eye, 23.0))
    assert( ! ObserverTemplarFollow.followLatched(eye, 27.0))
    assert( ! ObserverTemplarFollow.followLatched(eye, 23.0))
  }
}
