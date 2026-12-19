package Macro.Scheduling.Simulation

import Debugging.SimpleString
import Lifecycle.With
import Macro.Requests._
import Mathematics.Maff
import ProxyBwapi.Buildable
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.Techs.Techs
import ProxyBwapi.UnitClasses.{UnitClass, UnitClasses}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import ProxyBwapi.Upgrades.{Upgrade, Upgrades}
import Utilities.Time.{Forever, GameTime}
import Utilities.{?, CloneyCountMap}

import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer
import Macro.Scheduling.AddonSubstitution
import Macro.Scheduling.MacroProducers

final class MacroSim {
  trait InsertionResult extends SimpleString
  object Success                extends InsertionResult
  object PrecedesMinInsert      extends InsertionResult
  object MissingMinerals        extends InsertionResult
  object MissingGas             extends InsertionResult
  object MissingSupply          extends InsertionResult
  object MissingUpgrade         extends InsertionResult
  object MissingTech            extends InsertionResult
  object MissingProducer        extends InsertionResult
  object MissingUnitRequirement extends InsertionResult
  // Steals denials name the blocking future step (owner order,
  // Steamhammer zero-build): the bare reason could not say WHICH
  // queued step's projection starved the insertion - the denied
  // samples now read StealsMinerals(<step> <projected bank>).
  final case class StealsAddon(blocker: String) extends InsertionResult {
    override def toString: String = s"StealsAddon($blocker)"
  }
  final case class StealsProducer(blocker: String) extends InsertionResult {
    override def toString: String = s"StealsProducer($blocker)"
  }
  final case class StealsMinerals(blocker: String) extends InsertionResult {
    override def toString: String = s"StealsMinerals($blocker)"
  }
  final case class StealsGas(blocker: String) extends InsertionResult {
    override def toString: String = s"StealsGas($blocker)"
  }
  object StealsSupply           extends InsertionResult
  object TooFarInTheFuture      extends InsertionResult

  val redundant = new ArrayBuffer[RequestBuildable]() // We don't need this for bot operation; it's just here for debugging
  val denied    = new ArrayBuffer[(RequestBuildable, InsertionResult)]()
  val steps     = new mutable.ArrayBuffer[MacroStep]()
  // OpenHashMap retains deleted slots across clear(), growing with fresh requests each frame.
  val minInsert = new mutable.HashMap[RequestBuildable, Int]()

  private def _queue: Seq[(RequestBuildable, Int)] = steps.view.filter(_.request.isDefined).map(s => (s.request.get, s.event.dFrames))
  def queue: Seq[(RequestBuildable, Int)] = _queue.filter(_._1.specificTrainee.isDefined) ++ _queue.filter(_._1.specificTrainee.isEmpty)

  private var _simIncomeMineralsPerFrame: Double = _
  private var _simIncomeGasPerFrame: Double = _
  private var _autosupply: Boolean = _

  private def trulyUnoccupied(unit: UnitInfo): Boolean = unit.complete && (unit.remainingOccupationFrames == 0 || unit.isAny(Protoss.Reaver, Protoss.Carrier))
  def simulate(): Unit = {
    _simIncomeMineralsPerFrame = With.accounting.ourIncomePerFrameMinerals
    _simIncomeGasPerFrame = ?(With.gathering.gasIsCappedOnQuantity, With.accounting.ourIncomePerFrameGasMax, With.accounting.ourIncomePerFrameGas)
    _autosupply = false

    redundant.clear()
    denied.clear()
    steps.clear()
    minInsert.clear()

    val initialState = insertInitialState()
    seedLarva()
    seedProducers(initialState)
    seedProductionInProgress(initialState)
    seedTerranAddons(initialState)

    // Populate states as of each event
    updateStatesFrom(1)

    insertRequests()

    // Denial tripwire (owner order, BetaStar zero-cannon): requests the
    // sim refuses never become projects and die silently upstream - the
    // project tripwires below never see them. Count building denials by
    // class and reason (MissingMinerals, MissingProducer, ...) so the
    // next missing building names its layer instead of idling. Buildings
    // only; unit denials are economy noise. The snapshot alongside tells
    // banked minerals, income and queue depth apart: a denial with a
    // full bank and an empty queue is a broken estimate, not poverty.
    denied.view.filter(_._1.unit.exists(_.isBuilding)).foreach { case (request, result) =>
      request.unit.foreach(buildingClass => BuildLatency.noteDenied(buildingClass, With.frame))
      Debugging.ErrorLedger.note(
        "buildDenied.at." + request.unit.map(_.toString).getOrElse("?"),
        Debugging.ErrorLedger.Priority.Low,
        f"frame ${With.frame} ${result.toString} banked=${With.self.minerals.toInt} income=${_simIncomeMineralsPerFrame}%.2f queued=${steps.count(_.request.isDefined)}")
    }
  }

