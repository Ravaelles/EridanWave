package Tactic

import Lifecycle.With
import Macro.Facts.MacroFacts
import Micro.Actions.Combat.Decisionmaking.{PvZFightGate, Superiority}
import ProxyBwapi.Races.Terran
import Tactic.Squads.{AttackModes, SquadAttack}

import Utilities.Time.Minutes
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

  // Situation publish debounce state (owner order 2026-12-31,
  // trace readback): engaged/target-kind flips strobe at the
  // due cadence - the 240f hold that steadies posture steadies
  // the situation line the same way.
  private var publishedSituation: String = ""
  private var candidateSituation: String = ""
  private var situationCandidateSinceFrame: Int = Int.MinValue
  private var situationStateSeenFrame: Int = Int.MinValue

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
      val strongAdvantage = Superiority.strongAdvantage
      val overwhelmingAdvantageNow = Superiority.overwhelmingAdvantage
      val displayASU = Information.Battles.Army.strengthUnits
      val displayAS = Information.Battles.Army.strength
      val forcedFight = AttackPosture.forcedFightApplies(
        armyStrengthUnits = displayASU,
        combatUnits = PvZFightGate.combatUnits)
      // Engaging PvT (owner order 2027-01-01): display ASU
      // 140+ against Terran always postures Fight.
      val engagingPvT = AttackPosture.engagingPvTApplies(
        enemyIsTerran = With.enemies.exists(_.isTerran),
        armyStrengthUnits = displayASU,
        combatUnits = PvZFightGate.combatUnits)
      val overwhelmingReason = AttackPosture.overwhelmingReason(
        dtPressure = dtPressure,
        pvpAdvantage = pvpAdvantage,
        strongAdvantage = strongAdvantage,
        overwhelmingAdvantage = overwhelmingAdvantageNow,
        forcedFight = forcedFight,
        engagingPvT = engagingPvT,
        armyStrengthUnits = displayASU.toInt)
      val farWithdrawNow = tactician.attackSquad.units.nonEmpty &&
        Information.Battles.Types.RetreatPenalties.farWithdrawLive(tactician.attackSquad.centroidGround)
      val modeEmpty = tactician.attackSquad.units.isEmpty && ! dtPressure && ! pvpAdvantage && ! strongAdvantage && ! engagingPvT
      val weakPvPNow = AttackPosture.weakPvPApplies(
        enemyIsProtoss = With.enemies.exists(_.isProtoss),
        armyStrengthUnits = displayASU)
      val enemyIsZergNow = With.enemies.exists(_.isZerg)
      val weakPvZNow = AttackPosture.weakPvZApplies(
        enemyIsZerg = enemyIsZergNow,
        armyStrength = displayAS)
      val postureReason = AttackPosture.reasonFor(
        modeEmpty = modeEmpty,
        overwhelmingReason = overwhelmingReason,
        farWithdraw = farWithdrawNow,
        weakPvP = weakPvPNow,
        weakPvZ = weakPvZNow,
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
        weakPvP = weakPvPNow,
        weakPvZ = weakPvZNow)
      // Bot situation (owner order 2026-12-31): one human line
      // on the board naming what the bot is doing right now -
      // early Zerg defense, marching, containing, razing which
      // base, retreating. Change-only via board(), so a steady
      // picture is free; the kernel lives in AttackPosture.
      if (Debugging.CherryVis.CherryVis.enabled) {
        val targetBase = tactician.attackSquad.vicinity.base
        // Debounced posture feeds the situation (owner order
        // 2026-12-31, trace readback): raw posture flips every
        // few frames at the consensus edge and the situation
        // line would strobe with it - the published (240f-held)
        // posture is the state a reader should see.
        val situation = AttackPosture.situationOf(
          posture = if (publishedPosture.nonEmpty) publishedPosture else posture,
          containMode = tactician.attackSquad.mode == AttackModes.ContainArmy,
          engaged = tactician.attackSquad.engagedUpon01 > 0.0,
          enemyIsZerg = enemyIsZergNow,
          earlyGame = With.frame < Minutes(9)(),
          underAttackAtHome = With.units.ours.exists(u =>
            u.alive && u.unitClass.isBuilding && u.base.exists(_.isOurs) && With.framesSince(u.lastFrameTakingDamage) <= 240),
          targetIsThirdBase = targetBase.exists(b => b.isEnemy && SquadAttack.isThirdOrFourthBase(
            hasTownHall = b.townHall.exists(_.alive),
            inEnemyMainMetro = With.scouting.enemyMain.exists(_.metro.bases.contains(b)),
            isEnemyNatural = With.scouting.enemyNatural.contains(b),
            enemyMainKnown = With.scouting.enemyMain.isDefined)),
          targetIsNatural = targetBase.exists(b => With.scouting.enemyNatural.contains(b)),
          targetIsMain = targetBase.exists(b => With.scouting.enemyMain.contains(b)))
        if (With.frame < situationStateSeenFrame || With.frame - situationStateSeenFrame > 1) {
          publishedSituation = ""
          candidateSituation = ""
          situationCandidateSinceFrame = Int.MinValue
        }
        situationStateSeenFrame = With.frame
        if (situation == publishedSituation) {
          candidateSituation = ""
        } else if (publishedSituation.isEmpty ||
          AttackPosture.posturePublishApplies(situation, candidateSituation, With.frame - situationCandidateSinceFrame)) {
          if (Debugging.CherryVis.CherryVis.board("BotSituation", situation))
            Debugging.CherryVis.CherryVis.logStrategic("BotSituation: " + situation)
          publishedSituation = situation
          candidateSituation = ""
        } else if (situation != candidateSituation) {
          candidateSituation = situation
          situationCandidateSinceFrame = With.frame
        }
      }
      // Debounced publish (owner order 2026-12-30): posture
      // flip-flops inside the window never reach the board or
      // the Logs tab - only a posture that holds for the full
      // debounce window publishes (first posture of a game
      // publishes immediately). Frame-restart resets the state.
      if (With.frame < postureStateSeenFrame) {
        publishedPosture = ""
        candidatePosture = ""
        candidateSinceFrame = Int.MinValue
        publishedSituation = ""
        candidateSituation = ""
        situationCandidateSinceFrame = Int.MinValue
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
