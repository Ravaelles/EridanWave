package Micro.Targeting.FiltersRequired

import Micro.Targeting.TargetOverrideFilter
import Mathematics.Maff
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

/**
 * Wall-bust override: with no enemy inside our shot plus a 1.5-tile margin
 * and no cooldown running, any building is a legal target - a Terran
 * wall-in (or any blocking base) must eat shots instead of holding
 * the army idle while it waits for a fight that never comes. Never
 * into outranging statics: a Dragoon walking on a Sunken Colony is
 * not breaching, it is donating - whoever outranges it handles that.
 *
 * NOT registered in Target.defaultFilters (measured 2026-12-29 on
 * 16Drag_v_16Drag: registration legalized spawn Photon Cannons
 * over enemy dragoons during approach - four straight 0-kill
 * games; unregistered, the map returns to normal play). The
 * verdict kernels stay suite-pinned for a future surgical
 * registration (mission-zone gated); the wall missions pick
 * their own targets and do not depend on this filter.
 */
object TargetFilterWallBust extends TargetOverrideFilter {

  override def appliesTo(actor: FriendlyUnitInfo): Boolean = actor.targetsAssigned.isDefined

  /** Shot margin inside which any enemy vetoes the wall-bust, in tiles. */
  val wallBustMarginTiles: Double = 1.5

  /**
   * Wall-bust release (pure numbers for the suite): idle guns with a clear
   * foreground break blockers instead of posing. The caller feeds live
   * range checks; this only combines them.
   */
  def wallBustLegal(coolingDown: Boolean, noEnemyInsideMargin: Boolean, targetIsBuilding: Boolean, targetOutrangesUs: Boolean): Boolean =
    ! coolingDown && noEnemyInsideMargin && targetIsBuilding && ! targetOutrangesUs

  def legal(actor: FriendlyUnitInfo, target: UnitInfo): Boolean =
    wallBustLegal(
      coolingDown         = actor.cooldownLeft > 0,
      noEnemyInsideMargin = actor.matchups.enemies.forall(e =>
        e.id == target.id
        || actor.pixelDistanceEdge(e) >= actor.pixelRangeAgainst(e) + wallBustMarginTiles * 32.0),
      targetIsBuilding    = target.unitClass.isBuilding,
      targetOutrangesUs   = target.pixelRangeAgainst(actor) > actor.pixelRangeAgainst(target)) ||
    wallPushLegal(actor, target)

  /**
   * Wall-push release (owner order, PvP wall-in): a healthy Dragoon
   * attacks instead of posing at the wall - fresh shields and hull,
   * or a clear local advantage, and no answering Cannon unless
   * advantaged. Same owner as the bust above (one verdict for
   * shooting masonry), wider bars below it. Singularity needs no
   * special case: the ranges below read live tiles.
   */
  def wallPushLegal(actor: FriendlyUnitInfo, target: UnitInfo): Boolean = {
    if ( ! Protoss.Dragoon(actor)) return false
    if ( ! target.unitClass.isBuilding) return false

    val nearestCannonTiles = Maff.minBy(actor.matchups.enemies.view.filter(e =>
      e.alive && Protoss.PhotonCannon(e)))(
      actor.pixelDistanceEdge(_))
      .map(actor.pixelDistanceEdge(_) * Maff.inv32)
      .getOrElse(Double.PositiveInfinity)
    // Local skim window (wall-in port adaptation: the old tree's
    // SuicideAssault.localRadiusTiles = MarchDress.pushLocalTiles;
    // the literal window is kept here as the one local-odds read).
    val localRadiusTiles = 12.0
    val usSkim = actor.matchups.alliesInclSelf.view.filter(o =>
      o.alive && o.unitClass.isWarrior &&
        actor.pixelDistanceEdge(o) <= localRadiusTiles * 32.0).map(_.subjectiveValue).sum
    // Guns answer too: a lone Cannon is the threat, so statics join
    // the foe side - otherwise an empty warrior window would read as
    // advantage and donate a solo hull into the gun it fears.
    val foeSkim = actor.matchups.enemies.view.filter(e =>
      e.alive && (e.unitClass.isWarrior || e.unitClass.isStaticDefense) &&
        actor.pixelDistanceEdge(e) <= localRadiusTiles * 32.0).map(_.subjectiveValue).sum
    WallPush.mayPush(
      shieldWound = actor.unitClass.maxShields - actor.shieldPoints,
      totalHp = actor.totalHealth,
      nearestCannonTiles = nearestCannonTiles,
      advantaged = WallPush.advantaged(usSkim, foeSkim))
  }
}
