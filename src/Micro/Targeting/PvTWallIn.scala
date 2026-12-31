package Micro.Targeting

import Information.Geography.Chokes
import Information.Geography.Types.Edge
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.BehaviorContract
import Micro.Agency.Commander
import ProxyBwapi.Orders
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Latch

/**
 * PvT wall-in approach (owner order 2026-12-30, renamed from
 * TerranWallBreak - the TerranWallIn detector stays the shared
 * blocked/sealed read; this mission is the dragoon approach):
 * a Terran wall is any of our enemy's buildings standing within
 * five tiles of the enemy main OR natural choke (three standing,
 * or the depot+rax pair). Cannons become Bunkers for the stand
 * floor (5.4 tiles, bunker reach is shorter), and the mission
 * ENDS the moment any sieged tank stands within fifteen tiles
 * of a wall choke - shells outrank masonry. One verdict decider
 * mirrors PvPWallIn (floor step-out, melee-only kite,
 * shoot ladder, creep, advance, decline) claimed through the
 * one WallIn wrapper; the designation-layer BreakTerranWallIn
 * stays as the fallback outside the zone.
 *
 * Why the old mission never fired (Iron Bot trace f6633-6685:
 * dragoons cycled Engage/Reposition before a pre-siege wall):
 * three stacked gates, each alone fatal - detection counted
 * only NATURAL-choke buildings inside four tiles (a main-ramp
 * wall was invisible), the zone demanded a known COMPLETED
 * bunker somewhere (pre-siege walls often show none), and deep
 * ground past fifty tiles from our main (small maps closed).
 * The calm rule that replaces the milling: while no squad
 * dragoon has taken damage inside six seconds and this hull's
 * shield wound holds at eighteen or less, the line chews -
 * Supply Depot first, then the nearest visible enemy units,
 * then any wall piece in reach - and never Repositions. Not
 * calm or not fresh, the claimed frame declines outright to
 * Combat's retreat/fight pricing (the old idle-toward-building
 * fallback that claimed declined frames is gone with them).
 * Zone: enemy Terran, inside fifteen edge tiles of wall
 * ground - any failing and no wall leg executes. Tiles in,
 * tiles out.
 */
