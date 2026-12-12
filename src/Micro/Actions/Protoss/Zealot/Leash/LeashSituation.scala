package Micro.Actions.Protoss.Zealot.Leash

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.Combat.Decisioning.Combat.Kernels.TankHug
import Micro.Actions.Protoss.Zealot.ZealotLeash
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.SuicideMission

/**
 * Leash snapshot (thin game reads over one unit): everything the leash
 * verdict needs, read once per frame. Legs never read past this - the
 * decider owns the choice, the behavior only executes it.
 */
final case class LeashSituation(
  isZealot: Boolean,
  canMove: Boolean,
  isScout: Boolean,
  yolo: Boolean,
  suicide: Boolean,
  retreatHeld: Boolean,
  hasOwnHittable: Boolean,
  tankHugHold: Boolean,
  staticVetoed: Boolean,
  anchor: Option[Pixel],
  anchorTiles: Double,
  vsProtoss: Boolean,
  meleeToGunsTiles: Double,
  walkdownFoe: Option[Pixel],
  structureToGunsTiles: Double,
  structureFoe: Option[Pixel],
  screenFoe: Option[Pixel],
  avgDragoonGapTiles: Double,
  pressDragoons: Boolean,
  ownPixel: Pixel)

object LeashSituation {

  /**
   * Snapshot read (thin game reads, no decisions): pre-gate context,
   * the anchor, the walk-down and chase picks, the screen reference and
   * its gap, and the latch state the behavior maintains. The decider
   * answers from this alone. Distances to dragoons read off the anchor
   * dragoon (nearest) - the leash guards the zealot's own guns, never a
   * march across the map.
   */
  def read(unit: FriendlyUnitInfo, retreatHeld: Boolean): LeashSituation = {
    val anchor = Maff.minBy(With.units.ours.view.filter(o => o != unit && o.alive && Protoss.Dragoon(o)))(
      _.pixelDistanceCenter(unit.pixel))
    val anchorPx = anchor.map(_.pixel)
    val anchorTiles = anchor.map(a => a.pixelDistanceCenter(unit.pixel) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val meleeFoes = unit.matchups.enemies.view.filter(e =>
      e.alive && e.visible && e.unitClass.melee && unit.canAttack(e)).toSeq
    val meleeToGuns = anchor.map(a =>
      Maff.minBy(meleeFoes)(_.pixelDistanceEdge(a)).map(
        a.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    ).getOrElse(Double.PositiveInfinity)
    val walkdownFoe = anchor.flatMap(a => Maff.minBy(meleeFoes.filter(e =>
      e.pixelDistanceEdge(a) <= ZealotLeash.meleeTriggerTiles * 32.0))(
      unit.pixelDistanceCenter).map(_.pixel))
    val structures = unit.matchups.enemies.view.filter(e =>
      e.alive && e.visible && e.unitClass.isBuilding &&
        ! (e.unitClass.isCombatBuilding && e.unitClass.attacksGround) &&
        unit.canAttack(e)).toSeq
    val structureToGuns = anchor.map(a =>
      Maff.minBy(structures)(_.pixelDistanceEdge(a)).map(
        a.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    ).getOrElse(Double.PositiveInfinity)
    val structureFoe = anchor.flatMap(a => Maff.minBy(structures.filter(e =>
      e.pixelDistanceEdge(a) <= ZealotLeash.structureChaseTiles * 32.0))(
      unit.pixelDistanceCenter).map(_.pixel))
    val screenFoe = Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.visible && e.unitClass.isWarrior))(_.pixelDistanceCenter(unit.pixel))
    val dragoons = With.units.ours.view.filter(o => o.alive && Protoss.Dragoon(o)).toSeq
    LeashSituation(
      isZealot = Protoss.Zealot(unit),
      canMove = unit.canMove,
      isScout = unit.agent.isScout,
      yolo = With.yolo.active,
      suicide = SuicideMission.held(unit),
      retreatHeld = retreatHeld,
      hasOwnHittable = unit.matchups.targetsInRange.nonEmpty,
      tankHugHold = Maff.minBy(unit.matchups.enemies.view.filter(e =>
        e.alive && Terran.SiegeTankSieged(e)))(
        _.pixelDistanceEdge(unit)).exists(t => TankHug.holdsTank(
        unit.pixelDistanceEdge(t) * Maff.inv32, isMelee = true)),
      staticVetoed = {
        val nearCombatBuildingTiles = Maff.minBy(unit.matchups.enemies.view.filter(e =>
          e.alive && e.likelyStillThere && e.unitClass.isCombatBuilding && e.unitClass.attacksGround))(
          _.pixelDistanceEdge(unit)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
        ZealotLeash.staticVetoed(nearCombatBuildingTiles)
      },
      anchor = anchorPx,
      anchorTiles = anchorTiles,
      vsProtoss = Lifecycle.Enemy.protoss() && ! Lifecycle.Enemy.terran() && ! Lifecycle.Enemy.zerg(),
      meleeToGunsTiles = meleeToGuns,
      walkdownFoe = walkdownFoe,
      structureToGunsTiles = structureToGuns,
      structureFoe = structureFoe,
      screenFoe = screenFoe.map(_.pixel),
      avgDragoonGapTiles = screenFoe match {
        case Some(f) if dragoons.nonEmpty =>
          dragoons.map(o => f.pixelDistanceEdge(o) * Maff.inv32).sum / dragoons.size
        case _ => Double.PositiveInfinity
      },
      pressDragoons = Micro.Actions.Combat.Decisioning.Skirmish.NoRetreat.zealotsPressDragoons(
        Protoss.Zealot(unit),
        Lifecycle.Enemy.protoss(),
        unit.matchups.allies.exists(a => a.alive && Protoss.Dragoon(a) && a.matchups.targetsInRange.nonEmpty),
        Macro.Facts.MacroFacts.enemyHasShown(Protoss.Dragoon),
        unit.agent.isScout),
      ownPixel = unit.pixel)
  }
}
