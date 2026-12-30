package starengine

import Micro.Actions.Protoss.BeDarkTemplar
import Micro.Formation.UnassignedFormation
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * DT mate-glue wedge (DaQin incident, trace f8183-9011): both blades
 * hung walking into each other for thousands of frames (Unstick
 * loops, BeDarkTemplar leaf, no shelling). Root cause: with no
 * formation placement, stationEngage falls back to the nearest
 * mate's pixel - each DT's station was the other DT, a mutual
 * pursuit that never arrives anywhere.
 *
 * The pilot mirrors the shipped reads stripped to the raid:
 * treatment stations on the intent terminus (shipped
 * UnassignedFormation.stationFor DT branch) and shells the nexus
 * on the shipped 0.4-tile arrival read; the control is the
 * pre-fix mate-glue shape (station = mate's current pixel,
 * forever). Point bodies cannot body-block, so the pinned defect
 * is the station itself: glued hulls orbit the midpoint and never
 * reach their termini or the building.
 */
class DarkTemplarStationSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.DT.name + StarEngineTags.Raid.name) }

  private val terminusA = (1960.0, 0.0)
  private val terminusB = (1960.0, 96.0)
  private val nexusAt = (2040.0, 48.0)

  private class StationPilot(mate: => Body, ownTerminus: (Double, Double), exempt: Boolean) extends Pilot {
    // Mirrors the production arrival latch (arrivedTermini): once
    // arrived at the terminus the blade stays arrived while working
    // the base around it; without the latch the chase outward would
    // re-open the dressing walk every frame.
    private var arrived: Boolean = false

    override def direct(me: Body, world: World): Directive = {
      val station = UnassignedFormation.stationFor(
        formationExempt = exempt,
        intentTerminus = Some(Mathematics.Points.Pixel(ownTerminus._1.toInt, ownTerminus._2.toInt)),
        fallback = Some(Mathematics.Points.Pixel(mate.x.toInt, mate.y.toInt)))
      station match {
        case Some(dest) =>
          val distTiles = math.hypot(me.x - dest.x, me.y - dest.y) / 32.0
          if (BeDarkTemplar.arrivedAtTerminus(distTiles)) arrived = true
          if (exempt && arrived) {
            world.foes.view.filter(f => f.alive && f.kind.isBuilding).reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b) match {
              case Some(building) => return Chase(building)
              case None           =>
            }
          }

          MoveTo(dest.x.toDouble, dest.y.toDouble)
        case None => Hold
      }
    }
  }

  private def run(exempt: Boolean): (Body, Body, Body) = {
    val dtA = new Body(Protoss.DarkTemplar, 1600.0, 0.0, Protoss.DarkTemplar.maxTotalHealth)
    val dtB = new Body(Protoss.DarkTemplar, 1600.0, 150.0, Protoss.DarkTemplar.maxTotalHealth)
    dtA.cloaked = true
    dtB.cloaked = true
    val nexus = new Body(Protoss.Nexus, nexusAt._1, nexusAt._2, Protoss.Nexus.maxTotalHealth)
    nexus.passive = true
    def pilotA = new StationPilot(dtB, terminusA, exempt)
    def pilotB = new StationPilot(dtA, terminusB, exempt)
    val world = new World(Seq(dtA, dtB), Seq(nexus),
      Map(dtA -> pilotA, dtB -> pilotB, nexus -> new Pilots.Hold), Seq.empty)
    while (world.frame < 1500 && nexus.alive) world.step()
    (dtA, dtB, nexus)
  }

  test("DTs station on their termini and shell the base instead of gluing to each other") {
    val (dtA, dtB, nexus) = run(exempt = true)
    val (controlA, controlB, controlNexus) = run(exempt = false)
    println(s"DIAG treatment nexusHp=${nexus.hp.toInt} dtA=${dtA.x.toInt},${dtA.y.toInt} dtB=${dtB.x.toInt},${dtB.y.toInt} " +
      s"control nexusHp=${controlNexus.hp.toInt} controlA=${controlA.x.toInt},${controlA.y.toInt}")
    assert(nexus.hp < Protoss.Nexus.maxTotalHealth, "exempt DTs never shelled the nexus from their termini")
    assert(controlNexus.hp == Protoss.Nexus.maxTotalHealth, "mate-glued DTs shelled the nexus anyway - the scenario does not discriminate")
  }
}
