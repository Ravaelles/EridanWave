package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Protoss.Corsair.BeCorsair
import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Corsair flee vs a chasing hydralisk (owner order 2026-12-25):
 * the old range-blind turn line (3 tiles fresh) let the Corsair
 * skate INSIDE hydra reach before turning, and the stateless
 * release walked it back in - chains alternated CorsairFlee /
 * BeFlier/Retreat every two frames while it took fire. The pilot
 * mirrors the shipped leg: trigger = worst gun reach +
 * woundPercentBonus(0, 10) margin (hp-fraction mirror here),
 * latched until clear past trigger + 2. The control is the old
 * stateless health-fraction turn line. Both arms flee to the
 * shipped dest shape (focus ray extended ten tiles).
 */
class CorsairFleeSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Corsair.name + StarEngineTags.Hunt.name) }

  private class FleePilot(hydra: => Body, treated: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val distTiles = me.dist(hydra) / 32.0
      val fleeing =
        if (treated) {
          val margin = (1.0 - me.hp / me.kind.maxTotalHealth) * 10.0
          val trigger = BeCorsair.fleeTriggerTiles(hydra.rangeAgainst(me) / 32.0, margin)
          BeCorsair.fleeLatched(5, distTiles, trigger)
        } else {
          val healthFraction = me.hp / me.kind.maxTotalHealth
          distTiles <= (if (healthFraction < 0.35) 10.0 else 3.0)
        }
      if (fleeing) {
        val dest = Pixel(hydra.x.toInt, hydra.y.toInt)
          .project(Pixel(me.x.toInt, me.y.toInt), me.dist(hydra) + 10 * 32.0)
        MoveTo(dest.x.toDouble, dest.y.toDouble)
      } else Hold
    }
  }

  private class HydraPilot extends Pilot {
    override def direct(me: Body, world: World): Directive =
      world.ours.view.filter(_.alive).sortBy(me.dist).headOption.map(f => Chase(f): Directive).getOrElse(Hold)
  }

  private def run(treated: Boolean): (Body, Double) = {
    BeCorsair.reset()
    val startHp = Protoss.Corsair.maxTotalHealth / 2.0
    val corsair = new Body(Protoss.Corsair, 0.0, 0.0, startHp)
    val hydra = new Body(Zerg.Hydralisk, 600.0, 0.0, Zerg.Hydralisk.maxTotalHealth)
    def pilot = new FleePilot(hydra, treated)
    val world = new World(Seq(corsair), Seq(hydra),
      Map(corsair -> pilot, hydra -> new HydraPilot), Seq.empty)
    var minDist = Double.PositiveInfinity
    var i = 0
    while (i < 900 && corsair.alive) {
      world.step()
      minDist = math.min(minDist, corsair.dist(hydra))
      i += 1
    }
    (corsair, minDist)
  }

  test("a wounded Corsair turns at the hydra's reach plus margin and never trades back in") {
    val (treatedCorsair, treatedMin) = run(treated = true)
    val (controlCorsair, controlMin) = run(treated = false)
    val startHp = Protoss.Corsair.maxTotalHealth / 2.0
    val hydraRange = Zerg.Hydralisk.pixelRangeGround.toDouble
    println(s"DIAG treated hp=${treatedCorsair.hp.toInt} minDist=${treatedMin.toInt}px hydraRange=${hydraRange.toInt}px; " +
      s"control hp=${controlCorsair.hp.toInt} minDist=${controlMin.toInt}px")
    assert(treatedCorsair.hp == startHp, "treated Corsair took hydra fire inside its reach")
    assert(treatedMin > hydraRange, "treated Corsair entered hydra reach")
    assert(controlCorsair.hp < startHp, "the old turn-line control never took fire - the scenario does not discriminate")
    assert(controlMin <= hydraRange, "the old turn-line control never entered reach - the scenario does not discriminate")
  }
}