  private def insertInitialState(): MacroState = {
    val initialStep = new MacroStep
    val initialState = initialStep.state
    initialState.minerals           = With.self.minerals
    initialState.gas                = With.self.gas
    initialState.supplyAvailable    = Math.min(400, With.units.ours.filter(u => u.complete || u.isAny(Zerg.Lair, Zerg.Hive)).map(_.unitClass.supplyProvided400).sum)
    initialState.supplyUsed         = With.self.supplyUsed400
    initialState.mineralPatches     = With.self.bases.view.map(_.minerals.count(_.mineralsLeft >= 8)).sum
    initialState.geysers            = With.self.bases.view.map(_.gas.count(g => g.isOurs && g.complete && g.gasLeft > 0)).sum
    initialState.unitsExtant        = new CloneyCountMap(With.macroCounts.oursExtant)
    initialState.unitsComplete      = new CloneyCountMap(With.macroCounts.oursComplete)
    initialState.unitsCompleteASAP  = new CloneyCountMap(With.macroCounts.oursComplete)
    Upgrades.all.foreach(u => initialState.upgrades(u) = With.self.getUpgradeLevel(u))
    initialState.techs ++= Techs.all.view.filter(With.self.hasTech)
    insert(initialStep)
    initialState
  }

  /////////////////////////////////////////////////
  // Construct events for production in progress //
  /////////////////////////////////////////////////

  private def seedLarva(): Unit = {
    With.units.ours
      .filter(u => u.unitClass.isHatchlike && u.openForBusiness)
      .foreach(hatch => larvaSteps(hatch.completionFrame % 342, ASAP = true).foreach(insert))
  }

  private def seedProducers(initialState: MacroState): Unit = {
    With.units.ours
      .filter(trulyUnoccupied)
      .foreach(u => initialState.producers(u.unitClass) += 1)
  }

  private def seedProductionInProgress(initialState: MacroState): Unit = {
    With.units.ours
      .filterNot(trulyUnoccupied)
      .foreach(u => insert(stepForUnitInProgress(u, initialState)))
  }

  private def stepForUnitInProgress(u: FriendlyUnitInfo, initialState: MacroState): MacroStep = {
    val step      = new MacroStep
    val event     = step.event
    event.dFrames = u.remainingOccupationFrames
    val finalClass =
      if (u.isAny(Zerg.Egg, Zerg.Cocoon, Zerg.LurkerEgg)) {
        u.buildType
      } else {
        u.unitClass
      }
    if (u.morphing || ! u.complete) {
      seedUnitCompletion(step, u, finalClass, initialState)
    }
    if (u.upgrading) {
      step.request = Some(RequestUpgrade(u.upgradingType, 1 + With.self.getUpgradeLevel(u.upgradingType)))
      event.dUpgrade = u.upgradingType
      event.dUpgradeLevel = 1 + initialState.upgrades(u.upgradingType)
    } else if (u.teching) {
      step.request = Some(RequestTech(u.techingType))
      event.dTech = u.techingType
    } else if (finalClass.isGas) {
      event.dGeysers += 1
    } else if ( ! u.complete && u.unitClass.isResourceDepot && u.isNone(Zerg.Lair, Zerg.Hive)) {
      val base = u.base.filter(_.townHall.contains(u))
      base.foreach(b => event.dMineralPatches += b.minerals.count(_.mineralsLeft >= 8))
    }
    event.dProducer1  = finalClass
    event.dProducer1N = Maff.fromBoolean(! u.morphing)
    step
  }

