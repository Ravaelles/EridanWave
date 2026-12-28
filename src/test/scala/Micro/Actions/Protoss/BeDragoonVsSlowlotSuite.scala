package Micro.Actions.Protoss

import Utilities.Time.Minutes
import org.scalatest.funsuite.AnyFunSuite

class BeDragoonVsSlowlotSuite extends AnyFunSuite {

  test("a heavily wounded dragoon kites instead of planting, only under close melee threat (owner order 2026-12-28)") {
    // 1DragWounded_v_1Zeal trace: 12-HP dragoon planted at the
    // rendezvous, moved 0px in its last 25 frames, died. The
    // ungated first kite fled from spawn with no melee near -
    // the trigger radius is part of the kernel now.
    assert(BeDragoonVsSlowlot.slowlotKiteMaxHealth == 40)
    assert(BeDragoonVsSlowlot.slowlotKiteTriggerTiles == 3.0)
    assert(BeDragoonVsSlowlot.slowlotKiteMinFireTiles == 3.0)
    def kite(totalHealth: Int = 12, nearestMelee: Double = 2.0): Boolean =
      BeDragoonVsSlowlot.slowlotKiteApplies(totalHealth, nearestMelee)
    assert(kite())
    assert(kite(nearestMelee = 3.0))
    assert(kite(totalHealth = 40))
    assert( ! kite(totalHealth = 41))
    assert( ! kite(nearestMelee = 3.1))
    assert( ! kite(nearestMelee = Double.PositiveInfinity))
    // fire only ready gun at kite distance, never point-blank
    assert(BeDragoonVsSlowlot.slowlotKiteFireApplies(cooldownLeft = 0, distTiles = 3.0))
    assert(BeDragoonVsSlowlot.slowlotKiteFireApplies(cooldownLeft = 0, distTiles = 4.0))
    assert( ! BeDragoonVsSlowlot.slowlotKiteFireApplies(cooldownLeft = 1, distTiles = 4.0))
    assert( ! BeDragoonVsSlowlot.slowlotKiteFireApplies(cooldownLeft = 0, distTiles = 2.9))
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
