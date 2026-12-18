package Macro.Scheduling.Simulation

import ProxyBwapi.Races.Protoss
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

  test("build latency reads seconds and latches the sim want per class") {
    // Owner order (Steamhammer zero-build, BetaStar cannon
    // strand): every building stamps how long it took from the
    // bot wanting it (first sim denial, else producer creation)
    // to the warp starting - in seconds, frames at 24 fps.
    assert(BuildLatency.seconds(fromFrame = 0, toFrame = 240) == 10.0)
    assert(BuildLatency.seconds(fromFrame = 100, toFrame = 100) == 0.0)
    assert(BuildLatency.seconds(fromFrame = 200, toFrame = 100) == 0.0)
    // The producer's want is its own creation frame (the sim
    // denial latch only marks the episode; the seeded template
    // queue denies everything at frame 0, which would poison
    // every early latency). Commissioning consumes the latch.
    BuildLatency.noteDenied(Protoss.Pylon, frame = 500)
    assert(BuildLatency.commissioned(Protoss.Pylon, producerFrame = 620) == 620)
    assert(BuildLatency.commissioned(Protoss.Pylon, producerFrame = 620) == 620)
    // Frames restart per game: a backwards frame clears stale
    // wants and re-latches the new episode.
    BuildLatency.noteDenied(Protoss.Gateway, frame = 700)
    BuildLatency.noteDenied(Protoss.Gateway, frame = 50)
    assert(BuildLatency.commissioned(Protoss.Gateway, producerFrame = 90) == 90)
  }
}
