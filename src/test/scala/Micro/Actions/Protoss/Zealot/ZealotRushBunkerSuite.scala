package Micro.Actions.Protoss.Zealot

import org.scalatest.funsuite.AnyFunSuite

class ZealotRushBunkerSuite extends AnyFunSuite {

  test("a Terran bunker inside six tiles owns the rush like a cannon does") {
    // Owner order (Terran special case): bunkers eat repairs, so the
    // rush kills the workers first - but only the close ones. A bunker
    // inside six tiles with workers inside six means the workers die
    // first; a lone bunker inside six is the pick itself; anything
    // farther out keeps today's rules.
    val worker = ZealotRushTargets.RushPick(id = 1, distTiles = 5.0, staticDefense = false, walkCost = 40.0, isWorker = true, isBunker = false)
    val bunker = ZealotRushTargets.RushPick(id = 2, distTiles = 5.5, staticDefense = false, walkCost = 500.0, isWorker = false, isBunker = true)
    val farBunker = ZealotRushTargets.RushPick(id = 3, distTiles = 6.1, staticDefense = false, walkCost = 500.0, isWorker = false, isBunker = true)
    assert(ZealotRushTargets.rankStaticFirst(Seq(worker, bunker), vsTerran = true) == Some(1))
    assert(ZealotRushTargets.rankStaticFirst(Seq(bunker), vsTerran = true) == Some(2))
    assert(ZealotRushTargets.rankStaticFirst(Seq(farBunker, worker), vsTerran = true) == Some(1))
  }
}
