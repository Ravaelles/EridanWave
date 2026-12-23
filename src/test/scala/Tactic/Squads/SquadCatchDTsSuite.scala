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
}
