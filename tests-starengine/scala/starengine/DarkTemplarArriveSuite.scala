package starengine

import Micro.Actions.Protoss.BeDarkTemplar
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * DT terminus arrival (owner order 2026-12-23, MegaBot trace):
 * blades that reached the raid terminus stood there chaining
 * Approach/Chase for thousands of frames instead of shelling
 * the base itself. Inside 0.4 tiles of the terminus counts as
 * arrived, and the structure leg takes over: claim the nearest
 * enemy building and attack it. The pilot mirrors that leg
 * order on the shipped arrivedAtTerminus kernel; the control
 * is the pre-fix shape (walk to the terminus point and hold
 * there forever, the base untouched).
 */
class DarkTemplarArriveSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.DT.name + StarEngineTags.Raid.name) }

  private val terminus = (300.0, 0.0)

  private class ArrivePilot(enabled: Boolean) extends Pilot {
    private var arrived = false

    override def direct(me: Body, world: World): Directive = {
      val distTiles = math.hypot(me.x - terminus._1, me.y - terminus._2) / 32.0
      if (BeDarkTemplar.arrivedAtTerminus(distTiles)) arrived = true
      if (enabled && arrived) {
        val building = world.foes.view.filter(f => f.alive && f.kind.isBuilding).reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b)
        building match {
          case Some(target) => return Chase(target)
          case None         =>
        }
      }

      MoveTo(terminus._1, terminus._2)
    }
  }

  private def run(enabled: Boolean): (Body, Body) = {
    val dt1 = new Body(Protoss.DarkTemplar, 280.0, 0.0, Protoss.DarkTemplar.maxTotalHealth)
    val dt2 = new Body(Protoss.DarkTemplar, 280.0, 40.0, Protoss.DarkTemplar.maxTotalHealth)
    dt1.cloaked = true
    dt2.cloaked = true
    val nexus = new Body(Protoss.Nexus, 400.0, 0.0, Protoss.Nexus.maxTotalHealth)
    nexus.passive = true
    val world = new World(Seq(dt1, dt2), Seq(nexus),
      Map(dt1 -> new ArrivePilot(enabled), dt2 -> new ArrivePilot(enabled), nexus -> new Pilots.Hold), Seq.empty)
    while (world.frame < 1500 && nexus.alive) {
      world.step()
      if (world.frame == 100) println(s"DIAG f100 dt1=${dt1.x.toInt},${dt1.y.toInt} dt2=${dt2.x.toInt},${dt2.y.toInt} nexusHp=${nexus.hp.toInt}")
    }
    println(s"DIAG end frame=${world.frame} dt1=${dt1.x.toInt},${dt1.y.toInt} dt2=${dt2.x.toInt},${dt2.y.toInt}")
    (dt1, nexus)
  }

  test("arrived DTs shell the main base instead of standing on the terminus") {
    val (_, nexus) = run(enabled = true)
    val (_, controlNexus) = run(enabled = false)
    println(s"DIAG treated nexusHp=${nexus.hp.toInt} dt1x=${nexus.x} control nexusHp=${controlNexus.hp.toInt}")
    assert(nexus.hp < Protoss.Nexus.maxTotalHealth, "arrived DTs never attacked the main base")
    assert(controlNexus.hp == Protoss.Nexus.maxTotalHealth, "the terminus-hold control damaged the nexus anyway - the scenario does not discriminate")
  }
}