  private def seedUnitCompletion(step: MacroStep, u: FriendlyUnitInfo, finalClass: UnitClass, initialState: MacroState): Unit = {
    val event = step.event
    step.request = Some(RequestUnit(finalClass, initialState.unitsExtant(u.unitClass), specificTraineeArg = Some(u)))
    event.dUnitComplete       = finalClass
    event.dUnitCompleteN      = finalClass.copiesProduced
    event.dUnitCompleteASAP   = finalClass
    event.dUnitCompleteASAPN  = finalClass.copiesProduced
    event.dProducer1          = finalClass
    event.dProducer1N         = finalClass.copiesProduced
    if (u.isNone(Zerg.Lair, Zerg.Hive)) {
      event.dSupplyAvailable += finalClass.supplyProvided400
    }
  }

  private def seedTerranAddons(initialState: MacroState): Unit = {
    if ( ! With.self.isTerran) {
      return
    }

    val addons = With.units.ours.filter(_.isAny(Terran.MachineShop, Terran.ControlTower))
    seedExtantAddons(addons, initialState)
    seedAddonProduction(addons, initialState)
  }

  private def seedExtantAddons(addons: Iterable[FriendlyUnitInfo], initialState: MacroState): Unit = {
    addons.foreach(addon => addon.addonOf.foreach(parent => {
      val substitute  = AddonSubstitution.fromReal(addon.unitClass)
      initialState.unitsExtant(substitute) += 1
      if (addon.complete && trulyUnoccupied(parent)) {
        initialState.unitsComplete(substitute) += 1
        initialState.producers(AddonSubstitution.fromReal(addon.unitClass)) += 1
      }
    }))
  }

  private def seedAddonProduction(addons: Iterable[FriendlyUnitInfo], initialState: MacroState): Unit = {
    addons.foreach(addon =>addon.addonOf.foreach(parent => {
      if ( ! addon.complete) {
        val substitute  = AddonSubstitution.fromReal(addon.unitClass)
        val step        = new MacroStep
        val event       = step.event
        step.request = Some(RequestUnit(substitute, initialState.unitsExtant(substitute), specificTraineeArg = Some(addon)))
        event.dFrames             = addon.remainingCompletionFrames
        event.dUnitComplete       = substitute
        event.dUnitCompleteN      = 1
        event.dUnitCompleteASAP   = substitute
        event.dUnitCompleteASAPN  = 1
        event.dAddon              = substitute
        event.dAddonN             = 1
        insert(step)
      } else if ( ! trulyUnoccupied(parent)) {
        val substitute  = AddonSubstitution.fromReal(addon.unitClass)
        val step        = new MacroStep
        val event       = step.event
        event.dFrames   = parent.remainingOccupationFrames
        event.dAddon    = substitute
        event.dAddonN   = 1
        insert(step)
      }
    }))
  }

