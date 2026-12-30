package Tactic

import Lifecycle.With
import Macro.Facts.MacroFacts
import Micro.Actions.Combat.Decisionmaking.PvZFightGate
import ProxyBwapi.Races.Terran
import Tactic.Squads.AttackModes

import scala.collection.mutable.ArrayBuffer

/**
 * Tactician boards (ported from f/step-a, owner order 2026-12-22):
 * the squad census and enemy-intel rows for the CherryVis board,
 * beside ArmyStrength/ArmyStrengthUnits/MiddleChoke/Expansions.
 * Reads the squads Tactician owns; writes no orders. The old
 * branch's Contain/DefenseWhy rows are NOT ported: this tree has
 * no ContainStatus verdict object and no defense-reason strings
 * at the staffing seam to publish. Change-only via board(); the
 * census rows publish once per second of game frames, the
 * attack posture is evaluated every call so no change - even a
 * sub-second one - is sampled away.
 */
object TacticianBoards {

  private def due: Boolean = With.frame % 24 == 0

  // Posture publish debounce state (owner order 2026-12-30):
  // published posture vs the candidate tracked since its first
  // sighting; frame-restart resets both (see publishSquads).
  private var publishedPosture: String = ""
  private var candidatePosture: String = ""
  private var candidateSinceFrame: Int = Int.MinValue
  private var postureStateSeenFrame: Int = Int.MinValue

