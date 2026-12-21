package ProxyBwapi.UnitInfo

import org.scalatest.funsuite.AnyFunSuite

class CombatUnitSuite extends AnyFunSuite {

  test("critically wounded means shields nearly gone by both measures") {
    // Owner order: shields() <= 30 AND shieldWound >= 40
    assert(CombatUnit.criticallyWounded(shields = 30, shieldWound = 40))
    assert(CombatUnit.criticallyWounded(shields = 0, shieldWound = 100))
    assert( ! CombatUnit.criticallyWounded(shields = 31, shieldWound = 40))
    assert( ! CombatUnit.criticallyWounded(shields = 30, shieldWound = 39))
    assert( ! CombatUnit.criticallyWounded(shields = 60, shieldWound = 0))
  }

  test("an enemy hits within the bonus band only when its gap fits") {
    // pixelsToGetInRange <= 0: already in range; 160px = 5 tiles of slack
    assert(CombatUnit.canHitWithin(pixelsToGetInRange = -64.0, extraTiles = 0.0))
    assert(CombatUnit.canHitWithin(pixelsToGetInRange = 0.0, extraTiles = 0.0))
    assert(CombatUnit.canHitWithin(pixelsToGetInRange = 160.0, extraTiles = 5.0))
    assert( ! CombatUnit.canHitWithin(pixelsToGetInRange = 161.0, extraTiles = 5.0))
    assert( ! CombatUnit.canHitWithin(pixelsToGetInRange = 1.0, extraTiles = 0.0))
  }
}
