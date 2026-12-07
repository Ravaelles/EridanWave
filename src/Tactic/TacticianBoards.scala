package Tactic

import Lifecycle.With
import Macro.Facts.MacroFacts
import ProxyBwapi.Races.Terran
import Tactic.Squads._

import scala.collection.mutable.ArrayBuffer

/**
 * Tactician boards (owner order: trace glue beside the draft): the per-frame
 * squad census and enemy intel boards. Split from Tactician; reads the
 * squads Tactician owns, writes no orders.
 */
object TacticianBoards {

  def publishSquads(tactician: Tactician, reasons: Seq[String]): Unit = {
    val striking = Seq(("A", tactician.attackSquad), ("B", tactician.backstabProxy), ("R", tactician.razeSquad))
      .filter(_._2.units.nonEmpty)
      .map { case (name, squad) => f"$name(${squad.units.size})" }
    Debugging.CherryVis.CherryVis.board("Squads", striking.mkString(", "))

    val byAge = With.geography.ourBases.sortBy(_.townHall.map(_.id).getOrElse(Int.MaxValue)).toVector
    val guarding = tactician.defenseSquads.toVector.flatMap { case (base, squad) =>
      val count = squad.units.size
      if (count == 0) None else Some((byAge.indexOf(base) + 1, count))
    }.sortBy(_._1)
    Debugging.CherryVis.CherryVis.board("SquadsBase", guarding.map { case (number, count) => f"$number($count)" }.mkString(", "))
    Debugging.CherryVis.CherryVis.board("Contain", ContainStatus.now().toString)
    Debugging.CherryVis.CherryVis.board("DefenseWhy", reasons.mkString(" + "))
  }

  // Matchup-specific picture for the trace: only the cloaks that can
  // actually appear in this matchup, never the full roster. PvP has no
  // lurkers, PvZ has no DTs, PvT has neither - Terran hides mines and
  // siege instead. Boards are change-only, so a steady picture costs
  // nothing and every recognition lands on the frame it happened.
  def publishEnemy(): Unit = {
    val strategy = With.fingerprints.status.mkString(" ")
    Debugging.CherryVis.CherryVis.board("EnemyStrategy", if (strategy.isEmpty) "Unknown" else strategy)

    val vsProtoss = With.enemies.exists(_.isProtoss)
    val vsZerg    = With.enemies.exists(_.isZerg)
    val vsTerran  = With.enemies.exists(_.isTerran)
    val parts = new ArrayBuffer[String]()
    if (vsProtoss) parts += f"dt=${MacroFacts.enemyDarkTemplarLikely}"
    if (vsZerg)    parts += f"lurkers=${MacroFacts.enemyLurkersLikely}"
    if (vsTerran) {
      parts += f"mines=${MacroFacts.enemyHasShown(Terran.MachineShop, Terran.Vulture, Terran.SpiderMine)}"
      parts += f"siege=${MacroFacts.enemyHasShown(Terran.SiegeTankUnsieged, Terran.SiegeTankSieged)}"
    }
    if (parts.isEmpty) {
      parts += f"dt=${MacroFacts.enemyDarkTemplarLikely}"
      parts += f"lurkers=${MacroFacts.enemyLurkersLikely}"
    }
    parts += f"bases=${With.geography.enemyBases.size}"
    Debugging.CherryVis.CherryVis.board("EnemyIntel", parts.mkString(" "))
  }
}