  private def insertRequests(): Unit = {
    val requests = new ArrayBuffer[RequestBuildable]
    With.scheduler.requests.view
      .map(_.request)
      .filterNot(r => With.blackboard.toCancel().contains(r.buildable))
      // Dragoon-only production (owner order): a known enemy
      // Photon Cannon in PvP ends zealot production entirely -
      // no zealot step ever enters the sim again.
      .filterNot(r => With.self.isProtoss && r.buildable == Protoss.Zealot &&
        MacroSim.suppressZealots(
          vsProtoss = With.enemies.exists(_.isProtoss),
          enemyCannonKnown = With.unitsShown.allEnemies(Protoss.PhotonCannon) > 0))
      .foreach(request => {
        var include: Boolean = false
        include ||= request.upgrade.exists(u => steps.last.state.upgrades(u) < request.quantity)
        include ||= request.tech.exists(t => ! steps.last.state.techs.contains(t))
        include ||= request.unit.isDefined
        include ||= request == RequestAutosupply
        if (include) {
          requests += request
        }
      })

    // For each request, check if we've satisfied it by the end, and if not, insert it.
    // Urgent first (owner order, BetaStar zero-cannon): emergency
    // Forge/cannon orders reserve their minerals ahead of the pump
    // queue instead of sliding right every replan behind it -
    // with banked minerals the Forge still waited nine minutes
    // because fourteen queued steps kept eating its slot.
    requests.sortBy(r => if (r.urgent) 0 else 1).foreach(satisfyRequest)
  }

  private val maximumFramesAhead = GameTime(3, 30)() // The slowest thing in the game is
  private def satisfyRequest(request: RequestBuildable): Unit = {
    if (request == RequestAutosupply) {
      if ( ! _autosupply) {
        minInsert.clear()
      }
      _autosupply = true

      return
    }

    tryInsertRequest(request)
  }

  private def tryInsertRequest(request: RequestBuildable): Unit = {
    val diff = missingCount(request)
    if (diff <= 0) {
      redundant += request

      return
    }

    var allowSupplyInjection: Boolean = true
    var iDiff = 0
    while (iDiff < diff) {
      iDiff += 1
      // Urgent fallback (owner order vs BetaStar DT): no legal
      // insertion point must never mean no step at all - the
      // clamped step at the tail keeps the producer (and its
      // builder dispatch) alive frame after frame while the
      // prerequisites and wallet catch up in the real game.
      // Starvation escape (owner order, Steamhammer zero-build):
      // a building the sim has denied on Steals* for thirty-plus
      // seconds inserts at the tail anyway - seeded projections
      // below early costs otherwise starve producer creation
      // forever while the real wallet could pay. The currency
      // lock still gates the spend in the real game.
      val starvedClass = request.unit.filter(_.isBuilding)
        .filter(cls => BuildLatency.starved(cls, With.frame))
      val foundIndex = findInsertionIndex(request)
      val index = foundIndex.getOrElse(
        if (request.urgent || starvedClass.isDefined) steps.length - 1 else return)

      if (foundIndex.isEmpty && starvedClass.isDefined && ! request.urgent) {
        val blocker = denied.view.filter(_._1 == request).map(_._2.toString).lastOption.getOrElse("?")
        BuildLatency.noteForced(starvedClass.get, With.frame, blocker)
      }

      val stepBefore  = steps(index)
      val framesAfter = framesUntilAffordable(request, stepBefore)
      // Urgent requests insert regardless of the affordability
      // horizon (owner order vs BetaStar DT): the step must exist
      // so the producer - and its builder dispatch - start now;
      // the currency lock still gates the actual spend. Clamped
      // to the horizon so step times stay in the simulated window.
      MacroSim.insertAt(request.urgent, framesAfter, maximumFramesAhead, starved = starvedClass.isDefined).foreach(framesToInsert => {
        val (stepStart, stepFinish, stepsExtra) = constructStepsForRequest(request, framesToInsert)
        if (_autosupply && allowSupplyInjection && supplyWouldRunOut(stepStart, stepBefore)) {
          val farm = With.self.supplyClass
          tryInsertRequest(RequestUnit(farm, stepBefore.state.unitsExtant(farm) + 1, With.frame + stepBefore.event.dFrames - With.self.supplyClass.buildFrames))
          iDiff -= 1
          allowSupplyInjection = false
        } else {
          val iStart = insert(stepStart)
          insert(stepFinish)
          stepsExtra.foreach(insert)
          updateStatesFrom(iStart)
          allowSupplyInjection = true
        }
      })
    }
  }

  // TODO: Don't occupy Probes
  // TODO: Don't return producers which morph
  // TODO: Reduce diff for zergling/scourge

