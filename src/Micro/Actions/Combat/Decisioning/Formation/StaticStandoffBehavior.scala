package Micro.Actions.Combat.Decisioning.Formation
import Micro.Actions.Combat.Decisioning.Combat.Combat

import Micro.Actions.UnitControl
import Lifecycle.With
import Mathematics.Maff
import Micro.Agency.Commander
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Micro.Actions.Combat.Decisioning.Combat.Shared.{NearestShot}

/**
 * Static standoff (pure geometry plus a thin seam): a ranged ground
 * warrior holding the line against an enemy static defense stands its
 * ground instead of milling into the guns. Wounded hulls stand further
 * out (up to 2.7 tiles at full wound, same math as the artillery
 * keep-off): a hull that cannot afford the trade holds a longer line.
 * Shoots whatever it can hit from the hold; holds position inside the
 * stand radius; eases a few pixels back only while standing inside the
 * static's own reach. The nudge is a raw projection, never pathing - units die shuffling for a
 * perfect slot the physics blocks, so the correction stays smaller
 * than a step. Steals only the approach, never the retreat: a fleeing
 * hull still runs for safety.
 */
object StaticStandoff {

  /**
   * Hold the line this close to an enemy static, in tiles, by matchup:
   * cannons reach seven, sieged shells twelve, bunkered rifles five -
   * the line holds outside the threat plus a step, never inside it.
   * Zerg keeps the historical line.
   */
  val protossStandTiles: Double = 7.8
  val zergStandTiles: Double = 9.1
  val terranStandTiles: Double = 6.6
  val terranSiegedStandTiles: Double = 15.2

  /** Stand radius by matchup (pure flags for the suite): sieged Terran
   * first, then race - the guns decide, not the map. */
  def standTiles(vsTerran: Boolean, siegedTanks: Boolean, vsProtoss: Boolean): Double =
    if (vsTerran && siegedTanks) terranSiegedStandTiles
    else if (vsTerran) terranStandTiles
    else if (vsProtoss) protossStandTiles
    else zergStandTiles

  /** Wounded hulls stand this much further out, in tiles at full wound. */
  val woundBonusTiles: Double = 2.7

  /** Nudge step while inside the guns, in tiles: a few pixels, not a walk. */
  val nudgeStepTiles: Double = 0.05

  /** Close exchange edge, in tiles (owner order): inside this the line
    * trades with guns only clearly ahead - a close exchange eats volleys
    * both ways, so the margin must be decisive. */
  val closeEdgeTiles: Double = 7.5

  /** Close-exchange local edge, in score (100 at parity): inside the
    * close band guns trade only ahead by this. */
  val closeEdgeScore: Double = 135.0

  /** Far-exchange local edge, in score: past the close band a smaller
    * edge still trades - distance dilutes the answer. */
  val farEdgeScore: Double = 120.0

  /** Local edge to trade with a gun (pure numbers for the suite): inside
    * seven and a half tiles the line needs the clear edge, further out
    * the smaller one suffices. */
  def hasLocalEdge(distTiles: Double, advantageScore: Double): Boolean =
    advantageScore >= (if (distTiles < closeEdgeTiles) closeEdgeScore else farEdgeScore)

  /** Inside the stand radius plus the wound backoff the unit holds instead of closing. */
  def shouldHold(distTiles: Double, standTiles: Double, backoffTiles: Double): Boolean =
    distTiles <= standTiles + backoffTiles

  /** Inside the static's own reach plus the wound backoff the unit eases out instead of standing. */
  def shouldNudge(distTiles: Double, staticRangeTiles: Double, backoffTiles: Double): Boolean =
    distTiles <= staticRangeTiles + backoffTiles

  /** Raw back-off point, straight away from the static. Seam walkables it. */
  def backoff(own: Mathematics.Points.Pixel, threat: Mathematics.Points.Pixel): Mathematics.Points.Pixel =
    own.project(threat, -nudgeStepTiles * 32.0)
}

