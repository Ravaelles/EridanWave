package Micro.Actions.Protoss.Shuttle

import Lifecycle.With
import Macro.Facts.MacroFacts
import Mathematics.Maff
import Micro.Actions.Action
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{CombatUnit, FriendlyUnitInfo}
import Tactic.Squads.{SquadAttack, SquadDefendBase}

object ShuttleAdoptPassenger extends Action {

  override def allowed(shuttle: FriendlyUnitInfo): Boolean = BeShuttle.allowed(shuttle)

  override protected def perform(shuttle: FriendlyUnitInfo): Unit = {
    // Reservations made before the pair became shield-whole+safe
    // lapse off-mission: mission-assigned passengers keep their ride
    // (removing it would also break assignedTransport's ride read and
    // re-add/lapse churn every mission tick).
    shuttle.agent.passengers
      .filter(p => Protoss.Reaver(p) && ! p.loaded
        && CombatUnit.lapsesReservation(wholePairSkipsPickup(shuttle, p), missionAssigned(shuttle, p)))
      .foreach(p => shuttle.agent.removePassenger(p))

    val pickupCandidates =
      Maff.orElse(
        shuttle.alliesSquad.view.filter(shouldAdopt(shuttle, _)),
        shuttle.alliesBattle.view.filter(shouldAdopt(shuttle, _)),
        With.units.ours.filter(shouldAdopt(shuttle, _)))

    Maff.maxBy(pickupCandidates)(c => pickupNeed(shuttle, c) / (1.0 + c.pixelDistanceSquared(shuttle))).foreach(shuttle.agent.addPassenger)

    // If we're not doing something fancy, pick up new Reavers as they're born
    if (shuttle.squad.exists(s => s.isInstanceOf[SquadAttack] || s.isInstanceOf[SquadDefendBase])) {
      val newborns = With.units.ours
        .filter(u => ! u.complete && Protoss.Reaver(u) && ! wholePairSkipsPickup(shuttle, u) && u.remainingCompletionFrames < shuttle.framesToTravelTo(u.pixel))
        .toVector

      Maff.minBy(newborns)(_.remainingCompletionFrames).foreach(shuttle.agent.addPassenger)
    }
  }

  private def missionAssigned(shuttle: FriendlyUnitInfo, passenger: FriendlyUnitInfo): Boolean =
    shuttle.squad.exists {
      case drop: Tactic.Missions.MissionDrop => drop.assignedTransport(passenger).contains(shuttle)
      case _ => false
    }

  protected def shouldAdopt(shuttle: FriendlyUnitInfo, passenger: FriendlyUnitInfo): Boolean = {
    val assignedToMission = missionAssigned(shuttle, passenger)
    (
    // Can we adopt this passenger?
    shuttle.canTransport(passenger)
      && shuttle.squad.forall {
        case drop: Tactic.Missions.MissionDrop => drop.assignedTransport(passenger).contains(shuttle)
        case _ => true
      }
      && passenger.transport.isEmpty
      && passenger.agent.ride.forall(shuttle==)
      && passenger.unitClass.spaceRequired + shuttle.agent.passengerSize <= shuttle.unitClass.spaceProvided
      // Do we want to adopt this passenger? Explicit drop missions are
      // orders, not opportunistic adoption - the skip yields to them.
      && (passenger.matchups.targetedByScarab || Protoss.Reaver(passenger) || (Protoss.HighTemplar(passenger) && MacroFacts.techStarted(Protoss.PsionicStorm)))
      && ! (Protoss.Reaver(passenger) && ! assignedToMission && wholePairSkipsPickup(shuttle, passenger))
      && (shuttle.agent.passengers.isEmpty || shuttle.agent.passengers.headOption.map(_.squad).getOrElse(shuttle.squad).forall(passenger.squad.contains))
    )
  }

  /** Shield-whole pair, unattacked lately: loading churns
    * Hover/Pickup/Deliver for nothing (owner order 2026-12-23). */
  private def wholePairSkipsPickup(shuttle: FriendlyUnitInfo, reaver: FriendlyUnitInfo): Boolean =
    CombatUnit.skipsReaverPickup(
      reaverShieldWound = reaver.shieldWound,
      shuttleShieldWound = shuttle.shieldWound,
      reaverAttackedRecently = reaver.lastUnderAttackLessThanAgo(CombatUnit.pickupSkipRecentFrames),
      shuttleAttackedRecently = shuttle.lastUnderAttackLessThanAgo(CombatUnit.pickupSkipRecentFrames),
      reaverTargetedByScarab = reaver.matchups.targetedByScarab)

  protected def pickupNeed(shuttle: FriendlyUnitInfo, hailer: FriendlyUnitInfo): Double = {
    val endangered = hailer.matchups.framesOfSafety < shuttle.framesToTravelTo(hailer.pixel) + 2 * shuttle.unitClass.framesToTurn180
    val sojourning = hailer.agent.destinationFinal().pixelDistance(hailer.pixel) > 32.0 * 20
    var output = 1.0
    if (Protoss.Reaver(hailer))                         output *= 1000
    if (hailer.matchups.targetedByScarab)               output *= 100
    if (shuttle.squad.exists(hailer.squad.contains))    output *= 10
    if (shuttle.battle.exists(hailer.battle.contains))  output *= 5
    if (endangered)                                     output *= 10
    if (sojourning)                                     output *= 2
    output
  }
}