  private def missingCount(request: RequestBuildable): Int = {
    // Units:
    // - (Default) If there is no placement query, use our state count
    // - (Special) If there is a placement query, count our complete units which the tile filter accepts
    var unitDiff = request.unit
      .map(u =>
        request.quantity -
          ?(request.placement.isEmpty,
            ?(request.minStartFrame <= 0,
              steps.last.state.unitsCompleteASAP(u),
              extantBy(request.buildable, request.minStartFrame)),
            With.units.ours
              .filter(u)
              .map(_.tileTopLeft)
              .count(request.placement.get.acceptExisting)))
      .getOrElse(0)
    if (request.unit.exists(_.isTwoUnitsInOneEgg)) {
      unitDiff = (unitDiff + 1) / 2
    }
    val upgradeDiff = request.upgrade.map(u => request.quantity - steps.last.state.upgrades(u)).getOrElse(0)
    val techDiff    = Maff.fromBoolean(request.tech.exists(t => ! steps.last.state.techs.contains(t)))
    Maff.vmax(unitDiff, upgradeDiff, techDiff)
  }

  /** First step after which the request may start, or None if it cannot start
    * within the simulated horizon and has to be denied.
    */
  private def findInsertionIndex(request: RequestBuildable): Option[Int] = {
    var insertionResult : InsertionResult = TooFarInTheFuture
    var stepIndex       : Int             = minInsert.getOrElse(request, 0)
    while (stepIndex < steps.length && steps(stepIndex).event.dFrames < maximumFramesAhead) {
      insertionResult = tryInsertAfter(request, steps(stepIndex), stepIndex)
      if (insertionResult == Success) {
        return Some(stepIndex)
      }

      minInsert(request) = Math.max(stepIndex, minInsert.getOrElse(request, stepIndex))
      stepIndex += 1
    }
    denied += ((request, insertionResult))
    None
  }

  private def framesUntilAffordable(request: RequestBuildable, stepBefore: MacroStep): Int = {
    Math.ceil(Seq(
      request.minStartFrame - With.frame,
      stepBefore.event.dFrames,
      if (request.mineralCost <= stepBefore.state.minerals) 0 else stepBefore.event.dFrames + Maff.nanToN((request.mineralCost - stepBefore.state.minerals)  / _simIncomeMineralsPerFrame,  Forever()),
      if (request.gasCost     <= stepBefore.state.gas)      0 else stepBefore.event.dFrames + Maff.nanToN((request.gasCost      - stepBefore.state.gas)       / _simIncomeGasPerFrame,       Forever()))
      .max).toInt
  }

  /** True when finishing this request would leave us supply-blocked, so a farm
    * is worth inserting first.
    */
  private def supplyWouldRunOut(stepStart: MacroStep, stepBefore: MacroStep): Boolean = {
    if (stepStart.event.dSupplyUsed <= 0) {
      return false
    }

    val indexAfterSupplyWouldFinish = fit(stepStart.event.dFrames + With.self.supplyClass.buildFrames)
    val stepAfterSupplyWouldFinish  = steps(Math.min(indexAfterSupplyWouldFinish, steps.length - 1))
    stepAfterSupplyWouldFinish.state.supplyAvailable < Math.min(
      400,
      stepBefore.state.supplyUsed
      + stepStart.event.dSupplyUsed
      + stepBefore.state.supplyUsePerFrame * With.self.supplyClass.buildFrames / 2)
  }

  private def extantAt(buildable: Buildable, step: MacroStep): Int = {
    val state = step.state
    buildable.asUnit.map(state.unitsExtant.apply)
      .orElse(buildable.asTech.map(t => Maff.fromBoolean(state.techs.contains(t))))
      .getOrElse(state.upgrades(buildable.asInstanceOf[Upgrade]))
  }

  private def extantBy(buildable: Buildable, absoluteFrame: Int = 0): Int = {
    extantAt(
      buildable,
      ?(absoluteFrame == 0,
        steps.last,
        steps
          .reverseIterator
          .find(_.event.dFrames + With.frame < absoluteFrame)
          .getOrElse(steps.head)))
  }

