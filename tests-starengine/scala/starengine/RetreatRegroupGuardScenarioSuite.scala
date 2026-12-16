package starengine

import Tactic.Squads.Decisions.{ClusterPosture, FeedForward}
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Regroup guard: a withdrawing cluster stays in Withdraw while
 * the nearest foe stands inside its reach plus five spare
 * tiles, and regroups only once the foe clears the band. The
 * pilot feeds the shipped ClusterPosture kernel engine reads
 * (distance and reach between the two bodies) and records the
 * posture sequence; movement is incidental.
 */
class RetreatRegroupGuardScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Retreat.name) }

  private class GuardPilot extends Pilot {
    var posture: ClusterPosture.Posture = ClusterPosture.Withdraw

    override def direct(self: Body, world: World): Directive = {
      val foes = foesOf(self, world).filter(_.alive)
      val clear = foes.isEmpty || FeedForward.clearOfReach(
        foes.map(f => self.dist(f) / 32.0).min,
        foes.map(f => f.rangeAgainst(self) / 32.0).max)
      posture = ClusterPosture.next(
        current = posture,
        fightingFraction = 0.9,
        coverageFraction = 1.0,
        advantageRatio = 1.2,
        inContact = false,
        framesSinceWithdraw = 1000,
        regroupClear = clear)

      Hold
    }
  }

  private def foesOf(me: Body, world: World): Seq[Body] =
    if (world.ours.contains(me)) world.foes else world.ours

  test("the run continues inside the band and regroups past it") {
    val me = new Body(Protoss.Dragoon, 600.0, 900.0, Protoss.Dragoon.maxTotalHealth)
    val foe = new Body(Protoss.Dragoon, 856.0, 900.0, Protoss.Dragoon.maxTotalHealth)
    foe.passive = true
    val pilot = new GuardPilot
    val world = new World(Seq(me), Seq(foe), Map(me -> pilot), Seq.empty)

    world.run(10)
    val blocked = pilot.posture

    foe.x += 400.0
    world.run(10)
    val regrouped = pilot.posture

    println(s"DIAG regroup-guard blocked=$blocked regrouped=$regrouped")
    assert(blocked == ClusterPosture.Withdraw, "a foe inside reach plus five keeps the run going")
    assert(regrouped == ClusterPosture.Regroup, "past the band the line regroups")
  }
}
