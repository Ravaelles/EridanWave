package Micro.Actions.Protoss.Shuttle

import Debugging.SimpleString
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Action
import Micro.Actions.Combat.Maneuvering.Retreat
import Micro.Agency.Commander
import Micro.Coordination.Pathing.MicroPathing
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{CombatUnit, FriendlyUnitInfo}
import Utilities.?

import scala.collection.mutable.ArrayBuffer

object BeShuttle extends Action {

  override def allowed(unit: FriendlyUnitInfo): Boolean = Protoss.Shuttle(unit)

  trait QuestType extends SimpleString
  object Deliver  extends QuestType
  object Hover    extends QuestType
  object Pickup   extends QuestType

  case class ShuttleQuest(passenger: FriendlyUnitInfo, quest: QuestType, multiplier: Double, baseCost: Double, perform: () => Unit) {
    private val passengerScore = ?(
      passenger.isAny(Protoss.Reaver, Protoss.HighTemplar, Protoss.Archon) && (passenger.proximity < 0.7 || passenger.matchups.pixelsToThreatRange.exists(_ < 320)),
      0.0001,
      1.0)
    val finalCost: Double = baseCost * multiplier * passengerScore
  }

  /** Fast-drop reaver (review fix): a loaded Reaver's delivery goal
    * is its squad medoid, excluding the shuttle's own loaded
    * passengers (self-anchor bypass), never its exile rideGoal. One
    * home for the quest cost and the deliver leg. */
  private def fastDropReaver(passenger: FriendlyUnitInfo): Boolean =
    Protoss.Reaver(passenger) && passenger.loaded

  private def fastDropGoal(passenger: FriendlyUnitInfo, shuttle: FriendlyUnitInfo, fallback: Option[Pixel]): Option[Pixel] =
    if ( ! fastDropReaver(passenger)) fallback
    else passenger.squad.flatMap(s => Micro.Actions.Combat.Decisionmaking.Combat.squadMedoid(s,
      excludeIds = shuttle.agent.passengers.map(_.id).toSet)).map(_.pixel).orElse(fallback)

  protected def perform(shuttle: FriendlyUnitInfo): Unit = {
    // Survival first (owner order, Crona shuttle loss): a critically
    // wounded shuttle with foes able to hit it within the wound-scaled
    // bonus band breaks off and retreats out of range - delivering
    // the passenger into a whole army on a dying hull is never worth
    // the pair. Healthy shuttles keep the full quest logic below.
    if (CombatUnit.criticallyWounded(shuttle.shields(), shuttle.shieldWound)
      && shuttle.enemiesThatCanAttackUs(shuttle.woundPercentBonus(0.0, 5.0))) {
      shuttle.agent.act("Evacuate")
      Retreat.delegate(shuttle)

      return
    }

    if (ShuttleDitchPassengers(shuttle)) return
    if (ShuttleAdoptPassenger(shuttle)) return

    // Emergency pickups
    val supported = shuttle.agent.passengersPrioritized
    val hailers = shuttle.agent.hailersPrioritized.filter(supported.contains)
    val hailersMostUrgent = Maff.orElse(
      hailers.filter(_.doomed),
      hailers.filter(_.likelyDoomed),
      hailers.filter(_.likelyDoomedInFrames < 24),
      hailers.filter(_.matchups.engagedUpon),
      hailers.filter(_.matchups.pixelsToThreatRange.exists(_ < 64)))
    val emergencyHailer = Maff.minBy(hailersMostUrgent)(_.pixelDistanceEdge(shuttle))
    emergencyHailer.foreach(u => {
      pickup(shuttle, u, emergency = true)
      shuttle.agent.act("EmergencyPickup")
      return
    })

    // Ordinary pickups/dropoffs/parking
    val fightRadius = 320
    val passengersFighting = supported.filter(p =>
      p.agent.toAttack.isDefined
      || p.agent.perch.isDefined
      || p.matchups.pixelsToThreatRange.exists(_ < fightRadius)
      || p.matchups.enemies.exists(e => Protoss.Shuttle(e) && e.pixelDistanceEdge(p) < fightRadius))
    val anyoneFighting = passengersFighting.nonEmpty

    val quests = new ArrayBuffer[ShuttleQuest]
    supported.foreach(p => {
      // Fast-drop quest goal (review fix): a loaded Reaver's
      // Deliver cost is computed from the MEDOID approach, not
      // the passenger's exile rideGoal, so the medoid delivery
      // actually wins quest arbitration instead of losing to
      // Hover/Pickup on a stale cost base. Medoid excludes the
      // shuttle's own loaded passengers (self-anchor bypass).
      val goal = fastDropGoal(p, shuttle, p.agent.rideGoal)
      val m = ?(passengersFighting.contains(p) || ! anyoneFighting, 1, 10)

      def add(transform: Pixel => ShuttleQuest): Unit = { quests ++= goal.map(transform) }

      lazy val doDeliver  = p.loaded
      lazy val doPickup   = goal.exists(g => p.framesToTravelTo(g) > 24 + ?(p.canAttack, p.unitClass.cooldownOnDrop, 0)) && p.agent.toAttack.forall(t => Math.min(p.pixelsToGetInRange(t), p.pixelsToGetInRange(t, t.projectFrames(p.unitClass.cooldownOnDrop))) > 32)
      lazy val doHover    = p.agent.toAttack.isDefined || p.agent.perch.isDefined || p.team.exists(_.engagedUpon) || p.matchups.pixelsToThreatRange.exists(_ < 320)
              if (doDeliver)  { add(g => ShuttleQuest(p, Deliver, m, shuttle.pixelDistanceCenter(g),      () => deliver(shuttle, g, p)))
      } else  if (doPickup)   { add(g => ShuttleQuest(p, Pickup,  m, shuttle.pixelDistanceEdge(p),        () => pickup(shuttle, p)))
      } else  if (doHover)    { add(g => ShuttleQuest(p, Hover,   m, shuttle.pixelDistanceEdge(p) + 160,  () => ShuttlePark.park(shuttle, Seq(p.pixel))))
      }
    })

    val quest = Maff.minBy(quests)(_.finalCost)
    quest.foreach(q => {
      q.perform()
      shuttle.agent.act(q.quest.toString)
      return
    })

    ShuttlePark(shuttle)
    ShuttleAwait(shuttle)
  }

