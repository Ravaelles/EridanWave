package starengine

import Tactic.Squads.Decisions.{RetreatModes, WithdrawAnchor}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Retreat modes: slow precious aboard waits at the middle anchor
 * (CAUTIOUS - the anchor wait is the pace cap), nobody precious
 * runs the full chain home (FAST). The pilot computes the mode
 * and the anchor through the shipped kernels over the world's
 * path answers, mirroring the MarchHome seam; the chosen anchor
 * is the assertion, movement is incidental.
 */
class RetreatModeScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Retreat.name) }

  private class ModePilot(
      hasSlowPrecious: Boolean,
      home: (Double, Double),
      middle: (Double, Double),
      natural: (Double, Double)) extends Pilot {
    var anchor: Option[(Double, Double)] = None

    override def direct(me: Body, world: World): Directive = {
      val mode = RetreatModes.decide(hasSlowPrecious)
      def row(p: (Double, Double)): (Option[(Double, Double)], Boolean) =
        (Some(p), world.groundPathExists(me.x, me.y, p._1, p._2))
      val chain =
        if (mode == RetreatModes.Fast) Seq(row(home), row(middle), row(natural))
        else Seq(row(middle), row(natural))
      val (ax, ay) = WithdrawAnchor.anchor(home, chain)
      anchor = Some((ax, ay))

      MoveTo(ax, ay)
    }
  }

  private def chosenAnchor(hasSlowPrecious: Boolean): Option[(Double, Double)] = {
    import ProxyBwapi.Races.Protoss
    val unit = new Body(Protoss.Dragoon, 0.0, -300.0, Protoss.Dragoon.maxTotalHealth)
    val pilot = new ModePilot(hasSlowPrecious, (0.0, -600.0), (0.0, 0.0), (250.0, 0.0))
    val world = new World(Seq(unit), Seq.empty, Map(unit -> pilot), Seq.empty)
    world.run(5)

    pilot.anchor
  }

  test("cautious waits at the middle anchor, fast runs home") {
    assert(chosenAnchor(hasSlowPrecious = true) == Some((0.0, 0.0)), "slow precious aboard: the middle anchor holds the withdrawal")
    assert(chosenAnchor(hasSlowPrecious = false) == Some((0.0, -600.0)), "nobody precious: the full chain runs home at once")
  }
}
