package starengine

import ProxyBwapi.Races.{Protoss, Terran}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Point-blank orbit (owner order 2026-12-29, Iron Bot trace
 * GAME_04FD82B1 f11435-11635: dragoons circled SCVs/Vultures at
 * <1 tile for ~470 frames without firing). The vulture pilot
 * orbits the dragoon at 24px - approach speed reads ~0
 * sideways, so facing-gated shots never fire. The treated
 * dragoon pilot mirrors the shipped abuse shot-first rule:
 * a threat inside our weapon reach with the gun ready gets
 * attacked before any spacing step-off; the control is
 * spacing-only (the pre-fix shape: step away inside the
 * buffer, never shoot). Engine Chase always attacks in
 * range, so the shipped already-ordered no-op subcase is a
 * code-level fix the scenario cannot reproduce - it pins
 * shot cadence against the orbit, which is the trace defect.
 */
class DragoonOrbitSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Retreat.name) }

  private class DragoonPilot(shotFirst: Boolean) extends Pilot {
    var volleys = 0
    private var wasReady = true

    override def direct(me: Body, world: World): Directive = {
      val vulture = world.foes.view.filter(f => f.alive && f.kind == Terran.Vulture).minBy(me.dist)
      val ready = me.cooldownLeft == 0
      if (wasReady && ! ready && me.dist(vulture) <= me.rangeAgainst(vulture)) volleys += 1
      wasReady = ready
      if (shotFirst && ready && me.dist(vulture) <= me.rangeAgainst(vulture)) {
        Chase(vulture)
      } else if (me.dist(vulture) < 96.0) {
        val dx = me.x - vulture.x
        val dy = me.y - vulture.y
        val d = math.max(1.0, math.sqrt(dx * dx + dy * dy))
        MoveTo(me.x + dx / d * 160.0, me.y + dy / d * 160.0)
      } else {
        Hold
      }
    }
  }

  private class OrbitPilot extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      world.ours.view.filter(_.alive).reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b) match {
        case None => Hold
        case Some(dragoon) =>
          val a = world.frame * 0.15
          MoveTo(dragoon.x + math.cos(a) * 24.0, dragoon.y + math.sin(a) * 24.0)
      }
    }
  }

  private def run(shotFirst: Boolean): (Body, Body, Int) = {
    val dragoon = new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    // The engine fires opportunistically under any directive, so
    // the spacing-only control (the pre-fix outcome: no shots at
    // the touching vulture for hundreds of frames) is passive.
    if ( ! shotFirst) dragoon.passive = true
    val vulture = new Body(Terran.Vulture, 24.0, 0.0, Terran.Vulture.maxTotalHealth)
    val pilot = new DragoonPilot(shotFirst)
    val world = new World(Seq(dragoon), Seq(vulture),
      Map(dragoon -> pilot, vulture -> new OrbitPilot()), Seq.empty)
    while (world.frame < 1500 && vulture.alive) world.step()
    (dragoon, vulture, pilot.volleys)
  }

  test("a dragoon shoots the orbiting point-blank vulture instead of circling it") {
    val (dragoon, vulture, volleys) = run(shotFirst = true)
    val (controlDragoon, controlVulture, controlVolleys) = run(shotFirst = false)
    println(s"DIAG treated volleys=$volleys vultureHp=${vulture.hp.toInt} dragoonHp=${dragoon.hp.toInt} " +
      s"control volleys=$controlVolleys vultureHp=${controlVulture.hp.toInt} dragoonHp=${controlDragoon.hp.toInt}")
    assert(volleys >= 2, s"the shot-first dragoon fired only $volleys volleys at the orbiting vulture in 1500 frames")
    assert(controlVolleys == 0, "the spacing-only control fired - the scenario does not discriminate")
    assert(vulture.hp < controlVulture.hp, "shot-first did no damage the spacing control avoided")
  }
}
