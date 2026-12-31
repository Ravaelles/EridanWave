package Micro.Actions.Basic

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Actions.Combat.Decisionmaking.{FightOrFlee, Superiority}
import Micro.Actions.Combat.Maneuvering.Retreat
import Micro.Actions.Combat.Tactics.Potshot
import Micro.Targeting.Target
import Micro.Agency.Commander
import Micro.Coordination.Pathing.MicroPathing
import Utilities.UnitFilters.IsWorker
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Strategery.Benzene
import Utilities.?
import Utilities.Time.{Minutes, Seconds}

object Gather extends Action {
  
  override def allowed(unit: FriendlyUnitInfo): Boolean = unit.agent.toGather.isDefined
  
  private val combatWindow = Seconds(2)()

  val defenseRadiusPixels = 160

  private def resourceThreatened(resource: UnitInfo): Boolean = resource.tile.enemyRangeGround > 0 || resource.tile.add(1, 0).enemyRangeGround > 0 || resource.returnTile.enemyRangeGround > 0

  private def minerThreatenedAt(miner: FriendlyUnitInfo, resource: UnitInfo): Boolean = (
    (resourceThreatened(resource) || resource.base.exists(_.enemies.exists(e => Protoss.DarkTemplar(e) && e.pixelsToGetInRange(resource) < 32 * 6)))
    && resource.base.exists(_.enemies.exists(e =>
      e.canAttackGround
      && (Zerg.Lurker(e) || ! e.burrowed)
      && e.isNone(IsWorker, Terran.Wraith, Protoss.Arbiter, Protoss.Scout, Zerg.Mutalisk)
      && e.pixelsToGetInRange(miner, resource.pixel) < defenseRadiusPixels)))
  
