package Tactic

import Lifecycle.With
import Macro.Facts.MacroFacts
import ProxyBwapi.Races.Terran

import scala.collection.mutable.ArrayBuffer

/**
 * Tactician boards (ported from f/step-a, owner order 2026-12-22):
 * the squad census and enemy-intel rows for the CherryVis board,
 * beside ArmyStrength/ArmyStrengthUnits/MiddleChoke/Expansions.
 * Reads the squads Tactician owns; writes no orders. The old
 * branch's Contain/DefenseWhy rows are NOT ported: this tree has
 * no ContainStatus verdict object and no defense-reason strings
 * at the staffing seam to publish. Change-only via board(), and
 * throttled to one publish per second of game frames.
 */
object TacticianBoards {

  /** Posture mapping (pure kernel for the suite): ContainArmy
    * holds the line; a non-fighting squad in contact withdraws;
    * no contact yet regroups; everything else fights. */
  def postureOf(modeName: String, fightConsensus: Boolean, engaged01: Double): String =
    if (modeName == "Contain") "HoldLine"
    else if (!fightConsensus && engaged01 > 0.0) "Withdraw"
    else if (!fightConsensus) "Regroup"
    else "Fight"

  private def due: Boolean = With.frame % 24 == 0

  def publishSquads(tactician: Tactician): Unit = {
    if (!due) return

    val striking = Seq(("A", tactician.attackSquad))
      .filter(_._2.units.nonEmpty)
      .map { case (name, squad) => f"$name(${squad.units.size})" }
    Debugging.CherryVis.CherryVis.board("Squads", striking.mkString(", "))

    val byAge = With.geography.ourBases.sortBy(_.townHall.map(_.id).getOrElse(Int.MaxValue)).toVector
    val guarding = tactician.defenseSquads.toVector.flatMap { case (base, squad) =>
      val count = squad.units.size
      if (count == 0) None else Some((byAge.indexOf(base) + 1, count))
    }.sortBy(_._1)
    Debugging.CherryVis.CherryVis.board("SquadsBase", guarding.map { case (number, count) => f"$number($count)" }.mkString(", "))
    // Attack posture of the main squad (ported from f/step-a
    // SquadAttack board row): this tree has no ClusterPosture
    // sim-band machine, so the old vocabulary (Fight / Withdraw /
    // HoldLine / Regroup) is mapped from the signals we do have -
    // squad mode, fight consensus and contact fraction.
    val posture =
      if (tactician.attackSquad.units.isEmpty) "Regroup"
      else postureOf(
        modeName = tactician.attackSquad.mode.toString,
        fightConsensus = tactician.attackSquad.fightConsensus,
        engaged01 = tactician.attackSquad.engagedUpon01)
    if (Debugging.CherryVis.CherryVis.board("AttackPosture", posture))
      Debugging.CherryVis.CherryVis.logStrategic("AttackPosture: " + posture)
  }

  // Matchup-specific picture for the trace: only the threats that can
  // actually appear in this matchup, never the full roster (ported
  // verbatim from f/step-a). Change-only, so a steady picture is free.
  def publishEnemy(): Unit = {
    if (!due) return

    val strategy = With.fingerprints.status.mkString(" ")
    val strategyValue = if (strategy.isEmpty) "Unknown" else strategy
    if (Debugging.CherryVis.CherryVis.board("EnemyStrategy", strategyValue))
      Debugging.CherryVis.CherryVis.logStrategic("EnemyStrategy: " + strategyValue)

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
