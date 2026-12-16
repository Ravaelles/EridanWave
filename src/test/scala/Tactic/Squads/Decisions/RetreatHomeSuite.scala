package Tactic.Squads.Decisions

import Information.Battles.ArmyStrength
import Micro.Targeting.{CannonDiscipline, SunkenDiscipline}
import Tactic.ForceGlobalAttack
import org.scalatest.funsuite.AnyFunSuite

class RetreatHomeSuite extends AnyFunSuite {

  test("the continuation reads the same twelve tiles as every local bar") {
    // One window for the local fight: the continuation, the wall push,
    // the skim reads and the cannon discipline never disagree about
    // whose fight a hull stands in.
    assert(RetreatHome.localTiles == MarchDress.pushLocalTiles)
    assert(RetreatHome.localTiles == 12.0)
  }

  test("combatEval reads 1.0 at parity and 1.5 at +50%") {
    // Owner order: one relative local-strength scale for every local
    // bar - 1.0 parity, 1.5 +50%, no enemies reads even.
    assert(RetreatHome.combatEval(100.0, 100.0) == 1.0)
    assert(RetreatHome.combatEval(150.0, 100.0) == 1.5)
    assert(RetreatHome.combatEval(50.0, 100.0) == 0.5)
    assert(RetreatHome.combatEval(0.0, 100.0) == 0.0)
    assert(RetreatHome.combatEval(0.0, 0.0) == 1.0)
  }

  test("combatEval is the 100-scale ArmyStrength score divided by 100") {
    val cases = Seq((100.0, 100.0), (150.0, 100.0), (60.0, 40.0), (0.0, 0.0), (7.0, 3.0))
    cases.foreach { case (ours, foe) =>
      assert(RetreatHome.combatEval(ours, foe) == ArmyStrength.score(ours, foe) / 100.0)
    }
    assert(RetreatHome.combatEval(150.0, 100.0) * 100.0 == CannonDiscipline.attackAdvantageScore)
    assert(RetreatHome.combatEval(200.0, 100.0) * 100.0 == SunkenDiscipline.attackAdvantageScore)
    assert(RetreatHome.combatEval(160.0, 100.0) * 100.0 == ForceGlobalAttack.zergStaticEnterScore)
  }
}
