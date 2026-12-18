package starengine

import Gameplans.Protoss.PvP.AntiDTCannon
import Mathematics.Points.Pixel
import Placement.Architecture.ArchitecturalAssessment
import ProxyBwapi.Races.Protoss
import Utilities.Time.Forever
import org.scalatest.funsuite.AnyFunSuite

/**
 * Build-order reproduction (owner order: without a StarEngine
 * test that plays the whole build order, the DT-cannon chain
 * cannot be debugged - it stalls somewhere between seeing the
 * blade and the guns standing, and only ladder games say so).
 *
 * Simplified skeleton, deliberately NOT a combat sim: one tick
 * is one second (24 engine frames), probes mine at a flat
 * rate when not building, buildings warp natively in World
 * (power-gated), and every production gate is the shipped
 * kernel via MacroLite (insertAt / scan tiers / builderNow).
 * Geometry is a TauCross SE-main snapshot: Nexus at its trace
 * pixel, choke west of the base, cannon anchor = the shipped
 * choke.pixelCenter.project(main, 7 tiles), choke pylon placed
 * to cover the anchor. Script: opening supply pylon, gateway,
 * core; at t=120s an observer readies and the enemy Templar
 * is shown - the emergency branch (AntiDTCannon kernels) must
 * land Forge, choke pylon and two cannons, cannons powered
 * only after the pylon completes. Control: no detection, no
 * emergency buildings at all.
 */
class BuildOrderDTSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Production.name + StarEngineTags.DT.name + StarEngineTags.Static.name) }

  private class ProbePilot(harness: MacroLite) extends Pilot {
    override def direct(me: Body, world: World): Directive =
      harness.orderFor(me) match {
        case Some(order) if order.paid => BuildAt(order.building)
        case Some(order)               => MoveTo(order.building.x, order.building.y)
        case None                      => Hold
      }
  }

  private def warping(kind: ProxyBwapi.UnitClasses.UnitClass, x: Double, y: Double): Body = {
    val body = new Body(kind, x, y, kind.maxTotalHealth)
    body.remainingBuildFrames = kind.buildFramesFull
    body
  }

  private case class Outcome(
      forgeDoneSec: Int,
      chokePylonDoneSec: Int,
      cannon1DoneSec: Int,
      cannon2DoneSec: Int,
      emergencyPlaced: Boolean,
      minBank: Double)

  private val nexusPx = Pixel(3040, 3824)
  private val chokePx = Pixel(2304, 3584)
  private val cannonAnchor = chokePx.project(nexusPx, AntiDTCannon.chokeCannonTiles * 32.0)

  private def poweredAssess(world: () => World, body: Body): () => (ArchitecturalAssessment.ArchitecturalAssessment, Int, Boolean) =
    () => {
      val powered = world().powered(body)
      (if (powered) ArchitecturalAssessment.Accepted else ArchitecturalAssessment.Unpowered,
        if (powered) 0 else Forever(), powered)
    }

  private def runBuildOrder(detectSec: Int, chokePylonOffset: (Double, Double) = (96.0, 96.0)): Outcome = {
    val nexus = new Body(Protoss.Nexus, nexusPx.x.toDouble, nexusPx.y.toDouble, Protoss.Nexus.maxTotalHealth)
    val supplyPylon = warping(Protoss.Pylon, 3150.0, 3750.0)
    val gateway = warping(Protoss.Gateway, 3020.0, 3700.0)
    val core = warping(Protoss.CyberneticsCore, 3080.0, 3650.0)
    val forge = warping(Protoss.Forge, 2920.0, 3720.0)
    val chokePylon = warping(Protoss.Pylon, cannonAnchor.x + chokePylonOffset._1, cannonAnchor.y + chokePylonOffset._2)
    val cannon1 = warping(Protoss.PhotonCannon, cannonAnchor.x.toDouble, cannonAnchor.y.toDouble)
    val cannon2 = warping(Protoss.PhotonCannon, cannonAnchor.x + 64.0, cannonAnchor.y.toDouble)
    val observer = new Body(Protoss.Observer, 2900.0, 3550.0, Protoss.Observer.maxTotalHealth)
    val dt = new Body(Protoss.DarkTemplar, 2750.0, 3450.0, Protoss.DarkTemplar.maxTotalHealth)
    dt.cloaked = true
    dt.passive = true
    val probes = (0 until 6).map(i =>
      new Body(Protoss.Probe, 2700.0 + (i % 3) * 90.0, 3400.0 + (i / 3) * 90.0, Protoss.Probe.maxTotalHealth))

    val harness = new MacroLite(minerals = 50.0, gas = 0.0, incomeMineralsPerFrame = 0.0, incomeGasPerFrame = 0.0)
    val pilots = scala.collection.mutable.Map[Body, Pilot](
      nexus -> new Pilots.Hold,
      observer -> new Pilots.Hold,
      dt -> new Pilots.Hold)
    probes.foreach(p => pilots(p) = new ProbePilot(harness))
    val ours = Seq(nexus, supplyPylon, gateway, core, forge, chokePylon, cannon1, cannon2, observer) ++ probes
    var worldRef: World = null
    val world = new World(ours, Seq(dt), pilots.toMap, Seq.empty)
    worldRef = world

    var emergencyPlaced = false
    var forgeDoneSec = -1
    var chokePylonDoneSec = -1
    var cannon1DoneSec = -1
    var cannon2DoneSec = -1
    var minBank = Double.PositiveInfinity

    var sec = 0
    while (sec <= 480) {
      if (sec == 0) harness.request(Protoss.Pylon, urgent = false, supplyPylon, poweredAssess(() => worldRef, supplyPylon))
      if (sec == 15) harness.request(Protoss.Gateway, urgent = false, gateway, poweredAssess(() => worldRef, gateway))
      if (sec == 55) harness.request(Protoss.CyberneticsCore, urgent = false, core, poweredAssess(() => worldRef, core))

      // Detection read (scripted observer sighting at detectSec):
      // the shipped emergency predicate decides, the same reads
      // PvPIdeas translates live state into.
      val dtShown = sec >= detectSec
      val haveForgeOrdered = harness.orders.exists(_.kind == Protoss.Forge)
      val emergency = dtShown && AntiDTCannon.emergencyCannonNow(
        enemyDTShown = true,
        haveAnyCannon = cannon1.complete || cannon2.complete,
        dtBuildSigns = true)
      if (emergency && ! emergencyPlaced) {
        val immediate = AntiDTCannon.orderCannonsNow(
          doForgeCannon = true,
          haveForge = haveForgeOrdered || forge.complete,
          dtLikely = true)
        harness.request(Protoss.Forge, urgent = true, forge, poweredAssess(() => worldRef, forge))
        harness.request(Protoss.Pylon, urgent = true, chokePylon,
          () => (ArchitecturalAssessment.Unpowered, Forever(), world.powered(chokePylon)))
        Seq(cannon1, cannon2).foreach(cannon =>
          harness.request(Protoss.PhotonCannon, urgent = immediate, cannon,
            () => (ArchitecturalAssessment.Unpowered, Forever(), world.powered(cannon))))
        emergencyPlaced = true
      }

      // Mining income: every probe not carrying a build order
      // mines at a flat simplified rate (about one mineral a
      // second per probe - the trace income with six opening
      // probes). MacroLite steps per frame like the production
      // cadence; the second is just the script boundary.
      var frame = 0
      while (frame < 24) {
        val assigned = harness.orders.flatMap(_.builder).toSet
        val mining = probes.count(p => p.alive && ! assigned.contains(p))
        harness.incomeMineralsPerFrame = mining * 0.045
        harness.step(world)
        minBank = math.min(minBank, harness.minerals)
        world.step()
        frame += 1
      }
      if (forgeDoneSec < 0 && forge.complete) forgeDoneSec = sec
      if (chokePylonDoneSec < 0 && chokePylon.complete) chokePylonDoneSec = sec
      if (cannon1DoneSec < 0 && cannon1.complete) cannon1DoneSec = sec
      if (cannon2DoneSec < 0 && cannon2.complete) cannon2DoneSec = sec
      sec += 1
    }
    println("DIAG buildorder orders: " + harness.orders.map(o =>
      s"${o.kind} disp=${o.dispatchedFrame} paid=${o.paid} rem=${o.building.remainingBuildFrames} warpStarted=${o.building.warpStarted}").mkString(" | "))
    println(s"DIAG buildorder forge powered=${world.powered(forge)} bank=${harness.minerals} probes=${probes.map(p => (p.x.toInt, p.y.toInt))}")
    Outcome(forgeDoneSec, chokePylonDoneSec, cannon1DoneSec, cannon2DoneSec, emergencyPlaced, minBank)
  }

  test("shown blade: Forge, choke pylon and two cannons land in order, cannons last") {
    val r = runBuildOrder(detectSec = 120)
    println(s"DIAG buildorder-dt forge=${r.forgeDoneSec}s chokePylon=${r.chokePylonDoneSec}s cannons=${r.cannon1DoneSec}s/${r.cannon2DoneSec}s minBank=${r.minBank}")
    assert(r.emergencyPlaced, "the shipped emergency predicate never fired on a shown blade")
    assert(r.forgeDoneSec > 0, "the Forge never completed")
    assert(r.chokePylonDoneSec > 0, "the choke pylon never completed")
    assert(r.cannon1DoneSec > 0 && r.cannon2DoneSec > 0, "a cannon never completed - the chain stalls after detection")
    assert(r.forgeDoneSec < r.cannon1DoneSec && r.forgeDoneSec < r.cannon2DoneSec, "a cannon warped before its Forge prerequisite")
    assert(r.chokePylonDoneSec < r.cannon1DoneSec && r.chokePylonDoneSec < r.cannon2DoneSec,
      "a cannon completed before its covering pylon - power gating broken")
    assert(r.minBank > -0.001, "the wallet went negative")
  }

  test("a choke pylon placed off-coverage stalls the cannons forever (the ladder symptom)") {
    // The BetaStar stall in miniature: every producer fires,
    // the Forge completes, the pylon completes - but its field
    // reaches no cannon candidate, so the warp never ticks.
    // Placement coverage is the load-bearing link: the same
    // script with the covering offset completes both guns.
    val r = runBuildOrder(detectSec = 120, chokePylonOffset = (-400.0, -96.0))
    println(s"DIAG buildorder-stall forge=${r.forgeDoneSec}s chokePylon=${r.chokePylonDoneSec}s cannons=${r.cannon1DoneSec}s/${r.cannon2DoneSec}s")
    assert(r.emergencyPlaced, "the emergency never fired in the stall arm")
    assert(r.forgeDoneSec > 0, "the Forge prerequisite itself stalled - wrong segment")
    assert(r.chokePylonDoneSec > 0, "the off-coverage pylon never completed - wrong segment")
    assert(r.cannon1DoneSec < 0 && r.cannon2DoneSec < 0,
      "the cannons completed on an uncovered tile - power gating broken")
  }

  test("control: never shown a blade, the emergency buildings never start") {
    val r = runBuildOrder(detectSec = Int.MaxValue)
    println(s"DIAG buildorder-control forge=${r.forgeDoneSec}s cannons=${r.cannon1DoneSec}s/${r.cannon2DoneSec}s emergency=${r.emergencyPlaced}")
    assert( ! r.emergencyPlaced, "the emergency fired without a shown blade")
    assert(r.cannon1DoneSec < 0 && r.cannon2DoneSec < 0, "a cannon completed without the emergency order")
    assert(r.forgeDoneSec < 0, "the emergency Forge completed without the emergency order")
  }
}
