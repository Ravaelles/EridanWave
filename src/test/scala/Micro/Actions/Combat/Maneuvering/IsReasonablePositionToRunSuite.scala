package Micro.Actions.Combat.Maneuvering

import Mathematics.Points.{Pixel, Tile}
import org.scalatest.funsuite.AnyFunSuite

class IsReasonablePositionToRunSuite extends AnyFunSuite {

  test("only large ground units keep clear") {
    assert(IsReasonablePositionToRun.applies(isLarge = true, flying = false))
    assert( ! IsReasonablePositionToRun.applies(isLarge = false, flying = false))
    assert( ! IsReasonablePositionToRun.applies(isLarge = true, flying = true))
  }

  test("minerals keep 2.1 tiles, geysers 3.6 - above the owner 2.0/3.0 floors") {
    assert(IsReasonablePositionToRun.mineralClearTiles == 2.1)
    assert(IsReasonablePositionToRun.geyserClearTiles == 3.6)
    assert(IsReasonablePositionToRun.mineralClearTiles >= 2.0)
    assert(IsReasonablePositionToRun.geyserClearTiles >= 3.0)
  }

  test("the lookup net covers the widest ring plus one") {
    assert(IsReasonablePositionToRun.lookupRadiusTiles == 5)
    assert(IsReasonablePositionToRun.lookupRadiusTiles * 32.0 >
      IsReasonablePositionToRun.geyserClearTiles * 32.0)
    assert(IsReasonablePositionToRun.lookupRadiusTiles * 32.0 >
      IsReasonablePositionToRun.mineralClearTiles * 32.0)
  }

  test("mineral ring boundary") {
    assert( ! IsReasonablePositionToRun.clearOfResources(Pixel(0, 0), Seq(Pixel(67, 0)), Seq.empty))
    assert(IsReasonablePositionToRun.clearOfResources(Pixel(0, 0), Seq(Pixel(68, 0)), Seq.empty))
  }

  test("geyser ring boundary") {
    assert( ! IsReasonablePositionToRun.clearOfResources(Pixel(0, 0), Seq.empty, Seq(Pixel(115, 0))))
    assert(IsReasonablePositionToRun.clearOfResources(Pixel(0, 0), Seq.empty, Seq(Pixel(116, 0))))
  }

  test("minerals and geysers veto independently") {
    val nearMineral = Pixel(0, 30)
    val nearGeyser = Pixel(30, 0)
    val far = Pixel(500, 500)
    assert( ! IsReasonablePositionToRun.clearOfResources(Pixel(0, 0), Seq(nearMineral, far), Seq(far)))
    assert( ! IsReasonablePositionToRun.clearOfResources(Pixel(0, 0), Seq(far), Seq(far, nearGeyser)))
    assert(IsReasonablePositionToRun.clearOfResources(Pixel(0, 0), Seq(far), Seq(far)))
    assert(IsReasonablePositionToRun.clearOfResources(Pixel(0, 0), Seq.empty, Seq.empty))
  }

  test("the mineral push lands on the away-ray and settles") {
    val pushed = IsReasonablePositionToRun.pushClear(Pixel(10, 0), Seq(Pixel(0, 0)), Seq.empty)
    assert(pushed == Pixel(67, 0))
    assert(IsReasonablePositionToRun.pushClear(pushed, Seq(Pixel(0, 0)), Seq.empty) == pushed)
  }

  test("the geyser push strides past it, onto the away-ray") {
    val pushed = IsReasonablePositionToRun.pushClear(Pixel(10, 0), Seq.empty, Seq(Pixel(0, 0)))
    assert(pushed == Pixel(115, 0))
    assert(IsReasonablePositionToRun.pushClear(pushed, Seq.empty, Seq(Pixel(0, 0))) == pushed)
  }

  test("a far-but-inside-ring geyser still vetoes - the adjacent9 trap") {
    // The old adjacent9 lookup never saw past ~1 tile, so a spot 2.2
    // tiles out passed unpushed. The kernel always vetoed it; the fix
    // is the widened net, pinned by lookupRadiusTiles above.
    assert( ! IsReasonablePositionToRun.clearOfResources(Pixel(150, 0), Seq.empty, Seq(Pixel(80, 0))))
    val pushed = IsReasonablePositionToRun.pushClear(Pixel(150, 0), Seq.empty, Seq(Pixel(80, 0)))
    assert(pushed == Pixel(195, 0))
    assert(IsReasonablePositionToRun.pushClear(pushed, Seq.empty, Seq(Pixel(80, 0))) == pushed)
  }

  test("mineral clusters split past the gap, join inside it") {
    // Owner order (Drag_v_Zeal): the pre-game mineral list clusters by
    // proximity - one base reads as one cluster, separate bases split.
    assert(IsReasonablePositionToRun.clusterGapTiles == 5.0)
    val left = Seq(Pixel(0, 0), Pixel(2 * 32, 0), Pixel(0, 2 * 32))
    val right = Seq(Pixel(20 * 32, 0), Pixel(20 * 32 + 32, 0))
    val split = IsReasonablePositionToRun.clusterMinerals(left ++ right, IsReasonablePositionToRun.clusterGapTiles)
    assert(split.size == 2)
    assert(split.flatten.toSet == (left ++ right).toSet)
    // A chain links through the middle: every patch reaches every
    // other one, so the line reads as one base.
    val chain = Seq(Pixel(0, 0), Pixel(4 * 32, 0), Pixel(8 * 32, 0))
    assert(IsReasonablePositionToRun.clusterMinerals(chain, IsReasonablePositionToRun.clusterGapTiles).size == 1)
    // Past the gap the same two patches read as two bases.
    assert(IsReasonablePositionToRun.clusterMinerals(Seq(Pixel(0, 0), Pixel(6 * 32, 0)), IsReasonablePositionToRun.clusterGapTiles).size == 2)
  }

