package Micro.Actions.Combat.Decisioning.Combat.Technique

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Combat.Kernels.TankHug
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.TankVerdict

/**
 * Tank vote (owner order): one decider for the guns - ticks the shared
 * TankVerdict bus from frame-fresh inputs. Nearest tank of either mode,
 * dead-zone free kills, cooling hugs inside reach, latched odds past
 * the band. CombatTechniques gathers nothing for it; the tick reads
 * the field and casts the vote itself (DIP: the ladder only reads the
 * held verdict, never the tank).
 */
object TankVote {

  def tick(unit: FriendlyUnitInfo): Unit = {
      // Single tank verdict (one decider for the guns): the nearest tank
      // of either mode, its reach and dead zone, and the odds on both
      // sides evaluated right at the guns - our nearby pack against the
      // escorts. Dead-zone hulls shoot for free and cooling hugs walk the
      // tank down; inside reach plus standoff the latched odds decide -
      // commit at two-to-one, leave below three-to-two. Past the band
      // the duel has not started and the verdict abstains, keeping the
      // last call instead of renegotiating the edge. FIGHT falls through
      // to the normal duel below; LEAVE walks out through Fallback.
      // A lonely tank is always walked down to the dead zone.
      val nearestTank = Maff.minBy(unit.matchups.threats.view.filter(t => t.unitClass.isTank))(_.pixelDistanceEdge(unit))
      nearestTank match {
        case None => TankVerdict.clear(unit.id)
        case Some(tank) =>
          val reachTiles = tank.pixelRangeAgainst(unit) * Maff.inv32
          val escorts = unit.matchups.threats.view.filter(e =>
            e.id != tank.id &&
            e.alive && e.likelyStillThere &&
            e.unitClass.canAttack(unit) &&
            e.pixelDistanceEdge(tank.pixel) <= TankVerdict.escortRadiusTiles * 32.0).toSeq
          val usSkim = With.units.ours.view.filter(o =>
            o.alive && o.unitClass.isWarrior &&
            o.pixelDistanceCenter(unit.pixel) <= TankVerdict.packRadiusTiles * 32.0)
            .map(_.subjectiveValue).sum
          val foeSkim = (tank +: escorts).map(_.subjectiveValue).sum
          val fightingTanksNow = TankVerdict.held(unit.id).contains(TankVerdict.Fight)
          val tankDesire = TankVerdict.desire(
            unit.pixelDistanceEdge(tank) * Maff.inv32,
            reachTiles,
            tank.pixelRangeMin * Maff.inv32,
            TankHug.shouldHug(
              if (Terran.SiegeTankSieged(tank)) unit.pixelDistanceEdge(tank) * Maff.inv32 else Double.PositiveInfinity,
              unit.cooldownLeft,
              unit.agent.shouldFight,
              unit.canMove),
            unit.unitClass.isWarrior && unit.canAttack(tank),
            escorts.isEmpty,
            usSkim,
            foeSkim,
            fightingTanksNow)
          tankDesire.foreach(TankVerdict.update(unit.id, _))
      }
  }
}
