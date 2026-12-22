package starengine

import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitTracking.AliveEnemyTargets
import org.scalatest.funsuite.AnyFunSuite

/**
 * Undetected Dark Templar gate (owner order 2026-12-22, BetaStar
 * case): a cloaked enemy Templar with no detection coverage must
 * never be attack-commanded - the dragoon holds its ground
 * instead of chasing air - and the moment an Observer's sight
 * reveals it, the same production AliveEnemyTargets kernel admits it
 * and the dragoon engages. The pilot mirrors the Commander
 * funnel: engage only foes the shipped registry kernel admits,
 * with visibility fed from engine revelation (detector sight
 * reaches the body, or it is not cloaked at all).
 */
class DtDetectionScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Observer.name) }

  private def revealed(world: World, foe: Body): Boolean =
    (! foe.cloaked && ! foe.burrowed) || world.detectorsRevealing(foe).nonEmpty

  private class GatedDragoon extends Pilot {
    override def direct(me: Body, world: World): Directive =
      world.foes
        .filter(foe => AliveEnemyTargets.isValidTargetFlags(
          alive = foe.alive,
          visible = revealed(world, foe) && world.visibleFoes.contains(foe),
          chaff = AliveEnemyTargets.isChaff(foe.kind),
          doomFramePassed = false))
        .sortBy(me.dist)
        .headOption.map(foe => Chase(foe): Directive)
        .getOrElse(Hold)
  }

  test("a dragoon holds fire on an undetected Templar and engages once an Observer reveals it") {
    val hp = Protoss.Dragoon.maxTotalHealth
    val dragoon = new Body(Protoss.Dragoon, 0.0, 0.0, hp)
    val observer = new Body(Protoss.Observer, 120.0, 0.0, hp)
    val dt = new Body(Protoss.DarkTemplar, 600.0, 0.0, Protoss.DarkTemplar.maxTotalHealth)
    dt.cloaked = true

    val observerPilot = new Pilot {
      override def direct(me: Body, world: World): Directive =
        if (world.frame < 200) Hold else MoveTo(560.0, 0.0)
    }
    val world = new World(
      Seq(dragoon, observer),
      Seq(dt),
      Map(dragoon -> new GatedDragoon, observer -> observerPilot),
      Seq.empty)

    while (world.frame < 200) world.step()
    assert(Math.abs(dragoon.x) < 32.0, s"dragoon chased an undetected Templar: x=${dragoon.x}")
    assert(dt.hp == Protoss.DarkTemplar.maxTotalHealth, "undetected Templar took damage")

    while (world.frame < 700 && dt.alive) world.step()
    assert(dt.hp < Protoss.DarkTemplar.maxTotalHealth, "revealed Templar was never engaged")
  }
}
