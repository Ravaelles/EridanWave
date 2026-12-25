package starengine

import Mathematics.Points.Pixel
import Micro.Formation.UnassignedFormation
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Slotless station wedge (Stardust trace f8715+, dragoons 195/212
 * in a 28-frame Unstick metronome in main base): hulls the arc
 * could not seat used to station on their nearest mate's CURRENT
 * pixel. Two slotless mates therefore chased each other's moving
 * pixels forever - and a successfully seated mate was not spared:
 * its slotless follower pushed into its body at the slot, the
 * separation fight kept both hulls accumulating stuck frames,
 * and Unstick stops cycled them in place. Placed hulls were
 * never the problem; the moving target was.
 *
 * Pilots mirror the shipped station reads: treatment stations
 * via UnassignedFormation.stationFor (own placement only - None
 * when slotless - so travel falls to the intent terminus, the
 * destination-stack fallback in Combat.travelToStation); the
 * control is the pre-fix mate-glue shape (station = mate's
 * current pixel). Point bodies cannot body-block, so the pinned
 * defect is the station itself: glued hulls orbit the midpoint
 * and never reach their termini; intent-stationed hulls arrive.
 */
class SlotlessStationSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Formation.name) }

  private val terminusA = (1000.0, 0.0)
  private val terminusB = (1000.0, 80.0)

  private class StationPilot(mate: => Body, ownTerminus: (Double, Double), glued: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val station =
        if (glued) Some(Pixel(mate.x.toInt, mate.y.toInt))
        else UnassignedFormation.stationFor(
          isDarkTemplar = false,
          intentTerminus = Some(Pixel(ownTerminus._1.toInt, ownTerminus._2.toInt)),
          fallback = None)
      val dest = station.getOrElse(Pixel(ownTerminus._1.toInt, ownTerminus._2.toInt))
      MoveTo(dest.x.toDouble, dest.y.toDouble)
    }
  }

  private def run(glued: Boolean): (Body, Body) = {
    val dragoonA = new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    val dragoonB = new Body(Protoss.Dragoon, 150.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    def pilotA = new StationPilot(dragoonB, terminusA, glued)
    def pilotB = new StationPilot(dragoonA, terminusB, glued)
    val world = new World(Seq(dragoonA, dragoonB), Seq.empty,
      Map(dragoonA -> pilotA, dragoonB -> pilotB), Seq.empty)
    while (world.frame < 1500) world.step()
    (dragoonA, dragoonB)
  }

  private def distTo(b: Body, t: (Double, Double)): Double = math.hypot(b.x - t._1, b.y - t._2)

  test("slotless hulls travel to their intent termini instead of chasing each other") {
    val (treatedA, treatedB) = run(glued = false)
    val (controlA, controlB) = run(glued = true)
    println(s"DIAG treatment distA=${distTo(treatedA, terminusA).toInt}px distB=${distTo(treatedB, terminusB).toInt}px " +
      s"control distA=${distTo(controlA, terminusA).toInt}px distB=${distTo(controlB, terminusB).toInt}px pairDist=${treatedA.dist(treatedB).toInt}px")
    assert(distTo(treatedA, terminusA) < 32.0, "intent-stationed hull A never reached its terminus")
    assert(distTo(treatedB, terminusB) < 32.0, "intent-stationed hull B never reached its terminus")
    assert(distTo(controlA, terminusA) > 300.0, "mate-glued hull A reached its terminus anyway - the scenario does not discriminate")
    assert(distTo(controlB, terminusB) > 300.0, "mate-glued hull B reached its terminus anyway - the scenario does not discriminate")
  }
}
