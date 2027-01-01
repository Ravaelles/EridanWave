
package Micro.Agency

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Physics.{ForceMap, ForceMath}
import Mathematics.Points.Pixel
import Micro.Actions.Combat.Decisionmaking.Combat
import Micro.Actions.Protoss.BeScout
import Micro.Actions.Protoss.Corsair.BeCorsair
import Micro.Actions.Protoss.Detector.BeDetector
import Micro.Actions.Scouting.UmsSearch
import Micro.Targeting.{Target, WallIn}
import Micro.Coordination.Pushing.{TrafficPriorities, TrafficPriority}
import Performance.{Cache, KeyedCache}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer
import scala.reflect.ClassTag

class Agent(val unit: FriendlyUnitInfo) extends DestinationStack with AgencySortOrder {

  /////////////
  // History //
  /////////////

  var lastFrame     : Int = 0
  var lastStim      : Int = 0
  var lastCloak     : Int = 0
  var run           : Int = 0
  var tryingToMove  : Boolean = false // TODO: Can we infer this from destinations?
  var waypointFallback: Option[(Pixel, Double)] = None // (Destination pixel before waypoint substitution, remaining ground-distance threshold for retrying)

  ///////////////
  // Decisions //
  ///////////////

  var toNuke        : Option[Pixel]             = None
  var toAttack      : Option[UnitInfo]          = None
  var toAttackLast  : Option[UnitInfo]          = None
  var toAttackSource: String                    = ""
  var toGather      : Option[UnitInfo]          = None
  var toBoard       : Option[FriendlyUnitInfo]  = None
  var shouldFight   : Boolean                   = false
  var commit        : Boolean                   = false
  var wantsUnload   : Boolean                   = false
  var wantsPickup   : Boolean                   = false
  var priority      : TrafficPriority           = TrafficPriorities.Freedom
  val forces        : ForceMap                  = new ForceMap
  val combat        : Combat                    = new Combat(unit)

  /////////////////
  // Diagnostics //
  /////////////////

  var fightReason : String           = ""
  var lastAction  : Option[String]   = None
  val actions     : ArrayBuffer[String] = new ArrayBuffer[String]()

  /**
   * Feet-only acts: execution that never owns a frame - the HUD and the
   * chains read behaviors, not movement.
   */
  private val feetOnly: Set[String] = Set("Travel")

  def isFeetOnly(value: String): Boolean = feetOnly.contains(value)

  /** Recent action history, newest last: entries carry their frame
    * (89-Walk, 90-Volley); change-only and capped (AgentActionLog). */
  var actionLog: Vector[(Int, String)] = Vector.empty

  def act(value: String): Unit = recordAct(value)

  /** Marker-behavior act (owner order): order-issuing behaviors log
    * themselves by class label; wrappers without the marker stay
    * invisible in the history (see UnitBehavior). */
  def act(behavior: UnitBehavior): Unit = recordAct(AgentActionLog.labelFor(behavior))

  // First bare-Fight reason this frame (the FightOrFlee decider
  // at entry credit): the finalization fallback when Combat's
  // own overwrites leave only the generic "Technique".
  private var fightEntryReason: String = ""

  private def recordAct(value: String): Unit = {
    // Bare "Fight" is recorded RAW here and enriched at execute
    // finalization (review fix): reasons set inside Combat
    // (Technique/Walking/Dodging) postdate the entry credit -
    // only the frame-end reason names the whole frame. The
    // first Fight this frame captures the decider reason as
    // the fallback for the generic overwrite after it.
    if (value == "Fight" && ! actions.contains("Fight"))
      fightEntryReason = fightReason
    actions += value
    actionLog = AgentActionLog.record(actionLog, With.frame, value)
    lastAction = Some(value)
    Debugging.DeathWatch.recordBehavior(unit, value)
  }