object PvTWallIn extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Dragoon(unit)

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Wall pieces sit this close to a home choke, in tiles. */
  val wallRadiusTiles: Double = 5.0

  /** This many buildings on a choke means a wall, not a base. */
  val enterBuildings: Int = 3

  /** Chew down to this many and the lane is open: mission over. */
  val releaseBuildings: Int = 1

  /** Mission trigger, in edge tiles to the nearest wall piece:
    * inside this the wall fight owns the hull. */
  val triggerTiles: Double = 15.0

  /** Bunker stand floor, in tiles (owner order): chewers step
    * out from inside this of a live bunker - bunker shells are
    * the one wall gun that answers back at range. */
  val bunkerStandTiles: Double = 5.4

  /** Creep zone, in tiles to the nearest wall piece: inside
    * this the creep step owns the approach. */
  val creepZoneTiles: Double = 8.0

  /** Mission-end radius, in tiles to a wall choke (owner
    * order): any sieged tank this close ends the breach. */
  val tankEndTiles: Double = 15.0

  /** Calm window, in frames (owner order): no squad dragoon
    * damaged inside six seconds reads as unanswered fire. */
  val squadQuietFrames: Int = 144

  /** Calm-fresh shield line (owner order): past this wound the
    * hull stops chewing and Combat prices the retreat. */
  val calmMaxShieldWound: Int = 18

  /** Inside the bunker floor (pure tiles for the suite). */
  def insideBunkerFloor(distTiles: Double): Boolean =
    distTiles < bunkerStandTiles

  /** Sieged tank ends the mission (pure tiles for the suite):
    * this close to the wall ground, shells have already won. */
  def tankEndsMission(distToChokeTiles: Double): Boolean =
    distToChokeTiles <= tankEndTiles

  /** Wrapper zone (pure flags/tiles for the suite): enemy
    * Terran, inside fifteen edge tiles of wall ground. */
  def zoneOpen(
      enemyIsTerran: Boolean,
      edgeToWallTiles: Double): Boolean =
    enemyIsTerran && edgeToWallTiles < triggerTiles

  /** Detection (owner order 2026-12-30): three wall buildings,
    * or the depot+rax pair, inside the radius of either home
    * choke. No clock: the count alone opens and closes it. */
  def detected(buildingCount: Int, depotNear: Boolean, raxNear: Boolean): Boolean =
    buildingCount >= enterBuildings || TerranWallIn.hasWallPair(depotNear, raxNear)

  def released(buildingCount: Int): Boolean =
    buildingCount <= releaseBuildings

  /** Calm-fresh kernel (pure numbers for the suite): the squad
    * quiet inside the window and this hull's shield wound at
    * or under the line. */
  def calmFreshApplies(squadQuiet: Boolean, shieldWound: Int): Boolean =
    squadQuiet && shieldWound <= calmMaxShieldWound

  /** Barracks exclusion line, in shield wound points (owner
    * order 2026-12-31): below this wound a healthy dragoon
    * breaches the Supply Depot only - Barracks enter the
    * pick set at this wound or when no depot stands. */
  val breachBarracksMinShieldWound: Int = 6

  /** Breach-piece eligibility kernel (pure flags for the
    * suite): non-Barracks pieces always eligible; Barracks
    * eligible once shield-wounded past the line, or when no
    * Supply Depot stands among the wall pieces at all. */
  def breachPieceEligible(isBarracks: Boolean, shieldWound: Int, depotExists: Boolean): Boolean =
    ! isBarracks || shieldWound >= breachBarracksMinShieldWound || ! depotExists

  /**
   * Wall-in verdict (owner order, one decider - mirror of the
   * PvP table): bunker-floor survival first, then the calm
   * chew (shoot/creep/advance), anything else declines to
   * Combat - the claimed frame never Repositions a calm line
   * and never chews through answered fire.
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
      edgeTilesToWall: Double,
      shieldWound: Int,
      cooldownLeft: Int,
      canFight: Boolean,
      hittableDepot: Boolean,
      hittableUnit: Boolean,
      pieceInRange: Boolean,
      foeCloseNow: Boolean,
      squadQuiet: Boolean,
      shieldsUpNow: Boolean,
      insideTrigger: Boolean,
      hasPieces: Boolean,
      quietReady: Boolean,
      hasAdvancePick: Boolean = true): Verdict = {
    if (underAttack && insideBunkerFloor(edgeTilesToBunker)) return Verdict.StepBackAttacked
    if (insideBunkerFloor(edgeTilesToBunker)) return Verdict.StepOutOfBunker

    // Calm rule (owner order): answered fire or a spent hull
    // hands the frame back to Combat's pricing outright.
    if ( ! calmFreshApplies(squadQuiet, shieldWound)) return Verdict.Decline

    val hittable = canFight && (hittableDepot || hittableUnit || pieceInRange)
    if (hittable) {
      // Kite-away only vs melee inside three tiles (mirror):
      // the seam feeds foeCloseNow melee-only.

      return if (foeCloseNow) Verdict.KiteAway else Verdict.Shoot
    }

    // Parity guards (mirror residue, kept deliberately): once
    // calm passes, shieldsUpNow cannot fail (wound<=18 implies
    // shields>=42>=20) and insideTrigger was pre-gated by the
    // zone in check() - they stay as defense if the calm rule
    // ever loosens, and hasPieces guards the pieceless frame.
    if ( ! shieldsUpNow || ! insideTrigger || ! hasPieces) return Verdict.Decline

    val creepNow = quietReady || PvPWallIn.gunLoaded(cooldownLeft) || ! hasAdvancePick
    if (creepNow && (edgeTilesToWall <= creepZoneTiles || ! hasAdvancePick)) return Verdict.CreepForward

    Verdict.Advance
  }

  private val missionLatch = new Latch

  /** Per-choke mission latch (review fix): each home choke owns
    * its latch key (0 main, 1 natural) - detection, release and
    * the tank-end read are judged per choke, never pooled, so
    * one building at main plus two at natural is not a wall and
    * a tank at the natural cannot end a main-wall mission. */
  def missionLatched(chokeIndex: Int, buildingCount: Int, depotNear: Boolean, raxNear: Boolean, tankNear: Boolean): Boolean =
    missionLatch(
      chokeIndex,
      fires    = detected(buildingCount, depotNear, raxNear) && ! tankNear,
      releases = released(buildingCount) || tankNear,
      initial  = false)

  /** The chokes a wall can plug, keyed for the per-choke latch:
    * 0 enemy main, 1 enemy natural (thin seam). */
  private def wallChokes: Seq[(Int, Edge)] =
    Seq((0, Chokes.enemyMainChoke), (1, Chokes.enemyNaturalChoke)).flatMap {
      case (index, Some(choke)) => Seq((index, choke))
      case _                    => Seq.empty
    }

  /** Wall pieces at one choke (thin seam): Terran buildings -
    * alive memories count, fog included - within the radius. */
  def piecesAt(choke: Edge): Seq[UnitInfo] =
    With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.isBuilding && e.unitClass.isTerran &&
        TerranWallIn.distToChokeTiles(e.pixel, choke) <= wallRadiusTiles).toSeq

  /** Wall pieces at the enemy main choke (shared read: the
    * scout-pressure leg targets depots among exactly these). */
  def enemyMainPieces: Seq[UnitInfo] =
    Chokes.enemyMainChoke.toSeq.flatMap(piecesAt)

  /** Wall pieces at either home choke (thin seam). */
  def wallPieces: Seq[UnitInfo] =
    wallChokes.flatMap { case (_, choke) => piecesAt(choke) }.distinct

  /** Sieged tank near one choke's wall ground (thin seam): the
    * mission-end read for that choke's latch. */
  private def tankNear(choke: Edge): Boolean =
    With.units.enemy.exists(t =>
      t.alive && t.likelyStillThere && Terran.SiegeTankSieged(t) &&
        tankEndsMission(TerranWallIn.distToChokeTiles(t.pixel, choke)))

  // Per-frame memo (review fix): the latch vote depends on game
  // state only, not the hull, so the scans run once per frame
  // however many dragoons ask (frame restarts every game, so a
  // stale stamp never matches the next game's early frames).
  private var latchedFrame: Int = Int.MinValue
  private var latchedIndexes: Seq[Int] = Seq.empty

  /** Latch both chokes this frame; the latched indexes (also
    * the per-frame vote active()/check() share - peek reads
    * after this never re-vote). */
  def latchedChokeIndexes(): Seq[Int] = {
    if (latchedFrame != With.frame) {
      latchedFrame = With.frame
      latchedIndexes = wallChokes.flatMap { case (index, choke) =>
        val pieces = piecesAt(choke)
        if (missionLatched(
              chokeIndex = index,
              buildingCount = pieces.size,
              depotNear = pieces.exists(Terran.SupplyDepot(_)),
              raxNear = pieces.exists(Terran.Barracks(_)),
              tankNear = tankNear(choke))) Some(index)
        else None
      }
    }
    latchedIndexes
  }

  /** Pieces of the currently latched chokes (peek only - the
    * vote happened in latchedChokeIndexes this frame). */
  def latchedPieces(): Seq[UnitInfo] =
    wallChokes.filter { case (index, _) => missionLatch.peek(index) }
      .flatMap { case (_, choke) => piecesAt(choke) }.distinct

  /** The mission is on: some choke latched, held until its lane
    * opens or a sieged tank ends that choke's mission. */
  def active(): Boolean =
    latchedChokeIndexes().nonEmpty

  /** Latched-and-in-zone read for the WallIn wrapper (review
    * fix): a dragoon inside a latched wall's zone whose calm
    * rule declined must not be re-designated by the fallback
    * breach - Combat owns the frame. Peek only, no vote. */
  def latchedFor(unit: FriendlyUnitInfo): Boolean = {
    // Same guards as check(): a flying/loaded hull never voted the
    // latch this frame, so its peek could read a stale hold.
    if ( ! Protoss.Dragoon(unit) || unit.flying || unit.loaded || ! With.enemies.exists(_.isTerran)) false
    else {
      val pieces = latchedPieces()
      pieces.nonEmpty && Maff.minBy(pieces)(unit.pixelDistanceEdge(_))
        .exists(piece => zoneOpen(enemyIsTerran = true,
          edgeToWallTiles = unit.pixelDistanceEdge(piece) * Maff.inv32))
    }
  }

  /** Completed remembered bunker (UnitInfo-level): morphing
    * bunkers are prey ground, never keep-out ground (mirror). */
  def isCompletedBunker(u: UnitInfo): Boolean =
    Terran.Bunker(u) && u.complete

  def check(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Dragoon(unit) || unit.flying || unit.loaded) return false

    val enemyIsTerran = With.enemies.exists(_.isTerran)
    if ( ! enemyIsTerran) return false
    if ( ! active()) return false

    val pieces = latchedPieces()
    val nearestPieceTiles = Maff.minBy(pieces)(unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    if ( ! zoneOpen(enemyIsTerran, nearestPieceTiles)) return false

    val centroid = unit.squad.map(_.centroidGround).getOrElse(unit.pixel)
    // Completed bunkers only (mirror): the stand floor reads
    // live guns, morphing bunkers are chew targets like the rest.
    val bunkers = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && isCompletedBunker(e)).toSeq
    val nearestBunkerTiles = Maff.minBy(bunkers)(unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val depotInRange = Maff.minBy(unit.matchups.targetsInRange.view.filter(t =>
      t.alive && Terran.SupplyDepot(t)))(unit.pixelDistanceEdge(_))
    val unitInRange = Maff.minBy(unit.matchups.targetsInRange.view.filter(t =>
      t.alive && t.visible && ! t.unitClass.isBuilding && unit.canAttack(t)))(unit.pixelDistanceEdge(_))
    // Breach eligibility (owner order 2026-12-31): healthy
    // dragoons chew the Supply Depot, not the nearer Barracks;
    // shield wound six-plus (or no depot standing) re-admits
    // the nearest piece. Feeds chewable, advance and creep.
    val depotExists = pieces.exists(Terran.SupplyDepot(_))
    val eligiblePieces = pieces.filter(piece =>
      breachPieceEligible(Terran.Barracks(piece), unit.shieldWound, depotExists))
    val chewable = eligiblePieces.view.filter(unit.inRangeToAttack(_)).toSeq
    val nearestFoe = Maff.minBy(unit.matchups.threats.view.filter(t =>
      t.alive && t.unitClass.isWarrior && ! t.unitClass.isBuilding))(unit.pixelDistanceEdge(_))
    // Melee-close only (mirror): the kite trigger reads melee
    // foes inside the three-tile band.
    val foeCloseNow = nearestFoe.exists(foe =>
      foe.unitClass.melee && PvPWallIn.foeTooClose(unit.pixelDistanceEdge(foe) * Maff.inv32))
    // Calm read (owner order): no dragoon in this squad - self
    // included - damaged inside the six-second window.
    val squadMates = unit.squad
      .map(_.units.view.filter(u => u.alive && Protoss.Dragoon(u)).toSeq)
      .getOrElse(Seq(unit))
    val squadQuiet = squadMates.forall(mate =>
      With.framesSince(mate.lastFrameTakingDamage) > squadQuietFrames)
    val quietReady = PvPWallIn.creepReady(
      unit.shieldPoints,
      With.framesSince(unit.lastFrameStartingAttack),
      unit.order == Orders.AttackUnit,
      unit.pixelDistanceCenter(unit.previousPixel(PvPWallIn.creepStillFrames)) * Maff.inv32)
    // Advance pick: nearest visible depot, then nearest visible
    // piece, then the nearest remembered piece (mirror reads).
    val advancePick =
      Maff.minBy(eligiblePieces.view.filter(p => p.visible && Terran.SupplyDepot(p)))(unit.pixelDistanceEdge(_))
        .orElse(Maff.minBy(eligiblePieces.view.filter(_.visible))(unit.pixelDistanceEdge(_)))
        .orElse(Maff.minBy(eligiblePieces)(unit.pixelDistanceEdge(_)))

    val verdict = decide(
      underAttack      = unit.bwapiUnit.isUnderAttack,
      edgeTilesToBunker = nearestBunkerTiles,
      edgeTilesToWall   = nearestPieceTiles,
      shieldWound       = unit.shieldWound,
      cooldownLeft      = unit.cooldownLeft,
      canFight          = unit.intent.canFight,
      hittableDepot     = depotInRange.isDefined,
      hittableUnit      = unitInRange.isDefined,
      pieceInRange      = chewable.nonEmpty,
      foeCloseNow       = foeCloseNow,
      squadQuiet        = squadQuiet,
      shieldsUpNow      = PvPWallIn.shieldsHold(unit.shieldPoints),
      insideTrigger     = nearestPieceTiles < triggerTiles,
      hasPieces         = pieces.nonEmpty,
      quietReady        = quietReady,
      hasAdvancePick    = advancePick.isDefined)

    verdict match {
      case Verdict.Decline => false
      case Verdict.StepBackAttacked =>
        val bunker = Maff.minBy(bunkers)(unit.pixelDistanceEdge(_)).get
        unit.agent.act("PvTWallKite")
        Commander.move(unit, WallIn.stepBackPixel(unit, bunker))
        true
      case Verdict.StepOutOfBunker =>
        val bunker = Maff.minBy(bunkers)(unit.pixelDistanceEdge(_)).get
        unit.agent.act("PvTWallKite")
        Commander.move(unit, WallIn.stepOffPixel(unit, bunker, nearestBunkerTiles, bunkerStandTiles))
        true
      case Verdict.KiteAway =>
        val attacker = Maff.minBy(unit.matchups.threatsInRange)(unit.pixelDistanceEdge(_))
          .orElse(nearestFoe)
        attacker.exists(foe => {
          unit.agent.act("PvTWallKite")
          Commander.move(unit, foe.pixel.project(unit.pixel,
            unit.pixelRangeAgainst(foe) + 32.0).walkablePixel)
          true
        })
      case Verdict.Shoot =>
        // Owner ladder: Supply Depot first, then the nearest
        // visible enemy units, then any wall piece in reach.
        val shot = depotInRange.map(d => ("PvTWallBreach", d))
          .orElse(unitInRange.map(u => ("PvTWallUnits", u)))
          .orElse(Maff.minBy(chewable)(_.pixelDistanceCenter(centroid)).map(p => ("PvTWallBreach", p)))
        shot.exists { case (label, target) =>
          WallIn.claimAttack(unit, target, label)
        }
      case Verdict.CreepForward =>
        val groundFoes = eligiblePieces.view ++ With.units.enemy.view.filter(e =>
          e.alive && e.visible && ! e.flying && e.unitClass.isWarrior)
        Maff.minBy(groundFoes)(unit.pixelDistanceEdge(_)).exists(foe => {
          unit.agent.act("PvTWallCreep")
          Commander.move(unit, WallIn.stepTowardPixel(unit, foe, PvPWallIn.creepStepTiles))
          true
        })
      case Verdict.Advance =>
        advancePick.exists(piece => WallIn.claimAttack(unit, piece, "PvTWallBreach"))
    }
  }
}
