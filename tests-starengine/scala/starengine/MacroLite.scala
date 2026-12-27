package starengine

import Macro.Scheduling.MacroSim
import Placement.Architecture.ArchitecturalAssessment
import ProxyBwapi.UnitClasses.UnitClass
import Tactic.Production.ProduceBuilding
import Utilities.Time.Forever

/**
 * Macro-lite (StarEngine addition, adapted from f/dropped-messy-2026
 * to THIS tree's kernels): the thinnest economy/queue model that lets
 * scenarios exercise production gate arithmetic on engine time
 * instead of hand-mirroring it per pilot. It owns only the wallet,
 * the clock and the probe pool; gate decisions call shipped code
 * where this tree has it (ProduceBuilding.builderAdvanceFrames /
 * needBuilderWindow extracted kernels, MacroSim.maximumFramesAhead)
 * and documented harness mirrors where this tree's production is
 * lock-based (foundation tiers + paced power gate mirror the fork's
 * scanAcceptable/dispatchPowered shapes - shipped ProduceBuilding
 * accepts foundations via placement foundations + currency lock,
 * which the harness cannot run). The warp itself stays
 * engine-native (World construction phase: builder starts it,
 * power gates the ticks). Payment lands the frame the builder
 * stands adjacent and the wallet covers the price; pilots
 * `MoveTo` the site until `paid`, only then `BuildAt`, so no
 * warp ever ticks unpaid. Supply
 * blocking is out of scope for v1 (documented). No starved term:
 * this tree has no BuildLatency latch (that scenario stays behind).
 */
final class MacroLite(
    var minerals: Double,
    var gas: Double,
    var incomeMineralsPerFrame: Double,
    var incomeGasPerFrame: Double) {

  /** Control-arm gate semantics: insertion only inside the horizon,
    * foundation only on clean Accepted, dispatch without the paced
    * power gate - the naive gates the shipped composition replaced. */
  var legacyGates: Boolean = false

  /** Insertion horizon, frames (MacroSim.maximumFramesAhead). */
  var horizonFrames: Int = MacroSim.maximumFramesAhead

  final case class Order(
      kind: UnitClass,
      urgent: Boolean,
      building: Body,
      assessNow: () => (ArchitecturalAssessment.ArchitecturalAssessment, Int, Boolean)) {
    var dispatchedFrame: Int = -1
    var builder: Option[Body] = None
    var paid: Boolean = false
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
    // The psi provider is excluded for psi kinds (adaptation: this
    // tree's buildUnitsEnabling includes the Pylon, whose COMPLETE
    // presence would gate dispatch before the power gate ever
    // sees the order - power is the paced dispatch gate's job,
    // and the warp ticks stay engine-power-gated regardless).
    val side = if (world.ours.contains(order.building)) world.ours else world.foes
    order.kind.buildUnitsEnabling
      .filter(req => ! order.kind.requiresPsi || req != ProxyBwapi.Races.Protoss.Pylon)
      .forall(req => side.exists(b => b.alive && b.complete && b.kind == req))
  }

  /** Insertion stand-in (pure numbers): urgent requests clamp into
    * the horizon so a step exists; paced requests insert only
    * inside it. Mirrors the affordability projection inside
    * MacroSim.tryInsertAfter + maximumFramesAhead. */
  def insertionOk(urgent: Boolean, framesAfter: Int, horizon: Int): Boolean =
    urgent || framesAfter < horizon

  /** Foundation stand-in (pure flags): tier 0 clean Accepted;
    * tier 1 also live-powered geometry (urgent keeps the
    * reservation override); tier 2 the urgent-unpowered accept.
    * Harness mirror - see class doc. */
  def foundationAcceptable(urgent: Boolean, assessment: ArchitecturalAssessment.ArchitecturalAssessment, powerFrame: Int, foreverFrames: Int): Boolean =
    assessment == ArchitecturalAssessment.Accepted ||
      (urgent && assessment == ArchitecturalAssessment.Unpowered)

  def scanAcceptable(tier: Int, urgent: Boolean, assessment: ArchitecturalAssessment.ArchitecturalAssessment, powerFrame: Int, foreverFrames: Int, geometryPowered: Boolean = false): Boolean =
    if (tier <= 0) assessment == ArchitecturalAssessment.Accepted
    else if (tier == 1) (geometryPowered && (urgent || assessment != ArchitecturalAssessment.IsntBuildable)) ||
      (urgent && foundationAcceptable(urgent, assessment, powerFrame, foreverFrames) && powerFrame < foreverFrames)
    else foundationAcceptable(urgent, assessment, powerFrame, foreverFrames)

  /** Paced power gate stand-in: paced psi dispatch waits for live
    * power; urgent stages immediately. */
  def dispatchPowered(urgent: Boolean, geometryPoweredNow: Boolean): Boolean =
    urgent || geometryPoweredNow

  def step(world: World): Unit = {
    minerals += incomeMineralsPerFrame
    gas += incomeGasPerFrame

    val sorted = orders.toSeq.sortBy(o => if (o.urgent) 0 else 1)
    sorted.foreach { order =>
      val building = order.building
      // Done (or destroyed): the builder rejoins the pool. A dead
      // builder likewise releases (review fix): a corpse must
      // never pay or block dispatch forever.
      if (building.complete || ! building.alive || order.builder.exists(b => ! b.alive)) order.builder = None

      if (building.alive && ! building.complete) {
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
            else insertionOk(order.urgent, framesAfter, horizonFrames)
          if (inserted) order.inserted = true
          if (inserted) {
            val (assessment, powerFrame, geometryPowered) = order.assessNow()
            val foundationOk =
              if (legacyGates) assessment == ArchitecturalAssessment.Accepted
              else (0 to 2).exists(tier => scanAcceptable(
                tier, order.urgent, assessment, powerFrame, Forever(), geometryPowered))
            if (foundationOk) {
              val freeProbes = world.ours.filter(u =>
                u.alive && u.kind == ProxyBwapi.Races.Protoss.Probe &&
                  orders.forall(o => ! o.builder.contains(u)))
              val nearest = if (freeProbes.isEmpty) None else Some(freeProbes.minBy(u => u.dist(building)))
              nearest.foreach { probe =>
                // Fresh-builder advance window, production shape via
                // the extracted shipped kernel: hysteresis 24 + 1.2x
                // travel (no-builder-yet, own-base branch).
                val travelFrames = probe.dist(building) / math.max(0.1, probe.speed)
                val advanceFrames = ProduceBuilding.builderAdvanceFrames(24.0, 1.2, travelFrames)
                val poweredOk = legacyGates || ! order.kind.requiresPsi ||
                  dispatchPowered(order.urgent, geometryPowered)
                // Urgent staging (harness mirror of the fork's
                // builderNow urgent bypass): an urgent builder
                // stages at the site unpaid while the wallet
                // accrues - payment still lands only when the
                // wallet covers the price beside the site. This
                // tree's shipped dispatch has no urgent term
                // (needBuilderWindow is faithful); urgency here is
                // the harness control for insertion-horizon arms.
                val windowOk = order.urgent ||
                  ProduceBuilding.needBuilderWindow(advanceFrames, framesAfter.toDouble, MacroLite.MaxCurrencyFrames)
                if (poweredOk && windowOk) {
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
