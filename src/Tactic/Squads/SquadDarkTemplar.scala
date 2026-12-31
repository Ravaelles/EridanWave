package Tactic.Squads

import Information.Battles.Types.Division
import Information.Geography.Types.Base
import Lifecycle.With
import Macro.Facts.MacroFacts
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Targeting.TargetScoring
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import ProxyBwapi.UnitTracking.UnorderedBuffer
import Utilities.UnitCounters.CountEverything
import Utilities.UnitFilters.{IsMobileDetector, IsWorker}
import Utilities.{?, LightYear}

import scala.collection.mutable.ArrayBuffer

/**
 * Sends idle Dark Templars on worker raids.
 *
 * Method map (read top to bottom):
 *   launch()                 - pick target bases, acquire the DT lock
 *   refreshTargetBases()     - which enemy bases are raid-worthy, best first
 *   detectorGuardsEntrance() - base is skipped when a detector sees its entry
 *   vulnerableDivisions      - frontline armies a DT can harvest instead
 *   waitForBackstab          - early PvP: hold DTs until the enemy has no mobile detector near
 *   intendDTToBase()         - aim one DT at a base (targets + berserk verdict)
 *   rankedTargetsAtBase()    - priority tiers: engaged detectors, killable
 *                              detectors, detection makers, workers, town hall
 *   shouldGoBerserk()        - drop the flee instinct when workers are safely reachable
 *   intendDTToDivision()     - aim one DT at a frontline division
 *   run()                    - assign DTs to bases/divisions, nearest DT first
 */
class SquadDarkTemplar extends Squad {
  lock.matcher = Protoss.DarkTemplar
  lock.counter = CountEverything

  override def launch(): Unit = {
    if ( ! With.blackboard.darkTemplarSquad()) return

    refreshTargetBases()
    if (bases.isEmpty && vulnerableDivisions.isEmpty) return

    lock.acquire()
  }

  /** Enemy bases worth raiding, best first: KNOWN enemy-held (not island)
    * bases with no mobile detector inside and no detector watching the
    * entrance; nearest to OUR MAIN by land first (owner order
    * 2026-12-27: DTs stay in the fight - never sent to find an unseen
    * base across the map), then most intriguing, and - while waiting
    * for a backstab window - not the enemy natural. Unscouted/unowned
    * bases are excluded entirely: with none known the raid stands
    * down (divisions/release below) instead of wandering. */
  private def refreshTargetBases(): Unit = {
    bases.clear()
    // Hoisted: the sort key used to re-scan every mobile detector (with
    // grid proximity math) once per base for one frame-invariant boolean.
    val backstabWait = waitForBackstab && With.scouting.enemyProximity > 0.5
    val mainHeart = With.geography.mainBaseOrBuilding.map(_.heart.center)
    bases ++= With.geography.bases
      .filterNot(_.zone.island)
      .filter(_.owner.isEnemy)
      .filterNot(_.metro.units.exists(u => u.isEnemy && IsMobileDetector(u)))
      .filterNot(detectorGuardsEntrance)
      .sortBy(_.heart.center.groundPixels(centroidGround))
      .sortBy(base => - With.scouting.baseIntrigue.getOrElse(base, 0.0))
      .sortBy(backstabWait && ! _.naturalOf.exists(_.isEnemy))
      .sortBy(base => mainHeart.map(h => base.heart.center.groundPixels(h)).getOrElse(Double.MaxValue))
    // Enemy-main fallback (owner order 2026-12-31): no base
    // passed the raid filters (detector-guarded entrance) -
    // the blade still marches straight at the enemy start
    // main instead of milling at our own choke while the lock
    // never acquires (BetaStar trace f8938-10530). Arrival
    // detection is owned by the evade/shell legs as always.
    if (SquadDarkTemplar.raidFallbackApplies(
          raidWorthyBaseCount = bases.size,
          enemyMainKnown = With.scouting.enemyMain.isDefined,
          vulnerableDivisionCount = vulnerableDivisions.size,
          enemyMainIsIsland = With.scouting.enemyMain.exists(_.island),
          backstabWait = backstabWait))
      With.scouting.enemyMain.foreach(main =>
        if ( ! bases.contains(main)) bases += main)
  }

