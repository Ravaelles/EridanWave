package Micro.Actions.Protoss.ReaverShuttle

import org.scalatest.funsuite.AnyFunSuite

// Adapted port from f/dropped-messy-2026: only the
// ReaverShuttleStaticAttack rows (same kernels in this tree).
// Ferry/Pair/Reboard rows dropped - those objects do not exist
// here (shuttle-pair doctrine was not ported; survival rides
// BeShuttle in this tree).
class ReaverShuttleGatesSuite extends AnyFunSuite {

  test("a threatened landing aborts the static attack") {
    assert(ReaverShuttleStaticAttack.shouldLand(distTiles = 11.9, attackedAtLanding = false, threatDistTiles = 99.0, wound01 = 0.0))
    assert( ! ReaverShuttleStaticAttack.shouldLand(distTiles = 12.0, attackedAtLanding = false, threatDistTiles = 99.0, wound01 = 0.0))
    assert( ! ReaverShuttleStaticAttack.shouldLand(distTiles = 5.0, attackedAtLanding = true, threatDistTiles = 99.0, wound01 = 0.0))
    assert( ! ReaverShuttleStaticAttack.shouldLand(distTiles = 5.0, attackedAtLanding = false, threatDistTiles = 4.0, wound01 = 0.0))
    assert(ReaverShuttleStaticAttack.shouldLand(distTiles = 5.0, attackedAtLanding = false, threatDistTiles = 4.01, wound01 = 0.0))
  }

  test("the safety margin grows with wounds") {
    assert(ReaverShuttleStaticAttack.marginTiles(0.0) == 4.0)
    assert(ReaverShuttleStaticAttack.marginTiles(1.0) == 10.0)
    assert( ! ReaverShuttleStaticAttack.shouldLand(distTiles = 5.0, attackedAtLanding = false, threatDistTiles = 9.0, wound01 = 1.0))
    assert(ReaverShuttleStaticAttack.shouldLand(distTiles = 5.0, attackedAtLanding = false, threatDistTiles = 10.01, wound01 = 1.0))
  }

  test("a Reaver inside the reach of an outranged static backs off to max reach") {
    assert(ReaverShuttleStaticAttack.advantageBackoff(ourRangeTiles = 8.0, staticRangeTiles = 7.0, distTiles = 6.17))
    assert(ReaverShuttleStaticAttack.advantageBackoff(ourRangeTiles = 8.0, staticRangeTiles = 7.0, distTiles = 7.0))
    assert( ! ReaverShuttleStaticAttack.advantageBackoff(ourRangeTiles = 8.0, staticRangeTiles = 7.0, distTiles = 7.5))
    assert( ! ReaverShuttleStaticAttack.advantageBackoff(ourRangeTiles = 8.0, staticRangeTiles = 7.0, distTiles = 8.0))
    assert( ! ReaverShuttleStaticAttack.advantageBackoff(ourRangeTiles = 7.0, staticRangeTiles = 8.0, distTiles = 6.0))
    assert( ! ReaverShuttleStaticAttack.advantageBackoff(ourRangeTiles = 8.0, staticRangeTiles = 8.0, distTiles = 7.0))
  }
}
