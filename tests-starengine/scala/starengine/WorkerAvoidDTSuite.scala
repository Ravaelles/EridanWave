package starengine

import Micro.Actions.Combat.Maneuvering.WorkerAvoidDT
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Worker DT-dodge distance (owner order 2026-12-23): miners used
 * to scatter at ~6 tiles from an undetected blade, as if before a
 * nuclear strike - the blade must actually close on the line
 * first. The pilot mirrors the SHIPPED miner leg
 * (WorkerAvoidDT: edge-distance trigger at 3.5 tiles, latched,
 * 10-tile escape stride - review fix: the old pilot measured the
 * generic AvoidDarkTemplar center-distance read a gathering
 * miner never uses) against a wide-radius control: same geometry
 * twice, first flee frame is the verdict. Edge distance uses the
 * house center-minus-both-boxes approximation.
 */
class WorkerAvoidDTSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Worker.name + StarEngineTags.DT.name) }

  private def edgeTiles(me: Body, foe: Body): Double =
    (me.dist(foe) - me.kind.dimensionMax - foe.kind.dimensionMax) / 32.0

  private class MinerPilot(radiusTiles: Double) extends Pilot {
    var firstFleeEdgeTiles: Option[Double] = None

    override def direct(me: Body, world: World): Directive = {
      val dt = world.foes.view.filter(f => f.alive && f.kind == Protoss.DarkTemplar).reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b)
      dt match {
        case Some(blade) =>
          val edge = edgeTiles(me, blade)
          val fires = edge <= radiusTiles
          val fleeing = WorkerAvoidDT.fleeLatched(1, fires, releases = false)
          if (fleeing) {
            if (firstFleeEdgeTiles.isEmpty) firstFleeEdgeTiles = Some(edge)
            val dx = me.x - blade.x
            val dy = me.y - blade.y
            val dist = math.sqrt(dx * dx + dy * dy)
            if (dist > 0) MoveTo(me.x + dx / dist * WorkerAvoidDT.fleeTiles * 32.0,
                                 me.y + dy / dist * WorkerAvoidDT.fleeTiles * 32.0)
            else Hold
          } else Hold // gathering: the line keeps working until the blade is inside the berth
        case _ => Hold
      }
    }
  }

  private def run(radiusTiles: Double): Option[Double] = {
    Utilities.Latches.resetAll()
    val probe = new Body(Protoss.Probe, 300.0, 0.0, Protoss.Probe.maxTotalHealth)
    val dt = new Body(Protoss.DarkTemplar, 700.0, 0.0, Protoss.DarkTemplar.maxTotalHealth)
    dt.cloaked = true
    val pilot = new MinerPilot(radiusTiles)
    val world = new World(Seq(probe), Seq(dt),
      Map(probe -> pilot, dt -> new Pilots.ZombieAttack(_.ours, (300.0, 0.0))), Seq.empty)
    while (world.frame < 900 && pilot.firstFleeEdgeTiles.isEmpty) world.step()
    pilot.firstFleeEdgeTiles
  }

  test("a miner holds until the blade is inside 3.5 edge tiles, not six") {
    assert(WorkerAvoidDT.avoidTiles == 3.5)
    val treated = run(WorkerAvoidDT.avoidTiles)
    val control = run(6.0)
    println(s"DIAG treated firstFleeEdge=${treated.map(d => f"$d%.2f")} control firstFleeEdge=${control.map(d => f"$d%.2f")}")
    assert(treated.exists(_ <= 3.6), "the miner scattered before the blade actually closed in")
    assert(treated.exists(_ > 2.5), "the miner never held ground at all - the scenario does not discriminate")
    assert(control.exists(d => d >= 5.5 && d <= 6.1), "the wide-radius control never fled early - the scenario does not discriminate")
  }
}
