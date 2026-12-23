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
    assert(AttackPosture.of(mode = Some(AttackModes.PushMain), fightConsensus = false, engaged01 = 0.0) == "Regroup")
  }

  test("no squad at all regroups - the decider owns the empty case") {
    assert(AttackPosture.of(mode = None, fightConsensus = true, engaged01 = 0.0) == "Regroup")
    assert(AttackPosture.of(mode = None, fightConsensus = true, engaged01 = 1.0) == "Regroup")
    assert(AttackPosture.of(mode = None, fightConsensus = false, engaged01 = 1.0) == "Regroup")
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
      assert(AttackPosture.of(mode = Some(mode), fightConsensus = false, engaged01 = 0.0) == "Regroup", mode.toString)
      assert(AttackPosture.of(mode = Some(mode), fightConsensus = false, engaged01 = 0.01) == "Withdraw", mode.toString)
      assert(AttackPosture.of(mode = Some(mode), fightConsensus = false, engaged01 = 1.0) == "Withdraw", mode.toString)
    }
  }

  test("ContainArmy is identified by identity, not by its published name") {
    // the typed seam: ContainArmy.toString is "Contain", and only
    // the ContainArmy object itself holds the line
    assert(AttackModes.ContainArmy.toString == "Contain")
    assert(AttackPosture.of(mode = Some(AttackModes.ContainArmy), fightConsensus = true, engaged01 = 0.0) == "HoldLine")
  }
}
