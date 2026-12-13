package Micro.Actions.Protoss.Zealot

import org.scalatest.funsuite.AnyFunSuite

class ZealotRushTargetsSuite extends AnyFunSuite {

  test("cannons and sunkens inside eight tiles outrank everything") {
    // Owner order (Steamhammer): zealots that decided to chew a Sunken
    // Colony farmed workers instead - the cheapest-HP pick aims a drone
    // past the guns. A cannon or sunken inside eight tiles owns the pick
    // (nearest such first); only with no static in reach does the old
    // cheapest-walk rule run.
    val drone = ZealotRushTargets.RushPick(id = 1, distTiles = 0.5, staticDefense = false, walkCost = 40.0)
    val sunken = ZealotRushTargets.RushPick(id = 2, distTiles = 7.9, staticDefense = true, walkCost = 320.0)
    val farSunken = ZealotRushTargets.RushPick(id = 3, distTiles = 8.1, staticDefense = true, walkCost = 300.0)
    assert(ZealotRushTargets.rankStaticFirst(Seq(drone, sunken, farSunken)) == Some(2))
    assert(ZealotRushTargets.rankStaticFirst(Seq(drone, farSunken)) == Some(1))
    assert(ZealotRushTargets.rankStaticFirst(Seq.empty) == None)
  }
}
