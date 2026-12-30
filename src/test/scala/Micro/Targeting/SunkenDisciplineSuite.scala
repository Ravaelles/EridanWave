package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class SunkenDisciplineSuite extends AnyFunSuite {

  private def keepOff(cloaked: Boolean = false, sunkenTiles: Double = 11.0,
                      globalScore: Double = 150.0, localScore: Double = 100.0): Boolean =
    SunkenDiscipline.shouldKeepOff(cloaked, sunkenTiles, globalScore, localScore)

  test("weak lines keep twelve tiles off a live Sunken (owner order, PvZ grind)") {
    assert(SunkenDiscipline.keepOffTiles == 12.0)
    assert(SunkenDiscipline.weakArmyScore == 150.0)
    assert(SunkenDiscipline.attackAdvantageScore == 200.0)
    assert(SunkenDiscipline.nearTiles == 15.0)
    assert(SunkenDiscipline.nearBonusScore == 50.0)
    // inside the band, weak army, no crushing local edge: keep off
    assert(keepOff())
    assert(keepOff(sunkenTiles = 0.0))
    assert(keepOff(sunkenTiles = 11.99))
    // at/over twelve tiles the ban itself releases
    assert( ! keepOff(sunkenTiles = 12.0))
    assert( ! keepOff(sunkenTiles = 20.0))
  }

  test("the near-Sunken bonus lifts the local bar to +150% inside the band") {
    // Base lift bar is 200 (+100%); inside nearTiles (15) the
    // +50 near bonus raises it to 250 - the keep-off band (<12)
    // sits inside the proximity radius, so the bonus always
    // applies when the ban is live: local 249 still keeps off,
    // 250 grinds.
    assert(keepOff(localScore = 249.0))
    assert( ! keepOff(localScore = 250.0))
    assert( ! keepOff(localScore = 400.0))
    // just under the base bar without the bonus would also keep off;
    // pin the boundary the bonus creates at exactly 200/201 outside
    // the near radius is unreachable through the band (band < 12 <
    // near 15), so 200..249 all keep off here:
    assert(keepOff(localScore = 200.0))
    assert(keepOff(localScore = 201.0))
  }

  test("a strong army or a cloaked blade bypasses the ban entirely") {
    // global score above +50%: line is not weak, ban releases
    assert( ! keepOff(globalScore = 151.0))
    assert( ! keepOff(globalScore = 200.0))
    assert(keepOff(globalScore = 150.0))
    // cloaked blades own Sunkens through their own brain, never the line vote
    assert( ! keepOff(cloaked = true))
    assert( ! keepOff(cloaked = true, sunkenTiles = 3.0, globalScore = 50.0, localScore = 50.0))
  }

  test("no Sunken in reach never keeps a line off anything") {
    assert( ! keepOff(sunkenTiles = Double.PositiveInfinity))
    assert( ! keepOff(sunkenTiles = 12.0, globalScore = 0.0, localScore = 0.0))
  }
}
