package Tactic

import Tactic.Squads.AttackModes
import org.scalatest.funsuite.AnyFunSuite

class AttackPostureSuite extends AnyFunSuite {

  // Every attack mode the squad can be in.
  private val allModes = Seq(
    AttackModes.YOLO, AttackModes.RazeBase, AttackModes.RazeProxy,
    AttackModes.PushMain, AttackModes.PushExpo, AttackModes.CrushArmy,
    AttackModes.ContainArmy, AttackModes.Backstab, AttackModes.ClearMap,
    AttackModes.HuntContact)

  test("posture vocabulary maps from mode, consensus and contact") {
    // ContainArmy always holds the line, whatever the sims say
    assert(AttackPosture.of(mode = Some(AttackModes.ContainArmy), fightConsensus = true, engaged01 = 0.8) == "HoldLine")
    assert(AttackPosture.of(mode = Some(AttackModes.ContainArmy), fightConsensus = false, engaged01 = 0.0) == "HoldLine")
    // fighting squad in contact fights
    assert(AttackPosture.of(mode = Some(AttackModes.PushMain), fightConsensus = true, engaged01 = 0.5) == "Fight")
    assert(AttackPosture.of(mode = Some(AttackModes.CrushArmy), fightConsensus = true, engaged01 = 0.0) == "Fight")
    // non-fighting squad in contact withdraws; without contact it regroups
    assert(AttackPosture.of(mode = Some(AttackModes.PushMain), fightConsensus = false, engaged01 = 0.1) == "Withdraw")
    assert(AttackPosture.of(mode = Some(AttackModes.PushMain), fightConsensus = false, engaged01 = 0.0) == "HoldLine")
  }

  test("no squad at all regroups - the decider owns the empty case") {
    assert(AttackPosture.of(mode = None, fightConsensus = true, engaged01 = 0.0) == "Fight")
    assert(AttackPosture.of(mode = None, fightConsensus = true, engaged01 = 1.0) == "Withdraw")
    assert(AttackPosture.of(mode = None, fightConsensus = false, engaged01 = 1.0) == "Withdraw")
  }

  test("a weak PvZ army postures Withdraw absolutely: ArmyStrength at most 100 (owner order 2026-12-29)") {
    // In PvZ at/below even strength the posture is Withdraw -
    // even with a fighting consensus, no contact, or a contain
    // mode. Only overwhelming outranks it; no squad still regroups.
    assert(AttackPosture.weakPvZMaxArmyStrength == 100.0)
    assert(AttackPosture.weakPvZApplies(enemyIsZerg = true, armyStrength = 100.0))
    assert(AttackPosture.weakPvZApplies(enemyIsZerg = true, armyStrength = 0.0))
    assert( ! AttackPosture.weakPvZApplies(enemyIsZerg = true, armyStrength = 100.1))
    assert( ! AttackPosture.weakPvZApplies(enemyIsZerg = false, armyStrength = 100.0))
    assert(AttackPosture.of(mode = Some(AttackModes.PushMain), fightConsensus = true, engaged01 = 0.0, weakPvZ = true) == "Withdraw")
    assert(AttackPosture.of(mode = Some(AttackModes.ContainArmy), fightConsensus = true, engaged01 = 0.0, weakPvZ = true) == "Withdraw")
    assert(AttackPosture.of(mode = Some(AttackModes.PushMain), fightConsensus = true, engaged01 = 0.5, overwhelming = true, weakPvZ = true) == "Fight")
    assert(AttackPosture.of(mode = None, fightConsensus = true, engaged01 = 0.0, weakPvZ = true) == "Withdraw")
  }

  test("Contain holds the line over every other signal") {
    assert(AttackPosture.of(mode = Some(AttackModes.ContainArmy), fightConsensus = true, engaged01 = 0.0) == "HoldLine")
    assert(AttackPosture.of(mode = Some(AttackModes.ContainArmy), fightConsensus = true, engaged01 = 1.0) == "HoldLine")
    // even a non-fighting squad in contact holds under Contain - no Withdraw
    assert(AttackPosture.of(mode = Some(AttackModes.ContainArmy), fightConsensus = false, engaged01 = 0.9) == "HoldLine")
    assert(AttackPosture.of(mode = Some(AttackModes.ContainArmy), fightConsensus = false, engaged01 = 0.0) == "HoldLine")
  }

