package Tactic.Squads

import org.scalatest.funsuite.AnyFunSuite

class SquadScoutExpansionsSuite extends AnyFunSuite {

  test("past twenty combat units the expansion scout always launches (owner order 2026-12-31)") {
    // One combat unit checks the third/fourth bases once the
    // army is big enough to spare it - frame and blackboard
    // gates no longer hold the scout back.
    def launch(combatUnits: Int = 21, blackboardOn: Boolean = false, zergThird: Boolean = false,
               pastFrame: Boolean = false, want: Boolean = false): Boolean =
      SquadScoutExpansions.scoutLaunchApplies(combatUnits, blackboardOn, zergThird, pastFrame, want)
    assert(SquadScoutExpansions.scoutArmyMinCombatUnits == 20)
    assert(launch())
    assert(launch(combatUnits = 60))
    // At twenty the classic gates still rule.
    assert( ! launch(combatUnits = 20))
    assert(launch(combatUnits = 20, blackboardOn = true, pastFrame = true, want = true))
    assert(launch(combatUnits = 20, blackboardOn = true, zergThird = true))
    assert( ! launch(combatUnits = 20, blackboardOn = true, pastFrame = true))
    assert( ! launch(combatUnits = 20, blackboardOn = false, zergThird = true))
  }
}
