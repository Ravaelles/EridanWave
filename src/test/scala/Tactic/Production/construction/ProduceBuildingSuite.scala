package Tactic.Production.construction

import Placement.Architecture.ArchitecturalAssessment
import org.scalatest.funsuite.AnyFunSuite

class ProduceBuildingSuite extends AnyFunSuite {

  test("powered tiles sort first, stable within each side") {
    // Owner order (cannon placement): among urgent-psi
    // candidates a tile already inside a pylon field beats the
    // anchor-nearest unpowered one - the seven-tile anchor is
    // orientational, real power wins; relative order otherwise
    // stands (stable sort).
    val powered = Set("c", "e")
    assert(ProduceBuilding.poweredFirst(Seq("a", "b", "c", "d", "e"), powered.contains) == Seq("c", "e", "a", "b", "d"))
    assert(ProduceBuilding.poweredFirst(Seq.empty[String], powered.contains).isEmpty)
  }

  test("powered fallback tiles sort by anchor distance, skipping listed and spent") {
    // Owner order (BetaStar cannon stall): when no listed
    // candidate sits in a pylon field, powered placement slots
    // from the wider universe join the scan - nearest the
    // anchor first, spent and already-listed tiles excluded.
    import Mathematics.Points.Tile
    val anchor = Tile(50, 50)
    val listed = Set(Tile(52, 50))
    val spent = Set(Tile(46, 50))
    val powered = Set(Tile(48, 50), Tile(60, 50), Tile(46, 50), Tile(52, 50))
    val universe = Seq(Tile(60, 50), Tile(51, 50), Tile(48, 50), Tile(46, 50), Tile(52, 50))
    assert(ProduceBuilding.poweredFallbackTiles(universe, powered, anchor, listed, spent) ==
      Seq(Tile(48, 50), Tile(60, 50)))
  }

  test("urgent productions pick their site now, paced ones wait out the travel window") {
    // Owner order (vs BetaStar DT): an urgent cannon chooses its
    // foundation and sends the builder while the Forge still
    // warps - the expected-frames deferral must not hold it.
    assert(ProduceBuilding.foundationNow(urgent = true, expectedFrames = 5000, maxTravelFrames = 1200))
    assert(ProduceBuilding.foundationNow(urgent = false, expectedFrames = 1200, maxTravelFrames = 1200))
    assert( ! ProduceBuilding.foundationNow(urgent = false, expectedFrames = 1201, maxTravelFrames = 1200))
  }

  test("urgent productions dispatch the builder now, paced ones wait for the advance math") {
    // Owner order: travel overlaps prerequisite warps and the
    // currency wait - the probe stages at the cannon site before
    // the Forge completes, however poor the projected wallet.
    assert(ProduceBuilding.builderNow(urgent = true, advanceFrames = 10.0, currencyFrames = 900.0, maxCurrencyFrames = 1200.0))
    assert(ProduceBuilding.builderNow(urgent = true, advanceFrames = 10.0, currencyFrames = 345678.0, maxCurrencyFrames = 1200.0))
    assert(ProduceBuilding.builderNow(urgent = false, advanceFrames = 900.0, currencyFrames = 900.0, maxCurrencyFrames = 1200.0))
    assert( ! ProduceBuilding.builderNow(urgent = false, advanceFrames = 899.9, currencyFrames = 900.0, maxCurrencyFrames = 1200.0))
    assert( ! ProduceBuilding.builderNow(urgent = false, advanceFrames = 5000.0, currencyFrames = 1200.1, maxCurrencyFrames = 1200.0))
  }

  test("urgent foundations accept unpowered tiles outright, paced ones need a clean assessment") {
    // Owner order vs BetaStar DT: telemetry showed assess
    // rejecting 323/323 candidates Unpowered with powerFrame
    // Forever everywhere - no assumed pylon ever covered the
    // choke slots, so gating urgent placement on assumed power
    // deadlocked whole games. The builder stages at the site
    // and the warp waits for real power (the game refuses an
    // unpowered warp anyway); paced producers keep the window.
    val forever = 345678
    assert(ProduceBuilding.foundationAcceptable(urgent = false, ArchitecturalAssessment.Accepted, forever, forever))
    assert(ProduceBuilding.foundationAcceptable(urgent = true, ArchitecturalAssessment.Unpowered, 5640, forever))
    assert(ProduceBuilding.foundationAcceptable(urgent = true, ArchitecturalAssessment.Unpowered, forever, forever))
    assert( ! ProduceBuilding.foundationAcceptable(urgent = false, ArchitecturalAssessment.Unpowered, 5640, forever))
    assert( ! ProduceBuilding.foundationAcceptable(urgent = false, ArchitecturalAssessment.Unpowered, forever, forever))
    assert( ! ProduceBuilding.foundationAcceptable(urgent = true, ArchitecturalAssessment.Invalid, 5640, forever))
    assert( ! ProduceBuilding.foundationAcceptable(urgent = true, ArchitecturalAssessment.IsntBuildable, 5640, forever))
  }