  private def tryInsertAfter(request: RequestBuildable, step: MacroStep, i: Int): InsertionResult = {
    lazy val atFrame = {
      val mineralFrames = Math.max(0, Maff.nanToInfinity((request.mineralCost - step.state.minerals)  / _simIncomeMineralsPerFrame))
      val gasFrames     = Math.max(0, Maff.nanToInfinity((request.gasCost     - step.state.gas)       / _simIncomeGasPerFrame))
      step.event.dFrames + Math.max(mineralFrames, gasFrames)
    }
    if (minInsert.get(request).exists(_ > i)) {
      return PrecedesMinInsert
    } else if (request.mineralCost > Math.max(0, step.state.minerals) && _simIncomeMineralsPerFrame == 0) {
      return MissingMinerals
    // TODO: Restore this check once we update income per-state
    // else if (request.gasCost > Math.max(0, step.state.gas) && _simIncomeGasPerFrame == 0
    } else if (request.gasCost > Math.max(0, step.state.gas) && step.state.unitsComplete(Terran.Refinery) + step.state.unitsComplete(Protoss.Assimilator) + step.state.unitsComplete(Zerg.Extractor) == 0) {
      return MissingGas
    } else if (request.upgradeRequired.exists(u => step.state.upgrades(u._1) < u._2)) {
      return MissingUpgrade
    } else if (request.techRequired.exists(t => ! step.state.techs.contains(t))) {
      return MissingTech
    } else if (step.state.producers(request.producerRequired) < request.producersRequired) {
      return MissingProducer
    } else if (request.unitsRequired.exists(_.withMacroSubstitutes.map(step.state.unitsComplete).sum == 0)) {
      return MissingUnitRequirement
    }

    var j = i + 1
    lazy val justInTimeSupply = request.unit.exists(_.isFarm) && request.minStartFrame > 0
    while (j < steps.length) {
      val futureStep = steps(j)
      val state = futureStep.state
      lazy val blocker = futureStep.request.map(_.toString).getOrElse("<seed step>")
      if (request.producerRequired != UnitClasses.None && state.producers(request.producerRequired) < request.producersRequired && futureStep.event.dFrames < atFrame + request.buildFrames) {
        return StealsProducer(s"$blocker producers=${state.producers(request.producerRequired)}")
      } else if (request.mineralCost > Math.max(0, state.minerals) && ! (justInTimeSupply && futureStep.request.exists(_.unit.exists(_.supplyRequired400 > 0)))) {
        return StealsMinerals(s"$blocker minerals=${state.minerals.toInt}")
      } else if (request.gasCost > Math.max(0, state.gas)) {
        return StealsGas(s"$blocker gas=${state.gas.toInt}")
      } else if (request.addonRequired.exists(addon => step.state.producers(AddonSubstitution.fromReal(addon)) <= 0)) {
        return StealsAddon(s"$blocker addon=${request.addonRequired}")
      }

      j += 1
    }

    // Do second loop checking for supply-stealing
    // We must do this AFTER the other checks in order to not say "this totally unaffordable request is fine because we're rejecting it for StealsSupply and can just add more supply"
    if ( ! _autosupply) { // Disabling this under the assumption that we will autosupply as needed
      j = i + 1
      while (j < steps.length) {
        val futureStep = steps(j)
        val state = futureStep.state
        if (request.supplyRequired > Math.max(0, state.supplyAvailable - state.supplyUsed)) {
          return StealsSupply
        }

        j += 1
      }
    }

    // Verify that the request doesn't block us on supply.
    // This check must happen last! We only want to attempt to clear a supply block if no other problems exist.
    //
    // Dilemma:
    // If we're trying to pump High Templar, followed by Zealots, are nearly maxed, and are low on gas,
    // then we may be reserving a huge buffer of supply for the High Templar that will go unused for a long time.
    // In the meantime, we could be making Zealots!
    //
    // So if an insertion would block us on supply, but put us near the supply cap, allow it.
    if ( ! _autosupply && request.supplyRequired > Math.max(0, step.state.supplyAvailable - step.state.supplyUsed) && step.state.supplyUsed < 380) {
      return MissingSupply
    }

    Success
  }

