package Information.Battles

import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitClasses.UnitClass
import ProxyBwapi.UnitInfo.UnitInfo
import Tactic.Missions.evaluation.UnitBounty

/**
 * Lifetime kill/loss ledger, Atlantis UnitsArchive parity.
 *
 * Counts what died (armies and buildings separately) and what it was worth,
 * so tactics can tell a won fight from a lost one and the UI can show it.
 * Fed from UnitTracker.kill; reset per game from UnitTracker.onStart.
 */
object KillLedger {

  var killed            : Int = 0
  var killedBuildings   : Int = 0
  var lost              : Int = 0
  var lostBuildings     : Int = 0
  var killedResources   : Int = 0
  var lostResources     : Int = 0

  /** Per-class tallies (owner order): what exactly died, by unit class
    * short name - the end-of-game breakdown next to the totals. */
  var killedByClass     : Map[String, Int] = Map.empty
  var lostByClass       : Map[String, Int] = Map.empty

  def balance: Int = killedResources - lostResources

  def reset(): Unit = {
    killed            = 0
    killedBuildings   = 0
    lost              = 0
    lostBuildings     = 0
    killedResources   = 0
    lostResources     = 0
    killedByClass     = Map.empty
    lostByClass       = Map.empty
  }

  /** Resource cost of one hull (owner order 2026-12-30): gas
    * weighs 1.5x minerals (UnitBounty, one home - pair-priced
    * Zerglings/Scourge halve per hull there). A Hydralisk books
    * 75 + 1.5*25 = 113, not par 100. */
  def costOf(unitClass: UnitClass): Int =
    Math.round(UnitBounty.weightedOf(unitClass)).toInt

  /** Ephemeral hulls never book kills/losses (owner order
    * 2026-12-31): scarabs, eggs, lurker eggs and spider mines
    * are munitions/shells, not units - a detonated scarab or a
    * cleared egg is not a kill, and losing one is not a loss. */
  def isEphemeral(unitClass: UnitClass): Boolean =
    unitClass == Protoss.Scarab || unitClass == Zerg.Egg ||
      unitClass == Zerg.LurkerEgg || unitClass == Terran.SpiderMine

  /** Countable-death kernel (pure class flags for the suite). */
  def countableDeath(unitClass: UnitClass): Boolean =
    ! isEphemeral(unitClass)

  def noteDeath(unit: UnitInfo): Unit = {
    val friendly  = unit.isFriendly
    val enemy     = unit.isEnemy
    if ( ! friendly && ! enemy) return
    if ( ! countableDeath(unit.unitClass)) return
    record(
      friendly  = friendly,
      building  = unit.unitClass.isBuilding,
      cost      = costOf(unit.unitClass),
      unitClassName = shortClassName(unit.unitClass))
  }

  /** Pure counting core (no game access) so the ledger rules are unit-testable. */
  def record(friendly: Boolean, building: Boolean, cost: Int, unitClassName: String = ""): Unit = {
    if (friendly) {
      lost += 1
      if (building) lostBuildings += 1
      lostResources += cost
      if (unitClassName.nonEmpty) lostByClass = lostByClass.updated(unitClassName, lostByClass.getOrElse(unitClassName, 0) + 1)
    } else {
      killed += 1
      if (building) killedBuildings += 1
      killedResources += cost
      if (unitClassName.nonEmpty) killedByClass = killedByClass.updated(unitClassName, killedByClass.getOrElse(unitClassName, 0) + 1)
    }
  }

  /** Display name for a class: race prefix dropped, underscores spaced
    * (`Protoss_Dark_Templar` -> `Dark Templar`). Pure text so the
    * ledger/score composition stays unit-testable. */
  def shortClassName(unitClass: UnitClass): String = {
    val raw = unitClass.asString
    val short = raw.indexOf('_') match {
      case i if i >= 0 => raw.substring(i + 1)
      case _ => raw
    }
    short.replace('_', ' ')
  }

  /** Breakdown rendering (owner order): busiest classes first, then
    * name; `Dragoon:12 Zealot:30`, or `none` when nothing died. */
  def renderByClass(counts: Map[String, Int]): String =
    if (counts.isEmpty) "none"
    else counts.toSeq.sortBy { case (name, count) => (-count, name) }
      .map { case (name, count) => s"$name:$count" }.mkString(" ")
}
