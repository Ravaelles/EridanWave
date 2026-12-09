package Micro.Actions.Protoss.DarkTemplar

import org.scalatest.funsuite.AnyFunSuite

class DarkTemplarEscortSuite extends AnyFunSuite {

  test("an escorted pack never walks home") {
    // Owner order (Steamhammer mass retreat): two Dark Templar plus a
    // ninety-strong backbone with no enemy Observer answer everything
    // on the ground - retreating it donates a won fight because the sim
    // prices the invisible blades at nothing. PvP only.
    assert(DarkTemplarEscort.escortTemplars == 2)
    assert(DarkTemplarEscort.escortArmyUnits == 90.0)
    assert(DarkTemplarEscort.standsGround(vsProtoss = true, templars = 2, armyUnits = 90.0, enemyHasObserver = false))
    assert(DarkTemplarEscort.standsGround(vsProtoss = true, templars = 5, armyUnits = 400.0, enemyHasObserver = false))
    assert( ! DarkTemplarEscort.standsGround(vsProtoss = true, templars = 2, armyUnits = 90.0, enemyHasObserver = true))
    assert( ! DarkTemplarEscort.standsGround(vsProtoss = true, templars = 2, armyUnits = 89.9, enemyHasObserver = false))
    assert( ! DarkTemplarEscort.standsGround(vsProtoss = true, templars = 1, armyUnits = 90.0, enemyHasObserver = false))
    assert( ! DarkTemplarEscort.standsGround(vsProtoss = true, templars = 0, armyUnits = 200.0, enemyHasObserver = false))
    assert( ! DarkTemplarEscort.standsGround(vsProtoss = false, templars = 2, armyUnits = 90.0, enemyHasObserver = false))
  }
}
