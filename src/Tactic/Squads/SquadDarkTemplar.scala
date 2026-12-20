package Tactic.Squads

import Information.Battles.Types.Division
import Information.Geography.Types.Base
import Lifecycle.With
import Macro.Facts.MacroFacts
import Mathematics.Maff
import Micro.Targeting.TargetScoring
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import ProxyBwapi.UnitTracking.UnorderedBuffer
import Utilities.Time.Minutes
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

  /** Enemy bases worth raiding, best first: own (not island) bases with no
    * mobile detector inside and no detector watching the entrance;
    * nearest to the squad first, then most intriguing, enemy-held first,
    * and - while waiting for a backstab window - not the enemy natural. */
  private def refreshTargetBases(): Unit = {
    bases.clear()
    bases ++= With.geography.bases
      .filterNot(_.zone.island)
      .filterNot(_.owner.isUs)
      .filterNot(_.metro.units.exists(u => u.isEnemy && IsMobileDetector(u)))
      .filterNot(detectorGuardsEntrance)
      .sortBy(_.heart.center.groundPixels(centroidGround))
      .sortBy(base => - With.scouting.baseIntrigue.getOrElse(base, 0.0))
      .sortBy( ! _.owner.isEnemy)
      .sortBy(waitForBackstab && With.scouting.enemyProximity > 0.5 && ! _.naturalOf.exists(_.isEnemy))
  }

  private val bases = new ArrayBuffer[Base]

  /** True when a completed enemy detector can see this base's entrance
    * pixels - a DT walking in would be revealed before reaching workers. */
  private[Squads] def detectorGuardsEntrance(base: Base): Boolean = With.units.enemy.exists(u =>
    u.complete
    && u.unitClass.isDetector
    && base.zone.edges.exists(_.sidePixels.exists(u.pixelDistanceCenter(_) <= u.sightPixels + 64)))

  /** Frontline divisions a cloaked DT can harvest: ground enemies present,
    * no mobile detector guarding them, pushed reasonably deep, and not
    * standing on an enemy base (those are handled by intendDTToBase). */
  private def vulnerableDivisions: Vector[Division] = With.battles.divisions.filter(d => d.enemies.exists( ! _.flying) && d.mobileDetectors.isEmpty && d.centroidGround.proximity > 0.3 && ! d.centroidGround.base.exists(_.isEnemy))

  /** Early PvP only: DTs wait for a backstab moment while no enemy mobile
    * detector is near our scouting front (before minute 9). */
  private def waitForBackstab: Boolean = With.enemy.isProtoss && With.frame < Minutes(9)() && With.units.enemy.filter(IsMobileDetector).forall(o => With.scouting.proximity(o.pixel) < 0.5)

  private def intendDTToBase(dt: FriendlyUnitInfo, base: Base): Unit = {
    val raidBases = (Seq(base) ++ dt.base.filter(_.owner.isEnemy)).distinct
    val workers   = raidBases.flatMap(_.enemies.filter(IsWorker))
    dt.intend(this)
      .setCanFlee( ! shouldGoBerserk(dt, workers))
      .setTerminus(base.heart.center)
      .setTargets(rankedTargetsAtBase(dt, raidBases, workers))
  }

  /** What the DT should attack at this base, first non-empty tier wins:
    * workers only (once the enemy has mobile detection), detectors already
    * engaged with us, detectors we can kill, detection makers, workers,
    * then the town hall. Within a tier: least complete, nearest, weakest. */
  private def rankedTargetsAtBase(dt: FriendlyUnitInfo, raidBases: Seq[Base], workers: Seq[ProxyBwapi.UnitInfo.UnitInfo]) = {
    val engagedDetectors  = raidBases.flatMap(_.enemies.filter(u => u.unitClass.isDetector && u.matchups.threatsInRange.nonEmpty))
    val killableDetectors = raidBases.flatMap(_.enemies.filter(u => u.unitClass.isDetector && ( ! u.complete || ! u.canAttack(dt))))
    val detectionMakers   = raidBases.flatMap(_.enemies.filter(TargetScoring.aidsDetection))
    val townHalls         = raidBases.flatMap(_.townHall.toVector)
    val hasMobileDetectors = With.units.existsEnemy(IsMobileDetector)
    Maff.orElse(
      Seq(
        ?(hasMobileDetectors, workers, Seq.empty), // If they already have mobile detection, we just want worker kills
        engagedDetectors,
        killableDetectors,
        detectionMakers,
        workers,
        townHalls)
      .map(_.filter(dt.canAttack)): _*).toVector
        .sortBy(_.totalHealth)
        .sortBy(_.pixelDistanceEdge(dt))
        .sortBy(_.remainingCompletionFrames)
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
    (nearestMiner < 256 || nearestMiner < nearestDetector + 64 || nearestMiner < nearestThreat + 64) &&
      ( ! dt.intent.canFlee || MacroFacts.enemiesComplete(Terran.MissileTurret, Protoss.PhotonCannon) == 0)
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
    while (unassignedDTs.nonEmpty) {
      var base = bases.headOption.getOrElse(firstBase)
      val dt   = nearestDT(unassignedDTs, base)
      if (base.isEnemy && ! base.owner.isZerg) {
        intendDTToBase(dt, base)
      } else {
        bases -= base
        if (divisions.isEmpty) {
          if (waitForBackstab) base = backstabExpansion(iDt).getOrElse(base)
          intendDTToBase(dt, base)
        } else {
          intendDTToDivision(dt, divisions)
        }
      }

      if (iDt == 0) vicinity = dt.intent.terminus.get
      iDt += 1
      unassignedDTs.remove(dt)
    }
  }

  /** The unassigned DT closest to this base by travelling distance,
    * discounted 25% when already ordered toward that base. */
  private def nearestDT(dts: UnorderedBuffer[FriendlyUnitInfo], base: Base): FriendlyUnitInfo =
    dts.minBy(dt => dt.pixelDistanceTravelling(base.heart) * ?(dt.orderTargetPixel.orElse(dt.orderTarget.map(_.pixel)).exists(_.base.contains(base)), 0.75, 1.0))

  /** The i-th preferred enemy expansion that is neither the enemy natural
    * nor main - where the i-th waiting DT hides for its backstab. */
  private def backstabExpansion(iDt: Int): Option[Base] = With.geography.preferredExpansionsEnemy.view
    .filterNot(With.scouting.enemyNatural.contains)
    .filterNot(With.scouting.enemyMain.contains)
    .drop(iDt).headOption
}
