package starengine

import ProxyBwapi.Races.{Protoss, Zerg}
import Tactic.Squads.Decisions.PackCohesion
import org.scalatest.funsuite.AnyFunSuite

/**
 * Sunken approach (owner order, Steamhammer oscillation): a
 * Zealot two tiles out from a Sunken Colony, instead of closing
 * the last step and swinging, was walked away by pack cohesion
 * (which only stood down inside weapon reach), walked back by
 * the duel, walked away again - forever trading the last tile.
 * The pilot mirrors the shipped verdict gate stripped down:
 * cohesion owns the feet unless a target stands inside weapon
 * reach normally - or inside reach plus the approach margin
 * with the fix (PackCohesion.inApproach on engine reads,
 * center distance less the two hulls' half-widths for the edge
 * the kernel sees in game). The control is the old gate.
 * The Sunken shoots back like the game; speeds and damage are
 * the real UnitType numbers.
 */
class SunkenApproachScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Zealot.name + StarEngineTags.Static.name) }

  private class ApproachPilot(sunken: Body, anchor: (Double, Double), withApproachGate: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val inRange = me.dist(sunken) <= me.rangeAgainst(sunken)
      val edgePx = me.dist(sunken) - 48.0
      val approach = PackCohesion.inApproach(edgePx, me.rangeAgainst(sunken))
      val cohesionWalks = if (withApproachGate) ! approach else ! inRange
      if (cohesionWalks) MoveTo(anchor._1, anchor._2) else Chase(sunken)
    }
  }

  private def run(withApproachGate: Boolean): (Body, Body) = {
    val zealot = new Body(Protoss.Zealot, 300.0, 0.0, Protoss.Zealot.maxTotalHealth)
    val sunken = new Body(Zerg.SunkenColony, 380.0, 0.0, Zerg.SunkenColony.maxTotalHealth)
    val pack = Seq(
      new Body(Protoss.Zealot, 0.0, -32.0, Protoss.Zealot.maxTotalHealth),
      new Body(Protoss.Zealot, 0.0, 32.0, Protoss.Zealot.maxTotalHealth))
    val pilots: Map[Body, Pilot] = Map[Body, Pilot](
      zealot -> new ApproachPilot(sunken, (0.0, 0.0), withApproachGate),
      sunken -> new Pilots.Hold) ++ pack.map(p => p -> new Pilots.Hold).toMap
    val world = new World(pack :+ zealot, Seq(sunken), pilots, Seq.empty)
    var f = 0
    while (f < 900 && zealot.alive) { world.step(); f += 1 }
    (zealot, sunken)
  }

  test("inside two tiles the Zealot closes and swings instead of being recalled away") {
    val (treated, treatedSunken) = run(withApproachGate = true)
    val (control, controlSunken) = run(withApproachGate = false)
    println(s"DIAG approach treated zealotAlive=${treated.alive} hp=${treated.hp.toInt} x=${treated.x.toInt} sunkenHp=${treatedSunken.hp.toInt}")
    println(s"DIAG approach control zealotAlive=${control.alive} hp=${control.hp.toInt} x=${control.x.toInt} sunkenHp=${controlSunken.hp.toInt}")
    assert(treatedSunken.hp < Zerg.SunkenColony.maxTotalHealth,
      "the approaching Zealot never swung at the Sunken two tiles out")
    assert(controlSunken.hp == Zerg.SunkenColony.maxTotalHealth,
      "the control Zealot attacked the Sunken - the scenario does not discriminate")
  }
}
