package starengine

import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Trailing zealot (owner order, Steamhammer scatter): the rear
 * blade newly out of the gateway never closed on the two ahead
 * of it - its recall destination was its own rear formation
 * slot, eight tiles behind the fighting pair, so cohesion
 * "satisfied" itself with the hull posing alone while the
 * front traded two-on-one. The shipped verdict now walks a
 * mateless hull at the nearest living warrior himself (one
 * tile is the bar). Treatment pilot mirrors that seam; the
 * control is the old slot destination. Front zealots hold
 * their post and fight the ling like the game; speeds and
 * damages are real.
 */
class TrailingZealotScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Zealot.name + StarEngineTags.Cohesion.name) }

  private class FrontPilot(post: (Double, Double)) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val foes = world.foes.filter(f => f.alive && me.dist(f) <= me.rangeAgainst(f))
      foes.sortBy(me.dist).headOption match {
        case Some(target) => Chase(target)
        case None         => MoveTo(post._1, post._2)
      }
    }
  }

  private class RearPilot(mateDestination: Boolean, slot: (Double, Double)) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val mates = world.ours.filter(o => o.alive && o != me && o.kind == Protoss.Zealot)
      val nearestMate = mates.sortBy(me.dist).headOption
      val mateTiles = nearestMate.map(m => (me.dist(m) - 48.0) / 32.0).getOrElse(Double.PositiveInfinity)
      if (mateDestination && mateTiles > 1.0) {
        val mate = nearestMate.get
        MoveTo(mate.x, mate.y)
      } else if (mateDestination) {
        Hold
      } else {
        MoveTo(slot._1, slot._2)
      }
    }
  }

  private class LingPilot extends Pilot {
    override def direct(me: Body, world: World): Directive =
      world.ours.filter(_.alive).sortBy(me.dist).headOption match {
        case Some(prey) => Chase(prey)
        case None       => Hold
      }
  }

  private def run(mateDestination: Boolean): (Body, Seq[Body]) = {
    val front = Seq(
      new Body(Protoss.Zealot, 0.0, -40.0, Protoss.Zealot.maxTotalHealth),
      new Body(Protoss.Zealot, 0.0, 40.0, Protoss.Zealot.maxTotalHealth))
    val rear = new Body(Protoss.Zealot, -800.0, 0.0, Protoss.Zealot.maxTotalHealth)
    val ling = new Body(Zerg.Zergling, 200.0, 0.0, Zerg.Zergling.maxTotalHealth)
    val slot = (-256.0, 0.0)
    val pilots: Map[Body, Pilot] = Map[Body, Pilot](
      rear -> new RearPilot(mateDestination, slot),
      ling -> new LingPilot) ++
      front.zip(Seq((0.0, -40.0), (0.0, 40.0))).map { case (z, post) => z -> new FrontPilot(post) }.toMap
    val world = new World(front :+ rear, Seq(ling), pilots, Seq.empty)
    def nearestFrontDist: Double =
      front.filter(_.alive).map(rear.dist).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    var f = 0
    while (f < 1500 && rear.alive && (! mateDestination || nearestFrontDist > 80.0)) {
      world.step()
      f += 1
    }
    (rear, front)
  }

  test("the trailing Zealot closes to one tile of his nearest mate instead of posing on a rear slot") {
    val (treatedRear, treatedFront) = run(mateDestination = true)
    val (controlRear, controlFront) = run(mateDestination = false)
    val treatedDist = treatedFront.filter(_.alive).map(treatedRear.dist).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    val controlDist = controlFront.filter(_.alive).map(controlRear.dist).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    println(s"DIAG trailing treated rearAlive=${treatedRear.alive} distToNearestFront=${treatedDist.toInt}")
    println(s"DIAG trailing control rearAlive=${controlRear.alive} distToNearestFront=${controlDist.toInt}")
    assert(treatedRear.alive, "the trailing Zealot died walking to his mates")
    assert(treatedDist <= 80.0, "the trailing Zealot never closed to one tile of his nearest mate")
    assert(controlDist >= 200.0, "the slot-bound control hull reached the front anyway - the scenario does not discriminate")
  }
}
