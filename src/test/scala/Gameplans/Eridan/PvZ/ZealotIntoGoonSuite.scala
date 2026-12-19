package Gameplans.Eridan.PvZ

import org.scalatest.funsuite.AnyFunSuite

class ZealotIntoGoonSuite extends AnyFunSuite {

  test("gas and the Core go down once the line stands") {
    assert(ZealotIntoGoon.shouldTechUp(zealots = 6, target = 6, hasCore = false))
    assert(ZealotIntoGoon.shouldTechUp(zealots = 12, target = 6, hasCore = false))
  }

  test("no duplicate tech orders and no tech before the line") {
    assert( ! ZealotIntoGoon.shouldTechUp(zealots = 6, target = 6, hasCore = true))
    assert( ! ZealotIntoGoon.shouldTechUp(zealots = 5, target = 6, hasCore = false))
    assert( ! ZealotIntoGoon.shouldTechUp(zealots = 0, target = 2, hasCore = false))
  }

  test("past 120 army-units only dragoons queue, unless under two zealots") {
    // Owner order: at ArmyStrengthUnits >= 120 the blend drops
    // Zealots entirely - the minimum ling wall (<2 standing)
    // still queues.
    assert(ZealotIntoGoon.dragoonOnlyArmyUnits == 120.0)
    assert(ZealotIntoGoon.zealotsWanted(armyUnits = 119.0, zealots = 8))
    assert(ZealotIntoGoon.zealotsWanted(armyUnits = 120.0, zealots = 0))
    assert(ZealotIntoGoon.zealotsWanted(armyUnits = 120.0, zealots = 1))
    assert( ! ZealotIntoGoon.zealotsWanted(armyUnits = 120.0, zealots = 2))
    assert( ! ZealotIntoGoon.zealotsWanted(armyUnits = 500.0, zealots = 6))
  }

  test("banked gas with legs or +1 done queues Dragoons past the bleeding line") {
    // Owner order (Crona): 500 banked gas with one Dragoon out while the
    // line bleeds means the Zealots are funded - spend the gas on guns.
    assert(ZealotIntoGoon.pressureGas == 250)
    assert(ZealotIntoGoon.dragoonPressure(gas = 250, legsUp = true, attackUp = false))
    assert(ZealotIntoGoon.dragoonPressure(gas = 500, legsUp = false, attackUp = true))
    assert(ZealotIntoGoon.dragoonPressure(gas = 900, legsUp = true, attackUp = true))
    assert( ! ZealotIntoGoon.dragoonPressure(gas = 249, legsUp = true, attackUp = true))
    assert( ! ZealotIntoGoon.dragoonPressure(gas = 500, legsUp = false, attackUp = false))
    assert( ! ZealotIntoGoon.dragoonPressure(gas = 0, legsUp = true, attackUp = true))
  }
}