  private val bases = new ArrayBuffer[Base]

  /** True when a completed enemy detector can see this base's entrance
    * pixels - a DT walking in would be revealed before reaching workers. */
  private[Squads] def detectorGuardsEntrance(base: Base): Boolean = With.units.enemy.exists(u =>
    u.complete
    && u.unitClass.isDetector
    && base.zone.edges.exists(_.sidePixels.exists(p => SquadDarkTemplar.detectorSeesEntrance(u.pixelDistanceCenter(p), u.sightPixels))))

  /** Frontline divisions a cloaked DT can harvest: ground enemies present,
    * no mobile detector guarding them, pushed reasonably deep, and not
    * standing on an enemy base (those are handled by intendDTToBase). */
  private def vulnerableDivisions: Vector[Division] = With.battles.divisions.filter(d =>
    SquadDarkTemplar.isVulnerableDivision(
      hasGroundEnemies  = d.enemies.exists( ! _.flying),
      hasMobileDetector = d.mobileDetectors.nonEmpty,
      proximity         = d.centroidGround.proximity,
      onEnemyBase       = d.centroidGround.base.exists(_.isEnemy)))
  // Kernel args are by-name: the && chain inside short-circuits the
  // expensive reads (proximity/base lookups) the way the original
  // inline predicate did.

  /** Early PvP only: DTs wait for a backstab moment while no enemy mobile
    * detector is near our scouting front (before minute 9). */
  private def waitForBackstab: Boolean = SquadDarkTemplar.inBackstabWindow(
    enemyIsProtoss        = With.enemy.isProtoss,
    minute                = With.frame / (24.0 * 60),
    detectorProximities   = With.units.enemy.filter(IsMobileDetector).map(o => With.scouting.proximity(o.pixel)))

  private def intendDTToBase(dt: FriendlyUnitInfo, base: Base, ordinal: Int, siblingCount: Int = 1): Unit = {
    val raidBases = (Seq(base) ++ dt.base.filter(_.owner.isEnemy)).distinct
    val workers   = raidBases.flatMap(_.enemies.filter(IsWorker))
    // Berserk verdict reads the PREVIOUS intent before intend() swaps
    // in a fresh one: !canFlee there is the cross-frame latch that
    // keeps a berserk DT berserk (review HIGH: computing it after
    // intend() read the fresh default and silently unlatched it).
    val berserk = shouldGoBerserk(dt, workers)
    // Per-DT terminus along the mineral line + rotated target
    // ranking: siblings at one base take different ground and
    // different first workers instead of stacking in lockstep on
    // the heart pixel and the same weakest target.
    dt.intend(this)
      .setCanFlee( ! berserk)
      // Snapped to traversable ground and clamped (review fix): a
      // raw centroid/offset can land inside a mineral footprint,
      // where no ground hull center gets within ~1.25 tiles - well
      // outside the 0.4-tile arrival tolerance, so the dressing
      // oscillation the arrival latch exists to kill persisted.
      .setTerminus(SquadDarkTemplar.raidTerminus(base.heart.center, mineralCentroid(base), ordinal, siblingCount).traversiblePixel(dt).clamp(32))
      .setTargets(SquadDarkTemplar.rotateTargets(rankedTargetsAtBase(dt, raidBases, workers), ordinal))
  }

  /** Mineral-line centroid for the raid terminus seam. */
  private def mineralCentroid(base: Base): Option[Pixel] =
    if (base.minerals.isEmpty) None else Some(Maff.centroid(base.minerals.view.map(_.pixel)))

