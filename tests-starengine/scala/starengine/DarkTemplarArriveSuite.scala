package starengine

import Micro.Actions.Protoss.BeDarkTemplar
import Micro.Actions.Protoss.DarkTemplar.DarkTemplarEvade
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * DT terminus arrival (owner order 2026-12-23, MegaBot trace):
 * blades that reached the raid terminus stood there chaining
 * Approach/Chase for thousands of frames instead of shelling
 * the base itself. Inside 0.4 tiles of the terminus counts as
 * arrived (latched per terminus, released past 12 tiles), and
 * the structure leg takes over: claim the nearest COMPLETED,
 * cannon-unprotected enemy building and attack it (review fix:
 * the pilot now mirrors the shipped filters - complete-only,
 * DarkTemplarEvade.isProtected coverage, edge-nearest - so a
 * nearer warping shell or cannon-covered pylon must be skipped,
 * not shelled). The control is the pre-fix shape (walk to the
 * terminus point and hold there forever, the base untouched).
 */
class DarkTemplarArriveSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.DT.name + StarEngineTags.Raid.name) }

  private val terminus = (300.0, 0.0)

  private def edgeTiles(a: Body, b: Body): Double =
    (a.dist(b) - a.kind.dimensionMax - b.kind.dimensionMax) / 32.0

  private class ArrivePilot(enabled: Boolean) extends Pilot {
    private var arrived = false
    private var claimed: Option[Body] = None

    override def direct(me: Body, world: World): Directive = {
      val distTiles = math.hypot(me.x - terminus._1, me.y - terminus._2) / 32.0
      if (arrived && BeDarkTemplar.terminusLatchReleases(distTiles)) arrived = false
      if (BeDarkTemplar.arrivedAtTerminus(distTiles)) arrived = true
      // Combat follow-through mirror: the building claimed at arrival
      // stays the presumptive target even as the chase outward
      // releases the terminus latch (shipped BeDarkTemplar leg only
      // picks; Combat owns the chase).
      claimed.filter(_.alive).foreach(target => return Chase(target))
      if (enabled && arrived) {
        val cannons = world.foes.view.filter(f =>
          f.alive && f.complete && f.kind == Protoss.PhotonCannon).toSeq
        def cannonProtected(target: Body): Boolean = cannons.exists(cannon =>
          DarkTemplarEvade.isProtected(
            distToTargetTiles = edgeTiles(me, target),
            targetToGunTiles = edgeTiles(target, cannon),
            gunRangeTiles = cannon.rangeAgainst(me) / 32.0))
        val building = world.foes.view
          .filter(f => f.alive && f.complete && f.kind.isBuilding && !cannonProtected(f))
          .reduceOption((a, b) => if (edgeTiles(me, a) <= edgeTiles(me, b)) a else b)
        building match {
          case Some(target) => claimed = Some(target); return Chase(target)
          case None         =>
        }
      }

      MoveTo(terminus._1, terminus._2)
    }
  }

  private def setup(): (Body, Body, Body, Body, Body) = {
    val dt1 = new Body(Protoss.DarkTemplar, 280.0, 0.0, Protoss.DarkTemplar.maxTotalHealth)
    val dt2 = new Body(Protoss.DarkTemplar, 280.0, 40.0, Protoss.DarkTemplar.maxTotalHealth)
    dt1.cloaked = true
    dt2.cloaked = true
    // Warping shell nearest the terminus: prey for nobody (complete-only).
    val shell = new Body(Protoss.Pylon, 340.0, -160.0, Protoss.Pylon.maxTotalHealth)
    shell.remainingBuildFrames = 100000
    shell.passive = true
    // Completed pylon under cannon cover: struck from the pick.
    val covered = new Body(Protoss.Pylon, 380.0, 110.0, Protoss.Pylon.maxTotalHealth)
    covered.passive = true
    val cannon = new Body(Protoss.PhotonCannon, 380.0, 180.0, Protoss.PhotonCannon.maxTotalHealth)
    cannon.passive = true
    // The fair target: completed, past the cannon's reach in edge
    // tiles, on the terminus axis (the approach geometry the
    // original suite proved attacks resolve on).
    val nexus = new Body(Protoss.Gateway, 720.0, 0.0, Protoss.Gateway.maxTotalHealth)
    nexus.passive = true
    (dt1, dt2, shell, covered, nexus)
  }

  private def run(enabled: Boolean): (Body, Body, Body, Body) = {
    val (dt1, dt2, shell, covered, nexus) = setup()
    val cannon = new Body(Protoss.PhotonCannon, 380.0, 180.0, Protoss.PhotonCannon.maxTotalHealth)
    cannon.passive = true
    val world = new World(Seq(dt1, dt2), Seq(shell, covered, cannon, nexus),
      Map(dt1 -> new ArrivePilot(enabled), dt2 -> new ArrivePilot(enabled),
        shell -> new Pilots.Hold, covered -> new Pilots.Hold,
        cannon -> new Pilots.Hold, nexus -> new Pilots.Hold), Seq.empty)
    while (world.frame < 4000 && nexus.alive) {
      world.step()
    }
    println(s"DIAG end frame=${world.frame} dt1=${dt1.x.toInt},${dt1.y.toInt} dt2=${dt2.x.toInt},${dt2.y.toInt} nexusHp=${nexus.hp.toInt} " +
      s"dtRange=${dt1.rangeAgainst(nexus).toInt} canHit=${dt1.canHit(nexus)} cd=${dt1.cooldownLeft} dist=${dt1.dist(nexus).toInt} nexusDim=${nexus.kind.dimensionMax} dtDim=${dt1.kind.dimensionMax} cannonDim=${Protoss.PhotonCannon.dimensionMax}")
    (dt1, shell, covered, nexus)
  }

  test("arrived DTs shell the fair building instead of the shell or the covered pylon") {
    val (_, shell, covered, nexus) = run(enabled = true)
    val (_, controlShell, controlCovered, controlNexus) = run(enabled = false)
    println(s"DIAG treated shell=${shell.hp.toInt} covered=${covered.hp.toInt} nexus=${nexus.hp.toInt}; " +
      s"control shell=${controlShell.hp.toInt} covered=${controlCovered.hp.toInt} nexus=${controlNexus.hp.toInt}")
    assert(nexus.hp < Protoss.Gateway.maxTotalHealth, "arrived DTs never attacked the fair building")
    assert(shell.hp == Protoss.Pylon.maxTotalHealth, "arrived DTs shelled a warping-in shell the shipped leg skips")
    assert(covered.hp == Protoss.Pylon.maxTotalHealth, "arrived DTs shelled a cannon-covered pylon the shipped leg strikes")
    assert(controlNexus.hp == Protoss.Gateway.maxTotalHealth, "the terminus-hold control damaged the gateway anyway - the scenario does not discriminate")
  }
}
