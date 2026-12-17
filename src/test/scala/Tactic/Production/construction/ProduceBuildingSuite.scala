package Tactic.Production.construction

import org.scalatest.funsuite.AnyFunSuite

class ProduceBuildingSuite extends AnyFunSuite {

  test("urgent productions pick their site now, paced ones wait out the travel window") {
    // Owner order (vs BetaStar DT): an urgent cannon chooses its
    // foundation and sends the builder while the Forge still
    // warps - the expected-frames deferral must not hold it.
    assert(ProduceBuilding.foundationNow(urgent = true, expectedFrames = 5000, maxTravelFrames = 1200))
    assert(ProduceBuilding.foundationNow(urgent = false, expectedFrames = 1200, maxTravelFrames = 1200))
    assert( ! ProduceBuilding.foundationNow(urgent = false, expectedFrames = 1201, maxTravelFrames = 1200))
  }

  test("urgent productions dispatch the builder now, paced ones wait for the advance math") {
    // Owner order: travel overlaps prerequisite warps - the probe
    // stages at the cannon site before the Forge completes.
    assert(ProduceBuilding.builderNow(urgent = true, advanceFrames = 10.0, currencyFrames = 900.0))
    assert(ProduceBuilding.builderNow(urgent = false, advanceFrames = 900.0, currencyFrames = 900.0))
    assert( ! ProduceBuilding.builderNow(urgent = false, advanceFrames = 899.9, currencyFrames = 900.0))
  }
}