  /** Frame-end Fight enrichment: any bare Fight recorded this
    * frame becomes Fight(<reason>) in the chain, the history
    * and lastAction, before any reader runs. The generic
    * "Technique" overwrite yields to the entry decider reason;
    * Walking/Dodging stand (postureFor maps them). DeathWatch
    * rings keep the raw label (forensics tail, not a chain). */
  private def finalizeFightLabel(): Unit = {
    if (actions.contains("Fight")) {
      val reason =
        if (fightReason == "Technique" || fightReason.isEmpty) fightEntryReason
        else fightReason
      val shown = AgentActionLog.displayAct("Fight", reason)
      var i = 0
      while (i < actions.size) {
        if (actions(i) == "Fight") actions(i) = shown
        i += 1
      }
      actionLog = actionLog.map { case (f, label) =>
        if (f == With.frame && label == "Fight") (f, shown) else (f, label)
      }
      if (lastAction.contains("Fight")) lastAction = Some(shown)
    }
    fightEntryReason = ""
  }

  /** Walk-back credit after a nested act: restores `lastAction` without
    * recording a new entry. The nested act's own entry stays in
    * `actionLog` (newest may be the child while `lastAction` is the
    * parent) - frame ownership reads from `lastAction`, the log
    * shows the nested sequence as it happened. */
  def restoreAction(value: String): Unit = {
    lastAction = Some(value)
  }

  ///////////////
  // Execution //
  ///////////////

  def execute(): Unit = {
    if ( ! unit.isFriendly) return // Mind Control

    forces.clear()
    resetDestinations()

    run           += 1
    lastFrame     = With.frame
    toAttackLast  = toAttack
    priority      = TrafficPriorities.Freedom
    fightReason   = ""
    tryingToMove  = false
    wantsUnload   = false
    // Hail persistence (owner order 2026-12-29, reaver death trace
    // f18631-18702): a passenger that right-clicked its shuttle stays
    // hailed until it boards or the ride lapses - the old per-frame
    // reset made EmergencyPickup flicker on Hop frames only, so the
    // shuttle claimed the rescue for one frame and went back to
    // Deliver while the reaver died.
    wantsPickup   = wantsPickup && ! unit.loaded && ride.isDefined
    actions.clear()
    unit.orderTarget.foreach(_.removeDamage(unit))

    _rideGoal = None
    ride.filterNot(_.alive).foreach(_.agent.removePassenger(unit))
    passengers.view.filter(u => ! u.alive || ! u.isOurs || u.unitClass.isBuilding).foreach(removePassenger)
    val passengersReserved = reservedPassengers
    unit.loadedUnits.filterNot(passengersReserved.contains).foreach(addPassenger)

    toAttack  = unit.intent.toAttack
    toGather  = unit.intent.toGather
    toBoard   = unit.intent.toBoard.orElse(toBoard)
    toNuke    = unit.intent.toNuke
    // Building stickiness: keep last frame's building target while
    // no combat threatens (Target decider), over squad reassignments.
    Target.stickyBuilding(unit, toAttackLast).foreach(t => toAttack = Some(t))
    // Dedicated drivers (detector/corsair) below the storm dodge,
    // above the UMS mop-up and the intent/Fight chain.
    Micro.Actions.Protoss.BeDarkTemplar.pollScannerFlee(unit)
    if ( ! combat.tryDodge() && ! WallIn.act(unit).claimed && ! BeDetector.run(unit) && ! BeCorsair.run(unit) && ! BeScout.run(unit) && ! UmsSearch.run(unit)) unit.intent.action(unit)
    finalizeFightLabel()
    Debugging.CherryVis.CherryVis.noteBehavior(unit.id, unit.intent.action)
    lazy val chainString = AgentActionLog.stripWrapperPrefix(actions.distinct.filterNot(isFeetOnly).mkString("/"))
    if (Debugging.CherryVis.CherryVis.enabled && chainString.nonEmpty) {
      Debugging.CherryVis.CherryVis.decision(unit.id, chainString)
    }
    Debugging.BehaviorLog.note(unit.id, chainString)
    Debugging.UnitBehaviorLog.note(unit, chainString)
  }

  /////////////
  // Pushing //
  /////////////