object StaticStandoffBehavior extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.canMove && ! unit.flying && ! unit.unitClass.melee && unit.unitClass.isWarrior && ! Protoss.Reaver(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.canMove && ! unit.flying && ! unit.unitClass.melee && unit.unitClass.isWarrior && ! Protoss.Reaver(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  def run(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    if ( ! unit.canMove || unit.flying) return false
    if (unit.unitClass.melee || ! unit.unitClass.isWarrior || Protoss.Reaver(unit)) return false
    if (combat.shouldRetreat) return false
    if ( ! unit.squad.exists(_.holdsLine)) return false

    // Unpowered enemy Protoss buildings never count: without power a
    // cannon cannot shoot, so the line neither stands off nor nudges
    // around masonry that cannot fire.
    val static = Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.isStaticDefense && e.canAttack(unit) &&
      ! Micro.Targeting.StaticPower.unpowered(e.isEnemy, e.unitClass.isBuilding, e.unitClass.isProtoss, e.powered)))(
      unit.pixelDistanceEdge(_))
    if (static.isEmpty) return false

    val gun = static.get
    val distTiles = unit.pixelDistanceEdge(gun) * Maff.inv32
    // Static push (owner order): inside ten tiles with local advantage the
    // pack closes instead of holding the standoff line - holding at nine
    // while the guns reach seven parks dragoons out of their own range
    // forever (Drag&Zeal_v_Sunkens timeout). Same decider as the fallback
    // legs, so the hold and the fallback never disagree at the wall.
    // Targets in range still shoot - only the empty hold stands down.
    if (unit.matchups.targetsInRange.isEmpty) {
      // Skim is the shared wallScan (same filters the hold ran inline);
      // the distance stays the gun's own (reach, not masonry). Tanks gate
      // the push (owner order): a covered line waits for the maxed army
      // or an explicit forced fight, never pushes on odds.
      val (wallUs, wallFoe) = Tactic.Squads.Decisions.MarchDress.localSkim(unit, With.units.ours.view)
      val (breakDragoons, breakTanks) = Tactic.Squads.Decisions.CanBreakThroughTanks.counts()
      if (Tactic.Squads.Decisions.MarchDress.shouldPushThrough(distTiles, wallUs, wallFoe) &&
        Tactic.Squads.Decisions.CanBeatTanksDefence.check(
          With.self.supplyUsed200,
          Tactic.Squads.Decisions.CanBeatTanksDefence.forcedToFightUnit(unit),
          distTiles, breakDragoons, breakTanks)) return false
    }
    // Wounded hulls stand further out: the backoff rides both the nudge
    // and the hold, like the artillery keep-off (same wound math).
    val backoffTiles = unit.woundBonus(0.0, StaticStandoff.woundBonusTiles)
    // Stand radius by matchup (owner order): the guns decide, not the map.
    val standTiles = StaticStandoff.standTiles(
      vsTerran    = With.enemies.exists(_.isTerran),
      siegedTanks = With.units.enemy.exists(e => e.alive && Terran.SiegeTankSieged(e)),
      vsProtoss   = With.enemies.exists(_.isProtoss))
    if (unit.matchups.targetsInRange.nonEmpty) {
      unit.agent.act("StaticStandoff")
      // Tiered volleys with a local edge (owner order): hittable units
      // always answer, but guns trade only ahead - inside seven and a
      // half tiles the line needs the clear edge, further out the
      // smaller one. Without the edge the hold below owns the frame
      // instead of donating volleys into superior guns.
      if (takeEdgedShot(unit)) return true

    }

    if (StaticStandoff.shouldNudge(distTiles, gun.pixelRangeAgainst(unit) * Maff.inv32, backoffTiles)) {
      unit.agent.act("StaticNudge")
      unit.agent.decision.set(StaticStandoff.backoff(unit.pixel, gun.pixel).walkablePixel)
      Commander.move(unit)
      true
    } else if (StaticStandoff.shouldHold(distTiles, standTiles, backoffTiles)) {
      unit.agent.act("StaticStandoff")
      Commander.hold(unit)

      true
    } else false
  }

  /**
   * Edged shot (thin game seam over the tier kernel): the tier pick
   * shoots unless it is a building without the local edge - close guns
   * need the clear edge, far ones the smaller. Shares the push scan
   * below (same twelve-tile window, same skim), so the shot and the
   * push never disagree about the odds. No order, no claim when gated:
   * the hold below owns the frame instead.
   */
  private def takeEdgedShot(unit: FriendlyUnitInfo): Boolean = {
    val pick = NearestShot.pickStaticFight(unit.matchups.targetsInRange, unit.pixelDistanceEdge(_))
    pick.exists(target => {
      // Units always answer; guns trade only ahead (owner order).
      val edged = ! target.unitClass.isBuilding || {
        val (wallUs, wallFoe) = Tactic.Squads.Decisions.MarchDress.localSkim(unit, With.units.ours.view)
        val edge = Information.Battles.ArmyStrength.score(wallUs, wallFoe)
        StaticStandoff.hasLocalEdge(unit.pixelDistanceEdge(target) * Maff.inv32, edge)
      }
      if ( ! edged) false
      else {
        if ( ! unit.orderTarget.contains(target)) {
          unit.agent.act("StaticStandoff")
          Commander.attack(unit, target)
        }

        true
      }
    })
  }
}
