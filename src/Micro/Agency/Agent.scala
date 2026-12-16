
package Micro.Agency

import Lifecycle.With
import Mathematics.Physics.ForceMap
import Mathematics.Points.Pixel
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.UnitDecision
import Micro.Coordination.Pushing.{TrafficPriorities, TrafficPriority}
import Performance.Cache
import ProxyBwapi.Techs.Tech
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
  /** Observed-order ledger (owner order, drill order commitment): the BWAPI order actually
    * running, stamped on the frame it appears. The doors read it so a hull ordered to move
    * or attack moments ago keeps its order instead of trading it every wake for a twin. */
  var lastOrderKind: String = ""
  var lastOrderFrame: Int = -1000

  ///////////////
  // Decisions //
  ///////////////

  var toNuke        : Option[Pixel]             = None
  var spellIntent   : Option[(Tech, Pixel, Int)]  = None // (Spell, committed pixel, frame): approach it, reconfirm in range, then cast
  var toAttack      : Option[UnitInfo]          = None
  var toAttackLast  : Option[UnitInfo]          = None
  var toAttackSource: String                    = ""
  var toGather      : Option[UnitInfo]          = None
  var toBoard       : Option[FriendlyUnitInfo]  = None
  var shouldFight   : Boolean                   = false
  var commit        : Boolean                   = false
  var wantsUnload   : Boolean                   = false
  var wantsPickup   : Boolean                   = false
  /**
   * Formation-owned feet (owner order): set when the crescent dress
   * picks this hull's slot - the drill freeze below stands down for
   * formation steps, since the formation is the plan. Reset every
   * frame with the destinations; read-only everywhere else.
   */
  var formationStep : Boolean                   = false
  /**
   * The single writer for the fight verdict: the value and its reason
   * always travel together, so the trace never shows one without the
   * other. The reason defaults to sticky: verdicts that only flip the
   * value (rush assessment, muta recovery) keep whatever reason the
   * frame already carried, exactly as the direct writes did before.
   */
  def decideFight(value: Boolean, reason: String = fightReason): Unit = {
    shouldFight = value
    fightReason = reason
  }
  val forces        : ForceMap                  = new ForceMap
  val combat        : Combat                    = new Combat(unit)

  /////////////////
  // Diagnostics //
  /////////////////

  var fightReason : String           = ""
  var lastAction  : Option[String]   = None
  val actions     : ArrayBuffer[String] = new ArrayBuffer[String]()

  /**
   * Feet-only acts (owner order): execution that never owns a frame -
   * the HUD and the chains read behaviors, not movement. Grows only
   * with a game showing a pure-execution act worth hiding.
   */
  private val feetOnly: Set[String] = Set("Travel")

  /** Feet-only test for displays (owner order): the HUD heads-up chains
    * read behaviors, never movement - one source with the CherryVis
    * filter below, so no display re-derives the list. */
  def isFeetOnly(value: String): Boolean = feetOnly.contains(value)
  /**
   * Recent action history, newest last (owner order, in-game forensics,
   * Atlantis style): entries carry their frame (89-Walk, 90-Volley) and
   * the label shows the last eight, so a behavior that owns a single
   * frame stays readable instead of flickering past. Change-only,
   * capped - a flap reads as an alternation. Fresh per game with the
   * agent (same lifecycle as lastAction).
   */
  var actionLog   : Vector[(Int, String)] = Vector.empty
  /**
   * Sticky pick anchor (bug-hunt fix): the last target that WON the
   * ladder, never the last one forced by a frame of illegality (see
   * StickyAnchor). Survives across frames by design; the frame stamp
   * guards id reuse across games (ids restart every game, so a stamp
   * from the future means a new game and the anchor drops).
   */
  var stickyTarget: Option[Int] = None
  var stickyFrame : Int         = -1

  /**
   * Mop-up pick latch (owner order, endgame timeouts): the remembered
   * enemy the line walks down, held across frames so Walk<->Hunt
   * alternation cannot strand the mop-up. Same frame-stamp guard as
   * the sticky pick: ids restart every game.
   */
  var huntTarget: Option[Int] = None
  var huntFrame : Int         = -1

  /**
   * Unit-intention bids (phase 1): posted while capturingBids runs, resolved
   * once by CommanderCore.resolveBids. bidReason carries the entering
   * stage's reason (set by the shared BehaviorStage template, never by
   * behaviors). Direct issuers never touch this queue - it exists only
   * to arbitrate true same-frame overlaps by reason rank instead of
   * sleep order.
   */
  val bids            : ArrayBuffer[UnitIntention] = new ArrayBuffer[UnitIntention]()
  var capturingBids   : Boolean = false
  var bidReason       : Option[UnitIntentionReason.Reason] = None

  def act(value: String): Unit = {
    actions += value
    actionLog = AgentActionLog.record(actionLog, With.frame, value)
    lastAction = Some(value)
  }

  /** Typed decision of the current dispatch (owner order): set by
    * act(UnitDecision), cleared by the stage template before each
    * execute, stamped onto the verdict when the stage claims. */
  var lastDecision: Option[UnitDecision] = None

  /** Typed act: records the decision beside the chain label, so
    * every writer of a decision greps to its UnitDecision case. */
  def act(decision: UnitDecision): Unit = {
    lastDecision = Some(decision)
    act(decision.key)
  }

  /**
   * Chain containers never credit themselves (Action.isContainer): only
   * leaf behaviors reach this buffer, so the trace shows the reasoning
   * path, not its end. Adding a container means overriding the flag on
   * the action itself, never editing a list here.
   */
  private def flushDecisionChain(): Unit = {
    val chain = actions.distinct
    if (chain.nonEmpty) {
      // Feet never name the frame on the HUD (owner order): Travel is how
      // the hull moves, never why - the HUD keeps the last owning behavior
      // (KiteAway, Attack, ...) instead of flickering to movement. A bare
      // Travel stays out of the CherryVis unit log entirely; the forensic
      // chains below still record the frame, so nothing is lost to review.
      val owned = chain.filterNot(feetOnly.contains)
      val label = (if (owned.nonEmpty) owned else chain).mkString("/")
      if (owned.nonEmpty) Debugging.CherryVis.CherryVis.decision(unit.id, label)
      Debugging.Probe.note("Act", unit.id, label)
      Debugging.UnitBehaviorLog.note(unit, label)
      if (With.configuration.formationAudit) Debugging.FormationAudit.tally(label)
      Debugging.DeathWatch.recordBehavior(unit.id, label)
      Debugging.BehaviorLog.note(unit.id, label)
    }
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
    wantsPickup   = false
    formationStep = false
    flushDecisionChain()
    actions.clear()
    bids.clear()
    capturingBids = false
    bidReason = None
    if (stickyFrame > With.frame) stickyTarget = None
    if (huntFrame > With.frame) huntTarget = None
    unit.orderTarget.foreach(_.removeDamage(unit))
    if (unit.order != lastOrderKind) { lastOrderKind = unit.order; lastOrderFrame = With.frame }

    ridesharing.reconcileBoarding()

    toAttack  = unit.squadIntent.toAttack
    toGather  = unit.squadIntent.toGather
    toBoard   = unit.squadIntent.toBoard.orElse(toBoard)
    toNuke    = unit.squadIntent.toNuke
    if ( ! combat.tryDodge()) unit.squadIntent.action(unit)
    Debugging.CherryVis.CherryVis.noteBehavior(unit.id, unit.squadIntent.action)
    flushDecisionChain()
  }

  /////////////
  // Pushing //
  /////////////

  val traffic: Traffic = new Traffic(unit)
  def priority: TrafficPriority = traffic.priority
  def priority_=(value: TrafficPriority): Unit = { traffic.priority = value }
  def escalatePriority(newPriority: TrafficPriority): Unit = traffic.escalatePriority(newPriority)
  def receivedPushForces = traffic.receivedPushForces
  def receivedPushForce = traffic.receivedPushForce
  def receivedPushPriority = traffic.receivedPushPriority

  /////////////
  // Leading //
  /////////////

  val leader = new Cache(() => unit.squad.flatMap(_.leader(unit.unitClass)))
  var leadFollower: (FriendlyUnitInfo) => Unit = x => {}

  def isLeader: Boolean = leader().contains(unit)

  /////////////////
  // Ridesharing //
  /////////////////

  val ridesharing: Ridesharing = new Ridesharing(unit)
  def passengers: Seq[FriendlyUnitInfo] = ridesharing.passengers
  def passengersPrioritized: Seq[FriendlyUnitInfo] = ridesharing.passengersPrioritized
  def hailers: Seq[FriendlyUnitInfo] = ridesharing.hailers
  def hailersPrioritized: Seq[FriendlyUnitInfo] = ridesharing.hailersPrioritized
  def passengerSize: Int = ridesharing.passengerSize
  def ride: Option[FriendlyUnitInfo] = ridesharing.ride
  def rideGoal: Option[Pixel] = ridesharing.rideGoal
  def isPrimaryPassenger: Boolean = ridesharing.isPrimaryPassenger
  def addPassenger(passenger: FriendlyUnitInfo): Unit = ridesharing.addPassenger(passenger)
  def removePassenger(passenger: FriendlyUnitInfo): Unit = ridesharing.removePassenger(passenger)
  def removeAllPassengers(): Unit = ridesharing.removeAllPassengers()
  def setRideGoal(to: Pixel): Unit = ridesharing.setRideGoal(to)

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

  def isScout: Boolean = unit.squadIntent.toScoutTiles.nonEmpty

  def choosePerch(): Destination = perch.set(perch.pixel.orElse(toAttack.map(unit.pixelToFireAtExhaustive)))

  override def toString: String = f"${lastAction.mkString} ${toAttack.map(t => f"$t ").mkString}${super.toString}"
}

