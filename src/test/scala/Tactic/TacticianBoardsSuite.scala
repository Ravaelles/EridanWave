package Tactic

import org.scalatest.funsuite.AnyFunSuite

class TacticianBoardsSuite extends AnyFunSuite {

  test("posture vocabulary maps from mode, consensus and contact") {
    // ContainArmy always holds the line, whatever the sims say
    assert(TacticianBoards.postureOf(modeName = "Contain", fightConsensus = true, engaged01 = 0.8) == "HoldLine")
    assert(TacticianBoards.postureOf(modeName = "Contain", fightConsensus = false, engaged01 = 0.0) == "HoldLine")
    // fighting squad in contact fights
    assert(TacticianBoards.postureOf(modeName = "PushMain", fightConsensus = true, engaged01 = 0.5) == "Fight")
    assert(TacticianBoards.postureOf(modeName = "Crush", fightConsensus = true, engaged01 = 0.0) == "Fight")
    // non-fighting squad in contact withdraws; without contact it regroups
    assert(TacticianBoards.postureOf(modeName = "PushMain", fightConsensus = false, engaged01 = 0.1) == "Withdraw")
    assert(TacticianBoards.postureOf(modeName = "PushMain", fightConsensus = false, engaged01 = 0.0) == "Regroup")
  }
}
