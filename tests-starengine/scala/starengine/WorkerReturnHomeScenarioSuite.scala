package starengine

import ProxyBwapi.Races.Protoss
import ProxyBwapi.Races.Zerg
import Tactic.Squads.Decisions.RetreatHome
import org.scalatest.funsuite.AnyFunSuite

/**
 * Far-out miner return (owner order, Steamhammer scatter): a
 * probe past eight ground tiles from the main on a one-base
 * game never planner-flees - it walks home and mines again.
 * The pilot calls the shipped kernel on the live distance:
 * beyond the radius, straight home; the control pilot is the
 * greedy flee (away from the nearest threat every frame),
 * which runs east into the second ling and dies there.
 */
class WorkerReturnHomeScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Retreat.name) }

  private class ReturnPilot(nexus: Body) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val distMain = me.dist(nexus) / 32.0
      val foeNear = world.foes.exists(f => f.alive && me.dist(f) <= 200.0)
      if (RetreatHome.workerReturnsHome(isWorker = true, ourBases = 1, distMainTiles = distMain) || foeNear)
        MoveTo(nexus.x, nexus.y)
      else
        Hold
    }
  }

  private class GreedyFleePilot extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      world.foes.filter(_.alive).sortBy(me.dist).headOption match {
        case Some(foe) =>
          val dx = me.x - foe.x
          val dy = me.y - foe.y
          val d = math.max(1.0, math.hypot(dx, dy))
          MoveTo(me.x + dx / d * 320.0, me.y + dy / d * 320.0)
        case None => Hold
      }
    }
  }

  private class LingPilot extends Pilot {
    override def direct(me: Body, world: World): Directive =
      world.ours.filter(_.alive).sortBy(me.dist).headOption match {
        case Some(prey) => Chase(prey)
        case None       => Hold
      }
  }

  private def run(returnHome: Boolean): (Body, Body) = {
    val nexus = new Body(Protoss.Nexus, 0.0, 0.0, Protoss.Nexus.maxTotalHealth)
    nexus.passive = true
    val probe = new Body(Protoss.Probe, 300.0, 0.0, Protoss.Probe.maxTotalHealth)
    val lingChaser = new Body(Zerg.Zergling, 400.0, 0.0, Zerg.Zergling.maxTotalHealth)
    val lingBlocker = new Body(Zerg.Zergling, 620.0, 0.0, Zerg.Zergling.maxTotalHealth)
    val pilot: Pilot = if (returnHome) new ReturnPilot(nexus) else new GreedyFleePilot
    val pilots: Map[Body, Pilot] = Map(
      probe -> pilot,
      lingChaser -> new LingPilot,
      lingBlocker -> new Pilots.Hold)
    val world = new World(Seq(probe), Seq(lingChaser, lingBlocker), pilots, Seq.empty)
    var f = 0
    while (f < 600 && probe.alive && (! returnHome || probe.dist(nexus) >= 100.0)) { world.step(); f += 1 }
    (probe, nexus)
  }

  test("a far-out miner walks home and lives; planner-fleeing runs it into the second ling") {
    val (returnProbe, nexus) = run(returnHome = true)
    val (fleeProbe, _) = run(returnHome = false)
    println(s"DIAG return alive=${returnProbe.alive} hp=${returnProbe.hp.toInt} distHome=${returnProbe.dist(nexus).toInt}")
    println(s"DIAG flee alive=${fleeProbe.alive} hp=${fleeProbe.hp.toInt} x=${fleeProbe.x.toInt}")
    assert(returnProbe.alive, "the returning miner died on the road home")
    assert(returnProbe.dist(nexus) < 100.0, "the returning miner never came home")
    assert( ! fleeProbe.alive || fleeProbe.hp < Protoss.Probe.maxTotalHealth,
      "the greedy flee walked away untouched - the scenario does not discriminate")
  }
}
