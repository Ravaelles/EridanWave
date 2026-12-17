package starengine

import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Suicide target selection (owner order, Steamhammer larva
 * trade): a suicide Zealot inside the enemy base used to walk
 * at the nearest non-building - a Larva between it and the
 * army - donating the assault to hatch chaff. The shipped
 * rule routes the forced charge through the normal targeting
 * ladder (chaff excluded, workers and warriors ahead of
 * masonry). The pilot mirrors that ordering stripped to the
 * raid; the control is the old nearest-non-building pick.
 */
class SuicideTargetScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Zealot.name + StarEngineTags.Targeting.name) }

  private class LadderPilot extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val foes = world.foes.filter(_.alive)
      val worker = foes.filter(f => f.kind.isWorker && f.kind != Zerg.Larva && f.kind != Zerg.Egg)
        .sortBy(me.dist).headOption
      val warrior = foes.filter(f => f.kind == Zerg.Zergling).sortBy(me.dist).headOption
      (worker.orElse(warrior)) match {
        case Some(target) => Chase(target)
        case None         => Hold
      }
    }
  }

  private class NearestPilot extends Pilot {
    override def direct(me: Body, world: World): Directive =
      world.foes.filter(f => f.alive && ! f.kind.isBuilding).sortBy(me.dist).headOption match {
        case Some(target) => Chase(target)
        case None         => Hold
      }
  }

  private def run(ladder: Boolean): (Body, Body, Body) = {
    val zealot = new Body(Protoss.Zealot, 0.0, 0.0, Protoss.Zealot.maxTotalHealth)
    val larva = new Body(Zerg.Larva, 48.0, 60.0, Zerg.Larva.maxTotalHealth)
    val drone = new Body(Zerg.Drone, 96.0, 0.0, Zerg.Drone.maxTotalHealth)
    val ling = new Body(Zerg.Zergling, 160.0, 0.0, Zerg.Zergling.maxTotalHealth)
    larva.passive = true
    drone.passive = true
    val pilot: Pilot = if (ladder) new LadderPilot else new NearestPilot
    val pilots: Map[Body, Pilot] = Map(
      zealot -> pilot,
      larva -> new Pilots.Hold,
      drone -> new Pilots.Hold,
      ling -> new Pilots.Hold)
    val world = new World(Seq(zealot), Seq(larva, drone, ling), pilots, Seq.empty)
    var f = 0
    while (f < 300 && zealot.alive) { world.step(); f += 1 }
    (zealot, larva, drone)
  }

  test("the suicide charge harvests the worker, never the larva in front of it") {
    val (_, treatedLarva, treatedDrone) = run(ladder = true)
    val (_, controlLarva, _) = run(ladder = false)
    println(s"DIAG ladder larvaHp=${treatedLarva.hp.toInt} droneHp=${treatedDrone.hp.toInt}")
    println(s"DIAG nearest larvaHp=${controlLarva.hp.toInt}")
    assert(treatedLarva.hp == Zerg.Larva.maxTotalHealth, "the ladder pick touched hatch chaff")
    assert(treatedDrone.hp < Zerg.Drone.maxTotalHealth, "the ladder pick never harvested the worker in reach")
    assert(controlLarva.hp < Zerg.Larva.maxTotalHealth, "the nearest pick never touched the larva - the scenario does not discriminate")
  }
}