  test("scan tiers: powered now, then finite power, then any acceptable") {
    // Owner order vs BetaStar SE deadlock: tier 0 takes
    // assess-Accepted tiles only; tier 1 also lands tiles whose
    // assumed power is finite (a pylon en route covers them -
    // warp starts when it lands); tier 2 is today's semantics.
    val forever = 345678
    assert(ProduceBuilding.scanAcceptable(tier = 0, urgent = true, ArchitecturalAssessment.Accepted, forever, forever))
    assert( ! ProduceBuilding.scanAcceptable(tier = 0, urgent = true, ArchitecturalAssessment.Unpowered, 5640, forever))
    assert(ProduceBuilding.scanAcceptable(tier = 1, urgent = true, ArchitecturalAssessment.Unpowered, 5640, forever))
    assert( ! ProduceBuilding.scanAcceptable(tier = 1, urgent = true, ArchitecturalAssessment.Unpowered, forever, forever))
    // Live geometry powers the tile even when the grids read
    // Forever (verification telemetry: assess blind at scan time).
    assert(ProduceBuilding.scanAcceptable(tier = 1, urgent = true, ArchitecturalAssessment.Unpowered, forever, forever, geometryPowered = true))
    // Paced producers read live geometry too (owner order,
    // BetaStar cannon floor starved: every Defensive slot read
    // Unpowered on the stale grid while sitting inside real
    // fields - paced tier 1 never consulted geometry at all):
    // geometry-covered passes unless the tile is flat-out
    // unbuildable; assumed finite power stays urgent-only.
    assert(ProduceBuilding.scanAcceptable(tier = 1, urgent = false, ArchitecturalAssessment.Unpowered, forever, forever, geometryPowered = true))
    assert( ! ProduceBuilding.scanAcceptable(tier = 1, urgent = false, ArchitecturalAssessment.IsntBuildable, forever, forever, geometryPowered = true))
    assert( ! ProduceBuilding.scanAcceptable(tier = 1, urgent = false, ArchitecturalAssessment.Unpowered, forever, forever))
    assert( ! ProduceBuilding.scanAcceptable(tier = 1, urgent = false, ArchitecturalAssessment.Unpowered, 5640, forever))
    assert(ProduceBuilding.scanAcceptable(tier = 2, urgent = true, ArchitecturalAssessment.Unpowered, forever, forever))
    assert( ! ProduceBuilding.scanAcceptable(tier = 2, urgent = false, ArchitecturalAssessment.Unpowered, forever, forever))
  }

  test("paced psi builders wait for live power; urgent ones stage now") {
    // Owner order (Steamhammer natural cannons): three probes
    // stood staging three cannons with no pylon anywhere -
    // paced dispatch needs the tile inside a COMPLETE power
    // field; grid optimism and assumed fields never dispatch.
    // Urgent producers keep immediate dispatch (stage, warp
    // waits for power - the DT emergency shape).
    assert( ! ProduceBuilding.dispatchPowered(urgent = false, geometryPoweredNow = false))
    assert(ProduceBuilding.dispatchPowered(urgent = false, geometryPoweredNow = true))
    assert(ProduceBuilding.dispatchPowered(urgent = true, geometryPoweredNow = false))
    assert(ProduceBuilding.dispatchPowered(urgent = true, geometryPoweredNow = true))
  }

  test("paced producers wait for prerequisites; urgent ones stage through them") {
    // Owner order (BetaStar f5488): a probe looped issueBuild on
    // a Citadel with no Cybernetics Core for a hundred seconds
    // while the economy starved - paced producers scan and
    // dispatch only once required buildings complete. Urgent
    // producers keep staging (builder walks during the Forge warp).
    assert( ! ProduceBuilding.prerequisitesMet(urgent = false, requiredComplete = false))
    assert(ProduceBuilding.prerequisitesMet(urgent = false, requiredComplete = true))
    assert(ProduceBuilding.prerequisitesMet(urgent = true, requiredComplete = false))
    assert(ProduceBuilding.prerequisitesMet(urgent = true, requiredComplete = true))
  }

  test("an unpowered staging expires after ten seconds") {
    // Owner order vs BetaStar SE games: a staged urgent psi
    // producer on a Forever tile waits forever unless the
    // foundation spends itself for a rescan.
    assert(ProduceBuilding.unpoweredStageFrames == 240)
    assert( ! ProduceBuilding.stageExpired(240))
    assert(ProduceBuilding.stageExpired(241))
  }
}
