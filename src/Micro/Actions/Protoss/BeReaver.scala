package Micro.Actions.Protoss

import Lifecycle.With
import Micro.Actions.Action
import Micro.Actions.Combat.Decisionmaking.{Combat, FightOrFlee}
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.?

object BeReaver extends Action {

  val cooldownOnLanding = 30

  override def allowed(unit: FriendlyUnitInfo): Boolean = Protoss.Reaver(unit)

  override protected def perform(unit: FriendlyUnitInfo): Unit = {
    if (unit.agent.ride.forall(_.pixelDistanceEdge(unit) > ?(unit.agent.isPrimaryPassenger, 64, 32))) {
      return
    }

    // A zero weapon cooldown cannot release another Scarab while the previous one is alive.
    // Rescue before combat starts preparing another shot.
    if ( ! unit.loaded && ! unit.agent.commit && unit.hasActiveScarab && unit.cooldownLeft <= With.latency.remainingFrames && unit.matchups.threatsInRange.nonEmpty) {
      unit.agent.act("Hop")
      clickShuttle(unit)
      return
    }

    if (unit.agent.fightReason == FightOrFlee.Reave && unit.transport.isDefined) {
      if (unit.matchups.targetNearest.exists(unit.hasScarabPathTo(_, unit.pixel))) Commander.requestUnload(unit)
    }

    if (unit.transport.isDefined) {
      // Fast drop (owner order 2026-12-29, BetaStar trace
      // GAME_BFAAFAD9 f11751-12561: loaded Reaver #228 rode the
      // shuttle 800+ frames without unloading - Deliver and the
      // slot walk fought over the shuttle's feet while the gun
      // sat exiled from the fight): once the ride is inside the
      // medoid band, drop NOW, even under fire - a Reaver near
      // its pack beats a perfect scarab lane from exile. The
      // Transport layer still requires an adjacent walkable
      // tile to land on.
      // Medoid excludes every loaded passenger (review fix):
      // a copassenger nearest the centroid reads rideToMedoid
      // ~0 wherever the shuttle happens to be, bypassing every
      // landing check below. MissionDrop squads exempt (their
      // cargo timing is mission-owned, like PackLeash).
      val rideToMedoidTiles = for {
        ride   <- unit.agent.ride.filterNot(_ => unit.squad.exists(_.isInstanceOf[Tactic.Missions.MissionDrop]))
        squad  <- unit.squad
        medoid <- Combat.squadMedoid(squad, excludeIds = ride.agent.passengers.map(_.id).toSet)
      } yield ride.pixelDistanceEdge(medoid.pixel) * Mathematics.Maff.inv32
      if (rideToMedoidTiles.exists(t => reaverFastDropApplies(isLoaded = true, rideToMedoidTiles = t))) {
        unit.agent.act("ReaverFastDrop")
        Commander.requestUnload(unit)
      // Try to land next to lead passenger
      } else if (
        unit.agent.shouldFight
          && (unit.scarabs > 0 || unit.trainee.exists(_.remainingCompletionFrames < cooldownOnLanding + With.latency.latencyFrames))
          && unit.tile.walkable
          && unit.agent.toAttack.orElse(unit.matchups.targetNearest).exists(unit.hasScarabPathTo(_, unit.pixel))
          && unit.agent.ride.exists(_.agent.passengersPrioritized.headOption.exists(r =>
          Protoss.Reaver(r)
            && r != unit
            && r.agent.shouldFight
            && ! r.loaded
            && r.pixelDistanceEdge(unit) < 32))) {
        Commander.requestUnload(unit)
      }
    } else {
      lazy val canShoot             = unit.scarabs > 0 && ! unit.hasActiveScarab && unit.matchups.targetsInRange.exists(unit.hasScarabPathTo(_, unit.pixel))
      lazy val inRangeOfPlebian     = unit.matchups.threatsInRange.exists(t => ! t.flying && t.pixelRangeAgainst(unit) < unit.pixelRangeAgainst(t))
      lazy val needRefresh          = unit.cooldownLeft > cooldownOnLanding + 2 * With.latency.latencyFrames // Reaver cooldown resets to 30 when dropped: https://github.com/OpenBW/openbw/blob/master/bwgame.h#L3165
      lazy val needlesslyEndangered = needRefresh && (inRangeOfPlebian || ! canShoot)
      lazy val needlesslyDoomed     = unit.cooldownLeft >= unit.doomedInFrames

      // Dodge danger
      if ( ! unit.agent.commit && (needlesslyEndangered || needlesslyDoomed || unit.matchups.targetedByScarab)) {
        unit.agent.act("Hop")
        clickShuttle(unit)

      // Hopping in and out of a Shuttle actually shortens your cooldown by forcing it to reset to 30
      } else if (needRefresh) {
        unit.agent.act("Refresh")
        clickShuttle(unit)
      }
    }
  }

  /** Fast-drop band, in edge tiles (owner order 2026-12-29):
    * the ride this close to the squad medoid drops the Reaver
    * immediately. */
  val reaverFastDropTiles: Double = 6.0

  /** Fast-drop kernel (pure tiles for the suite). */
  def reaverFastDropApplies(isLoaded: Boolean, rideToMedoidTiles: Double): Boolean =
    isLoaded && rideToMedoidTiles <= reaverFastDropTiles

  def clickShuttle(unit: FriendlyUnitInfo): Unit = {
    Commander.rightClick(unit, unit.agent.ride.get)
  }
}