  private def fit(dFrames: Int): Int = {
    // Binary search to figure out where the step falls
    var min = 1
    var max = steps.length
    while(true) {
      val at = (min + max) / 2
      val dFramesBefore = if (at <= 0)            Int.MinValue else steps(at - 1).event.dFrames
      val dFramesAfter  = if (at >= steps.length) Int.MaxValue else steps(at    ).event.dFrames
      if (dFramesBefore > dFrames) {
        max = at - 1
      } else if (dFramesAfter <= dFrames) {
        min = at + 1
      } else {
        return at
      }
    }
    throw new RuntimeException("Failed to insert a MacroStep")
  }

  private def insert(step: MacroStep): Int = {
    val at = fit(step.event.dFrames)
    steps.insert(at, step)
    at
  }

  val consumingProducers: Array[UnitClass] = Array(Protoss.HighTemplar, Protoss.DarkTemplar, Zerg.Larva, Zerg.Hydralisk, Zerg.Hatchery, Zerg.Lair, Zerg.CreepColony, Zerg.Spire)
  private def constructStepsForRequest(request: RequestBuildable, framesAfter: Int): (MacroStep, MacroStep, Seq[MacroStep]) = {
    val consumeProducer     =   request.unit.isDefined && consumingProducers.contains(request.producerRequired)
    val stepStart           =   new MacroStep
    val stepFinish          =   new MacroStep
    val eventStart          =   stepStart.event
    val eventFinish         =   stepFinish.event
    stepStart.request       =   Some(request)
    eventStart.dFrames      =   framesAfter
    eventStart.dMinerals    = - request.mineralCost
    eventStart.dGas         = - request.gasCost
    eventStart.dSupplyUsed  =   request.supplyRequired
    eventStart.dProducer1   =   request.producerRequired
    eventStart.dProducer1N  = - request.producersRequired
    eventStart.dAddon       =   request.addonRequired.map(AddonSubstitution.fromReal).getOrElse(UnitClasses.None)
    eventStart.dAddonN      = - request.addonRequired.size
    eventFinish.dFrames     =   eventStart.dFrames + request.buildFrames
    if ( ! consumeProducer) {
      eventFinish.dProducer1  =   eventStart.dProducer1
      eventFinish.dProducer1N = - eventStart.dProducer1N
    }
    val ASAP = request.unit.exists(u => request.minStartFrame <= With.frame + Maff.div4(u.buildFrames))
    request.unit.foreach(u => {
      eventStart.dUnitExtant1         = u
      eventStart.dUnitExtant1N        = u.copiesProduced
      eventFinish.dUnitComplete       = u
      eventFinish.dUnitCompleteN      = u.copiesProduced
      eventFinish.dUnitCompleteASAP   = ?(ASAP, u, UnitClasses.None)
      eventFinish.dUnitCompleteASAPN  = ?(ASAP, u.copiesProduced, 0)
      eventFinish.dProducer2          = u
      eventFinish.dProducer2N         = 1
      eventFinish.dAddon              = request.addonRequired.map(AddonSubstitution.fromReal).getOrElse(?(AddonSubstitution(u), AddonSubstitution.fromReal(u), UnitClasses.None))
      eventFinish.dAddonN             = ?(AddonSubstitution(u), 1, request.addonRequired.size)
      eventFinish.dSupplyAvailable    = u.supplyProvided400
      eventFinish.dGeysers            = Maff.fromBoolean(u.isGas)
    })
    if (Seq(Protoss.HighTemplar, Protoss.DarkTemplar, Zerg.Larva, Zerg.Drone, Zerg.Hatchery, Zerg.Lair, Zerg.CreepColony, Zerg.Spire, Zerg.Hydralisk, Zerg.Mutalisk).contains(request.producerRequired)) {
      eventStart.dUnitExtant2   =   request.producerRequired
      eventStart.dUnitExtant2N  = - request.producersRequired
    }
    request.tech.foreach(eventFinish.dTech = _)
    request.upgrade.foreach(upgrade => {
      eventFinish.dUpgrade      = upgrade
      eventFinish.dUpgradeLevel = request.quantity
    })
    val stepsExtra = ?(eventFinish.dUnitComplete.isHatchlike, larvaSteps(stepFinish.event.dFrames, ASAP), Seq.empty)
    (stepStart, stepFinish, stepsExtra)
  }

