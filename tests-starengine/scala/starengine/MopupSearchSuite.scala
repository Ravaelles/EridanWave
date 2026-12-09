package starengine

import Micro.Actions.Combat.Decisioning.Combat.Search.{HuntBehavior, SearchBehavior}
import Micro.Targeting.SearchSpots
import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.mutable

/**
 * Lone mop-up search: a lone hull holding a stale ghost with no visible
 * enemies and no squad must walk instead of standing until the clock runs
 * out (the Drag_v_LingsUpg standstill: 2700 frames on one pixel). The
 * pilot mirrors the shipped ownership (SearchBehavior.shouldSearch) and
 * the shipped pick (ranked spots, roam on checked-out trails), with
 * pilot-owned memory like the stale-hunt suite: seen means inside our
 * own sight, fixes age in frames. A forming pack with no history holds
 * instead of roaming blind.
 */
class MopupSearchSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Hunt.name) }

  private val tilePx = 32.0

  /** Mirrors SearchBehavior.run + pickSpot over pilot-owned memory. */
  private class SearchPilot extends Pilot {
    var memory = Map.empty[Body, (Double, Double, Int)]
    var everSeen = Set.empty[Body]
    val seenTiles = new mutable.HashMap[(Int, Int), Int]()
    val rng = new scala.util.Random(7)

    /** Committed roam pick (mirrors the production latch): hold the
      * sampled spot through re-picks until arrival, then draw again. */
    var committed: Option[(Int, Int)] = None

    /** Whether the committed roam pick was unexplored when drawn. */
    var lastRoamUnexplored: Option[Boolean] = None

    private def tileOf(x: Double, y: Double): (Int, Int) = ((x / tilePx).toInt, (y / tilePx).toInt)

    override def direct(me: Body, world: World): Directive = {
      val sight = me.kind.sightPixels.toDouble
      world.foes.filter(f => f.alive && me.dist(f) <= sight).foreach { f =>
        memory += f -> (f.x, f.y, world.frame)
        everSeen += f
      }
      val (tx, ty) = tileOf(me.x, me.y)
      for (dx <- -7 to 7; dy <- -7 to 7) seenTiles((tx + dx, ty + dy)) = world.frame
      val visibleEnemies = world.foes.filter(f => f.alive && me.dist(f) <= sight)
      val freshExists = memory.exists { case (foe, (_, _, frame)) =>
        foe.alive && HuntBehavior.isFresh(world.frame - frame, foe.kind.isBuilding)
      }
      if ( ! SearchBehavior.shouldSearch(
        umsMode = true,
        isWarrior = true,
        isReaver = false,
        canMove = true,
        hasVisibleEnemies = visibleEnemies.nonEmpty,
        freshExists = freshExists,
        hasHistory = everSeen.nonEmpty)) return Hold

      val spots = memory.toSeq.flatMap { case (foe, (fx, fy, frame)) =>
        if (foe.alive && ! foe.kind.isWorker) Some((fx / tilePx).toInt, (fy / tilePx).toInt, frame) else None
      }
      val ranked = SearchSpots.rank(spots, spots.map(s => ((s._1, s._2), seenTiles.getOrElse((s._1, s._2), Int.MinValue))).toMap, world.frame)
      val assigned = SearchSpots.assign(Seq(0), ranked.filter { case (sx, sy) =>
        world.groundPathExists(me.x, me.y, sx * tilePx, sy * tilePx)
      })
      assigned.get(0) match {
        case Some((rx, ry)) => MoveTo(rx * tilePx, ry * tilePx)
        case None           =>
          // Endgame sweep (owner order, Drag_v_LingsUpg): fifty random
          // tiles through the shipped sweep order - unexplored
          // reachable ground first, sixty-plus tiles out second, the
          // assigned-half split still dividing the pack. The latch
          // above holds the drawn pick through arrival.
          committed = committed.filter { case (rx, ry) =>
            Math.hypot(me.x - rx * tilePx, me.y - ry * tilePx) >= 3 * tilePx
          }
          val dest = committed.orElse({
            val samples = (0 until SearchBehavior.roamSamples).map(_ =>
              (rng.nextInt(64), rng.nextInt(64))).filter { case (gx, gy) =>
              world.groundPathExists(me.x, me.y, gx * tilePx, gy * tilePx)
            }
            val sweep = SearchSpots.sweep(
              samples.map { case (gx, gy) => SearchSpots.SweepSpot(
                gx,
                gy,
                seenTiles.contains((gx, gy)),
                Math.hypot(me.x - (gx * tilePx + 15.0), me.y - (gy * tilePx + 15.0)) / tilePx,
                reachable = true) },
              SearchSpots.sweepDistantTiles)
            val pick = SearchSpots.assign(Seq(0), sweep.map(s => (s.x, s.y))).get(0)
            pick.foreach { case (rx, ry) =>
              lastRoamUnexplored = Some( ! seenTiles.contains((rx, ry)))
            }
            pick
          })
          committed = dest
          dest match {
            case Some((rx, ry)) => MoveTo(rx * tilePx, ry * tilePx)
            case None           => Hold
          }
      }
    }
  }

  test("a lone hull with a stale ghost and no visible foes walks instead of standing") {
    val dragoon = new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    val lurker = new Body(Zerg.Zergling, 3000.0, 0.0, Zerg.Zergling.maxTotalHealth)
    val pilot = new SearchPilot
    // Pre-seeded stale memory: seen 500 frames ago at (400, 0), long cold.
    pilot.memory += lurker -> (400.0, 0.0, -500)
    pilot.everSeen += lurker
    val world = new World(Seq(dragoon), Seq(lurker),
      Map(dragoon -> pilot, lurker -> new Pilots.Hold), Seq.empty)
    val x0 = dragoon.x
    val y0 = dragoon.y
    var minDistToSpot = Double.PositiveInfinity
    while (world.frame < 1200 && dragoon.alive) {
      world.step()
      minDistToSpot = Math.min(minDistToSpot, Math.hypot(dragoon.x - 400.0, dragoon.y - 0.0))
    }
    val moved = Math.hypot(dragoon.x - x0, dragoon.y - y0)
    println(s"DIAG search moved=${moved.toInt}px closestToSpot=${minDistToSpot.toInt}px frames=${world.frame}")
    assert(moved > 200.0, "the lone hull stood on its ghost instead of walking it down")
    // Walks the memory down to visual confirmation, then roams on: the
    // spot counts as checked once our own vision covers it, so the hull
    // does not pose on a verified-empty pixel.
    assert(minDistToSpot < 280.0, "the walk never reached visual range of the remembered spot")
  }

  test("a forming pack with no history holds instead of roaming blind") {
    val dragoon = new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    val pilot = new SearchPilot
    val world = new World(Seq(dragoon), Seq.empty,
      Map(dragoon -> pilot), Seq.empty)
    while (world.frame < 300 && dragoon.alive) world.step()
    val moved = Math.hypot(dragoon.x - 0.0, dragoon.y - 0.0)
    println(s"DIAG forming moved=${moved.toInt}px")
    assert(moved == 0.0, "a pack with nothing ever seen roamed blind instead of dressing out")
  }

  test("the endgame roam walks unexplored roads first, not the nearest stale ground") {
    // Owner order (Drag_v_LingsUpg endgame sweep, pass a): unseen
    // ground first, always - a close fog tile beats a far roam. Stale
    // close memory walks down first (the duel's own vintage), then the
    // roam draws its first pick from unseen roads.
    val dragoon = new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    val lurker = new Body(Zerg.Zergling, 3000.0, 0.0, Zerg.Zergling.maxTotalHealth)
    val pilot = new SearchPilot
    pilot.memory += lurker -> (400.0, 0.0, -500)
    pilot.everSeen += lurker
    val world = new World(Seq(dragoon), Seq(lurker),
      Map(dragoon -> pilot, lurker -> new Pilots.Hold), Seq.empty)
    while (world.frame < 600 && dragoon.alive && pilot.lastRoamUnexplored.isEmpty) {
      world.step()
    }
    println(s"DIAG first-roam unexplored=${pilot.lastRoamUnexplored} frames=${world.frame}")
    assert(pilot.lastRoamUnexplored.contains(true), "the first roam pick walked settled ground instead of unseen roads")
  }

  test("with no unexplored road left the roam commits sixty-plus tiles out") {
    // Owner order (Drag_v_LingsUpg endgame sweep, pass b): re-picking
    // nearby just re-mills the same ground while real trails wait
    // across the map. The whole grid reads explored, so the sweep must
    // walk sixty-plus tiles out instead of posing.
    val dragoon = new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    val lurker = new Body(Zerg.Zergling, 3000.0, 0.0, Zerg.Zergling.maxTotalHealth)
    val pilot = new SearchPilot
    pilot.memory += lurker -> (400.0, 0.0, -500)
    pilot.everSeen += lurker
    for (gx <- 0 until 64; gy <- 0 until 64) pilot.seenTiles((gx, gy)) = 0
    val world = new World(Seq(dragoon), Seq(lurker),
      Map(dragoon -> pilot, lurker -> new Pilots.Hold), Seq.empty)
    var furthest = 0.0
    while (world.frame < 1500 && dragoon.alive) {
      world.step()
      furthest = Math.max(furthest, Math.hypot(dragoon.x - 0.0, dragoon.y - 0.0))
    }
    println(s"DIAG far-roam furthest=${furthest.toInt}px frames=${world.frame}")
    assert(furthest > 60.0 * tilePx - 10.0, "the roam re-picked nearby instead of committing sixty-plus tiles out")
  }
}
