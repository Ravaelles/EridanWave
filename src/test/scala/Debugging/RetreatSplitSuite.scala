package Debugging

import org.scalatest.funsuite.AnyFunSuite

/**
 * Retreat-split ledger: sustained frames where a non-verdict leg ordered
 * the retreat - the re-engage latch holding Flee past the verdict, or the
 * bare permission fleeing without it. Single frames are release noise
 * (the bus absorbs 24); twelve consecutive frames mean the leg genuinely
 * owns retreats the verdict would not order. Counted, not probed - the
 * Retreat acts bracket the frames, the summary names the units.
 */
class RetreatSplitSuite extends AnyFunSuite {

  test("clean ledger reports the all-clear") {
    RetreatSplit.reset()
    assert(RetreatSplit.summary().contains("none"))
    assert(RetreatSplit.worstLatch == 0)
    assert(RetreatSplit.worstPermission == 0)
  }

  test("a release-window blip never reports") {
    RetreatSplit.reset()
    (0 until RetreatSplit.sustainedFrames - 1).foreach(f => RetreatSplit.bumpLatch(1, "Dragoon", f))
    (0 until RetreatSplit.sustainedFrames - 1).foreach(f => RetreatSplit.bumpPermission(2, "Dragoon", f))
    assert(RetreatSplit.summary().contains("none"))
  }

  test("twelve consecutive latch-held frames report once") {
    RetreatSplit.reset()
    (0 until RetreatSplit.sustainedFrames).foreach(f => RetreatSplit.bumpLatch(7, "Dragoon", f))
    val report = RetreatSplit.summary()
    assert(report.contains("Dragoon #7"))
    assert(report.contains("12f"))
    assert(report.contains("latch"))
    assert(RetreatSplit.worstLatch == RetreatSplit.sustainedFrames)
    assert(RetreatSplit.worstPermission == 0)
  }

  test("a broken streak restarts the count") {
    RetreatSplit.reset()
    (0 until RetreatSplit.sustainedFrames - 1).foreach(f => RetreatSplit.bumpPermission(3, "Zealot", f))
    RetreatSplit.bumpPermission(3, "Zealot", 100)
    RetreatSplit.bumpPermission(3, "Zealot", 101)
    assert(RetreatSplit.summary().contains("none"))
  }

  test("permission tracks its own streak") {
    RetreatSplit.reset()
    (0 until RetreatSplit.sustainedFrames).foreach(f => RetreatSplit.bumpPermission(9, "Dragoon", f))
    val report = RetreatSplit.summary()
    assert(report.contains("Dragoon #9"))
    assert(report.contains("permission"))
    assert(RetreatSplit.worstPermission == RetreatSplit.sustainedFrames)
    assert(RetreatSplit.worstLatch == 0)
  }

  test("attribution names the first firing leg on a split frame") {
    assert(RetreatSplit.attribute(fleeing = true, heldArmy = false, latchRetreat = true, retreatPermitted = true).contains(RetreatSplit.LatchLeg))
    assert(RetreatSplit.attribute(fleeing = true, heldArmy = false, latchRetreat = false, retreatPermitted = true).contains(RetreatSplit.PermissionLeg))
  }

  test("attribution stays silent on agreement and on frames no leg claims") {
    assert(RetreatSplit.attribute(fleeing = true, heldArmy = true, latchRetreat = true, retreatPermitted = true).isEmpty)
    assert(RetreatSplit.attribute(fleeing = false, heldArmy = false, latchRetreat = true, retreatPermitted = true).isEmpty)
    assert(RetreatSplit.attribute(fleeing = true, heldArmy = false, latchRetreat = false, retreatPermitted = false).isEmpty)
  }
}
