package Micro.Actions.Protoss

import Utilities.Time.Minutes
import org.scalatest.funsuite.AnyFunSuite

class BeDragoonVsSlowlotSuite extends AnyFunSuite {

  test("a heavily wounded dragoon kites instead of planting (owner order 2026-12-28)") {
    // 1DragWounded_v_1Zeal trace: 12-HP dragoon planted at the
    // rendezvous, moved 0px in its last 25 frames, died.
    assert(BeDragoonVsSlowlot.slowlotKiteMaxHealth == 40)
    assert(BeDragoonVsSlowlot.slowlotKiteApplies(totalHealth = 12))
    assert(BeDragoonVsSlowlot.slowlotKiteApplies(totalHealth = 40))
    assert(BeDragoonVsSlowlot.slowlotKiteApplies(totalHealth = 0))
    assert( ! BeDragoonVsSlowlot.slowlotKiteApplies(totalHealth = 41))
    assert( ! BeDragoonVsSlowlot.slowlotKiteApplies(totalHealth = 180))
  }

  test("the slowlot branch is PvP-only and needs an actual slow zealot") {
    // Owner order 2026-12-26: the branch fired vs Terran (Terminus
    // trace f6272) because forall on an empty threat set is vacuous
    // truth and no race gate existed. Slowlot = zealot without speed.
    def applies(isDragoon: Boolean = true, frame: Int = Minutes(3)(), enemyIsProtoss: Boolean = true,
                threatCount: Int = 2, slowlotCount: Int = 1,
                allThreatsProbeOrZealot: Boolean = true, enemyHasZealotSpeed: Boolean = false): Boolean =
      BeDragoonVsSlowlot.slowlotBranchApplies(
        isDragoon, frame, enemyIsProtoss, threatCount, slowlotCount, allThreatsProbeOrZealot, enemyHasZealotSpeed)
    assert(applies())
    // Terran/Zerg: never, whatever the threat set looks like
    assert( ! applies(enemyIsProtoss = false))
    // no threats at all: the old vacuous-truth hijack
    assert( ! applies(threatCount = 0, slowlotCount = 0))
    // threats but no slow zealot among them (probes only / speed done)
    assert( ! applies(slowlotCount = 0))
    assert( ! applies(enemyHasZealotSpeed = true))
    // anything else in the threat pack (dragoon/stalker pressure) disqualifies
    assert( ! applies(allThreatsProbeOrZealot = false))
    // opening window and hull class
    assert( ! applies(frame = Minutes(7)()))
    assert(applies(frame = Minutes(7)() - 1))
    assert( ! applies(isDragoon = false))
  }
}
