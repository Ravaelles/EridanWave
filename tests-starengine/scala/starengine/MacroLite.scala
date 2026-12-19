package starengine

import Macro.Scheduling.Simulation.MacroSim
import Placement.Architecture.ArchitecturalAssessment
import ProxyBwapi.UnitClasses.UnitClass
import Tactic.Production.construction.ProduceBuilding
import Utilities.Time.Forever

/**
 * Macro-lite (StarEngine addition): the thinnest economy/queue
 * model that lets scenarios exercise the PRODUCTION gate
 * kernels on engine time instead of hand-mirroring their
 * arithmetic per pilot - the pattern CannonWarpStallScenario
 * proved out by hand for one defect. It owns only the wallet,
 * the clock and the probe pool; every gate decision calls the
 * shipped kernels (MacroSim.insertAt for insertion,
 * ProduceBuilding.scanAcceptable for the foundation tiers,
 * ProduceBuilding.builderNow for dispatch timing), and the
 * warp itself stays engine-native (World construction phase:
 * builder starts it, power gates the ticks). Payment lands in
 * the harness the frame the builder stands adjacent and the
 * wallet covers the price; scenario pilots hold `BuildAt`
 * until `paid`, so the engine warp can never tick unpaid.
 * Supply blocking is out of scope for v1 (documented):
 * insertion reads minerals/gas affordability only. Probes in
 * scenarios simply delegate their pilot to `orderFor`.
 */
final class MacroLite(
    var minerals: Double,
    var gas: Double,
    var incomeMineralsPerFrame: Double,
    var incomeGasPerFrame: Double) {

  /** Pre-fix gate semantics for control arms: insertion only
    * inside the horizon, foundation only on clean Accepted -
    * the arithmetic that deadlocked whole games. */
  var legacyGates: Boolean = false

  /** Insertion horizon, frames (MacroSim.maximumFramesAhead). */
  var horizonFrames: Int = 5040

  final case class Order(
      kind: UnitClass,
      urgent: Boolean,
      building: Body,
      assessNow: () => (ArchitecturalAssessment.ArchitecturalAssessment, Int, Boolean)) {
    var dispatchedFrame: Int = -1
    var builder: Option[Body] = None
    var paid: Boolean = false
    /** Starved flip (BuildLatency.starved mirror): the script sets
      * it once the denial episode ages past thirty seconds - the
      * shipped insertAt then inserts at frame zero. */
    var starved: Boolean = false
    var inserted: Boolean = false
  }

  val orders = scala.collection.mutable.ArrayBuffer.empty[Order]

  def request(
      kind: UnitClass,
      urgent: Boolean,
      building: Body,
      assessNow: () => (ArchitecturalAssessment.ArchitecturalAssessment, Int, Boolean)): Order = {
    val order = Order(kind, urgent, building, assessNow)
    orders += order
    order
  }

  def orderFor(probe: Body): Option[Order] = orders.find(_.builder.contains(probe))

  private def framesUntilAffordable(cost: Double, bank: Double, income: Double): Int =
    if (cost <= bank) 0
    else if (income <= 0) Forever()
    else math.ceil((cost - bank) / income).toInt

  private def prerequisitesMet(world: World, order: Order): Boolean = {
    // Own side only: a foe Forge never unlocks our cannon - the
    // building's side picks the list its prerequisites live on.
    val side = if (world.ours.contains(order.building)) world.ours else world.foes
    order.kind.requiredUnits.forall(req =>
      side.exists(b => b.alive && b.complete && b.kind == req))
  }

  /**
   * One planning tick: accrue income, retire finished warps to
   * the completed set implicitly via bodies, then walk the
   * queue urgent-first applying the shipped gates in order -
   * insertion (MacroSim.insertAt), foundation (tier scan over
   * the order's live reads), dispatch (builderNow + nearest
   * free probe). Payment lands when the warp actually starts
   * (builder adjacent), like the game's currency lock.
   */
  def step(world: World): Unit = {
    minerals += incomeMineralsPerFrame
    gas += incomeGasPerFrame

    val sorted = orders.toSeq.sortBy(o => if (o.urgent) 0 else 1)
    sorted.foreach { order =>
      val building = order.building
      // Done (or destroyed): the builder rejoins the pool -
      // holding the reservation past completion drained it.
      if (building.complete || ! building.alive) order.builder = None

      if (building.alive && ! building.complete) {
        // Warp start: builder beside the site, wallet covers it.
        if (! order.paid && order.builder.isDefined &&
          order.builder.get.dist(building) <= World.BuildRangePx &&
          minerals >= order.kind.mineralPrice && gas >= order.kind.gasPrice) {
          minerals -= order.kind.mineralPrice
          gas -= order.kind.gasPrice
          order.paid = true
        }
        if (order.builder.isEmpty && prerequisitesMet(world, order)) {
          val mineralFrames = framesUntilAffordable(order.kind.mineralPrice.toDouble, minerals, incomeMineralsPerFrame)
          val gasFrames = framesUntilAffordable(order.kind.gasPrice.toDouble, gas, incomeGasPerFrame)
          val framesAfter = math.max(mineralFrames, gasFrames)
          val inserted =
            if (legacyGates) framesAfter < horizonFrames
            else MacroSim.insertAt(order.urgent, framesAfter, horizonFrames, starved = order.starved).isDefined
          if (inserted) order.inserted = true
          if (inserted) {
            val (assessment, powerFrame, geometryPowered) = order.assessNow()
            val foundationOk =
              if (legacyGates) assessment == ArchitecturalAssessment.Accepted
              else (0 to 2).exists(tier => ProduceBuilding.scanAcceptable(
                tier, order.urgent, assessment, powerFrame, Forever(), geometryPowered))
            if (foundationOk) {
              val freeProbes = world.ours.filter(u =>
                u.alive && u.kind == ProxyBwapi.Races.Protoss.Probe &&
                  orders.forall(o => ! o.builder.contains(u)))
              val nearest = if (freeProbes.isEmpty) None else Some(freeProbes.minBy(u => u.dist(building)))
              nearest.foreach { probe =>
                // Fresh-builder advance window, production shape:
                // hysteresis 24 frames + 1.2x travel (the no-builder-yet,
                // inside-own-base branch of builderAdvanceFrames),
                // against the currency window Seconds(50) = 1200 frames
                // (builderTravelFramesMax for an own-base tile).
                val travelFrames = probe.dist(building) / math.max(0.1, probe.speed)
                val advanceFrames = 24.0 + 1.2 * travelFrames
                // Paced power gate (owner order, harness mirror of
                // ProduceBuilding.needBuilder): a paced psi order
                // dispatches only onto live power - the closure's
                // geometry read - never on grid optimism alone.
                // Legacy arms keep the pre-fix dispatch.
                val poweredOk = legacyGates || ! order.kind.requiresPsi ||
                  ProduceBuilding.dispatchPowered(order.urgent, geometryPowered)
                if (poweredOk && ProduceBuilding.builderNow(order.urgent, advanceFrames, framesAfter.toDouble, MacroLite.MaxCurrencyFrames)) {
                  order.builder = Some(probe)
                  order.dispatchedFrame = world.frame
                }
              }
            }
          }
        }
      }
    }
  }
}

object MacroLite {

  /** Currency window for paced dispatch, in frames: the
    * production builderTravelFramesMax for an own-base tile
    * (Blackboard.maxBuilderTravelFrames, Seconds(50) at 24 fps). */
  val MaxCurrencyFrames: Double = 1200.0
}