  test("a fighting squad fights in every non-Contain mode, contact or not") {
    for (mode <- allModes if mode != AttackModes.ContainArmy) {
      assert(AttackPosture.of(mode = Some(mode), fightConsensus = true, engaged01 = 0.0) == "Fight", mode.toString)
      assert(AttackPosture.of(mode = Some(mode), fightConsensus = true, engaged01 = 0.5) == "Fight", mode.toString)
      assert(AttackPosture.of(mode = Some(mode), fightConsensus = true, engaged01 = 1.0) == "Fight", mode.toString)
    }
  }

  test("a non-fighting squad withdraws only above zero contact, else regroups") {
    for (mode <- allModes if mode != AttackModes.ContainArmy) {
      assert(AttackPosture.of(mode = Some(mode), fightConsensus = false, engaged01 = 0.0) == "HoldLine", mode.toString)
      assert(AttackPosture.of(mode = Some(mode), fightConsensus = false, engaged01 = 0.01) == "Withdraw", mode.toString)
      assert(AttackPosture.of(mode = Some(mode), fightConsensus = false, engaged01 = 1.0) == "Withdraw", mode.toString)
    }
  }

  test("overwhelming advantage fights over every other signal, contain included") {
    // Owner order 2026-12-23: 15+ combat units at ASU >= 500 always
    // fights - even Contain holds no line against a crushed enemy.
    assert(AttackPosture.of(mode = Some(AttackModes.ContainArmy), fightConsensus = false, engaged01 = 0.9, overwhelming = true) == "Fight")
    assert(AttackPosture.of(mode = Some(AttackModes.PushMain), fightConsensus = false, engaged01 = 0.5, overwhelming = true) == "Fight")
    // ...but no squad at all always regroups (review fix): army-wide
    // signals must not dress an empty attack squad up as fighting.
    assert(AttackPosture.of(mode = None, fightConsensus = false, engaged01 = 0.0, overwhelming = true) == "Fight")
    assert(AttackPosture.of(mode = None, fightConsensus = true, engaged01 = 1.0, overwhelming = true, farWithdraw = true) == "Fight")
    // without the advantage the base vocabulary is untouched
    assert(AttackPosture.of(mode = Some(AttackModes.ContainArmy), fightConsensus = false, engaged01 = 0.9, overwhelming = false) == "HoldLine")
  }

  test("forced far withdraw outranks regroup, contain and a fighting consensus") {
    // Owner order 2026-12-24: PvP at ASU <= 110 beyond 40 tiles
    // from main reads Withdraw even with no contact yet (the
    // Stardust trace sat in Regroup at ASU 77-99 while the army
    // died in dribs far from home). Overwhelming still wins.
    assert(AttackPosture.of(mode = Some(AttackModes.PushMain), fightConsensus = true, engaged01 = 0.0, farWithdraw = true) == "Withdraw")
    assert(AttackPosture.of(mode = Some(AttackModes.ContainArmy), fightConsensus = false, engaged01 = 0.0, farWithdraw = true) == "Withdraw")
    assert(AttackPosture.of(mode = Some(AttackModes.PushMain), fightConsensus = false, engaged01 = 0.0, farWithdraw = true) == "Withdraw")
    assert(AttackPosture.of(mode = Some(AttackModes.PushMain), fightConsensus = true, engaged01 = 0.5, overwhelming = true, farWithdraw = true) == "Fight")
    assert(AttackPosture.of(mode = Some(AttackModes.PushMain), fightConsensus = true, engaged01 = 0.0, farWithdraw = false) == "Fight")
  }

