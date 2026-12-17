package Macro.Scheduling.Simulation

import org.scalatest.funsuite.AnyFunSuite

class MacroSimSuite extends AnyFunSuite {

  test("paced requests insert only inside the affordability horizon") {
    assert(MacroSim.insertAt(urgent = false, framesAfter = 5039, horizon = 5040).contains(5039))
    assert(MacroSim.insertAt(urgent = false, framesAfter = 5040, horizon = 5040).isEmpty)
    assert(MacroSim.insertAt(urgent = false, framesAfter = 345678, horizon = 5040).isEmpty)
  }

  test("urgent requests always insert, clamped to the horizon") {
    // Owner order vs BetaStar DT: an urgent cannon whose projected
    // affordability sits past the horizon must still get its step
    // (and producer, and builder) now - the currency lock gates
    // the spend, never the dispatch.
    assert(MacroSim.insertAt(urgent = true, framesAfter = 100, horizon = 5040).contains(100))
    assert(MacroSim.insertAt(urgent = true, framesAfter = 5040, horizon = 5040).contains(5040))
    assert(MacroSim.insertAt(urgent = true, framesAfter = 345678, horizon = 5040).contains(5040))
  }
}