  private def larvaSteps(startFrame: Int, ASAP: Boolean): Seq[MacroStep] = {
    (0 until 12).map(i => {
      val larvaStep = new MacroStep
      val larvaEvent = larvaStep.event
      larvaEvent.dFrames            = startFrame + 342 * i
      larvaEvent.dUnitExtant1       = Zerg.Larva
      larvaEvent.dUnitExtant1N      = 1
      larvaEvent.dUnitComplete      = Zerg.Larva
      larvaEvent.dUnitCompleteN     = 1
      larvaEvent.dUnitCompleteASAP  = ?(ASAP, Zerg.Larva, UnitClasses.None)
      larvaEvent.dUnitCompleteASAPN = ?(ASAP, 1, 0)
      larvaEvent.dProducer1         = Zerg.Larva
      larvaEvent.dProducer1N        = 1
      larvaStep
    })
  }

  lazy val suppliers: Vector[UnitClass] = UnitClasses.all.filter(_.supplyProvided400 > 0)
  def ourSuppliers: Seq[UnitClass]  = suppliers.view.filter(_.race == With.self.raceCurrent) // Exclude the town halls for now due to how long they take to finish
  private def updateStatesFrom(index: Int): Unit = {
    var i = index
    while (i < steps.length) {
      val previous = steps(i - 1)
      val step     = steps(i)
      MacroStateAdvance.advance(
        previous.state,
        step.state,
        step.event,
        step.event.dFrames - previous.event.dFrames,
        _simIncomeMineralsPerFrame,
        _simIncomeGasPerFrame)
      step.state.supplyUsePerFrame = MacroProducers.ours.view.map(p => step.state.unitsExtant(p.producer) * p.supplyUsePerFrame).sum
      i += 1
    }
  }
}

object MacroSim {

  /** Insertion frame (pure frames/flags for the suite): paced
    * requests insert only inside the affordability horizon;
    * urgent ones always insert, clamped to the horizon so the
    * step time stays in the simulated window (owner order vs
    * BetaStar DT - an urgent cannon with no step has no producer,
    * no builder, no warp, however long the wallet stays poor).
    * Starved ones insert at zero: thirty seconds denied already
    * spent the wait - the producer exists now, the real wallet
    * gates the spend (owner order, Steamhammer expansion). */
  /** Zealot suppression (pure flags for the suite, owner order):
    * in PvP, once an enemy Photon Cannon is known, zealot
    * requests never enter the sim - dragoons only. The cannon
    * turns the mirror into a dragoon game; blades walking into
    * cannon ground feed it. */
  def suppressZealots(vsProtoss: Boolean, enemyCannonKnown: Boolean): Boolean =
    vsProtoss && enemyCannonKnown

  def insertAt(urgent: Boolean, framesAfter: Int, horizon: Int, starved: Boolean = false): Option[Int] =
    // Starved inserts NOW (owner order, Steamhammer expansion):
    // clamped to the horizon, the forced step sat 3.5 minutes
    // out and the producer never existed while the real wallet
    // could pay - the currency lock gates the spend, the step
    // itself starts at frame zero.
    if (starved) Some(0)
    else if (urgent) Some(Math.min(framesAfter, horizon))
    else if (framesAfter < horizon) Some(framesAfter)
    else None
}


