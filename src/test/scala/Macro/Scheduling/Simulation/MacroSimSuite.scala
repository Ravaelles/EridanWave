package Macro.Scheduling.Simulation

import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

class MacroSimSuite extends AnyFunSuite {

  test("paced requests insert only inside the affordability horizon") {
    assert(MacroSim.insertAt(urgent = false, framesAfter = 5039, horizon = 5040).contains(5039))
    assert(MacroSim.insertAt(urgent = false, framesAfter = 5040, horizon = 5040).isEmpty)
    assert(MacroSim.insertAt(urgent = false, framesAfter = 345678, horizon = 5040).isEmpty)
  }

  test("starved requests insert now, not at the horizon clamp") {
    // Owner order (Steamhammer expansion starved whole games):
    // a request denied thirty seconds inserts at frame zero -
    // the clamp to the horizon scheduled the step 3.5 minutes
    // out and the producer (and its foundation) never existed
    // while the episode re-forced every 720 frames.
    assert(MacroSim.insertAt(urgent = false, framesAfter = 345678, horizon = 5040, starved = true).contains(0))
    assert(MacroSim.insertAt(urgent = false, framesAfter = 100, horizon = 5040, starved = true).contains(0))
    assert(MacroSim.insertAt(urgent = true, framesAfter = 345678, horizon = 5040, starved = true).contains(0))
    assert(MacroSim.insertAt(urgent = true, framesAfter = 345678, horizon = 5040).contains(5040))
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

  test("a known enemy cannon in PvP suppresses zealot production entirely") {
    // Owner order: once the enemy Protoss shows a Photon Cannon,
    // zealot requests never enter the sim - dragoons only. Other
    // matchups and cannonless mirrors keep today's production.
    assert(MacroSim.suppressZealots(vsProtoss = true, enemyCannonKnown = true))
    assert( ! MacroSim.suppressZealots(vsProtoss = true, enemyCannonKnown = false))
    assert( ! MacroSim.suppressZealots(vsProtoss = false, enemyCannonKnown = true))
    assert( ! MacroSim.suppressZealots(vsProtoss = false, enemyCannonKnown = false))
  }

  test("steals denials name the blocking future step") {
    // Owner order (Steamhammer zero-build): a denial that only
    // says StealsMinerals cannot name its culprit - the future
    // step whose projected bank starves the insertion. The
    // result carries that step so denied samples read
    // StealsMinerals(<blocker>) instead of a bare reason.
    val sim = new MacroSim
    val minerals = new sim.StealsMinerals("Buildable 1 Gateway minerals=42")
    assert(minerals.toString.contains("StealsMinerals"))
    assert(minerals.toString.contains("Buildable 1 Gateway"))
    assert(minerals.toString.contains("minerals=42"))
    val gas = new sim.StealsGas("Buildable 1 Dragoon gas=10")
    assert(gas.toString.contains("Buildable 1 Dragoon"))
  }

  test("a building denied for thirty seconds counts as starved") {
    // Owner order (Steamhammer zero-build): seeded queue
    // projections below early building costs deny insertion
    // forever - after thirty seconds starved, the sim inserts
    // at the tail anyway and the real wallet gates the spend.
    assert(BuildLatency.starvedThresholdFrames == 720)
    BuildLatency.noteDenied(Protoss.Stargate, frame = 1000)
    assert( ! BuildLatency.starved(Protoss.Stargate, frame = 1719))
    assert(BuildLatency.starved(Protoss.Stargate, frame = 1720))
    assert(BuildLatency.deniedSince(Protoss.Stargate, frame = 1720).contains(1000))
    // Commissioning does NOT clear the episode (review fix): a
    // producer created-then-cancelled must not reset the clock -
    // only the warp itself (noteCommissioned) ends the episode.
    BuildLatency.commissioned(Protoss.Stargate, producerFrame = 1800)
    assert(BuildLatency.starved(Protoss.Stargate, frame = 1900))
    BuildLatency.noteCommissioned(Protoss.Stargate, wantFrame = 1000, foundationFrame = 1800, dispatchedFrame = 1850, warpFrame = 1900, urgent = false)
    assert( ! BuildLatency.starved(Protoss.Stargate, frame = 1950))
    assert(BuildLatency.deniedSince(Protoss.Stargate, frame = 1950).isEmpty)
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