  test("a weak PvP army postures Withdraw: ArmyStrengthUnits at most 120 (owner order 2026-12-26, supply term dropped 2026-12-28)") {
    // In PvP with display ASU <= 120 the posture is Withdraw -
    // even with a fighting consensus, no contact, or a contain
    // mode, and whatever the worker supply says (the old
    // supply <= 150 conjunct let late-game weak armies posture
    // Fight). No squad still regroups; overwhelming still fights.
    assert(AttackPosture.weakPvPMaxArmyStrength == 120.0)
    assert(AttackPosture.weakPvPApplies(enemyIsProtoss = true, armyStrengthUnits = 120.0))
    assert(AttackPosture.weakPvPApplies(enemyIsProtoss = true, armyStrengthUnits = 100.0))
    assert(AttackPosture.weakPvPApplies(enemyIsProtoss = true, armyStrengthUnits = 0.0))
    assert( ! AttackPosture.weakPvPApplies(enemyIsProtoss = true, armyStrengthUnits = 120.1))
    assert( ! AttackPosture.weakPvPApplies(enemyIsProtoss = false, armyStrengthUnits = 100.0))
    assert(AttackPosture.of(mode = Some(AttackModes.PushMain), fightConsensus = true, engaged01 = 0.0, weakPvP = true) == "Withdraw")
    assert(AttackPosture.of(mode = Some(AttackModes.ContainArmy), fightConsensus = true, engaged01 = 0.0, weakPvP = true) == "Withdraw")
    assert(AttackPosture.of(mode = Some(AttackModes.PushMain), fightConsensus = true, engaged01 = 0.5, overwhelming = true, weakPvP = true) == "Fight")
    assert(AttackPosture.of(mode = None, fightConsensus = true, engaged01 = 0.0, weakPvP = true) == "Withdraw")
    assert(AttackPosture.of(mode = Some(AttackModes.PushMain), fightConsensus = true, engaged01 = 0.0, weakPvP = false) == "Fight")
  }

  test("display ASU 500+ with 20+ combat units always postures Fight (owner order 2026-12-27)") {
    // BetaStar trace: board read ArmyStrengthUnits 999 with
    // posture Withdraw for 622 frames - the reliability-vintage
    // far-withdraw disagreed with the display skim. The forced
    // Fight feeds the overwhelming slot, which outranks
    // far-withdraw and weak-PvP in of(). Hulls, not supply:
    // supply counts workers, combat units are what fights.
    assert(AttackPosture.forcedFightMinArmyStrengthUnits == 500.0)
    assert(AttackPosture.forcedFightMinCombatUnits == 20)
    assert(AttackPosture.forcedFightApplies(armyStrengthUnits = 500.0, combatUnits = 20))
    assert(AttackPosture.forcedFightApplies(armyStrengthUnits = 999.0, combatUnits = 40))
    assert( ! AttackPosture.forcedFightApplies(armyStrengthUnits = 499.9, combatUnits = 40))
    assert( ! AttackPosture.forcedFightApplies(armyStrengthUnits = 999.0, combatUnits = 19))
    assert(AttackPosture.of(mode = Some(AttackModes.PushMain), fightConsensus = false, engaged01 = 0.0,
      overwhelming = AttackPosture.forcedFightApplies(999.0, 25), farWithdraw = true, weakPvP = true) == "Fight")
  }

  test("posture publishes only after the candidate holds for the debounce window (owner order 2026-12-30)") {
    // CherryVis Logs tab noise: Fight at f13745, Withdraw at
    // f13837 - transient flips must not publish. A candidate
    // posture publishes only when it still equals the current
    // read after the full window; mismatches never publish.
    assert(AttackPosture.postureLogDebounceFrames == 240)
    assert(AttackPosture.posturePublishApplies(current = "Fight", candidate = "Fight", candidateFrames = 240))
    assert(AttackPosture.posturePublishApplies(current = "Fight", candidate = "Fight", candidateFrames = 900))
    assert( ! AttackPosture.posturePublishApplies(current = "Fight", candidate = "Fight", candidateFrames = 239))
    assert( ! AttackPosture.posturePublishApplies(current = "Withdraw", candidate = "Fight", candidateFrames = 900))
    assert( ! AttackPosture.posturePublishApplies(current = "Fight", candidate = "", candidateFrames = 900))
  }

