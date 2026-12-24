package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Protoss.BeScout
import ProxyBwapi.Races.{Protoss, Terran}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Shield-critical Scout (owner order 2026-12-23): built to snipe
 * enemy Carriers, but under six shield points it must not trade
 * volleys - it flees to ten tiles from the enemy instead. The
 * pilot mirrors the BeScout leg order on the shipped kernels
 * (shieldCritical gate, flee dest past the ten-tile ring);
 * the control is the generic Dogfight shape (close and fire).
 * Split shields on: the Scout starts its scenario at 4 shield
 * points so the leg is live from the first frame.
 */
class ScoutFleeSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Scout.name + StarEngineTags.Hunt.name) }

  private class ScoutPilot(fleeEnabled: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val foes = world.foes.view.filter(f => f.alive && f.kind.canAttack(me.kind)).toSeq
      if (foes.isEmpty) return Hold

      val nearest = foes.minBy(me.dist)
      if (fleeEnabled && BeScout.shieldCritical(me.shieldPoints.toInt)) {
        val edgeTiles = (me.dist(nearest) - nearest.kind.dimensionMax) / 32.0
        if (edgeTiles >= BeScout.fleeRangeTiles) return Hold

        // Shipped kernel: ray from the NEAREST foe through the hull
        // (the pre-fix centroid ray could throw the flee into the
        // nearest gun - see BeScout.fleeDest).
        val dest = BeScout.fleeDest(
          nearestFoe = Pixel(nearest.x.toInt, nearest.y.toInt),
          own = Pixel(me.x.toInt, me.y.toInt),
          nearestTiles = edgeTiles)

        return MoveTo(dest.x.toDouble, dest.y.toDouble)
      }

      if (me.dist(nearest) <= me.rangeAgainst(nearest)) Hold else Chase(nearest)
    }
  }

  private def run(fleeEnabled: Boolean): (Body, Body) = {
    val scout = new Body(Protoss.Scout, 0.0, 0.0, Protoss.Scout.maxTotalHealth)
    scout.shields = 4.0
    val carrier = new Body(Protoss.Carrier, 200.0, 0.0, Protoss.Carrier.maxTotalHealth)
    carrier.passive = true
    val world = new World(Seq(scout), Seq(carrier),
      Map(scout -> new ScoutPilot(fleeEnabled), carrier -> new Pilots.Hold), Seq.empty)
    world.splitShields = true
    while (world.frame < 600) world.step()
    (scout, carrier)
  }

  test("a shield-critical Scout never fires on the carrier and ends ten tiles clear") {
    val (scout, carrier) = run(fleeEnabled = true)
    val (controlScout, controlCarrier) = run(fleeEnabled = false)
    println(s"DIAG treated scoutX=${scout.x.toInt} dist=${scout.dist(carrier).toInt}px carrierHp=${carrier.hp.toInt}")
    println(s"DIAG control scoutX=${controlScout.x.toInt} dist=${controlScout.dist(controlCarrier).toInt}px carrierHp=${controlCarrier.hp.toInt}")
    assert(carrier.hp == Protoss.Carrier.maxTotalHealth, "the shield-critical Scout traded volleys with the carrier")
    assert(scout.dist(carrier) >= 320.0, "the Scout never gained ten tiles of separation")
    assert(controlCarrier.hp < Protoss.Carrier.maxTotalHealth, "the Dogfight control never fired - the scenario does not discriminate")
  }
}