  /** What the DT should attack at this base, first non-empty tier wins:
    * workers only (once the enemy has mobile detection), detectors already
    * engaged with us, detectors we can kill, detection makers, workers,
    * then the town hall. Within a tier: least complete, nearest, weakest. */
  private def rankedTargetsAtBase(dt: FriendlyUnitInfo, raidBases: Seq[Base], workers: Seq[ProxyBwapi.UnitInfo.UnitInfo]) = {
    val engagedDetectors  = raidBases.flatMap(_.enemies.filter(u => u.unitClass.isDetector && u.matchups.threatsInRange.nonEmpty))
    val killableDetectors = raidBases.flatMap(_.enemies.filter(u => u.unitClass.isDetector && ( ! u.complete || ! u.canAttack(dt))))
    val detectionMakers   = raidBases.flatMap(_.enemies.filter(TargetScoring.aidsDetection))
    val townHalls          = raidBases.flatMap(_.townHall.toVector)
    val hasMobileDetectors = With.units.existsEnemy(IsMobileDetector)
    val tierTargets: Vector[ProxyBwapi.UnitInfo.UnitInfo] = SquadDarkTemplar.pickTargetTier(
      hasMobileDetectors = hasMobileDetectors,
      workers            = workers,
      engagedDetectors   = engagedDetectors,
      killableDetectors  = killableDetectors,
      detectionMakers    = detectionMakers,
      townHalls          = townHalls,
      canAttack          = dt.canAttack)
    SquadDarkTemplar.rankTargets(
      tierTargets,
      remainingCompletionFrames = (t: ProxyBwapi.UnitInfo.UnitInfo) => t.remainingCompletionFrames,
      distancePx                = (t: ProxyBwapi.UnitInfo.UnitInfo) => dt.pixelDistanceEdge(t),
      health                    = (t: ProxyBwapi.UnitInfo.UnitInfo) => t.totalHealth)
  }

  /** Go berserk (stop fleeing) when workers are safely reachable: a miner
    * is within 256px, or closer than the nearest detector/threat by 64px -
    * and either fleeing is already off, or no completed static detector
    * (turret/cannon) exists anywhere to punish the raid. */
  private def shouldGoBerserk(dt: FriendlyUnitInfo, workers: Seq[ProxyBwapi.UnitInfo.UnitInfo]): Boolean = {
    val nearestDetector = dt.matchups.enemyDetectorDeepest.map(_.pixelsToSightRange(dt)).getOrElse(LightYear().toDouble)
    val nearestThreat   = dt.matchups.threatDeepest.filterNot(IsWorker).map(_.pixelsToGetInRange(dt)).getOrElse(LightYear().toDouble)
    val nearestMiner    = Maff.min(workers
      .filter(w => w.base.exists(b => w.pixelDistanceCenter(b.townHallArea.center) < 256))
      .map(w => dt.pixelDistanceTravelling(w.pixel))).getOrElse(LightYear().toDouble)
    SquadDarkTemplar.berserkVerdict(
      nearestMinerPx            = nearestMiner,
      nearestDetectorPx         = nearestDetector,
      nearestThreatPx           = nearestThreat,
      canFlee                   = dt.intent.canFlee,
      completedStaticDetectors  = MacroFacts.enemiesComplete(Terran.MissileTurret, Protoss.PhotonCannon))
  }

  private def intendDTToDivision(dt: FriendlyUnitInfo, divisions: Vector[Division]): Unit = {
    val division = divisions.minBy(_.keyDistanceTo(dt.pixel))
    dt.intend(this).setTerminus(division.centroidGround).setTargets(division.enemies)
  }

  def run(): Unit = {
    val divisions = vulnerableDivisions
    if (bases.isEmpty) {
      if (divisions.isEmpty) { lock.release(); return }

      units.foreach(intendDTToDivision(_, divisions))
      units.headOption.flatMap(_.intent.terminus).foreach(vicinity = _)

      return
    }

    val unassignedDTs = new UnorderedBuffer[FriendlyUnitInfo]
    unassignedDTs.addAll(units)
    val firstBase = bases.head
    var iDt = 0
    // Two-pass assignment (review fix): record (dt, base) picks
    // first, intend second - sibling ordinals then rank by unit id
    // within each base (stableOrdinals), so two DTs crossing in
    // distance-to-heart no longer swap termini, rotated targets
    // and arrival latches mid-raid. None base = division leg.
    val assignments = scala.collection.mutable.ArrayBuffer.empty[(FriendlyUnitInfo, Option[Base])]
    while (unassignedDTs.nonEmpty) {
      var base = bases.headOption.getOrElse(firstBase)
      val dt   = nearestDT(unassignedDTs, base)
      if (base.isEnemy && ! base.owner.isZerg) {
        assignments += ((dt, Some(base)))
      } else {
        bases -= base
        if (divisions.isEmpty) {
          if (waitForBackstab) base = backstabExpansion(iDt).getOrElse(base)
          assignments += ((dt, Some(base)))
        } else {
          assignments += ((dt, None))
        }
      }

      iDt += 1
      unassignedDTs.remove(dt)
    }
    val ordinalsByBase = assignments.flatMap(_._2).distinct.map(b =>
      b -> SquadDarkTemplar.stableOrdinals(assignments.filter(_._2.contains(b)).map(_._1.id).toSeq)).toMap
    assignments.foreach { case (dt, baseOpt) =>
      baseOpt match {
        case Some(base) =>
          val ordinals = ordinalsByBase.getOrElse(base, Map.empty)
          intendDTToBase(dt, base, ordinals.getOrElse(dt.id, 0), ordinals.size)
        case None       => intendDTToDivision(dt, divisions)
      }
    }
    assignments.headOption.flatMap(a => a._1.intent.terminus).foreach(vicinity = _)
  }

