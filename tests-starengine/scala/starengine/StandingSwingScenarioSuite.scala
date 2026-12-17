package starengine

import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Standing swing (owner order, BetaStar): a Zealot parked beside an
 * enemy Dragoon while the pack anchor sits far east used to rally-
 * walk with its back turned - ForceRally/CoherePack alternating
 * with the march's Rallying to pack centroid - taking free shots
 * without ever swinging. The shipped verdict now stands down when
 * a hittable enemy is inside weapon reach, and the standing swing
 * leg issues the attack in every gait. The pilot mirrors that seam
 * stripped to the raid: victim inside melee reach means Chase,
 * otherwise walk the anchor. The control pilot is the old rally:
 * anchor first, whatever stands next to the blade. The Dragoon is
 * wounded so the duel resolves inside the frame cap; the engine
 * auto-fires in range like the game. Speeds, reaches and damage
 * are the real UnitType numbers; the engine owns the loop only.
 */
class StandingSwingScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Zealot.name) }

  private class SwingPilot(anchor: (Double, Double)) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val victim = world.foes.filter(f =>
        f.alive && me.canHit(f) && me.dist(f) <= me.rangeAgainst(f)).sortBy(me.dist).headOption
      victim match {
        case Some(v) => Chase(v)
        case None    => MoveTo(anchor._1, anchor._2)
      }
    }
  }

  private class RallyPilot(anchor: (Double, Double)) extends Pilot {
    override def direct(me: Body, world: World): Directive =
      MoveTo(anchor._1, anchor._2)
  }

  private def run(swing: Boolean): (Body, Body) = {
    val zealot = new Body(Protoss.Zealot, -300.0, 0.0, Protoss.Zealot.maxTotalHealth)
    val dragoon = new Body(Protoss.Dragoon, -270.0, 0.0, 40.0)
    val mates = Seq(
      new Body(Protoss.Zealot, 400.0, -32.0, Protoss.Zealot.maxTotalHealth),
      new Body(Protoss.Zealot, 400.0, 32.0, Protoss.Zealot.maxTotalHealth))
    val pilot: Pilot = if (swing) new SwingPilot((400.0, 0.0)) else new RallyPilot((400.0, 0.0))
    val pilots: Map[Body, Pilot] = Map(zealot -> pilot, dragoon -> new Pilots.Hold) ++
      mates.map(_ -> new Pilots.Hold)
    val world = new World(zealot +: mates, Seq(dragoon), pilots, Seq.empty)
    var f = 0
    while (f < 900 && zealot.alive) { world.step(); f += 1 }
    (zealot, dragoon)
  }

  test("a standing Zealot swings at the Dragoon beside it instead of rallying past") {
    val (swingZealot, swingGoons) = run(swing = true)
    val (rallyZealot, rallyGoons) = run(swing = false)
    println(s"DIAG swing zealotAlive=${swingZealot.alive} hp=${swingZealot.hp.toInt} x=${swingZealot.x.toInt} dragoonAlive=${swingGoons.alive} hp=${swingGoons.hp.toInt}")
    println(s"DIAG rally zealotAlive=${rallyZealot.alive} hp=${rallyZealot.hp.toInt} x=${rallyZealot.x.toInt} dragoonAlive=${rallyGoons.alive} hp=${rallyGoons.hp.toInt}")
    assert(! swingGoons.alive, "the standing Zealot never swung at the Dragoon in reach")
    assert(swingZealot.alive, "the swinging Zealot died to a wounded Dragoon it was ordered to finish")
    assert(swingZealot.x > 300.0, "the swinging Zealot never resumed the rally after the kill")
    assert(rallyGoons.alive, "the control Zealot killed the Dragoon passing - the scenario does not discriminate")
    assert(rallyZealot.alive, "the control Zealot died passing - pin the geometry, not the swing")
    assert(rallyZealot.x > 300.0, "the control Zealot never rallied to the pack anchor")
  }
}
