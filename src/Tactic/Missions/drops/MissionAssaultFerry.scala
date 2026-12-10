package Tactic.Missions.drops

import Tactic.Missions.core.MissionDrop
import Lifecycle.With
import Mathematics.Points.Pixel
import Micro.Actions.{Action, Idle}
import Micro.Agency.Commander
import ProxyBwapi.Orders
import Planning.ResourceLocks.LockUnits
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitTracking.AliveEnemies
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.SquadTargeting
import Utilities.UnitCounters.CountUpTo
import Utilities.UnitPreferences.PreferClose

import scala.collection.mutable

/**
 * Ferry: stage at the vanguard and shuttle the army to the front a few
 * units at a time, hunting tanks first (Stardust ShuttleHarass doctrine).
 * Unlike single-trip drops the mission never ends at the front: the crew
 * fights, the Shuttle returns for the waiting pool, fresh troops top up
 * at staging, and delivered fighters stay fighters (excluded from pickup
 * by requiredPassenger, never re-boarded).
 */
class MissionAssaultFerry extends MissionDrop {

  override protected def additionalFormationConditions: Boolean = {
    val crew = With.recruiter.available.count(u => u.isAny(Protoss.Dragoon, Protoss.Zealot) && recruitablePassenger(u))
    val standard = With.blackboard.ferry() && crew >= 4
    // Idle rides fly anyway: vs Terran a healthy taskless Shuttle (or one
    // with no move order at all) gets drafted into the ferry instead of
    // parking, so drops keep pressuring tanks as long as hulls sit idle.
    val idleDraft = idleFerryRideAvailable && crew >= 2

    standard || idleDraft
  }

  private def idleFerryRideAvailable: Boolean =
    With.enemies.exists(_.isTerran) && With.recruiter.available.exists(t =>
      Protoss.Shuttle(t) &&
        FerryIdleDraft.shouldDraft(
          healthFraction = t.totalHealth.toDouble / t.unitClass.maxTotalHealth,
          hasTask = t.squadIntent.action != Idle,
          hasMoveOrder = t.order == Orders.Move))

  val goonLock: LockUnits = new LockUnits(this, u => Protoss.Dragoon(u) && recruitablePassenger(u)).setCounter(CountUpTo(6))
  val zealotLock: LockUnits = new LockUnits(this, u => Protoss.Zealot(u) && recruitablePassenger(u))
  val ferryLock: LockUnits = new LockUnits(this, u => u.isAny(Protoss.Dragoon, Protoss.Zealot) && recruitablePassenger(u)).setCounter(CountUpTo(6))

  private val delivered = new mutable.HashSet[Int]

  override def reset(): Unit = {
    super.reset()
    delivered.clear()
  }

  override protected def requiredPassenger(passenger: FriendlyUnitInfo): Boolean =
    passenger.isAny(Protoss.Dragoon, Protoss.Zealot) && ! delivered(passenger.id)

  override protected def defaultCombatLanding: Boolean = true

  override protected def recruit(): Unit = {
    populateItinerary()
    vicinity = itinerary.headOption.map(_.heart).getOrElse(With.scouting.enemyHome).center
    transportLock.setCounter(CountUpTo(2)).setPreference(PreferClose(vicinity)).acquire()
    if (transportLock.units.isEmpty) { terminate("No transports available"); return }

    val anchor = transportLock.units.head.pixel
    goonLock.setPreference(PreferClose(anchor)).acquire()
    zealotLock.setCounter(CountUpTo(Math.max(0, 6 - goonLock.units.size))).setPreference(PreferClose(anchor)).acquire()
    if (goonLock.units.isEmpty && zealotLock.units.isEmpty) { terminate("No ferry crew available"); return }

    transports ++= transportLock.units
    passengers ++= goonLock.units
    passengers ++= zealotLock.units
  }

  override protected def landingGoal(transport: FriendlyUnitInfo): Pixel =
    frontGoal(transport)