  def escalatePriority(newPriority: TrafficPriority): Unit = if (priority < newPriority && ! unit.flying) priority = newPriority
  val receivedPushForces = new Cache(() => With.coordinator.pushes
    .get(unit)
    .map(p => (p, p.force(unit)))
    .filter(_._2.exists(_.lengthSquared > 0))
    .map(p => (p._1, p._2.get))
    .toVector)
  val receivedPushForce = new KeyedCache(() => ForceMath.sum(receivedPushForces().view.filter(_._1.priority >= priority).map(_._2)), () => priority)
  val receivedPushPriority = new KeyedCache(() => Maff.max(receivedPushForces().view.map(_._1.priority)).getOrElse(TrafficPriorities.Freedom), () => priority)

  /////////////
  // Leading //
  /////////////

  val leader = new Cache(() => unit.squad.flatMap(_.leader(unit.unitClass)))
  var leadFollower: (FriendlyUnitInfo) => Unit = x => {}

  def isLeader: Boolean = leader().contains(unit)

  /////////////////
  // Ridesharing //
  /////////////////

  private val _passengers : ArrayBuffer[FriendlyUnitInfo] = new ArrayBuffer[FriendlyUnitInfo]
  private var _ride       : Option[FriendlyUnitInfo]      = None
  private var _rideGoal   : Option[Pixel]                 = None

  private def reservedPassengers: Vector[FriendlyUnitInfo] = _passengers.synchronized(_passengers.toVector)

  def passengers            : Seq[FriendlyUnitInfo]     = (reservedPassengers ++ unit.loadedUnits).distinct
  def passengersPrioritized : Seq[FriendlyUnitInfo]     = passengers.sortBy(p => - p.unitClass.subjectiveValue - p.energy / 250.0 + p.frameDiscovered / 1e6)
  def hailers               : Seq[FriendlyUnitInfo]     = passengers            .filter(p => ! p.loaded && p.agent.wantsPickup)
  def hailersPrioritized    : Seq[FriendlyUnitInfo]     = passengersPrioritized .filter(p => ! p.loaded && p.agent.wantsPickup)
  def passengerSize         : Int                       = passengers.view.map(_.unitClass.spaceRequired).sum
  def ride                  : Option[FriendlyUnitInfo]  = _ride
  def rideGoal              : Option[Pixel]             = _rideGoal
  def isPrimaryPassenger    : Boolean                   = ride.exists(_.agent.passengersPrioritized.headOption.contains(unit))

  def addPassenger(passenger: FriendlyUnitInfo): Unit = {
    if (passengerSize + passenger.unitClass.spaceRequired > 8 && ! passenger.transport.contains(unit)) return
    passenger.agent.ride.foreach(_.agent.removePassenger(passenger))
    passenger.agent._ride = Some(unit)
    _passengers.synchronized {
      _passengers -= passenger
      _passengers += passenger
    }
  }
  def removePassenger(passenger: FriendlyUnitInfo): Unit = {
    passenger.agent._ride = passenger.agent._ride.filter(_ != unit)
    _passengers.synchronized {
      _passengers -= passenger
    }
  }
  def removeAllPassengers(): Unit = {
    val all = passengers.toVector
    all.foreach(removePassenger)
  }
  def setRideGoal(to: Pixel): Unit = {
    _rideGoal = Some(to)
  }

  ////////////////
  // Blackboard //
  ////////////////

  val blackboard: mutable.Map[Any, Any] = new mutable.HashMap[Any, Any]

  def put(key: Any, value: Any = "Blank"): Unit = {
    blackboard(key) = value
  }
  def get(key: Any): Option[Any] = {
    blackboard.get(key)
  }
  def get[T](key: Any)(implicit tag: ClassTag[T]): Option[T] = {
    blackboard.get(key).filter(tag.runtimeClass.isInstance).map(_.asInstanceOf[T])
  }
  def contains(key: Any): Boolean = {
    blackboard.contains(key)
  }
  def remove(key: Any): Option[Any] = {
    blackboard.remove(key)
  }

  ///////////
  // Other //
  ///////////

  def isScout: Boolean = unit.intent.toScoutTiles.nonEmpty

  def choosePerch(): Destination = perch.set(perch.pixel.orElse(toAttack.map(unit.pixelToFireAtExhaustive)))

  override def toString: String = f"${lastAction.mkString} ${toAttack.map(t => f"$t ").mkString}${super.toString}"
}
