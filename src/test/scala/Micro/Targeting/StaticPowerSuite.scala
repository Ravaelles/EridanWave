package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class StaticPowerSuite extends AnyFunSuite {

  test("only live enemy Protoss buildings without power count as unpowered") {
    assert(StaticPower.unpowered(isEnemy = true, isBuilding = true, isProtoss = true, powered = false))
    assert( ! StaticPower.unpowered(isEnemy = true, isBuilding = true, isProtoss = true, powered = true))
    assert( ! StaticPower.unpowered(isEnemy = false, isBuilding = true, isProtoss = true, powered = false))
    assert( ! StaticPower.unpowered(isEnemy = true, isBuilding = false, isProtoss = true, powered = false))
    assert( ! StaticPower.unpowered(isEnemy = true, isBuilding = true, isProtoss = false, powered = false))
  }
}