  // Pick up a passenger
  //
  private def pickup(shuttle: FriendlyUnitInfo, passenger: FriendlyUnitInfo, emergency: Boolean = false): Unit = {
    shuttle.agent.decision.set(passenger.pixel)
    // Emergency staging (owner order 2026-12-29): a wounded pair
    // boards farther from the nearest enemy - the shuttle hovers
    // at the wound-scaled staging point past the passenger and the
    // passenger walks out of the guns to it (EmergencyStandoff).
    val staging = if (emergency) {
      val bonus = EmergencyStandoff.pairBonusTiles(shuttle, passenger)
      if (bonus > 0.0)
        Mathematics.Maff.minBy(passenger.matchups.threats.view.filter(_.alive).toSeq)(t => passenger.pixelDistanceCenter(t.pixel))
          .map(enemy => EmergencyStandoff.stagingPixel(passenger.pixel, enemy.pixel, bonus).walkablePixel)
      else None
    } else None
    if (shuttle.pixelDistanceCenter(passenger) <= 384) {
      Commander.rightClick(shuttle, passenger)
    } else if (staging.isDefined) {
      shuttle.agent.decision.set(staging.get)
      Commander.move(shuttle)
    } else if ( ! emergency && shuttle.matchups.threats.nonEmpty && !shuttle.matchups.withinSafetyMargin) {
      // Ordinary pickups keep the safety gate; an emergency rescue
      // flies the threat-aware path in regardless - the hailer is
      // dying under exactly those guns (owner order 2026-12-29).
      Retreat.delegate(shuttle)
    } else {
      MicroPathing.tryMovingAlongTilePath(shuttle, MicroPathing.getThreatAwarePath(shuttle, preferHome = false, to = Some(passenger.tile)))
    }
  }

  // Heed a passenger's ride goal: a wounded pair drops farther
  // from the nearest enemy than a healthy one (EmergencyStandoff).
  //
  private def deliver(shuttle: FriendlyUnitInfo, goal: Pixel, passenger: FriendlyUnitInfo): Unit = {
    // Reaver fast drop (owner order 2026-12-29, BetaStar trace
    // GAME_BFAAFAD9 f11751-12561): a loaded Reaver is delivered
    // to its squad medoid as fast as the shuttle can fly - no
    // wound-standoff shift, no exile rideGoal. The passenger's
    // own fast-drop leg unloads inside the medoid band.
    val fastDrop = fastDropReaver(passenger)
    val targetGoal = fastDropGoal(passenger, shuttle, Some(goal)).getOrElse(goal)
    val bonus = if (fastDrop) 0.0 else EmergencyStandoff.pairBonusTiles(shuttle, passenger)
    val adjusted =
      if (bonus > 0.0)
        Mathematics.Maff.minBy(shuttle.matchups.threats.view.filter(_.alive).toSeq)(t => targetGoal.pixelDistance(t.pixel))
          .map(enemy => EmergencyStandoff.shiftedGoal(targetGoal, enemy.pixel, bonus).walkablePixel)
          .getOrElse(targetGoal)
      else targetGoal
    shuttle.agent.decision.set(adjusted)
    Commander.move(shuttle)
  }
}
