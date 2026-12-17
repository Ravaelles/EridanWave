package Micro.Actions.Combat.Maneuvering

import Micro.Actions.UnitControl
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Actions.Combat.Decisioning.Kiting.ClusterSafety
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.?


/**
 * Static-defense repel: a ground unit whose squad voted not to fight never
 * sits inside defensive reach. Inside nine tiles of an enemy combat
 * building it steps radially off the building every frame instead of
 * milling at the choke - the Returning/Rallying flap at the contact edge
 * walks zealots into Cannons one at a time, and a dead zealot deals no
 * damage. A unit under fire does not stop at the radial step: it falls
 * back to safety with the rest of the squad instead of bouncing at nine
 * tiles. Committed assault troops fight through; frenzied (or otherwise
 * engaged) squads are untouched, since their consensus says fight.
 * Pure radius for the suite; the caller gathers the building.
 */
object StaticDefenseRepel extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canMove && ! unit.flying && ! unit.loaded
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = repelApplies(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Cannon keep-out (owner order, BetaStar): never attack a
    * completed Photon Cannon nor stand inside 7.3 tiles of one -
    * its reach is seven, and trading inside it donates hulls for
    * masonry. One exception bar: a dragoon at double odds on a
    * healthy hull (>=80 total HP) may walk in. Unfinished cannons
    * are neither guns nor eyes and stay hittable. */
  val cannonKeepOutTiles: Double = 7.3

  /** Engage bar (pure flags for the suite). */
  def canEngageCannon(isDragoon: Boolean, combatEval: Double, totalHp: Int): Boolean =
    isDragoon && combatEval >= 2.0 && totalHp >= 80

  /** Inside the keep-out (pure tiles for the suite). */
  def insideCannonKeepOut(distTiles: Double, canEngage: Boolean): Boolean =
    ! canEngage && distTiles < cannonKeepOutTiles

  /** Completed cannon (UnitInfo-level): unfinished shells excluded. */
  def isCompletedCannon(u: UnitInfo): Boolean =
    Protoss.PhotonCannon(u) && u.complete

  /** Seam: this hull may engage completed cannons (dragoon bar). */
  def canEngageCannon(unit: FriendlyUnitInfo): Boolean =
    canEngageCannon(Protoss.Dragoon(unit), unit.combatEval(), unit.totalHealth)

  /** Inside this edge distance, in tiles, the static owns the ground. */
  val repelRadiusTiles: Double = 9.0

  /** Local advantage voids the repel: this many of our warriors nearby. */
  val overwhelmOursRadiusTiles: Double = 10.0
  val overwhelmOursCount: Int = 12

  /** ...while at most this many enemy warriors hold the static itself. */
  val overwhelmFoeRadiusTiles: Double = 10.0
  val overwhelmFoeMax: Int = 1

  def shouldRepel(distTiles: Double): Boolean =
    distTiles < repelRadiusTiles

  /** Overwhelming local force fights through instead of repelling. */
  def locallyAhead(oursNear: Int, foesNearStatic: Int): Boolean =
    oursNear >= overwhelmOursCount && foesNearStatic <= overwhelmFoeMax

  override def allowed(unit: FriendlyUnitInfo): Boolean = repelApplies(unit)

  /** Repel applies (one gate for template and executor): the
    * standing statics rule (uncommitted, no fight consensus, not
    * locally ahead), or the cannon keep-out - which outranks
    * consensus and commit alike, since no vote makes trading
    * inside a completed cannon's reach sane. */
  private def repelApplies(unit: FriendlyUnitInfo): Boolean =
    unit.canMove && ! unit.flying && ! unit.loaded && (
      (! unit.agent.commit
        && unit.squad.exists(! _.fightConsensus)
        && repeller(unit).isDefined
        && ! locallyAhead(unit))
      || cannonThreat(unit).isDefined)

  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    if (underFire(unit)) {
      // Under fire the radial step is not enough: fall back to safety
      // with the rest of the squad instead of bouncing at nine tiles.
      // Retreating outranks shooting - standing to trade under static
      // fire is how repellers die.
      unit.agent.act("StaticRepel")
      Retreat.getRetreat(unit)(unit)

      return UnitControl.Claimed
    }

    weakestInRange(unit).foreach(target => {
      // Repelling is no excuse for holding fire: a hittable enemy in range
      // dies to the weakest-first shot instead of chewing us for free.
      unit.agent.act("StaticRepel")
      Commander.attack(unit, target)

      return UnitControl.Claimed
    })

    cannonThreat(unit).orElse(repeller(unit)).foreach(building => {
      // Radially off the building, past the radius: holding the line at
      // nine tiles beats trading inside seven.
      val away = building.pixel.project(unit.pixel, (repelRadiusTiles + 0.5) * 32.0)
      unit.agent.act("StaticRepel")
      unit.agent.toAttack = None
      unit.agent.decision.set(?(away.walkable, away, away.walkablePixel))
      Commander.move(unit)
    })
    UnitControl.claimedIf(! unit.ready)
  }

  private def underFire(unit: FriendlyUnitInfo): Boolean =
    ClusterSafety.recentlyAttacked(With.framesSince(unit.lastFrameTakingDamage))

  /** Weakest hittable enemy in our range: lowest remaining health goes
    * first - completed cannons excluded unless this hull clears the
    * engage bar (owner order): repelling never means shooting the
    * gun that owns the ground. */
  private def weakestInRange(unit: FriendlyUnitInfo): Option[UnitInfo] =
    Maff.minBy(unit.matchups.targetsInRange.filter(t =>
      ! isCompletedCannon(t) || canEngageCannon(unit)))(_.totalHealth)

  /** Nearest completed cannon inside the keep-out this hull may not
    * enter (thin game seam): none when the engage bar clears. */
  private def cannonThreat(unit: FriendlyUnitInfo): Option[UnitInfo] =
    if (canEngageCannon(unit)) None
    else Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && isCompletedCannon(e) &&
        insideCannonKeepOut(unit.pixelDistanceEdge(e) * Maff.inv32, canEngage = false)))(
      unit.pixelDistanceEdge(_))

  /** Twelve of ours around us against a lone static defender means push, not repel. */
  private def locallyAhead(unit: FriendlyUnitInfo): Boolean =
    repeller(unit).exists(building => StaticDefenseRepel.locallyAhead(
      oursNear = unit.matchups.allies.count(a =>
        a.alive && a.unitClass.isWarrior && unit.pixelDistanceCenter(a) <= StaticDefenseRepel.overwhelmOursRadiusTiles * 32.0),
      foesNearStatic = With.units.enemy.count(e =>
        e.alive && e.unitClass.isWarrior && e.pixelDistanceCenter(building) <= StaticDefenseRepel.overwhelmFoeRadiusTiles * 32.0)))

  private def repeller(unit: FriendlyUnitInfo): Option[UnitInfo] =
    Maff.minBy(unit.matchups.enemies.filter(e =>
      e.unitClass.isStaticDefense
      && e.likelyStillThere
      && shouldRepel(unit.pixelDistanceEdge(e) * Maff.inv32)))(
      unit.pixelDistanceEdge(_))
}
