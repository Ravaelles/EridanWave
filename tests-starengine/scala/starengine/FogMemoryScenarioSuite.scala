package starengine

import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Fog memory TTL (engine addition, World.knownFoeMemoryFrames
 * opt-in): sightings expire from knownFoes past the TTL,
 * mirroring production likelyStillThere expiry - the sticky
 * memory never forgot. Unbounded by default, so existing
 * fog scenarios read exactly as before.
 */
class FogMemoryScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Scout.name) }

  private def run(ttl: Int): (Boolean, Int, Int) = {
    val probe = new Body(Protoss.Probe, 0.0, 0.0, Protoss.Probe.maxTotalHealth)
    val zealot = new Body(Protoss.Zealot, 200.0, 0.0, Protoss.Zealot.maxTotalHealth)
    val pilots: Map[Body, Pilot] = Map[Body, Pilot](
      probe -> new Pilots.Hold,
      zealot -> new Pilot {
        override def direct(me: Body, world: World): Directive = MoveTo(3000.0, 0.0)
      })
    val world = new World(Seq(probe), Seq(zealot), pilots, Seq.empty)
    world.knownFoeMemoryFrames = ttl
    var f = 0
    while (f < 400 && zealot.x < 1500.0) { world.step(); f += 1 }
    // The zealot is long out of sight now; whether the memory
    // still names him is the whole question.
    (world.knownFoes.contains(zealot), zealot.lastSeenFrame, world.frame)
  }

  test("sightings expire past the memory TTL, sticky by default") {
    val (expiredFoe, lastSeen, expiredFrame) = run(ttl = 100)
    val (stickyFoe, _, _) = run(ttl = Int.MaxValue)
    println(s"DIAG fogmemory expiredKnown=$expiredFoe lastSeen=$lastSeen frame=$expiredFrame stickyKnown=$stickyFoe")
    assert(lastSeen > 0, "the zealot was never stamped seen - the scenario does not discriminate")
    assert(! expiredFoe, "the expired sighting still reads known past its TTL")
    assert(stickyFoe, "the default memory forgot without a TTL")
    assert(expiredFrame - lastSeen > 100, "the clock never ran past the TTL - the scenario does not discriminate")
  }
}
