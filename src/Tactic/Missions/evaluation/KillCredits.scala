package Tactic.Missions.evaluation

import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitClasses.UnitClass
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

import scala.collection.mutable

/**
 * Running resource balance per our unit: the build cost as debt at birth,
 * bounties as credit on confirmed kills. Fed from UnitTracker birth/kill
 * hooks; read by the CherryVis kill rows and the end-of-game balance
 * summary (display only - no mission-evaluation consumer exists).
 */
object KillCredits {

  private val balances = new mutable.HashMap[Int, Double]
  private val order    = new mutable.HashMap[UnitClass, Vector[Int]]
  // Hulls whose birth debt is booked: separate from balances so a
  // kill credited before the birth hook lands (in-flight projectile
  // from a hull not yet tracked) cannot skip the debt (review fix).
  private val born     = new mutable.HashSet[Int]

  def noteBirth(unit: FriendlyUnitInfo): Unit = {
    if ( ! unit.isOurs) return

    noteBirthDebt(unit.id, unit.unitClass)
  }

  /**
   * Which hulls carry a balance line (pure class flags for the
   * suite, owner order 2026-12-26): produced MOBILE hulls -
   * workers and utility hulls included. Buildings never appear
   * ("balance Assimilator avg=-100 n=1" was the complaint) and
   * munitions - Scarabs, Interceptors - are their parent's
   * ammunition, not produced hulls.
   */
  def balanceApplies(unitClass: UnitClass): Boolean =
    ! unitClass.isBuilding && unitClass != Protoss.Scarab && unitClass != Protoss.Interceptor

  /**
   * Birth debt, once per hull per game: a re-sighted hull re-tracks
   * the same id, so it keeps its earned bounties and counts once in
   * the class averages instead of resetting the book and weighing
   * twice. Ids never repeat inside a game, so one key covers both.
   * Buildings and munitions book nothing (balanceApplies).
   */
  def noteBirthDebt(unitId: Int, unitClass: UnitClass): Unit = {
    if ( ! balanceApplies(unitClass)) return

    if ( ! born.contains(unitId)) {
      born += unitId
      balances(unitId) = balances.getOrElse(unitId, 0.0) - UnitBounty.weightedOf(unitClass)
    }
    val ids = order.getOrElse(unitClass, Vector.empty)
    if ( ! ids.contains(unitId)) order(unitClass) = ids :+ unitId
  }

  /** Kill bounty booking - the ONE seam (review fix): only a
    * born-booked hull carries a line, so buildings, munitions and
    * unknown ids book nothing here no matter what the caller
    * resolved. Every real killer was born-booked at discovery
    * (UnitTracker.birth precedes any firing), so the guard costs
    * no legitimate credit; it returns the current balance for the
    * caller's display row. */
  def noteKill(killerId: Int, victimClass: UnitClass): Double = {
    if ( ! born.contains(killerId)) return balances.getOrElse(killerId, 0.0)

    val total = balances.getOrElse(killerId, 0.0) + UnitBounty.weightedOf(victimClass)
    balances(killerId) = total
    total
  }

  /**
   * Killing-blow pick (pure ids/frames for the suite, review fix):
   * the EARLIEST landing committed-or-guaranteed source wins - the
   * melee swing connecting now beats the dragoon bullet arriving
   * in five frames, where the old furthest-future sort credited
   * the bullet. Uncommitted predictions never outrank a committed
   * blow; with none committed, the earliest landing source wins.
   * Sources are (unit id, landing frame, committed, guaranteed).
   */
  def killingSourceId(sources: Seq[(Int, Int, Boolean, Boolean)]): Option[Int] = {
    val committed = sources.filter(s => s._3 || s._4)
    val pool = if (committed.nonEmpty) committed else sources
    pool.sortBy(_._2).headOption.map(_._1)
  }

  def balanceOf(unitId: Int): Double =
    balances.getOrElse(unitId, 0.0)

  /** Mean lifetime balance over every unit of the class, live and dead. */
  def classAverageOf(unitClass: UnitClass): Double = {
    val ids = order.getOrElse(unitClass, Vector.empty)
    if (ids.isEmpty) return 0.0

    ids.map(balanceOf).sum / ids.size
  }

  def reset(): Unit = {
    balances.clear()
    order.clear()
    born.clear()
  }

  /** End-of-game per-class average balances (display): produced
    * classes only, sorted by class name - one line per class. */
  def summaryLines: Seq[String] =
    order.toSeq.sortBy(_._1.toString).map { case (cls, ids) =>
      f"balance ${shortName(cls)} avg=${Math.round(classAverageOf(cls))} n=${ids.size}"
    }

  def shortName(unitClass: UnitClass): String =
    unitClass.toString.replaceFirst("^(Protoss|Terran|Zerg|Neutral)_", "")
}