  override def perform(unit: FriendlyUnitInfo): Unit = {

    // Worker avoid-DT first (owner order, BetaStar mineral-line
    // massacre; ported from f/step-a): a blade inside the avoid
    // band owns the frame outright - latched until gone - so the
    // generic gather/threat logic below never trades frames with
    // a swinging Templar. Storm-style push dodging needs no leg
    // here: workers gather via Combat's threat forces.
    if (Micro.Actions.Combat.Maneuvering.WorkerAvoidDT.run(unit)) return

    // Poll the hurt-retreat latch every Gather frame (review fix):
    // inside the battle block only, its release (threats gone)
    // never ran once a hurt miner left battle membership.
    val hurtRetreatingNow = WorkerCombatSupport.hurtRetreating(unit)

    def resource = unit.agent.toGather.get

    // Worker decision reason (owner order 2026-12-22): what is being
    // gathered - mineral vs gas vs return leg, change-only facade.
    if (Debugging.CherryVis.CherryVis.enabled)
      Debugging.CherryVis.CherryVis.decision(unit.id,
        "Gather " + Information.Battles.KillLedger.shortClassName(resource.unitClass))

    // Gatherer combat micro
    if (unit.battle.nonEmpty) {

      // Move between resources if ours isn't safe to mine and we hope help will arrive
      val baseOriginal      = resource.base
      lazy val baseOpposite = baseOriginal.flatMap(b => b.naturalOf.orElse(b.natural))
      lazy val baseRemote   = Maff.minBy(With.geography.ourBases.filterNot(baseOriginal.contains))(_.heart.groundPixels(baseOriginal.map(_.heart).getOrElse(resource.tileTopLeft)))
      lazy val basePaired   = baseOpposite.orElse(baseRemote).filter(_.isOurs)
      if (minerThreatenedAt(unit, resource)) {
        var       alternativeMineralLocal   = Maff.minBy(baseOriginal .map(_.minerals.view.filterNot(minerThreatenedAt(unit, _))).getOrElse(Seq.empty))(_.pixelDistanceEdge(unit))
        lazy val  alternativeMineralRemote  = Maff.minBy(basePaired   .map(_.minerals.view.filterNot(minerThreatenedAt(unit, _))).getOrElse(Seq.empty))(_.pixelDistanceEdge(unit))
        alternativeMineralLocal = None // TODO: Be smarter about deciding when to abandon base
        unit.agent.toGather = (alternativeMineralLocal.toSeq ++ alternativeMineralRemote).find( ! minerThreatenedAt(unit, _)).orElse(Some(resource))
      }

      // Help initial scout get home
      if (With.frame < Minutes(8)() && unit.metro.exists(_.bases.exists(_.isEnemy)) && unit.matchups.threats.exists( ! _.unitClass.melee) && unit.visibleToOpponents) {
        Commander.gather(unit)
        return
      }

      // Burrow from threats
      if (unit.canBurrow
        && unit.matchups.enemies.exists(enemy =>
          enemy.isNone(IsWorker, Terran.Wraith, Protoss.Arbiter, Protoss.Scout)
          && enemy.pixelDistanceEdge(unit) < enemy.pixelRangeAgainst(unit) + 32)
          && ! unit.tile.enemyDetected) {
        Commander.burrow(unit)
      }

      // Help with fights when appropriate - only while supported:
      // a fighting warrior nearby, the fight already at our blades,
      // the miner at/behind the pack line and never past the
      // farthest warrior (WorkerCombatSupport, ported 2026-12-23).
      lazy val beckonedToFight = (
        unit.battle.isDefined
        && WorkerCombatSupport.supported(unit)
        && unit.base.exists(base =>
          base.isOurs
          && base.enemies.exists(target =>
            ! target.isWorker
            && ! target.unitClass.isFlyer
            && ! target.effectivelyCloaked
            && ! target.isAny(Protoss.Reaver, Protoss.DarkTemplar, Zerg.Lurker, Zerg.InfestedTerran)
            && target.unitClass.attacksOrCastsOrDetectsOrTransports
            && target.pixelDistanceCenter(resource) < defenseRadiusPixels
            && unit.base.map(_.heart.center).forall(target.pixelDistanceCenter(_) < defenseRadiusPixels))))

      if (beckonedToFight) {
        Target.choose(unit)
        Commander.attack(unit)
      }

      // Hurt miners retreat outright (owner order 2026-12-29):
      // below the fight floor in battle with threats present the
      // miner either fights (above) or goes home - never the
      // gather-and-potshot limbo (GAME_D9280E88 f4258-4262, lings
      // on the line while miners neither swung nor mined). The
      // retreat is latched (review fix): flickering battle
      // membership at the range edge no longer oscillates
      // gather<->retreat frame to frame, and the rich/crush
      // no-retreat orders override it exactly like Fight's
      // unsupported-worker leg (one precedence, both brains).
      if (hurtRetreatingNow
        && ! Superiority.richArmyHold(unit) && ! Superiority.crushHold(unit)) {
        Retreat(unit)

        return
      }

      // Escape dangerous melee units
      lazy val stabbers        = unit.matchups.threatsInRange.filter(t => t.unitClass.melee && ! t.burrowed)
      lazy val stabbingLethal  = stabbers.map(e => ?(e.presumptiveTarget.contains(unit), 3, 2) * e.damageOnNextHitAgainst(unit)).sum >= unit.totalHealth
      if (unit.tile.enemyRangeGround > 0 && unit.base.isDefined && stabbingLethal) {
        val drillGoal = (unit.base.get.resources ++ unit.base.flatMap(_.townHall))
          .filter(goal =>
            ((unit.carryingGas || unit.carryingMinerals)  && goal.unitClass.isTownHall  && goal.isOurs) ||
            (!unit.carryingGas                            && goal.unitClass.isGas       && goal.isOurs) ||
            (!unit.carryingMinerals                       && goal.unitClass.isMinerals))
        val bestGoal = Maff.maxBy(drillGoal)(resource => stabbers.map(stabber => resource.pixelDistanceCenter(stabber)).max)
        if (bestGoal.exists(_.unitClass.isTownHall)) {
          Commander.returnCargo(unit)
        } else if (bestGoal.isDefined) {
          // If we expect to die anyway
          if (unit.pixelDistanceEdge(bestGoal.get) < 32) {
            Potshot(unit)
          } else {
            unit.agent.toGather = bestGoal
            Commander.gather(unit)
          }
        }
      }

      // Opportunistic potshots only above the fight floor (owner
      // order 2026-12-29): a hurt miner does not trade shots
      // between mineral trips either. Dragoon overmatch bars
      // them too (owner order 2026-12-30): past ten tiles from
      // base against three-plus Dragoons, no worker trades.
      if (unit.totalHealth > WorkerCombatSupport.fightHp && unit.base.exists(_.isOurs) &&
          ! WorkerCombatSupport.dragoonOvermatch(unit)) {
        Potshot(unit)
      }

      // Run away if threatened during transfer
      lazy val zoneNow        = unit.zone
      lazy val zoneTo         = resource.zone
      lazy val transferring   = ! unit.base.exists(_.owner.isUs) && zoneNow != zoneTo && ! With.geography.ourMetro.zones.contains(zoneNow) && With.geography.ourMetro.zones.contains(zoneTo)
      lazy val threatened     = unit.battle.isDefined && unit.matchups.framesOfSafety < combatWindow && ! unit.matchups.threats.forall(IsWorker)
      lazy val threatCloser   = unit.matchups.threats.exists(_.pixelDistanceCenter(resource.pixel) < unit.pixelDistanceCenter(resource.pixel))
      if (transferring
        && threatened
        && threatCloser
        && (unit.visibleToOpponents || ! unit.matchups.withinSafetyMargin || unit.zone.edges.exists(_.contains(unit.pixel)))) {
        Retreat(unit)
      }
    }

    // Take safe/hidden route to expansion
    if (unit.metro != resource.metro && ! unit.carrying && unit.agent.decision.setAsWaypoint(MicroPathing.getWaypointAlongTilePath(unit, MicroPathing.getSneakyPath(unit, Some(resource.tile.walkableTile)))).isDefined) {
      Commander.move(unit)
    }

    // Benzene travel hack
    if (Benzene() && resource.zone != unit.zone && unit.zone == With.geography.ourMain.zone) {
      Commander.move(unit)
    }
    
    Commander.gather(unit)
  }
}
