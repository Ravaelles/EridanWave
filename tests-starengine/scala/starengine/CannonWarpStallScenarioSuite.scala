package starengine

import Placement.Architecture.ArchitecturalAssessment
import ProxyBwapi.Races.Protoss
import Tactic.Production.construction.ProduceBuilding
import Utilities.Time.Forever
import org.scalatest.funsuite.AnyFunSuite

/**
 * Cannon never warps (owner order: reproduce the BetaStar series-1
 * symptom locally - requests fired, zero warps in three DT
 * defeats). StarEngine has no MacroSim/Recruiter, so the literal
 * production pipeline cannot run here; what CAN run frame-by-frame
 * in engine time is the production gate arithmetic the stall was
 * made of, with real warp timers and real probe travel. The pilot
 * replicates ProduceBuilding's foundation gate per frame:
 *
 * - assess Unpowered while the cannon tile has no psi and assumed
 *   pylon power lands past the assess window (assess recomputes
 *   from the pylon producer's assumed placement every frame);
 * - the old gate accepted only a clean Accepted;
 * - the shipped gate (ProduceBuilding.foundationAcceptable) also
 *   accepts Unpowered on finite assumed power.
 *
 * Geometry is the SE-spawn failure from the traces (Cairo/Lagos
 * mains): the choke cannon tile sits outside starting psi, and
 * the choke pylon producer - base-restricted to the main zone -
 * places its pylon inside the base, so the cannon tile's power
 * frame stays Forever for the whole game: no foundation, no
 * builder dispatch, no warp (buildNoSite every frame). Arms:
 * old gate + SE (stall), shipped gate + SE (placement unlocked,
 * builder stages, warp waits for real psi), shipped gate +
 * pylon at the anchor (warps), old gate + west spawn inside psi
 * (control: west always worked).
 */
class CannonWarpStallScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.DT.name + StarEngineTags.Static.name) }

  /** MacroSim horizon in frames: GameTime(3, 30) at 24 fps. */
  private val horizonFrames = 5040

  private class BuilderPilot(
      site: (Double, Double),
      useProductionGate: Boolean,
      psiAtSiteFromStart: Boolean,
      assumedPowerCoversSite: Boolean) extends Pilot {

    var dispatchedFrame: Int = -1
    var warpFrame: Int = -1

    override def direct(me: Body, world: World): Directive = {
      val frame = world.frame
      val pylonDone = frame >= Protoss.Pylon.buildFramesFull
      val forgeDone = frame >= Protoss.Forge.buildFramesFull
      val psiNow = psiAtSiteFromStart || (assumedPowerCoversSite && pylonDone)
      // assumePlacement recomputed per frame from the pylon
      // producer's (clamped) expected frames - the series-4
      // arithmetic: completion lands buildFrames past the window.
      val powerFrame =
        if (assumedPowerCoversSite) frame + horizonFrames + Protoss.Pylon.buildFramesFull
        else Forever()
      val assessment =
        if (psiNow) ArchitecturalAssessment.Accepted
        else ArchitecturalAssessment.Unpowered
      val gatePasses =
        if (useProductionGate)
          ProduceBuilding.foundationAcceptable(urgent = true, assessment, powerFrame, Forever())
        else assessment == ArchitecturalAssessment.Accepted
      if (dispatchedFrame < 0 && gatePasses) dispatchedFrame = frame
      if (dispatchedFrame < 0) return Hold

      if (warpFrame < 0 && forgeDone && psiNow && math.hypot(me.x - site._1, me.y - site._2) < 112.0)
        warpFrame = frame

      MoveTo(site._1, site._2)
    }
  }

  private def runScenario(
      useProductionGate: Boolean,
      psiAtSiteFromStart: Boolean,
      assumedPowerCoversSite: Boolean,
      site: (Double, Double),
      maxFrames: Int): (Int, Int) = {
    val builder = new Body(Protoss.Probe, 0.0, 0.0, Protoss.Probe.maxTotalHealth)
    val forge = new Body(Protoss.Forge, -200.0, -100.0, Protoss.Forge.maxTotalHealth)
    val pylon = new Body(Protoss.Pylon, -700.0, -700.0, Protoss.Pylon.maxTotalHealth)
    val pilot = new BuilderPilot(site, useProductionGate, psiAtSiteFromStart, assumedPowerCoversSite)
    val pilots: Map[Body, Pilot] = Map[Body, Pilot](
      builder -> pilot,
      forge -> new Pilots.Hold,
      pylon -> new Pilots.Hold)
    val world = new World(Seq(builder, forge, pylon), Seq.empty, pilots, Seq.empty)
    var f = 0
    while (f < maxFrames && pilot.warpFrame < 0) { world.step(); f += 1 }
    (pilot.dispatchedFrame, pilot.warpFrame)
  }

  test("SE spawn: the old gate stalls forever; the shipped gate stages the builder at the site") {
    // The series-1/4 symptom on SE geometry: requested, queued -
    // and zero warps for thousands of frames under the old gate
    // (power stays Forever at the site). The shipped gate
    // (ProduceBuilding.foundationAcceptable) unlocks placement:
    // the builder stages immediately and the warp still waits
    // for real psi, exactly like the game's own refusal.
    val seSite = (-768.0, -768.0)
    val (oldDispatch, oldWarp) = runScenario(
      useProductionGate = false, psiAtSiteFromStart = false, assumedPowerCoversSite = false, seSite, maxFrames = 6000)
    val (newDispatch, newWarp) = runScenario(
      useProductionGate = true, psiAtSiteFromStart = false, assumedPowerCoversSite = false, seSite, maxFrames = 6000)
    println(s"DIAG stall SE old dispatched=$oldDispatch warp=$oldWarp shipped dispatched=$newDispatch warp=$newWarp")
    assert(oldDispatch < 0, "the old gate dispatched on SE geometry - the scenario does not reproduce")
    assert(oldWarp < 0, "the old gate warped on SE geometry - the scenario does not reproduce")
    assert(newDispatch >= 0 && newDispatch <= 5, "the shipped gate did not unlock placement on SE geometry")
    assert(newWarp < 0, "the shipped gate warped without psi - physics broken")
  }

  test("SE spawn with the pylon at the anchor: dispatch now, warp when Forge and power land") {
    // Placement fix arm: the pylon producer assumes power over
    // the cannon tile (finite power frame), so the shipped gate
    // dispatches the builder immediately and the warp declares
    // once Forge and pylon completions both land.
    val seSite = (-768.0, -768.0)
    val (dispatched, warp) = runScenario(
      useProductionGate = true, psiAtSiteFromStart = false, assumedPowerCoversSite = true, seSite, maxFrames = 6000)
    println(s"DIAG stall SE-anchor dispatched=$dispatched warp=$warp")
    assert(dispatched >= 0 && dispatched <= 5, "the builder was not dispatched on assumed power")
    assert(warp >= Protoss.Forge.buildFramesFull, "the cannon warped before the Forge completed")
    assert(warp <= Protoss.Forge.buildFramesFull + 900, "the cannon warp trailed the completions by too long")
  }

  test("west spawn control: inside starting psi the old gate warped") {
    // Why west spawns always worked: the choke slots start
    // inside psi, assess reads Accepted from frame one.
    val westSite = (-100.0, -100.0)
    val (dispatched, warp) = runScenario(
      useProductionGate = false, psiAtSiteFromStart = true, assumedPowerCoversSite = false, westSite, maxFrames = 6000)
    println(s"DIAG stall west-control dispatched=$dispatched warp=$warp")
    assert(dispatched >= 0 && dispatched <= 5, "the west control never dispatched")
    assert(warp >= Protoss.Forge.buildFramesFull, "the west control warped before the Forge completed")
  }
}
