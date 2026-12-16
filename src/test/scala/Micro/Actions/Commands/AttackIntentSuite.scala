package Micro.Actions.Commands

import bwapi.UnitType
import org.scalatest.funsuite.AnyFunSuite
import testkit.TestKit

class AttackIntentSuite extends AnyFunSuite {

  test("a hull whose intent disowns fighting never attack-moves") {
    // Owner order: scouts, builders and repairers walk their own feet
    // instead of charging a designation the duel will not honor.
    assert(Attack.holdsWithoutFight(canFight = false))
    assert( ! Attack.holdsWithoutFight(canFight = true))
    TestKit.seedWorld()
    val scout = TestKit.friendly(UnitType.Protoss_Probe, 1)
    val victim = TestKit.friendly(UnitType.Zerg_Zergling, 2, x = 100, y = 0)
    scout.agent.toAttack = Some(victim)
    // Disowned intent short-circuits before any matchup reads: the gate
    // needs no vision, no battle, no squad to say no.
    scout.squadIntent.canFight = false
    assert( ! Attack.enterCondition(scout))
    assert( ! Attack.allowed(scout))
  }
}
