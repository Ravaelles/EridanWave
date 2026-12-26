package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Combat.Maneuvering.WorkerAvoidDT
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Worker DT-dodge (owner orders 2026-12-23 + 2026-12-26): miners
 * hold until the blade closes, never flee without a blade inside
 * seven edge tiles, and rally to the nearest base heart instead
 * of along the raw away-ray (which drove DaQin-trace workers out
 * of the main base straight under the enemy army). The pilot
 * mirrors the shipped WorkerAvoidDT seam (gate 7.0, close trigger
 * 3.5, damage radius 8.0 capped by the gate, heart rally);
 * the control is the pre-fix flat 6.0 center-radius away-ray.
 * Edge distance uses the house center-minus-both-boxes
 * approximation; damagedRecently mirrors as hp below max.
 */
class WorkerAvoidDTSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Worker.name + StarEngineTags.DT.name) }

  private val heart = (300.0, 400.0)

  private def edgeTiles(me: Body, foe: Body): Double =
    (me.dist(foe) - me.kind.dimensionMax - foe.kind.dimensionMax) / 32.0

  private class MinerPilot(treated: Boolean) extends Pilot {
    var firstFleeEdgeTiles: Option[Double] = None

    override def direct(me: Body, world: World): Directive = {
      val dt = world.foes.view.filter(f => f.alive && f.kind == Protoss.DarkTemplar).reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b)
      dt match {
        case Some(blade) =>
          val edge = edgeTiles(me, blade)
          val damaged = me.hp < me.kind.maxTotalHealth
          val fires =
            if (treated) WorkerAvoidDT.avoidGateApplies(edge) &&
              (WorkerAvoidDT.inAvoidRange(edge) || WorkerAvoidDT.damageFleeRange(edge, damaged))
            else edge <= 6.0
          val fleeing = WorkerAvoidDT.fleeLatched(1, fires, releases = false)
          if (fleeing) {
            if (firstFleeEdgeTiles.isEmpty) firstFleeEdgeTiles = Some(edge)
            if (treated) {
              val dest = WorkerAvoidDT.fleeDest(Pixel(me.x.toInt, me.y.toInt),
                Pixel(blade.x.toInt, blade.y.toInt), Seq(Pixel(heart._1.toInt, heart._2.toInt)))
              MoveTo(dest.x.toDouble, dest.y.toDouble)
            } else {
              val dx = me.x - blade.x
              val dy = me.y - blade.y
              val dist = math.sqrt(dx * dx + dy * dy)
              if (dist > 0) MoveTo(me.x + dx / dist * WorkerAvoidDT.fleeTiles * 32.0,
                                   me.y + dy / dist * WorkerAvoidDT.fleeTiles * 32.0)
              else Hold
            }
          } else Hold // gathering: the line keeps working until the blade is inside the berth
        case _ => Hold
      }
    }
  }

  private def run(treated: Boolean): (Option[Double], Double) = {
    Utilities.Latches.resetAll()
    val probe = new Body(Protoss.Probe, 300.0, 0.0, Protoss.Probe.maxTotalHealth)
    val dt = new Body(Protoss.DarkTemplar, 700.0, 0.0, Protoss.DarkTemplar.maxTotalHealth)
    dt.cloaked = true
    val pilot = new MinerPilot(treated)
    val world = new World(Seq(probe), Seq(dt),
      Map(probe -> pilot, dt -> new Pilots.ZombieAttack(_.ours, (300.0, 0.0))), Seq.empty)
    var i = 0
    while (i < 1500 && pilot.firstFleeEdgeTiles.isEmpty) { world.step(); i += 1 }
    i = 0
    while (i < 600 && probe.alive) { world.step(); i += 1 }
    (pilot.firstFleeEdgeTiles, probe.y)
  }

  test("a miner holds until the blade is inside 3.5 edge tiles, then rallies to the base heart") {
    assert(WorkerAvoidDT.avoidGateTiles == 7.0)
    assert(WorkerAvoidDT.avoidTiles == 3.5)
    val (treatedEdge, treatedY) = run(treated = true)
    val (controlEdge, controlY) = run(treated = false)
    println(s"DIAG treated firstFleeEdge=${treatedEdge.map(d => f"$d%.2f")} endY=${treatedY.toInt}; " +
      s"control firstFleeEdge=${controlEdge.map(d => f"$d%.2f")} endY=${controlY.toInt}")
    assert(treatedEdge.exists(_ <= 3.6), "the miner scattered before the blade actually closed in")
    assert(treatedEdge.exists(_ > 2.5), "the miner never held ground at all - the scenario does not discriminate")
    assert(controlEdge.exists(d => d >= 5.5 && d <= 6.1), "the wide-radius control never fled early - the scenario does not discriminate")
    // treated rallies south to the base heart; the away-ray control
    // runs west/east along the army's road instead
    assert(treatedY > 150.0, "treated miner did not rally toward the base heart")
    assert(controlY < 100.0, "away-ray control rallied to the heart anyway - the scenario does not discriminate")
  }

  private class BuilderPilot(siteX: Double, builderRadius: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val dt = world.foes.view.filter(f => f.alive && f.kind == Protoss.DarkTemplar).reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b)
      dt match {
        case Some(blade) =>
          val edge = edgeTiles(me, blade)
          val fires = if (builderRadius) WorkerAvoidDT.inAvoidRangeFor(edge, isBuilder = true)
                      else WorkerAvoidDT.inAvoidRangeFor(edge, isBuilder = false)
          val latched = WorkerAvoidDT.fleeLatched(3, fires, releases = edge > WorkerAvoidDT.avoidGateTiles && me.hp == me.kind.maxTotalHealth)
          if (latched) {
            val dest = WorkerAvoidDT.fleeDest(Pixel(me.x.toInt, me.y.toInt),
              Pixel(blade.x.toInt, blade.y.toInt), Seq(Pixel(heart._1.toInt, heart._2.toInt)))
            MoveTo(dest.x.toDouble, dest.y.toDouble)
          } else MoveTo(siteX, me.y)
        case None => MoveTo(siteX, me.y)
      }
    }
  }

  test("a builder turns for the heart a full tile before a miner would") {
    // Owner order 2026-12-26: the site road passes a waiting blade;
    // the builder (4.5 tiles) turns earlier than a miner (3.5).
    def runBuilder(builderRadius: Boolean): Double = {
      // returns the closest edge distance the probe ever closed to
      val probe = new Body(Protoss.Probe, 0.0, 0.0, Protoss.Probe.maxTotalHealth)
      val dt = new Body(Protoss.DarkTemplar, 450.0, 0.0, Protoss.DarkTemplar.maxTotalHealth)
      dt.cloaked = true
      def pilot = new BuilderPilot(siteX = 600.0, builderRadius)
      val world = new World(Seq(probe), Seq(dt),
        Map(probe -> pilot, dt -> new Pilots.Hold), Seq.empty)
      var minEdge = Double.PositiveInfinity
      var i = 0
      while (i < 900) {
        world.step()
        minEdge = math.min(minEdge, edgeTiles(probe, dt))
        i += 1
      }
      minEdge
    }
    val builderMinEdge = runBuilder(builderRadius = true)
    val minerMinEdge = runBuilder(builderRadius = false)
    println(s"DIAG builder minEdge=${builderMinEdge} minerRadius minEdge=${minerMinEdge}")
    assert(builderMinEdge > 4.0, "builder-radius probe closed inside the miner berth before turning")
    assert(minerMinEdge < 3.6, "miner-radius control never closed to its trigger - the scenario does not discriminate")
  }
}