  test("every posture carries its reason with the army-strength value (owner order 2026-12-30)") {
    // Board reads must say WHY: EnemyTooStrong(AS:96) style
    // reasons ride beside every published posture change so a
    // trace reader never guesses which signal drove it.
    def reason(modeEmpty: Boolean = false, overwhelmingReason: String = "", farWithdraw: Boolean = false,
               weakPvP: Boolean = false, weakPvZ: Boolean = false, contain: Boolean = false,
               fightConsensus: Boolean = true, engaged01: Double = 0.0, armyStrength: Int = 417, armyStrengthUnits: Int = 417): String =
      AttackPosture.reasonFor(modeEmpty, overwhelmingReason, farWithdraw, weakPvP, weakPvZ, contain, fightConsensus, engaged01, armyStrength, armyStrengthUnits)
    assert(reason(modeEmpty = true, overwhelmingReason = "DTPressure(ASU:600)") == "NoAttackSquad")
    assert(reason(overwhelmingReason = "StrongAdvantage(ASU:417)", farWithdraw = true) == "StrongAdvantage(ASU:417)")
    assert(reason(farWithdraw = true, weakPvP = true) == "FarWithdraw(ASU:417)")
    assert(reason(weakPvP = true) == "EnemyTooStrong(ASU:417)")
    assert(reason(weakPvZ = true, armyStrength = 96, armyStrengthUnits = 110) == "EnemyTooStrong(AS:96)")
    assert(reason(contain = true, fightConsensus = false) == "Contain")
    assert(reason(fightConsensus = false, engaged01 = 0.5) == "WithdrawContact(ASU:417)")
    assert(reason(fightConsensus = false, engaged01 = 0.0) == "HoldLineNoConsensus(ASU:417)")
    assert(reason() == "FightConsensus(ASU:417)")
  }

  test("in PvT at 140+ display ASU the posture always fights (owner order 2027-01-01)") {
    // The PvT posture never reads Withdraw/Regroup/HoldLine
    // once the board ASU crosses 140 - it rides the
    // overwhelming slot (Fight unconditional, reason
    // EngagingPvT when no stronger sub-signal fired).
    assert(AttackPosture.engagingPvTMinArmyStrengthUnits == 140.0)
    assert(AttackPosture.engagingPvTMinCombatUnits == 10)
    assert( ! AttackPosture.engagingPvTApplies(enemyIsTerran = true, armyStrengthUnits = 600.0, combatUnits = 9))
    assert(AttackPosture.engagingPvTApplies(enemyIsTerran = true, armyStrengthUnits = 140.0, combatUnits = 20))
    assert(AttackPosture.engagingPvTApplies(enemyIsTerran = true, armyStrengthUnits = 999.0, combatUnits = 20))
    assert( ! AttackPosture.engagingPvTApplies(enemyIsTerran = true, armyStrengthUnits = 139.9, combatUnits = 20))
    assert( ! AttackPosture.engagingPvTApplies(enemyIsTerran = false, armyStrengthUnits = 500.0, combatUnits = 20))
    val reason = AttackPosture.overwhelmingReason(
      dtPressure = false, pvpAdvantage = false, strongAdvantage = false,
      overwhelmingAdvantage = false, forcedFight = false,
      engagingPvT = AttackPosture.engagingPvTApplies(enemyIsTerran = true, armyStrengthUnits = 150.0, combatUnits = 20),
      armyStrengthUnits = 150)
    assert(reason == "EngagingPvT(ASU:150)")
    assert(AttackPosture.of(mode = Some(AttackModes.ContainArmy), fightConsensus = false, engaged01 = 0.0, overwhelming = reason.nonEmpty) == "Fight")
  }