  /** The unassigned DT closest to this base by travelling distance,
    * discounted 25% when already ordered toward that base. */
  private def nearestDT(dts: UnorderedBuffer[FriendlyUnitInfo], base: Base): FriendlyUnitInfo =
    dts.minBy(dt => SquadDarkTemplar.travelCost(
      dt.pixelDistanceTravelling(base.heart),
      dt.orderTargetPixel.orElse(dt.orderTarget.map(_.pixel)).exists(_.base.contains(base))))

  /** The i-th preferred enemy expansion that is neither the enemy natural
    * nor main - where the i-th waiting DT hides for its backstab. */
  private def backstabExpansion(iDt: Int): Option[Base] =
    SquadDarkTemplar.pickBackstabExpansion(iDt, With.geography.preferredExpansionsEnemy.view
      .filterNot(With.scouting.enemyNatural.contains)
      .filterNot(With.scouting.enemyMain.contains))
}

/**
 * Pure kernels behind the seams above (pinned by SquadDarkTemplarSuite):
 * every threshold and tier rule of the squad, game-free.
 */
object SquadDarkTemplar {

  /** True when a detector this far from an entrance pixel (its sight
    * range plus a 64px margin) reveals a DT walking in. */
  def detectorSeesEntrance(distancePx: Double, sightPx: Int): Boolean =
    distancePx <= sightPx + 64

  /** A division a cloaked DT can harvest: ground enemies present, no
    * mobile detector guarding them, pushed past proximity 0.3, and not
    * standing on an enemy base. */
  def isVulnerableDivision(hasGroundEnemies: => Boolean, hasMobileDetector: => Boolean, proximity: => Double, onEnemyBase: => Boolean): Boolean =
    hasGroundEnemies && ! hasMobileDetector && proximity > 0.3 && ! onEnemyBase

  /** Early PvP backstab window: enemy is Protoss, before minute 9, and
    * no enemy mobile detector is near our scouting front (proximity
    * 0.5 or more would see the hidden DTs). */
  def inBackstabWindow(enemyIsProtoss: Boolean, minute: Double, detectorProximities: => Iterable[Double]): Boolean =
    enemyIsProtoss && minute < 9 && detectorProximities.forall(_ < 0.5)

  /** Raid fallback kernel (pure numbers for the suite): no
    * raid-worthy base known and the enemy start main is
    * located - raid it anyway (straight march over wandering). */
  def raidFallbackApplies(raidWorthyBaseCount: Int, enemyMainKnown: Boolean, vulnerableDivisionCount: Int, enemyMainIsIsland: Boolean, backstabWait: Boolean): Boolean =
    raidWorthyBaseCount == 0 && enemyMainKnown && vulnerableDivisionCount == 0 && ! enemyMainIsIsland && ! backstabWait

  /** Go berserk (stop fleeing) when workers are safely reachable: a miner
    * within 256px, or closer than the nearest detector/threat by 64px -
    * and either fleeing is already off, or no completed static detector
    * (turret/cannon) exists anywhere to punish the raid. */
  def berserkVerdict(nearestMinerPx: Double, nearestDetectorPx: Double, nearestThreatPx: Double, canFlee: Boolean, completedStaticDetectors: Int): Boolean =
    (nearestMinerPx < 256 || nearestMinerPx < nearestDetectorPx + 64 || nearestMinerPx < nearestThreatPx + 64) &&
      ( ! canFlee || completedStaticDetectors == 0)

