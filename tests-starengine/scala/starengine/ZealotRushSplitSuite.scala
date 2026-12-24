package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Protoss.BeRushingZealot
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Split-army hang (CherryPiSSCAIT2017 incident, frames 8000-11000):
 * after the attack on the Zerg base broke off, eight zealots hung as
 * two pure-zealot islands more than ten tiles apart, dozens of tiles
 * from the enemy base, for ~100 seconds - the rush leg kept claiming
 * the front island enemy-ward while the squad terminus pulled the
 * rest home-ward, and no component owned the merge.
 *
 * The pilot mirrors the shipped BeRushingZealot kernels: with the
 * squad-consensus gate the leg stands down while the army disengages
 * and every hull walks the generic squad travel to the one rally
 * point (treatment); without the gate the leg claims the hulls to
 * its per-hull enemy-heart destination regardless of consensus
 * (pre-fix shape, control) and the two clusters translate together,
 * diameter preserved - the split never closes. BWAPI body-blocking
 * at the shared heart pixel is not modelled (point bodies); the
 * pinned defect is the dual-attractor split itself.
 */
class ZealotRushSplitSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Zealot.name + StarEngineTags.Cohesion.name) }

  private val rally = Pixel(1152, 1000)
  private val enemyHeart = Pixel(2000, 600)

  private class RushPilot(id: Int, gated: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val rushAllowed = !gated || BeRushingZealot.rushMayClaim(squadConsensus = Some(false))
      if (rushAllowed) {
        val dest = BeRushingZealot.rushDestination(enemyHeart, id)
        MoveTo(dest.x.toDouble, dest.y.toDouble)
      } else {
        MoveTo(rally.x.toDouble, rally.y.toDouble)
      }
    }
  }

  private def diameter(zealots: Seq[Body]): Double =
    zealots.view.flatMap(a => zealots.view.map(b => a.dist(b))).reduceOption(_ max _).getOrElse(0.0)

  private def run(gated: Boolean): (Double, Seq[Body]) = {
    val spots = Seq((960.0, 1000.0), (960.0, 1032.0), (992.0, 1000.0), (992.0, 1032.0),
      (1344.0, 1000.0), (1344.0, 1032.0), (1376.0, 1000.0), (1376.0, 1032.0))
    val zealots = spots.map { case (x, y) => new Body(Protoss.Zealot, x, y, Protoss.Zealot.maxTotalHealth) }
    val pilots: Map[Body, Pilot] = zealots.zipWithIndex.map { case (z, i) => z -> new RushPilot(i, gated) }.toMap
    val world = new World(zealots, Seq.empty, pilots, Seq.empty)
    var diameter150 = 0.0
    while (world.frame < 1500) {
      world.step()
      if (world.frame == 150) diameter150 = diameter(zealots)
    }
    (diameter150, zealots)
  }

  test("consensus-off zealots converge on the rally instead of holding two islands") {
    // Measured en route (f150), like the incident: point bodies
    // eventually converge at any shared destination, so the pinned
    // defect is the split persisting in transit - the ungated rush
    // translates both islands enemy-ward, diameter intact, while the
    // gated leg leaves the hulls to the one squad attractor.
    val (treated150, treated) = run(gated = true)
    val (control150, _) = run(gated = false)
    println(s"DIAG treatment f150=${treated150.toInt}px end=${diameter(treated).toInt}px control f150=${control150.toInt}px")
    assert(treated150 < 96.0, "gated zealots never converged on the rally point")
    assert(diameter(treated) < 96.0, "gated zealots scattered off the rally by the end")
    assert(control150 >= 320.0, "the ungated rush closed the split in transit anyway - the scenario does not discriminate")
  }
}