  test("the medoid is the most surrounded patch, ties break low") {
    // Owner order (Drag_v_Zeal): the middle mineral is the medoid - the
    // patch with the least ground to cover to all the others.
    val cross = Seq(Pixel(32, 32), Pixel(0, 32), Pixel(64, 32), Pixel(32, 0), Pixel(32, 64))
    assert(IsReasonablePositionToRun.medoid(cross) == Pixel(32, 32))
    // Equal totals settle deterministically on the lower corner.
    assert(IsReasonablePositionToRun.medoid(Seq(Pixel(64, 0), Pixel(0, 0))) == Pixel(0, 0))
  }

  test("no cluster medoid inside six tiles") {
    // Owner order (Drag_v_Zeal): never stand within six tiles of the
    // middle of a mineral cluster - the whole pocket is banned, not
    // just the rings around single patches.
    assert(IsReasonablePositionToRun.clusterClearTiles == 6.0)
    val medoid = Pixel(10 * 32, 10 * 32)
    assert( ! IsReasonablePositionToRun.clearOfClusters(Pixel(10 * 32, 10 * 32 - 191), Seq(medoid)))
    assert(IsReasonablePositionToRun.clearOfClusters(Pixel(10 * 32, 10 * 32 - 192), Seq(medoid)))
    assert(IsReasonablePositionToRun.clearOfClusters(Pixel(0, 0), Seq.empty))
  }

  test("a wall next door vetoes, open ground passes") {
    // Owner order (Drag_v_Zeal): never rest within 0.8 tiles of
    // unwalkable ground - the tile grid reads it as the 3x3 around the
    // spot, so hugging a wall never designates the run.
    assert(IsReasonablePositionToRun.wallRingTiles == 1)
    val open: Tile => Boolean = _ => true
    assert(IsReasonablePositionToRun.wallMarginClear(Pixel(5 * 32, 5 * 32), open))
    val wallWest: Tile => Boolean = t => t.x >= 5
    assert( ! IsReasonablePositionToRun.wallMarginClear(Pixel(5 * 32 + 16, 5 * 32 + 16), wallWest))
    assert(IsReasonablePositionToRun.wallMarginClear(Pixel(6 * 32 + 16, 5 * 32 + 16), wallWest))
  }

  test("a pocket with nowhere to walk reads unreasonable, open ground does not") {
    // Owner order (Drag_v_Zeal): a dead end is a spot with no walkable
    // ground inside ten tiles onward - entering means dying, so the
    // check refuses it before the legs commit.
    assert(IsReasonablePositionToRun.openHorizonTiles == 10.0)
    val open: Tile => Boolean = _ => true
    val foe = Pixel(-20 * 32, 0)
    assert(IsReasonablePositionToRun.openEscape(Pixel(0, 0), foe, open))
    val pocket: Tile => Boolean = t => t.x == 0 && t.y <= 0
    assert( ! IsReasonablePositionToRun.openEscape(Pixel(0, 0), foe, pocket))
  }

  test("check refuses each trap, passes clean ground") {
    // Owner order (Drag_v_Zeal): one method for every flee - AvoidDT and
    // KiteAway read the same verdict, so no leg walks the duel into a
    // pocket the other one already bans.
    val open: Tile => Boolean = _ => true
    val foe = Pixel(-20 * 32, 0)
    val medoid = Pixel(10 * 32, 10 * 32)
    assert(IsReasonablePositionToRun.check(Pixel(0, 0), foe, open, Seq.empty, Seq.empty, Seq.empty))
    assert( ! IsReasonablePositionToRun.check(Pixel(0, 0), foe, open, Seq(Pixel(30, 0)), Seq.empty, Seq.empty))
    assert( ! IsReasonablePositionToRun.check(Pixel(0, 0), foe, open, Seq.empty, Seq(Pixel(30, 0)), Seq.empty))
    assert( ! IsReasonablePositionToRun.check(Pixel(0, 0), foe, open, Seq.empty, Seq.empty, Seq(Pixel(0, 30))))
    assert( ! IsReasonablePositionToRun.check(Pixel(0, 0), foe, _ => false, Seq.empty, Seq.empty, Seq.empty))
    val pocket: Tile => Boolean = t => t.x == 0 && t.y <= 0
    assert( ! IsReasonablePositionToRun.check(Pixel(0, 0), foe, pocket, Seq.empty, Seq.empty, Seq.empty))
    val wallWest: Tile => Boolean = t => t.x >= 0
    assert( ! IsReasonablePositionToRun.check(Pixel(16, 16), foe, wallWest, Seq.empty, Seq.empty, Seq.empty))
    assert( ! IsReasonablePositionToRun.check(Pixel(10 * 32, 10 * 32 - 100), foe, open, Seq.empty, Seq.empty, Seq(medoid)))
    assert(IsReasonablePositionToRun.check(Pixel(40 * 32, 0), foe, open, Seq.empty, Seq.empty, Seq(medoid)))
  }
}
