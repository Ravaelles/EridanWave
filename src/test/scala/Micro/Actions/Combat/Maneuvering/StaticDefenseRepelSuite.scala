package Micro.Actions.Combat.Maneuvering

import org.scalatest.funsuite.AnyFunSuite

class StaticDefenseRepelSuite extends AnyFunSuite {

  test("outside nine tiles the static does not own the ground") {
    assert( ! StaticDefenseRepel.shouldRepel(9.0))
    assert( ! StaticDefenseRepel.shouldRepel(25.0))
  }

  test("inside nine tiles the unit steps off") {
    assert(StaticDefenseRepel.shouldRepel(8.99))
    assert(StaticDefenseRepel.shouldRepel(0.0))
  }

  test("completed cannons own a 7.3 keep-out only a healthy winning dragoon may enter") {
    // Owner order (BetaStar): never attack a completed cannon nor
    // stand inside 7.3 tiles of one - unless dragoon at double odds
    // on 80+ HP. Unfinished cannons stay hittable (not guns yet).
    assert(StaticDefenseRepel.cannonKeepOutTiles == 7.3)
    assert(StaticDefenseRepel.insideCannonKeepOut(7.29, canEngage = false))
    assert( ! StaticDefenseRepel.insideCannonKeepOut(7.3, canEngage = false))
    assert( ! StaticDefenseRepel.insideCannonKeepOut(0.0, canEngage = true))
    assert(StaticDefenseRepel.canEngageCannon(isDragoon = true, combatEval = 2.0, totalHp = 80))
    assert(StaticDefenseRepel.canEngageCannon(isDragoon = true, combatEval = 3.5, totalHp = 160))
    assert( ! StaticDefenseRepel.canEngageCannon(isDragoon = true, combatEval = 1.99, totalHp = 160))
    assert( ! StaticDefenseRepel.canEngageCannon(isDragoon = true, combatEval = 2.0, totalHp = 79))
    assert( ! StaticDefenseRepel.canEngageCannon(isDragoon = false, combatEval = 9.0, totalHp = 160))
  }

  test("twelve ours against one static defender means push, not repel") {
    assert(StaticDefenseRepel.locallyAhead(oursNear = 12, foesNearStatic = 1))
    assert(StaticDefenseRepel.locallyAhead(oursNear = 40, foesNearStatic = 0))
    assert( ! StaticDefenseRepel.locallyAhead(oursNear = 11, foesNearStatic = 1))
    assert( ! StaticDefenseRepel.locallyAhead(oursNear = 12, foesNearStatic = 2))
  }
}
