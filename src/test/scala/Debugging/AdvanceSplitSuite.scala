package Debugging

import org.scalatest.funsuite.AnyFunSuite

/**
 * Advance-split ledger: sustained frames where a claimed fighting frame
 * rode exactly one advance - the technique computation said duel while
 * the duel computation said wait, or the reverse. Dodge/CrucialShoot run
 * on survival, Retreat on the verdict, March/Search on feet and prey, so
 * only the duel-ownership phases count (Shoot, Kite, Dress, Close).
 * Single frames are release noise; twelve consecutive frames mean the
 * two computations genuinely disagree where it matters. Counted, not
 * probed - the Duel rows bracket the frames, the summary names the
 * units and the direction.
 */
class AdvanceSplitSuite extends AnyFunSuite {

  test("only the duel-ownership phases count") {
    assert(AdvanceSplit.counts("Shoot"))
    assert(AdvanceSplit.counts("Kite"))
    assert(AdvanceSplit.counts("Dress"))
    assert(AdvanceSplit.counts("Close"))
    assert( ! AdvanceSplit.counts("Dodge"))
    assert( ! AdvanceSplit.counts("CrucialShoot"))
    assert( ! AdvanceSplit.counts("Retreat"))
    assert( ! AdvanceSplit.counts("March"))
    assert( ! AdvanceSplit.counts("Search"))
  }

  test("clean ledger reports the all-clear") {
    AdvanceSplit.reset()
    assert(AdvanceSplit.summary().contains("none"))
    assert(AdvanceSplit.worstTechOnly == 0)
    assert(AdvanceSplit.worstDuelOnly == 0)
  }

  test("a release-window blip never reports") {
    AdvanceSplit.reset()
    (0 until AdvanceSplit.sustainedFrames - 1).foreach(f => AdvanceSplit.bumpTechOnly(1, "Dragoon", f))
    (0 until AdvanceSplit.sustainedFrames - 1).foreach(f => AdvanceSplit.bumpDuelOnly(2, "Dragoon", f))
    assert(AdvanceSplit.summary().contains("none"))
  }

  test("twelve consecutive tech-without-duel frames report once") {
    AdvanceSplit.reset()
    (0 until AdvanceSplit.sustainedFrames).foreach(f => AdvanceSplit.bumpTechOnly(7, "Dragoon", f))
    val report = AdvanceSplit.summary()
    assert(report.contains("Dragoon #7"))
    assert(report.contains("12f"))
    assert(report.contains("tech-without-duel"))
    assert(AdvanceSplit.worstTechOnly == AdvanceSplit.sustainedFrames)
    assert(AdvanceSplit.worstDuelOnly == 0)
  }

  test("a broken streak restarts the count") {
    AdvanceSplit.reset()
    (0 until AdvanceSplit.sustainedFrames - 1).foreach(f => AdvanceSplit.bumpDuelOnly(3, "Zealot", f))
    AdvanceSplit.bumpDuelOnly(3, "Zealot", 100)
    AdvanceSplit.bumpDuelOnly(3, "Zealot", 101)
    assert(AdvanceSplit.summary().contains("none"))
  }

  test("duel-without-tech tracks its own streak") {
    AdvanceSplit.reset()
    (0 until AdvanceSplit.sustainedFrames).foreach(f => AdvanceSplit.bumpDuelOnly(9, "Dragoon", f))
    val report = AdvanceSplit.summary()
    assert(report.contains("Dragoon #9"))
    assert(report.contains("duel-without-tech"))
    assert(AdvanceSplit.worstDuelOnly == AdvanceSplit.sustainedFrames)
    assert(AdvanceSplit.worstTechOnly == 0)
  }
}