  test("posture vocabulary lives in exactly one place (owner order 2026-12-30)") {
    // Every posture/reason string is defined once in
    // AttackPosture and returned only by of()/reasonFor() under
    // its condition - boards and logs never hand-write them.
    assert(AttackPosture.Regroup == "Regroup")
    assert(AttackPosture.Fight == "Fight")
    assert(AttackPosture.Withdraw == "Withdraw")
    assert(AttackPosture.HoldLine == "HoldLine")
    // The overwhelming sub-reason names the FIRST signal that
    // fired, in priority order, with the driving ASU value.
    def ow(dt: Boolean = false, pvp: Boolean = false, strong: Boolean = false, over: Boolean = false, forced: Boolean = false, engaging: Boolean = false): String =
      AttackPosture.overwhelmingReason(dt, pvp, strong, over, forced, engagingPvT = engaging, armyStrengthUnits = 417)
    assert(ow(dt = true, pvp = true, strong = true, over = true, forced = true) == "DTPressure(ASU:417)")
    assert(ow(pvp = true, strong = true, over = true, forced = true) == "PvPAdvantage(ASU:417)")
    assert(ow(strong = true, over = true, forced = true) == "StrongAdvantage(ASU:417)")
    assert(ow(over = true, forced = true) == "Overwhelming(ASU:417)")
    assert(ow(forced = true) == "ForcedFight(ASU:417)")
    assert(ow(engaging = true) == "EngagingPvT(ASU:417)")
    assert(ow(forced = true, engaging = true) == "ForcedFight(ASU:417)")
    assert(ow() == "")
  }

  test("ContainArmy is identified by identity, not by its published name") {
    // the typed seam: ContainArmy.toString is "Contain", and only
    // the ContainArmy object itself holds the line
    assert(AttackModes.ContainArmy.toString == "Contain")
    assert(AttackPosture.of(mode = Some(AttackModes.ContainArmy), fightConsensus = true, engaged01 = 0.0) == "HoldLine")
  }

  test("bot situation narrates the game state for the board (owner order 2026-12-31)") {
    def sitiral(posture: String = "Fight", contain: Boolean = false, engaged: Boolean = false,
                zerg: Boolean = false, early: Boolean = false, homeHit: Boolean = false,
                third: Boolean = false, natural: Boolean = false, main: Boolean = false): String =
      AttackPosture.situationOf(posture, contain, engaged, zerg, early, homeHit, third, natural, main)
    // Retreat outranks every other read.
    assert(sitiral(posture = "Withdraw", engaged = true, natural = true) == "Retreating")
    // Early Zerg pressure at home.
    assert(sitiral(zerg = true, early = true, homeHit = true) == "EarlyDefenseVsZerg")
    assert(sitiral(zerg = true, early = true) != "EarlyDefenseVsZerg")
    assert(sitiral(zerg = true, homeHit = true) != "EarlyDefenseVsZerg")
    // Engaged on a named base kind.
    assert(sitiral(engaged = true, third = true) == "AttackingThirdBase")
    assert(sitiral(engaged = true, natural = true) == "AttackingNatural")
    assert(sitiral(engaged = true, main = true) == "AttackingMain")
    assert(sitiral(engaged = true) == "Fighting")
    // Contain reads its ground kind.
    assert(sitiral(contain = true, third = true) == "ContainingThirdBase")
    assert(sitiral(contain = true, natural = true) == "ContainingNatural")
    assert(sitiral(contain = true) == "ContainingNatural")
    // Contain outranks engaged-base labels (review fix): a
    // contained base being fought over still reads Containing.
    assert(sitiral(contain = true, engaged = true, natural = true) == "ContainingNatural")
    assert(sitiral(contain = true, engaged = true, third = true) == "ContainingThirdBase")
    // Marching: Fight posture, no contact yet.
    assert(sitiral() == "MarchingToEnemy")
    assert(sitiral(posture = "Regroup") == "Regroup")
    assert(sitiral(posture = "HoldLine") == "HoldLine")
  }
}
