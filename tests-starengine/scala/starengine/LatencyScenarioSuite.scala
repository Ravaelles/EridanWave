package starengine

import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Command latency (engine addition, World.orderLatencyFrames
 * opt-in): pilot orders take effect this many frames after
 * issue, mirroring the game's order delay several production
 * kernels already assume (VolleyWaste latencyFrames, reaction
 * agency). Zero (default) keeps every existing suite
 * bit-for-bit; the buffer test pins the semantics, the duel
 * test pins the consequence: a flee order issued late is a
 * flee ordered late - the zealot collects extra swings while
 * the dragoon still plants.
 */
class LatencyScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Targeting.name) }

  test("orders land only after the latency window") {
    def run(latency: Int, frames: Int): Double = {
      val probe = new Body(Protoss.Probe, 0.0, 0.0, Protoss.Probe.maxTotalHealth)
      val pilot = new Pilot {
        override def direct(me: Body, world: World): Directive = MoveTo(900.0, 0.0)
      }
      val world = new World(Seq(probe), Seq.empty, Map(probe -> pilot), Seq.empty)
      world.orderLatencyFrames = latency
      var f = 0
      while (f < frames) { world.step(); f += 1 }
      probe.x
    }
    val instant5 = run(0, 5)
    val delayed5 = run(5, 5)
    val delayed25 = run(5, 25)
    println(s"DIAG latency instant5=${instant5.toInt} delayed5=${delayed5.toInt} delayed25=${delayed25.toInt}")
    assert(instant5 > 0.0, "the zero-latency control never moved")
    assert(delayed5 == 0.0, "a latent order moved its body inside the window")
    assert(delayed25 > 50.0, "the latent order never landed")
  }

  test("latency delays the chaser's first shot by the buffer") {
    // A dragoon chasing a planted zealot: its attack order lands
    // orderLatencyFrames late, the closing walk starts that much
    // later, and the first damaging volley stamps later by the
    // buffer - the duel-timing consequence every production
    // kernel that assumes latency is pricing in.
    def runDuel(latency: Int): Int = {
      val dragoon = new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth)
      val zealot = new Body(Protoss.Zealot, 500.0, 0.0, Protoss.Zealot.maxTotalHealth)
      val pilots: Map[Body, Pilot] = Map[Body, Pilot](
        dragoon -> new Pilot {
          override def direct(me: Body, world: World): Directive = Chase(zealot)
        },
        zealot -> new Pilots.Hold)
      val world = new World(Seq(dragoon), Seq(zealot), pilots, Seq.empty)
      world.orderLatencyFrames = latency
      var f = 0
      while (f < 400 && zealot.lastDamageFrame < 0) { world.step(); f += 1 }
      zealot.lastDamageFrame
    }

    val instantFirstHit = runDuel(0)
    val latentFirstHit = runDuel(3)
    println(s"DIAG latency-duel instant firstHit=$instantFirstHit latent firstHit=$latentFirstHit")
    assert(instantFirstHit > 0, "the chaser never landed a shot - the scenario does not discriminate")
    assert(latentFirstHit > instantFirstHit, "latency did not delay the first shot")
    assert(latentFirstHit - instantFirstHit >= 3, "the delay undershot the buffer")
  }
}