  def publishSquads(tactician: Tactician): Unit = {
    if (due) {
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
    }

    // Attack posture of the main squad (ported from f/step-a
    // SquadAttack board row): this tree has no ClusterPosture
    // sim-band machine, so the old vocabulary (Fight / Withdraw /
    // HoldLine / Regroup) is mapped from the signals we do have -
    // squad mode, fight consensus and contact fraction. Evaluated
    // every call while the trace runs (owner order): board() is
    // change-only, so steady state costs one compare while every
    // posture change - Withdraw and HoldLine included - is logged
    // when it happens. Skipped wholesale when CherryVis is off
    // (review fix): the signal reads below cost ground lookups.
    if (Debugging.CherryVis.CherryVis.enabled) {
      // DT pressure reads once for both slots (owner order
      // 2026-12-27): with 2+ DTs and no enemy Observer the posture
      // is Fight unconditionally - including when the attack squad
      // is still empty (the DTs ARE the attacking force then; the
      // kernel's empty-mode Regroup would otherwise mask it).
      val dtPressure = PvZFightGate.dtPressure
      // PvP advantage attack shares both slots (owner order
      // 2026-12-28): ASU > 200 with 20+ combat units in PvP reads
      // Fight even while the attack squad is still staffing, and
      // an empty squad no longer masks it as Regroup.
      val pvpAdvantage = PvZFightGate.pvpAdvantageAttack
      // Sub-signals read once for both the posture and its
      // reason (owner order 2026-12-30): the reason string
      // names the FIRST overwhelming sub-signal that fired,
      // with the display army-strength value that drove it.
      val strongAdvantage = PvZFightGate.strongAdvantage
      val overwhelmingAdvantageNow = PvZFightGate.overwhelmingAdvantage
      val displayASU = Information.Battles.Army.strengthUnits
      val displayAS = Information.Battles.Army.strength
      val forcedFight = AttackPosture.forcedFightApplies(
        armyStrengthUnits = displayASU,
        combatUnits = PvZFightGate.combatUnits)
      val overwhelmingReason =
        if (dtPressure) s"DTPressure(ASU:${displayASU.toInt})"
        else if (pvpAdvantage) s"PvPAdvantage(ASU:${displayASU.toInt})"
        else if (strongAdvantage) s"StrongAdvantage(ASU:${displayASU.toInt})"
        else if (overwhelmingAdvantageNow) s"Overwhelming(ASU:${displayASU.toInt})"
        else if (forcedFight) s"ForcedFight(ASU:${displayASU.toInt})"
        else ""
      val farWithdrawNow = tactician.attackSquad.units.nonEmpty &&
        Information.Battles.Types.RetreatPenalties.farWithdrawLive(tactician.attackSquad.centroidGround)
      val modeEmpty = tactician.attackSquad.units.isEmpty && ! dtPressure && ! pvpAdvantage && ! strongAdvantage
      val postureReason = AttackPosture.reasonFor(
        modeEmpty = modeEmpty,
        overwhelmingReason = overwhelmingReason,
        farWithdraw = farWithdrawNow,
        weakPvP = AttackPosture.weakPvPApplies(
          enemyIsProtoss = With.enemies.exists(_.isProtoss),
          armyStrengthUnits = displayASU),
        weakPvZ = AttackPosture.weakPvZApplies(
          enemyIsZerg = With.enemies.exists(_.isZerg),
          armyStrength = displayAS),
        contain = tactician.attackSquad.mode == AttackModes.ContainArmy,
        fightConsensus = tactician.attackSquad.fightConsensus,
        engaged01 = tactician.attackSquad.engagedUpon01,
        armyStrength = displayAS.toInt,
        armyStrengthUnits = displayASU.toInt)
      val posture = AttackPosture.of(
        mode = if (modeEmpty) None else Some(tactician.attackSquad.mode),
        fightConsensus = tactician.attackSquad.fightConsensus,
        engaged01 = tactician.attackSquad.engagedUpon01,
        // DT pressure shares the overwhelming slot: both force the
        // posture to Fight unconditionally (owner order 2026-12-27).
        // Forced Fight (same order): display ASU >= 500 with 20+
        // combat units also reads Fight here - label only,
        // consensus keeps its reliability reads in SquadAttack.
        overwhelming = overwhelmingReason.nonEmpty,
        farWithdraw = farWithdrawNow,
        weakPvP = AttackPosture.weakPvPApplies(
          enemyIsProtoss = With.enemies.exists(_.isProtoss),
          armyStrengthUnits = Information.Battles.Army.strengthUnits),
        weakPvZ = AttackPosture.weakPvZApplies(
          enemyIsZerg = With.enemies.exists(_.isZerg),
          armyStrength = Information.Battles.Army.strength))
      // Debounced publish (owner order 2026-12-30): posture
      // flip-flops inside the window never reach the board or
      // the Logs tab - only a posture that holds for the full
      // debounce window publishes (first posture of a game
      // publishes immediately). Frame-restart resets the state.
      if (With.frame < postureStateSeenFrame) {
        publishedPosture = ""
        candidatePosture = ""
        candidateSinceFrame = Int.MinValue
      }
      postureStateSeenFrame = With.frame
      if (posture == publishedPosture) {
        candidatePosture = ""
      } else if (publishedPosture.isEmpty ||
        AttackPosture.posturePublishApplies(posture, candidatePosture, With.frame - candidateSinceFrame)) {
        if (Debugging.CherryVis.CherryVis.board("AttackPosture", posture)) {
          Debugging.CherryVis.CherryVis.logStrategic("AttackPosture: " + posture)
          // Reason rides every published posture change (owner
          // order 2026-12-30): WHY, with the driving value.
          Debugging.CherryVis.CherryVis.board("AttackPostureReason", postureReason)
          Debugging.CherryVis.CherryVis.logStrategic("AttackPostureReason: " + postureReason)
        }
        publishedPosture = posture
        candidatePosture = ""
      } else if (posture != candidatePosture) {
        candidatePosture = posture
        candidateSinceFrame = With.frame
      }
    }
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
    if (vsProtoss) {
      parts += f"dt=${MacroFacts.enemyDarkTemplarLikely}"
      // Suspected-but-unconfirmed DTs (owner order 2026-12-23): the
      // silence read says so on the board, distinct from dt= (which
      // also folds the suspicion in) and from a shown Citadel/DT.
      if (MacroFacts.enemyDarkTemplarSuspected) parts += "dtSuspect=true"
    }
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
    val intel = parts.mkString(" ")
    if (Debugging.CherryVis.CherryVis.board("EnemyIntel", intel))
      Debugging.CherryVis.CherryVis.logStrategic("EnemyIntel: " + intel)
  }
}
