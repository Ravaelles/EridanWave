package starengine

import Micro.Actions.Combat.Maneuvering.AvoidDarkTemplar
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Worker DT-dodge distance (owner order 2026-12-23): miners used
 * to scatter at ~6 tiles from an undetected blade, as if before a
 * nuclear strike - the blade must actually close on the line
 * first. The pilot mirrors the production unseen-blade read
 * (AvoidDarkTemplar.avoidTilesFor(worker) + unseenBonusTiles,
 * shipped kernels) against the pre-fix 6.0 effective radius as
 * control: same geometry twice, first flee frame is the verdict.
 */
class WorkerAvoidDTSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Worker.name + StarEngineTags.DT.name) }

  private class MinerPilot(radiusTiles: Double) extends Pilot {
    var firstFleeDistTiles: Option[Double] = None

    override def direct(me: Body, world: World): Directive = {
      val dt = world.foes.view.filter(f => f.alive && f.kind == Protoss.DarkTemplar).reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b)
      dt match {
        case Some(blade) if me.dist(blade) / 32.0 <= radiusTiles =>
          if (firstFleeDistTiles.isEmpty) firstFleeDistTiles = Some(me.dist(blade) / 32.0)
          val dx = me.x - blade.x
          val dy = me.y - blade.y
          val dist = math.sqrt(dx * dx + dy * dy)
          if (dist > 0) MoveTo(me.x + dx / dist * AvoidDarkTemplar.fleeTiles * 32.0,
                               me.y + dy / dist * AvoidDarkTemplar.fleeTiles * 32.0)
          else Hold
        case _ => Hold // gathering: the line keeps working until the blade is inside the berth
      }
    }
  }

  private def run(radiusTiles: Double): Option[Double] = {
    val probe = new Body(Protoss.Probe, 300.0, 0.0, Protoss.Probe.maxTotalHealth)
    val dt = new Body(Protoss.DarkTemplar, 700.0, 0.0, Protoss.DarkTemplar.maxTotalHealth)
    dt.cloaked = true
    val pilot = new MinerPilot(radiusTiles)
    val world = new World(Seq(probe), Seq(dt),
      Map(probe -> pilot, dt -> new Pilots.ZombieAttack(_.ours, (300.0, 0.0))), Seq.empty)
    while (world.frame < 900 && pilot.firstFleeDistTiles.isEmpty) world.step()
    pilot.firstFleeDistTiles
  }

  test("a miner holds until the blade is inside four tiles, not six") {
    val productionRadius = AvoidDarkTemplar.avoidTilesFor(isWorker = true) + AvoidDarkTemplar.unseenBonusTiles
    val treated = run(productionRadius)
    val control = run(6.0)
    println(s"DIAG treated firstFlee=${treated.map(d => f"$d%.2f")} control firstFlee=${control.map(d => f"$d%.2f")}")
    assert(treated.exists(_ <= 4.3), "the miner scattered before the blade actually closed in")
    assert(treated.exists(_ > 3.0), "the miner never held ground at all - the scenario does not discriminate")
    assert(control.exists(_ >= 5.5), "the wide-radius control never fled early - the scenario does not discriminate")
  }
}
