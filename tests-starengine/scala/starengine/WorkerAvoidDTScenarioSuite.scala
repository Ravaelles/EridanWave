package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Combat.Maneuvering.{AvoidDarkTemplar, AvoidUnseenKillers}
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Worker avoid-DT (owner order): probes under two Dark Templars
 * on a 15x15-tile patch. The avoid pilot runs the shipped
 * kernel rule - past the worker radius from the nearest blade,
 * step straight away from it - while the control pilot flees
 * the home corner like a generic retreat. HP sums decide:
 * dodging the blades must keep the line alive where the
 * corner run feeds it piecemeal.
 */
class WorkerAvoidDTScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Retreat.name) }

  private class AvoidPilot extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val foes = world.foes.filter(_.alive)
      val nearest = foes.sortBy(me.dist).headOption.getOrElse(return Hold)
      if (me.dist(nearest) < AvoidDarkTemplar.workerAvoidTiles * 32.0) {
        val away = AvoidUnseenKillers.awayFrom(
          Pixel(me.x.toInt, me.y.toInt), Pixel(nearest.x.toInt, nearest.y.toInt), AvoidDarkTemplar.fleeTiles)
        MoveTo(away.x.toDouble, away.y.toDouble)
      } else Hold
    }
  }

  private class HomeCornerPilot extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val foes = world.foes.filter(_.alive)
      val nearest = foes.sortBy(me.dist).headOption.getOrElse(return Hold)
      if (me.dist(nearest) < AvoidDarkTemplar.workerAvoidTiles * 32.0) MoveTo(16.0, 16.0) else Hold
    }
  }

  private def run(probePilot: Body => Pilot, frames: Int = 1200): Double = {
    val probes = (0 until 6).map(i =>
      new Body(Protoss.Probe, 200.0 + i * 16.0, 240.0, Protoss.Probe.maxTotalHealth))
    val dts = Seq(
      new Body(Protoss.DarkTemplar, 240.0, 60.0, Protoss.DarkTemplar.maxTotalHealth),
      new Body(Protoss.DarkTemplar, 240.0, 420.0, Protoss.DarkTemplar.maxTotalHealth))
    val pilots = (probes.map(p => p -> probePilot(p)) ++
      dts.map(d => d -> new Pilots.AttackMove(w => w.ours, (_, _) => true, (240.0, 240.0)))).toMap
    val world = new World(probes, dts, pilots, Seq.empty)
    world.run(frames)
    probes.map(_.hp).sum
  }

  test("dodging the blades keeps the probes alive where the corner run dies") {
    val avoidHp = run(_ => new AvoidPilot)
    val cornerHp = run(_ => new HomeCornerPilot)

    println(s"DIAG worker-avoid avoidHp=$avoidHp cornerHp=$cornerHp")
    assert(avoidHp > cornerHp, "the worker dodge must outlive the generic corner flee")
  }
}
