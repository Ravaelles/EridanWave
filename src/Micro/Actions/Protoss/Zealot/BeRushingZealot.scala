package Micro.Actions.Protoss.Zealot

import Micro.Actions.UnitControl
import Micro.Agency.FarWalkContinue
import Debugging.Visualizations.Rendering.DrawMap
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Actions.Combat.Maneuvering.Withdraw
import Micro.Actions.Combat.Tactics.Recharge
import Micro.Agency.Commander
import ProxyBwapi.Orders
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Squads.Decisions.{PackCohesion, RetreatVerdict}
import Utilities.Time.Minutes
import Utilities.UnitFilters.{IsWarrior, IsWorker}

/**
 * An early Zealot past our natural, killing what it can reach. This file
 * only decides the order to give: the field score lives in
 * ZealotRushScoring, the stand-or-go call in ZealotRushAssessment, target
 * picks in ZealotRushTargets and recharges in ZealotShieldBattery.
 */
object BeRushingZealot extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Zealot(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    Protoss.Zealot(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    Protoss.Zealot(unit)
    && With.frame < Minutes(8)()
    // Committed hulls never rush (owner order): a blade the duel has
    // committed fights with the pack - the brain walking it at the
    // enemy main instead is the 8Zeal_v_LingUp donation (forceTo
    // across the map from frame zero while the dressed line waited).
    // Baseless maps commit every warrior (SquadAttack), so the same
    // situation gate stands the rush down there - no map-type flag
    // (conventions rule 31).
    && ! unit.agent.commit
    && unit.agent.destinationFinal.pixel.exists(p => ! p.metro.exists(_.isOurs) && p.proximity < 0.5)
    && unit.team.forall(u => u.warriorsCasters.forall(u => u.isAny(Protoss.Probe, Protoss.Zealot, Protoss.ShieldBattery) || u.pixelDistanceCenter(unit) > 320))
    // A trailing hull belongs to the march, never to the rush: the
    // cohesion latch already owns these frames on the march side, so
    // the brain stands down instead of trading move orders with it
    // every frame (stop-start crawl, never full speed). Same latch,
    // same destination - gate and leg agree by construction.
    && ! rallying(unit)
    // A cruising hull belongs to its standing order, never to the rush:
    // with no visible land warrior in fifteen and a far Move already
    // walking, re-deciding the feet trades destinations with the march
    // every frame (Crona flap). Fresh eyes only, like the march above,
    // so the vote agrees by construction - no arbitration.
    && ! FarWalkContinue.continues(
      moving        = unit.pixel != unit.previousPixel(2),
      orderIsMove   = unit.order == Orders.Move,
      orderGoalFar  = unit.orderTargetPixel.exists(t =>
        FarWalkContinue.goalIsFar(unit.pixelDistanceCenter(t) * Maff.inv32)),
      noLandFoeNear = ! unit.matchups.enemies.exists(e =>
        e.alive && e.visible && e.unitClass.isWarrior && ! e.unitClass.isFlyer &&
          unit.pixelDistanceEdge(e) * Maff.inv32 <= FarWalkContinue.foeHorizonTiles),
      stuck         = unit.seeminglyStuck,
      retreating    = RetreatVerdict.heldArmy(With.frame))
  )

  /**
   * Rush yield (pure tiles/flag for the suite, owner order,
   * BetaStar spread): the rush stands down when the cohesion
   * verdict owns the hull OR the blade is past the supreme-
   * medoid band from the pack anchor - zealot company among
   * themselves cannot keep the rush alive twenty tiles ahead of
   * the dragoon core; the army shape is never traded for a sprint.
   */
  def yieldsToPack(distToAnchorTiles: Double, walkHome: Boolean): Boolean =
    walkHome || distToAnchorTiles > PackCohesion.supremeCentroidTiles

  /**
   * Trailing the pack (owner order, BetaStar spread): while the
   * cohesion recall owns the hull - past five tiles of its recall
   * destination, or mateless inside the band - the march owns the
   * feet and the rush stands down instead of trading move orders
   * with it every frame. One latch for every writer now (owner
   * order): this gate ticks the same PackCohesion memory the march
   * legs and the duel behavior tick, same destination (own station
   * when formed, anchor when slotless), same in-range release - so
   * a rushing blade ahead of the pack yields exactly when the pack
   * recalls it, consensus or not. The pack-distance row (owner
   * order): past the medoid band the rush yields even when zealot
   * company stands the verdict down - dragoons twenty tiles
   * behind zealots never happens again (f9550 shape, BetaStar
   * spread series). The old shouldFight veto on the verdict read
   * is gone: the verdict's own gates (approach target, advantage)
   * already encode when a winning blade may spread.
   */
  private def rallying(unit: FriendlyUnitInfo): Boolean = {
    val squad = unit.squad.getOrElse(return false)

    val walkHome = PackCohesion.verdict(
      unit, squad,
      retreating        = RetreatVerdict.heldArmy(With.frame),
      hasTargetInRange  = PackCohesion.hasApproachTarget(unit)) match {
      case PackCohesion.Verdict.WalkHome(_, _) => true
      case PackCohesion.Verdict.StandDown      => false
    }
    val distToAnchorTiles =
      unit.pixelDistanceCenter(PackCohesion.rallyAnchor(squad, unit)) * Maff.inv32

    yieldsToPack(distToAnchorTiles, walkHome)
  }

  override protected def perform(zealot: FriendlyUnitInfo): UnitControl = {
    val fieldScore            = ZealotRushScoring.fieldScore(zealot)
    val battery               = ZealotShieldBattery.best(zealot)
    zealot.agent.decideFight(ZealotRushAssessment.shouldFight(zealot, fieldScore))
    zealot.agent.forceTo(With.scouting.enemyMain.map(_.heart.center).getOrElse(With.scouting.enemyHome.center))
    DrawMap.label(f"$fieldScore%.2f", zealot.pixel.add(0, 24))

    if (onlyAirIsOnUs(zealot) && battery.isDefined) {
      Commander.rightClick(zealot, battery.get)
    } else if (zealot.agent.shouldFight) {
      fight(zealot)
    } else {
      retreat(zealot)
    }
    UnitControl.claimedIf(! zealot.ready)
  }

  /** Everything shootable in range flies and nothing left on the ground is hunting us. */
  private def onlyAirIsOnUs(zealot: FriendlyUnitInfo): Boolean = (
    zealot.matchups.targetsInRange.forall( ! _.unitClass.attacksGround)
    && zealot.matchups.threatsInRange.isEmpty
  )

  private def fight(zealot: FriendlyUnitInfo): Unit = {
    val fleeOutnumbered = ZealotRushTargets.outnumberedByChasers(zealot)
    if (ZealotRushAssessment.canPotshot(zealot) && ! fleeOutnumbered) {
      ZealotRushTargets.potshot(zealot).foreach(attack(zealot, _))
    } else if (ZealotRushTargets.visibleGroundAttackers.isEmpty) {
      Commander.move(zealot)
    } else {
      ZealotRushTargets.best(zealot).foreach(chase(zealot, _, fleeOutnumbered))
    }
    Commander.move(zealot)
  }

  /** Close in on the chosen target, or walk away when it is the fight we cannot win. */
  private def chase(zealot: FriendlyUnitInfo, target: UnitInfo, fleeOutnumbered: Boolean): Unit = {
    if (fleeOutnumbered && target.canMove) {
      retreat(zealot)
    } else if (zealot.readyForAttackOrder(target) || ! target.canMove) {
      attack(zealot, target)
    } else if (target.isAny(Protoss.Zealot, Zerg.Zergling, IsWorker) && target.presumptiveTarget.contains(zealot) && target.inRangeToAttack(zealot)) {
      retreat(zealot)
    } else if (target.speedApproaching(zealot) < 0) {
      zealot.agent.forceTo(target.projectFrames(zealot.cooldownLeft))
      Commander.move(zealot)
    } else {
      attack(zealot, target)
    }
  }

  def attack(zealot: FriendlyUnitInfo, target: UnitInfo): Unit = {
    zealot.agent.toAttack = Some(target)
    Commander.attack(zealot)
  }

  def retreat(zealot: FriendlyUnitInfo): Unit = {
    if (zealot.matchups.pixelsToThreatRange.isEmpty) return

    Recharge(zealot)

    val allies = zealot.matchups.allies.filter(IsWarrior).flatMap(a => a.matchups.pixelsToThreatRange.map(d => (a.pixel, d)))
    val home = Withdraw.toAllies(zealot.matchups.pixelsToThreatRange, allies, With.geography.home.center)

    zealot.agent.forceTo(home)
    Commander.move(zealot)
  }
}
