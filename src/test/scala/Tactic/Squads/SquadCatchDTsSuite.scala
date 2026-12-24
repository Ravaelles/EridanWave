package Tactic.Squads

import org.scalatest.funsuite.AnyFunSuite

class SquadCatchDTsSuite extends AnyFunSuite {

  test("a blade inside forty tiles of the main base pulls the catch home") {
    // Owner order 2026-12-23: any DT within 40 tiles of the main
    // base brings the main body back onto it, arrival window or not.
    assert(SquadCatchDTs.mainRadiusTiles == 40.0)
    assert(SquadCatchDTs.dtNearMain(distTiles = 40.0))
    assert(SquadCatchDTs.dtNearMain(distTiles = 0.0))
    assert( ! SquadCatchDTs.dtNearMain(distTiles = 40.1))
  }

  test("only a live, likely-still-there blade counts toward the catch") {
    // Review fix: the enemy pool holds fogged memories - a blade
    // scouted near main, then killed or departed, kept nearMain
    // true from its remembered tile and locked six warriors onto a
    // ghost, vetoes notwithstanding.
    assert(SquadCatchDTs.catchableBlade(alive = true, likelyStillThere = true))
    assert( ! SquadCatchDTs.catchableBlade(alive = true, likelyStillThere = false))
    assert( ! SquadCatchDTs.catchableBlade(alive = false, likelyStillThere = true))
    assert( ! SquadCatchDTs.catchableBlade(alive = false, likelyStillThere = false))
  }
}