  override protected def readyToRaid(transport: FriendlyUnitInfo): Boolean =
    // Arrival with any crew aboard is raid-ready: delivered fighters
    // stay fighters, so a shuttle carrying only delivered crew
    // disembarks at the goal instead of parking them at home with no
    // unload path left (no required crew can ever re-arm the old gate,
    // and the mission never terminates on its own). Trip-one and mixed
    // crews read identically - required aboard implies non-empty aboard.
    destinationBase.exists(_.isEnemy) &&
      passengersFor(transport).nonEmpty &&
      transport.pixelDistanceCenter(landingGoal(transport)) <= 64

  override protected def onRaidHandoff(transport: FriendlyUnitInfo): Unit = {
    vicinity = landingGoal(transport)
  }

  override protected def missionExpired: Boolean =
    transports.isEmpty

  override def raid(): Unit = {
    SquadTargeting.targetRaid(this)
    passengers.foreach(p => if ( ! p.loaded) p.squadIntend(this).setAction(Idle).setTerminus(vicinity))
    passengers.foreach(_.agent.commit = commitWhileRaiding)
    topUpCrew()
    transports.foreach(ferryCycle)
  }

  private def stagingPoint: Pixel =
    With.scouting.ourMuscleOrigin.center

  private def frontGoal(transport: FriendlyUnitInfo): Pixel = {
    val tanks = AliveEnemies.get().filter(u =>
      u.isAny(Terran.SiegeTankSieged, Terran.SiegeTankUnsieged) && u.likelyStillThere)
    val scored = tanks.flatMap(tank => {
      val dist = transport.pixelDistanceCenter(tank.pixel)
      FerryTargetScoring.score(
        dist,
        Terran.SiegeTankSieged(tank),
        tank.totalHealth.toDouble / tank.unitClass.maxTotalHealth,
        dist > FerryTargetScoring.airThreatRangePixels && With.grids.enemyRangeAir.get(tank.tile) > 0,
        With.grids.enemyRangeGround.get(tank.tile)).map(tank.pixel -> _)
    })
    scored.toVector.sortBy(_._2).headOption.map(_._1).getOrElse(fallbackGoal(transport))
  }

  private def fallbackGoal(transport: FriendlyUnitInfo): Pixel = {
    val warriors = AliveEnemies.get().filter(u =>
      u.likelyStillThere && ! u.flying && u.canAttackGround &&
      u.pixelDistanceCenter(transport) < 32 * 40)
    warriors.toVector.sortBy(transport.pixelDistanceCenter).headOption.map(_.pixel).getOrElse(vicinity)
  }

  private def topUpCrew(): Unit = {
    if (transports.isEmpty) return
    if (transports.exists(t => passengersFor(t).filter(_.loaded).nonEmpty)) return

    val anchor = transports.head.pixel
    ferryLock.setPreference(PreferClose(anchor)).acquire()
    val fresh = ferryLock.units.filterNot(u => passengers.contains(u) || delivered(u.id))
    if (fresh.nonEmpty) {
      passengers ++= fresh
    }
  }

  private def ferryCycle(transport: FriendlyUnitInfo): Unit = {
    val pool = passengersFor(transport)
    pool.filterNot(_.loaded).foreach(p => delivered += p.id)
    val aboard = pool.filter(_.loaded)
    if (aboard.nonEmpty) {
      val goal = frontGoal(transport)
      if (transport.pixelDistanceCenter(goal) <= 64) {
        aboard.sortBy(_.id).headOption.foreach(p => Commander.unload(transport, p))
      } else {
        transport.squadIntend(this).setTerminus(goal).setAction(ActionTravelTransport)
      }
    } else {
      val staging = stagingPoint
      if (transport.pixelDistanceCenter(staging) > 384) {
        transport.squadIntend(this).setTerminus(staging).setAction(ActionTravelTransport)
      } else {
        transport.squadIntend(this).setAction(ActionEvacuateTransport)
      }
    }
  }
}
