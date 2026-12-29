package Micro.Targeting

import Information.Geography.Chokes
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.BehaviorContract
import Micro.Agency.Commander
import ProxyBwapi.Orders
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Latch

/**
 * Terran wall-in breach (owner order, copy of the PvP wall-in
 * solution): Cannons become Bunkers, the stand distance drops
 * 7.0 to 5.4 (bunker reach is shorter), and the mission ENDS
 * the moment any sieged tank stands within fifteen tiles of
 * the wall ground - shells outrank masonry. One verdict
 * decider mirrors ProtossWallIn (floor step-out, melee-only
 * kite, shoot ladder, creep, advance, terminal idle) claimed
 * through the one WallIn wrapper; the designation-layer
 * BreakTerranWallIn stays as the fallback outside the zone.
 * Zone (owner order, single wrapper): enemy Terran, a completed
 * bunker known, past fifty ground tiles from our main, inside
 * fifteen edge tiles of an enemy bunker - any failing and no
 * wall leg executes. Distances in tiles.
 */
object TerranWallBreak extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Dragoon(unit)

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Wall pieces sit this close to the choke, in tiles. */
  val wallRadiusTiles: Double = 4.0

  /** This many buildings on the choke means a wall, not a base. */
  val enterBuildings: Int = 3

  /** Chew down to this many and the lane is open: mission over. */
  val releaseBuildings: Int = 1

  /** Bunker trigger, in tiles: the mission engages only inside
    * this of a live enemy Bunker (mirror of cannonTriggerTiles). */
  val bunkerTriggerTiles: Double = 15.0

  /** Bunker stand floor, in tiles (owner order): chewers never
    * close inside this of a live bunker - bunker reach is
    * shorter than the cannon's, so the floor drops 7.0 to 5.4. */
  val bunkerStandTiles: Double = 5.4

  /** Creep zone, in tiles to the nearest enemy Bunker: inside
    * this the creep step owns the approach (mirror of the
    * eight-tile cannon creep zone). */
  val creepZoneTiles: Double = 8.0

  /** Mission-end radius, in tiles to the choke (owner order):
    * any sieged tank this close ends the breach outright. */
  val tankEndTiles: Double = 15.0

  /** Kite-zone main distance, in ground tiles (mirror of the
    * PvP wrapper zone): the mission fights deep only. */
  val kiteZoneMainTiles: Double = 50.0

  /** Inside the bunker floor (pure tiles for the suite). */
  def insideBunkerFloor(distTiles: Double): Boolean =
    distTiles < bunkerStandTiles

  /** Sieged tank ends the mission (pure tiles for the suite):
    * this close to the wall ground, shells have already won. */
  def tankEndsMission(distToChokeTiles: Double): Boolean =
    distToChokeTiles <= tankEndTiles

  /** Wrapper zone (pure flags/tiles for the suite, mirror of
    * ProtossWallIn.zoneOpen): enemy Terran, a completed bunker
    * known, past fifty ground tiles from our main, inside
    * fifteen edge tiles of an enemy bunker. */
  def zoneOpen(
      enemyIsTerran: Boolean,
      knownCompletedBunker: Boolean,
      groundTilesFromMain: Double,
      edgeToBunkerTiles: Double): Boolean =
    enemyIsTerran && knownCompletedBunker &&
      groundTilesFromMain > kiteZoneMainTiles &&
      edgeToBunkerTiles < bunkerTriggerTiles

  /** Detection has no clock (mirror of ProtossWallIn, owner order
    * 2026-12-29): the count alone opens and closes the mission. */
  def detected(buildingCount: Int, frame: Int): Boolean =
    buildingCount >= enterBuildings

  def released(buildingCount: Int, frame: Int): Boolean =
    buildingCount <= releaseBuildings

  /**
   * Wall-in verdict (owner order, one decider - mirror of the
   * PvP table): floor survival first, melee-only kite next,
   * shoot ladder above the gates, creep/advance inside the
   * trigger, decline only stripped/out-of-trigger/pieceless.
   */
  sealed trait Verdict
  object Verdict {

    case object StepBackAttacked extends Verdict

    case object StepOutOfBunker extends Verdict

    case object KiteAway extends Verdict

    case object Shoot extends Verdict

    case object CreepForward extends Verdict

    case object Advance extends Verdict

    case object Decline extends Verdict
  }

  def decide(
      underAttack: Boolean,
      edgeTilesToBunker: Double,
      shields: Int,
      cooldownLeft: Int,
      canFight: Boolean,
      hittableWorker: Boolean,
      hittableWarrior: Boolean,
      pieceInRange: Boolean,
      foeCloseNow: Boolean,
      shieldsUpNow: Boolean,
      insideTrigger: Boolean,
      hasPieces: Boolean,
      quietReady: Boolean,
      hasAdvancePick: Boolean = true): Verdict = {
    if (underAttack && insideBunkerFloor(edgeTilesToBunker)) return Verdict.StepBackAttacked
    if (insideBunkerFloor(edgeTilesToBunker)) return Verdict.StepOutOfBunker

    val hittable = canFight && (hittableWorker || hittableWarrior || pieceInRange)
    if (hittable) {
      // Kite-away only vs melee inside three tiles (mirror):
      // the seam feeds foeCloseNow melee-only.

      return if (foeCloseNow) Verdict.KiteAway else Verdict.Shoot
    }

    if ( ! shieldsUpNow || ! insideTrigger || ! hasPieces) return Verdict.Decline

    val creepNow = quietReady || ProtossWallIn.gunLoaded(cooldownLeft) || ! hasAdvancePick
    if (creepNow && (edgeTilesToBunker <= creepZoneTiles || ! hasAdvancePick)) return Verdict.CreepForward

    Verdict.Advance
  }

  private val missionLatch = new Latch

  def missionLatched(buildingCount: Int, frame: Int, tankNear: Boolean): Boolean =
    missionLatch(
      0,
      fires    = detected(buildingCount, frame) && ! tankNear,
      releases = released(buildingCount, frame) || tankNear,
      initial  = false)

  /** Wall pieces (thin seam): Terran bunker, depot or barracks -
    * alive memories count, fog included like the PvP read. */
  def wallPieces: Seq[UnitInfo] =
    Chokes.enemyNaturalChoke.toSeq.flatMap(choke =>
      With.units.enemy.view.filter(e =>
        e.alive && e.likelyStillThere && e.unitClass.isBuilding && e.unitClass.isTerran &&
          TerranWallIn.distToChokeTiles(e.pixel, choke) <= wallRadiusTiles).toSeq)

  /** Sieged tank near the wall ground (thin seam): the mission-end
    * read - any sieged tank inside the end radius of the choke. */
  private def tankNearChoke: Boolean =
    Chokes.enemyNaturalChoke.exists(choke =>
      With.units.enemy.exists(t =>
        t.alive && t.likelyStillThere && Terran.SiegeTankSieged(t) &&
          tankEndsMission(TerranWallIn.distToChokeTiles(t.pixel, choke))))

  /** The mission is on: detected once, held until the lane opens
    * or a sieged tank ends it. */
  def active(): Boolean =
    Chokes.enemyNaturalChoke.exists(_ =>
      missionLatched(wallPieces.size, With.frame, tankNearChoke))

  /** Completed remembered bunker (UnitInfo-level): morphing bunkers
    * are prey ground, never keep-out ground (mirror). */
  def isCompletedBunker(u: UnitInfo): Boolean =
    Terran.Bunker(u) && u.complete

  def check(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Dragoon(unit) || unit.flying || unit.loaded) return false

    // Wrapper zone (owner order): ONE door, deep ground only -
    // enemy Terran, a completed bunker known, past fifty ground
    // tiles from our main, inside fifteen edge tiles of a bunker.
    val enemyIsTerran = With.enemies.exists(_.isTerran)
    if ( ! enemyIsTerran) return false
    if ( ! active()) return false

    val knownCompletedBunker = With.units.enemy.exists(e =>
      e.alive && e.likelyStillThere && isCompletedBunker(e))
    val groundFromMainTiles =
      Information.Geography.Bases.main.map(m => unit.tile.groundTiles(m.heart).toDouble)
        .getOrElse(Double.PositiveInfinity)
    val bunkers = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && Terran.Bunker(e)).toSeq
    val nearestBunkerTiles = Maff.minBy(bunkers)(unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    if ( ! zoneOpen(enemyIsTerran, knownCompletedBunker, groundFromMainTiles, nearestBunkerTiles)) return false

    val centroid = unit.squad.map(_.centroidGround).getOrElse(unit.pixel)
    val pieces = wallPieces
    // Total main read (review fix, mirror of ProtossWallIn): the
    // zone gate above maps a missing main to +Inf, which PASSES
    // zoneOpen - so this read must survive baseless maps instead
    // of throwing through ourMain's minBy on empty pools.
    val home = With.geography.mainBaseOrBuilding.map(_.heart).getOrElse(unit.tile)
    val groundFromBunker = Maff.minBy(bunkers.filter(isCompletedBunker))(
      _.tile.groundTiles(home)).map(_.tile.groundTiles(home).toDouble).getOrElse(Double.PositiveInfinity)
    val softestWorker = Maff.minBy(unit.matchups.targetsInRange.view.filter(t =>
      t.alive && t.unitClass.isWorker && unit.canAttack(t)))(_.totalHealth)
    val weakestFoe = Maff.minBy(unit.matchups.targetsInRange.view.filter(t =>
      t.alive && t.unitClass.isWarrior && unit.canAttack(t)))(_.totalHealth)
    val chewable = pieces.view.filter(p =>
      unit.inRangeToAttack(p) && p.tile.groundTiles(home) < groundFromBunker).toSeq
    val nearestFoe = Maff.minBy(unit.matchups.threats.view.filter(t =>
      t.alive && t.unitClass.isWarrior && ! t.unitClass.isBuilding))(unit.pixelDistanceEdge(_))
    // Melee-close only (mirror): the kite trigger reads melee
    // foes inside the three-tile band.
    val foeCloseNow = nearestFoe.exists(foe =>
      foe.unitClass.melee && ProtossWallIn.foeTooClose(unit.pixelDistanceEdge(foe) * Maff.inv32))
    val quietReady = ProtossWallIn.creepReady(
      unit.shieldPoints,
      With.framesSince(unit.lastFrameStartingAttack),
      unit.order == Orders.AttackUnit,
      unit.pixelDistanceCenter(unit.previousPixel(ProtossWallIn.creepStillFrames)) * Maff.inv32)
    val advancePick = Maff.minBy(chewable)(_.pixelDistanceCenter(centroid))
    val nearestPieceTiles = Maff.minBy(pieces)(unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val nearMissionTiles = math.min(nearestBunkerTiles, nearestPieceTiles)
    val insideTrigger = nearestBunkerTiles < bunkerTriggerTiles

    val verdict = decide(
      underAttack      = unit.bwapiUnit.isUnderAttack,
      edgeTilesToBunker = nearestBunkerTiles,
      shields          = unit.shieldPoints,
      cooldownLeft     = unit.cooldownLeft,
      canFight         = unit.intent.canFight,
      hittableWorker   = softestWorker.isDefined,
      hittableWarrior  = weakestFoe.isDefined,
      pieceInRange     = chewable.nonEmpty,
      foeCloseNow      = foeCloseNow,
      shieldsUpNow     = ProtossWallIn.shieldsHold(unit.shieldPoints),
      insideTrigger    = insideTrigger,
      hasPieces        = pieces.nonEmpty,
      quietReady       = quietReady,
      hasAdvancePick   = advancePick.isDefined)

    // Idle fallback (mirror): end of the wall-in sequence inside
    // the mission zone claims the frame toward the nearest
    // enemy building instead of declining to formation dress.
    def idleTowardBuilding(): Boolean =
      ProtossWallIn.idleClaims(pieces.nonEmpty, nearMissionTiles) &&
        Maff.minBy(With.units.enemy.view.filter(e =>
          e.alive && e.likelyStillThere && e.unitClass.isBuilding))(
          unit.pixelDistanceEdge(_)).exists(building => {
            unit.agent.act("TerranWallInIdle")
            Commander.move(unit, building.pixel.walkablePixel)
            true
          })

    val claimed = verdict match {
      case Verdict.Decline => false
      case Verdict.StepBackAttacked =>
        val bunker = Maff.minBy(bunkers)(unit.pixelDistanceEdge(_)).get
        unit.agent.act("TerranWallKite")
        Commander.move(unit, bunker.pixel.project(unit.pixel,
          unit.pixelDistanceCenter(bunker.pixel) + ProtossWallIn.attackedStepBackTiles * 32.0).walkablePixel)
        true
      case Verdict.StepOutOfBunker =>
        val bunker = Maff.minBy(bunkers)(unit.pixelDistanceEdge(_)).get
        unit.agent.act("TerranWallKite")
        Commander.move(unit, bunker.pixel.project(unit.pixel,
          unit.pixelDistanceCenter(bunker.pixel) +
            ProtossWallIn.stepOutDelta(nearestBunkerTiles, bunkerStandTiles) * 32.0).walkablePixel)
        true
      case Verdict.KiteAway =>
        val attacker = Maff.minBy(unit.matchups.threatsInRange)(unit.pixelDistanceEdge(_))
          .orElse(nearestFoe)
        attacker.exists(foe => {
          unit.agent.act("TerranWallKite")
          Commander.move(unit, foe.pixel.project(unit.pixel,
            unit.pixelRangeAgainst(foe) + 32.0).walkablePixel)
          true
        })
      case Verdict.Shoot =>
        val shot = softestWorker.map(w => ("TerranWallWorkers", w))
          .orElse(weakestFoe.map(w => ("TerranWallUnits", w)))
          .orElse(Maff.minBy(chewable)(_.pixelDistanceCenter(centroid)).map(p => ("TerranWallBreach", p)))
        shot.exists { case (label, target) =>
          unit.agent.toAttack = Some(target)
          unit.agent.toAttackSource = "wall-in"
          unit.agent.act(label)
          Commander.attack(unit, target)
          true
        }
      case Verdict.CreepForward =>
        val groundFoes = pieces.view ++ With.units.enemy.view.filter(e =>
          e.alive && e.visible && ! e.flying && e.unitClass.isWarrior)
        Maff.minBy(groundFoes)(unit.pixelDistanceEdge(_)).exists(foe => {
          unit.agent.act("TerranWallCreep")
          Commander.move(unit, unit.pixel.project(foe.pixel, ProtossWallIn.creepStepTiles * 32.0).walkablePixel)
          true
        })
      case Verdict.Advance =>
        advancePick.exists(piece => {
          unit.agent.toAttack = Some(piece)
          unit.agent.toAttackSource = "wall-in"
          unit.agent.act("TerranWallBreach")
          Commander.attack(unit, piece)
          true
        })
    }
    claimed || idleTowardBuilding()
  }
}
