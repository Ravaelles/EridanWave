package starengine

import Placement.Architecture.ArchitecturalAssessment
import ProxyBwapi.Races.Protoss
import Utilities.Time.Forever
import org.scalatest.funsuite.AnyFunSuite

/**
 * Macro-lite (engine addition): scenarios drive the shipped
 * production gate kernels (`MacroSim.insertAt`,
 * `ProduceBuilding.scanAcceptable`, `ProduceBuilding.builderNow`)
 * on engine time through `MacroLite`, instead of hand-mirroring
 * their arithmetic per pilot the way CannonWarpStallScenario
 * had to. The wallet, the clock and the probe pool are the
 * harness's; every gate decision is production code, and the
 * warp itself stays engine-native (power-gated ticks).
 *
 * Arms discriminate treatment from control: `legacyGates` runs
 * the pre-fix semantics (insertion only inside the horizon,
 * foundation only on a clean Accepted) against the shipped
 * gates on identical geometry. Probe pilots hold `BuildAt`
 * until the harness records payment, so no warp ever ticks on
 * an unpaid site.
 */
class MacroLiteScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Production.name + StarEngineTags.Static.name) }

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

  /** The ladder chain on SE geometry: assess reads Unpowered
    * at the cannon tile for the whole run (the grid-Forever
    * telemetry), the choke pylon warps in beside it, and only
    * real psi from the completed pylon lets the cannon tick. */
  private case class ChainResult(cannonDispatch: Int, pylonDone: Int, cannonDone: Int, cannonPaid: Boolean, minerals: Double, buildersFree: Boolean)

  private def runChain(legacy: Boolean): ChainResult = {
    val nexus = new Body(Protoss.Nexus, 0.0, 0.0, Protoss.Nexus.maxTotalHealth)
    val forge = new Body(Protoss.Forge, 0.0, 200.0, Protoss.Forge.maxTotalHealth)
    val pylon = warping(Protoss.Pylon, 400.0, 0.0)
    val cannon = warping(Protoss.PhotonCannon, 500.0, 0.0)
    val probePylon = new Body(Protoss.Probe, 340.0, 120.0, Protoss.Probe.maxTotalHealth)
    val probeCannon = new Body(Protoss.Probe, 460.0, -120.0, Protoss.Probe.maxTotalHealth)
    val harness = new MacroLite(minerals = 1000.0, gas = 0.0, incomeMineralsPerFrame = 0.0, incomeGasPerFrame = 0.0)
    harness.legacyGates = legacy
    val pilots: Map[Body, Pilot] = Map[Body, Pilot](
      nexus -> new Pilots.Hold,
      forge -> new Pilots.Hold,
      probePylon -> new ProbePilot(harness),
      probeCannon -> new ProbePilot(harness))
    val world = new World(Seq(nexus, forge, pylon, cannon, probePylon, probeCannon), Seq.empty, pilots, Seq.empty)
    val pylonOrder = harness.request(Protoss.Pylon, urgent = false, pylon,
      () => (ArchitecturalAssessment.Accepted, 0, false))
    val cannonOrder = harness.request(Protoss.PhotonCannon, urgent = true, cannon,
      () => (ArchitecturalAssessment.Unpowered, Forever(),
        pylon.complete && pylon.dist(cannon) <= World.PsiRadiusPx))
    var pylonDone = -1
    var cannonDone = -1
    var f = 0
    while (f < 4000 && cannonDone < 0) {
      harness.step(world)
      world.step()
      f += 1
      if (pylonDone < 0 && pylon.complete) pylonDone = world.frame
      if (cannon.complete) cannonDone = world.frame
    }
    // One more planning tick: completion releases the builders
    // on the next step, not mid-frame.
    harness.step(world)
    ChainResult(cannonOrder.dispatchedFrame, pylonDone, cannonDone, cannonOrder.paid, harness.minerals,
      harness.orders.forall(_.builder.isEmpty))
  }

  test("the shipped gates dispatch, pay and warp the cannon once the pylon lands") {
    val r = runChain(legacy = false)
    println(s"DIAG macrolite shipped dispatch=${r.cannonDispatch} pylonDone=${r.pylonDone} cannonDone=${r.cannonDone} minerals=${r.minerals}")
    assert(r.cannonDispatch >= 0 && r.cannonDispatch <= 2, "no builder dispatch under the shipped gates")
    assert(r.pylonDone > 0, "the pylon never warped in")
    assert(r.cannonDone >= r.pylonDone + Protoss.PhotonCannon.buildFramesFull - 2, "the cannon ticked before its pylon powered it")
    assert(r.cannonDone <= r.pylonDone + Protoss.PhotonCannon.buildFramesFull + 400, "the powered cannon trailed its warp too long")
    assert(r.cannonPaid, "the cannon warp ran unpaid")
    assert(r.buildersFree, "builders stayed reserved after completion - the probe pool drains")
    assert(r.minerals == 750.0, s"wallet reads ${r.minerals}, expected both prices spent exactly once")
  }

  test("the legacy gates stall the cannon on the same geometry") {
    val r = runChain(legacy = true)
    println(s"DIAG macrolite legacy dispatch=${r.cannonDispatch} pylonDone=${r.pylonDone} cannonDone=${r.cannonDone} minerals=${r.minerals}")
    assert(r.pylonDone > 0, "the legacy control pylon never warped - the geometry does not discriminate")
    assert(r.cannonDispatch < 0, "the legacy gate dispatched on grid-blind assess - the scenario does not reproduce")
    assert(r.cannonDone < 0, "the legacy cannon completed - physics broken")
    assert( ! r.cannonPaid, "the legacy cannon was paid")
    assert(r.minerals == 900.0, s"wallet reads ${r.minerals}, expected only the pylon price spent")
  }

  /** Urgent insertion past the affordability horizon: bank
    * empty, income a trickle, the tile clean Accepted inside
    * Nexus psi. Production clamps urgent insertion into the
    * horizon so the step exists; the legacy horizon test
    * starved it for ~15000 frames. */
  private case class InsertResult(dispatch: Int, paid: Boolean, warpStarted: Boolean, remaining: Int, probeX: Double)

  private def runInsert(legacy: Boolean, foeForge: Boolean): InsertResult = {
    val nexus = new Body(Protoss.Nexus, 0.0, 0.0, Protoss.Nexus.maxTotalHealth)
    val forge = new Body(Protoss.Forge, 0.0, 200.0, Protoss.Forge.maxTotalHealth)
    val cannon = warping(Protoss.PhotonCannon, 100.0, 0.0)
    val probe = new Body(Protoss.Probe, 400.0, 0.0, Protoss.Probe.maxTotalHealth)
    val harness = new MacroLite(minerals = 0.0, gas = 0.0, incomeMineralsPerFrame = 0.01, incomeGasPerFrame = 0.0)
    harness.legacyGates = legacy
    val ours = Seq(nexus, cannon, probe) ++ (if (foeForge) Seq.empty else Seq(forge))
    val foes = if (foeForge) Seq(forge) else Seq.empty[Body]
    val pilots = scala.collection.mutable.Map[Body, Pilot](
      nexus -> new Pilots.Hold,
      probe -> new ProbePilot(harness))
    if ( ! foeForge) pilots(forge) = new Pilots.Hold
    val world = new World(ours, foes, pilots.toMap, Seq.empty)
    val order = harness.request(Protoss.PhotonCannon, urgent = true, cannon,
      () => (ArchitecturalAssessment.Accepted, 0, true))
    var f = 0
    while (f < 600) {
      harness.step(world)
      world.step()
      f += 1
    }
    InsertResult(order.dispatchedFrame, order.paid, cannon.warpStarted, cannon.remainingBuildFrames, probe.x)
  }

  test("urgent insertion dispatches past the horizon; the builder stages unpaid") {
    val shipped = runInsert(legacy = false, foeForge = false)
    val legacy = runInsert(legacy = true, foeForge = false)
    println(s"DIAG macrolite insert shipped dispatch=${shipped.dispatch} legacy dispatch=${legacy.dispatch}")
    assert(shipped.dispatch >= 0 && shipped.dispatch <= 2, "urgent insertion never dispatched past the horizon")
    assert( ! shipped.paid, "the staged builder was paid from an empty wallet")
    assert( ! shipped.warpStarted, "the warp started unpaid - staging leaked mock production")
    assert(shipped.remaining == Protoss.PhotonCannon.buildFramesFull, "the staged warp ticked")
    assert(shipped.probeX < 400.0, "the dispatched builder never walked to the site")
    assert(legacy.dispatch < 0, "the legacy horizon dispatched - the scenario does not discriminate")
    assert(legacy.probeX == 400.0, "the legacy builder walked without a dispatch")
  }

  /** Starved insertion (owner order, Steamhammer expansion):
    * a paced Nexus whose projected affordability sits past the
    * horizon never inserts - until the starved flip lands the
    * step at frame zero and the producer exists (spend still
    * gated by the real wallet). */
  private case class StarvedResult(insertedAt: Int, paid: Boolean)

  private def runStarved(flipAt: Option[Int]): StarvedResult = {
    val target = warping(Protoss.Nexus, 100.0, 0.0)
    val probe = new Body(Protoss.Probe, 3000.0, 0.0, Protoss.Probe.maxTotalHealth)
    val harness = new MacroLite(minerals = 0.0, gas = 0.0, incomeMineralsPerFrame = 0.05, incomeGasPerFrame = 0.0)
    val world = new World(Seq(target, probe), Seq.empty,
      Map(probe -> new ProbePilot(harness)), Seq.empty)
    val order = harness.request(Protoss.Nexus, urgent = false, target,
      () => (ArchitecturalAssessment.Accepted, 0, true))
    var insertedAt = -1
    var f = 0
    while (f < 1500) {
      if (flipAt.contains(f)) order.starved = true
      harness.step(world)
      world.step()
      f += 1
      if (insertedAt < 0 && order.inserted) insertedAt = f
    }
    StarvedResult(insertedAt, order.paid)
  }

  test("a starved request inserts at zero instead of the horizon clamp") {
    val treated = runStarved(flipAt = Some(720))
    val control = runStarved(flipAt = None)
    println(s"DIAG macrolite starved treated=${treated.insertedAt} control=${control.insertedAt}")
    assert(treated.insertedAt >= 720 && treated.insertedAt <= 730,
      "the starved step never landed at frame zero - the producer would not exist")
    assert( ! treated.paid, "the starved warp paid from an empty wallet - currency lock leaked")
    assert(control.insertedAt < 0, "the paced request inserted past the horizon - the scenario does not discriminate")
  }

  /** Paced power gate (owner order, Steamhammer natural
    * cannons): the grid reads Accepted at the cannon tile the
    * whole run, but no complete field covers it until the pylon
    * lands - the shipped dispatch waits for live power, the
    * legacy gate stages the probe at the unpowered site. */
  private case class PowerGateResult(dispatch: Int, pylonDone: Int, cannonDone: Int)

  private def runPowerGate(legacy: Boolean): PowerGateResult = {
    val nexus = new Body(Protoss.Nexus, 0.0, 0.0, Protoss.Nexus.maxTotalHealth)
    val forge = new Body(Protoss.Forge, 0.0, 200.0, Protoss.Forge.maxTotalHealth)
    val pylon = warping(Protoss.Pylon, 400.0, 0.0)
    val cannon = warping(Protoss.PhotonCannon, 500.0, 0.0)
    val probePylon = new Body(Protoss.Probe, 340.0, 120.0, Protoss.Probe.maxTotalHealth)
    val probeCannon = new Body(Protoss.Probe, 460.0, -120.0, Protoss.Probe.maxTotalHealth)
    val harness = new MacroLite(minerals = 1000.0, gas = 0.0, incomeMineralsPerFrame = 0.0, incomeGasPerFrame = 0.0)
    harness.legacyGates = legacy
    val pilots: Map[Body, Pilot] = Map[Body, Pilot](
      nexus -> new Pilots.Hold,
      forge -> new Pilots.Hold,
      probePylon -> new ProbePilot(harness),
      probeCannon -> new ProbePilot(harness))
    val world = new World(Seq(nexus, forge, pylon, cannon, probePylon, probeCannon), Seq.empty, pilots, Seq.empty)
    harness.request(Protoss.Pylon, urgent = false, pylon,
      () => (ArchitecturalAssessment.Accepted, 0, false))
    val cannonOrder = harness.request(Protoss.PhotonCannon, urgent = false, cannon,
      () => (ArchitecturalAssessment.Accepted, 0,
        pylon.complete && pylon.dist(cannon) <= World.PsiRadiusPx))
    var pylonDone = -1
    var cannonDone = -1
    var f = 0
    while (f < 4000 && cannonDone < 0) {
      harness.step(world)
      world.step()
      f += 1
      if (pylonDone < 0 && pylon.complete) pylonDone = world.frame
      if (cannon.complete) cannonDone = world.frame
    }
    PowerGateResult(cannonOrder.dispatchedFrame, pylonDone, cannonDone)
  }

  test("a paced cannon builder waits for live power, legacy stages unpowered") {
    val shipped = runPowerGate(legacy = false)
    val legacy = runPowerGate(legacy = true)
    println(s"DIAG macrolite powergate shipped dispatch=${shipped.dispatch} pylonDone=${shipped.pylonDone} cannonDone=${shipped.cannonDone} legacyDispatch=${legacy.dispatch}")
    assert(shipped.pylonDone > 0, "the shipped pylon never warped in")
    assert(shipped.dispatch >= shipped.pylonDone, "the paced builder dispatched before live power covered the tile")
    assert(shipped.cannonDone >= shipped.pylonDone, "the shipped cannon never completed after power")
    assert(legacy.dispatch >= 0 && legacy.dispatch < legacy.pylonDone,
      "the legacy gate never staged early - the scenario does not discriminate")
  }

  test("a foe Forge never satisfies our prerequisite") {
    val r = runInsert(legacy = false, foeForge = true)
    println(s"DIAG macrolite foe-forge dispatch=${r.dispatch}")
    assert(r.dispatch < 0, "a foe Forge unlocked our cannon - prerequisites read the wrong side")
  }
}