  /** Travelling distance to a base, discounted 25% when the DT is
    * already ordered toward that base (no re-route cost). */
  def travelCost(distancePx: Double, alreadyOrderedToBase: Boolean): Double =
    distancePx * ?(alreadyOrderedToBase, 0.75, 1.0)

  /** The i-th candidate expansion (0-based), if any remains. */
  def pickBackstabExpansion[T](iDt: Int, candidates: Seq[T]): Option[T] =
    candidates.drop(iDt).headOption

  /** First non-empty target tier wins, after dropping what this DT cannot
    * attack: workers-only once the enemy has mobile detection, then
    * engaged detectors, killable detectors, detection makers, workers,
    * town halls. */
  def pickTargetTier[T](hasMobileDetectors: Boolean, workers: Seq[T], engagedDetectors: Seq[T],
                        killableDetectors: Seq[T], detectionMakers: Seq[T], townHalls: Seq[T],
                        canAttack: T => Boolean): Vector[T] =
    Maff.orElse(
      Seq(
        ?(hasMobileDetectors, workers, Seq.empty[T]), // If they already have mobile detection, we just want worker kills
        engagedDetectors,
        killableDetectors,
        detectionMakers,
        workers,
        townHalls)
      .map(_.filter(canAttack)): _*).toVector

  /** Within a tier: least complete first, then nearest, then weakest
    * (stable sorts applied weakest-key first). */
  def rankTargets[T](targets: Seq[T], remainingCompletionFrames: T => Int, distancePx: T => Double, health: T => Int): Vector[T] =
    targets.toVector
      .sortBy(health)
      .sortBy(distancePx)
      .sortBy(remainingCompletionFrames)

  /** Stable sibling ordinals (pure ids for the suite): rank by
    * unit id, so each hull keeps its terminus slot and rotation
    * however assignment order shuffles frame to frame (the
    * BeCorsair stable-per-hull pattern). */
  def stableOrdinals(unitIds: Seq[Int]): Map[Int, Int] =
    unitIds.sorted.zipWithIndex.toMap

  /** Per-DT raid terminus spacing along the mineral line, in px. */
  val raidSpacingPx: Int = 96

  /** Raid terminus (pure pixels for the suite): the mineral-line
    * centroid stepped sideways per sibling ordinal (perpendicular
    * to the heart-to-minerals axis), so DTs raiding one base spread
    * along the line instead of converging on the heart pixel.
    * Offsets center on the line (review fix): sibling k of n sits
    * at (k - (n-1)/2) spacings, so the spread stays symmetric
    * however many blades raid together instead of marching one
    * side unboundedly off the line. No minerals scouted: heart
    * fallback, still spread per ordinal. */
  def raidTerminus(heart: Pixel, mineralCentroid: Option[Pixel], ordinal: Int, siblingCount: Int = 1): Pixel = {
    val center = mineralCentroid.getOrElse(heart)
    val axisX = center.x - heart.x
    val axisY = center.y - heart.y
    val len = math.sqrt(axisX * axisX + axisY * axisY)
    val (perpX, perpY) = if (len < 1.0) (0.0, 1.0) else (-axisY / len, axisX / len)
    val offset = ordinal - (math.max(1, siblingCount) - 1) / 2.0
    center.add(Pixel(
      (perpX * raidSpacingPx * offset).round.toInt,
      (perpY * raidSpacingPx * offset).round.toInt))
  }

  /** Rotate ranked raid targets per sibling (pure for the suite):
    * sibling k leads with the (k+1)-th ranked target, so DTs at one
    * base do not stack on the same first worker in lockstep. */
  def rotateTargets[T](targets: Seq[T], by: Int): Seq[T] = {
    if (targets.isEmpty) targets
    else {
      val k = ((by % targets.size) + targets.size) % targets.size
      targets.drop(k) ++ targets.take(k)
    }
  }
}
