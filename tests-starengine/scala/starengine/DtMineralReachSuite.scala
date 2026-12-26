package starengine

import Micro.Actions.Protoss.BeDarkTemplar
import ProxyBwapi.UnitClasses.UnitClasses
import ProxyBwapi.Races.Protoss
import bwapi.UnitType
import org.scalatest.funsuite.AnyFunSuite

/**
 * DT swing reach across a mineral tile (review fix 2026-12-26,
 * BetaStar trace: a blade swung at a worker separated by one
 * mineral tile for ~1400 frames and never connected). BW melee
 * connects on CENTER distance against radii + reach; the old
 * edge-range read claimed the swing through the mineral forever.
 * Pilots mirror the shipped shapes: treated gates the swing on
 * BeDarkTemplar.meleeReachable and routes around the mineral via
 * waypoint (Combat owns the chase); the control swings whenever
 * edge-range says in-range - in engine terms it stands at the
 * mineral edge holding (World guns need center reach too, so
 * the whiff is modeled faithfully: no damage lands).
 */
class DtMineralReachSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.DT.name + StarEngineTags.Raid.name) }

  private val waypoint = (450.0, 160.0)

  private class ReachPilot(probe: => Body, treated: Boolean) extends Pilot {
    private var routed = false
    override def direct(me: Body, world: World): Directive = {
      val centerDist = me.dist(probe)
      val reachable = BeDarkTemplar.meleeReachable(
        centerDistPx = centerDist,
        rangePx = me.rangeAgainst(probe),
        ownDimMax = me.kind.dimensionMax,
        targetDimMax = probe.kind.dimensionMax)
      val edgeInRange = centerDist - me.kind.dimensionMax - probe.kind.dimensionMax <= me.rangeAgainst(probe)
      if (treated) {
        if (reachable) Chase(probe)
        else if (!routed) {
          if (math.hypot(me.x - waypoint._1, me.y - waypoint._2) < 32.0) routed = true
          MoveTo(waypoint._1, waypoint._2)
        } else Chase(probe)
      } else {
        // Pre-fix shape: swing whenever edge-range holds, from wherever it lands.
        if (edgeInRange) Hold
        else Chase(probe)
      }
    }
  }

  private def run(treated: Boolean): (Body, Body) = {
    val dt = new Body(Protoss.DarkTemplar, 300.0, 0.0, Protoss.DarkTemplar.maxTotalHealth)
    dt.cloaked = true
    val mineral = new Body(UnitClasses.get(UnitType.Resource_Mineral_Field), 450.0, 0.0, 1500.0)
    mineral.passive = true
    val probe = new Body(Protoss.Probe, 520.0, 0.0, Protoss.Probe.maxTotalHealth)
    probe.passive = true
    def pilot = new ReachPilot(probe, treated)
    val world = new World(Seq(dt), Seq(mineral, probe),
      Map(dt -> pilot, mineral -> new Pilots.Hold, probe -> new Pilots.Hold), Seq.empty)
    var i = 0
    while (i < 1500 && probe.alive) { world.step(); i += 1 }
    (dt, probe)
  }

  test("a blade routes around the mineral instead of swinging through it") {
    val (treatedDt, treatedProbe) = run(treated = true)
    val (controlDt, controlProbe) = run(treated = false)
    println(s"DIAG treated dt=${treatedDt.x.toInt},${treatedDt.y.toInt} probeHp=${treatedProbe.hp.toInt}; " +
      s"control dt=${controlDt.x.toInt},${controlDt.y.toInt} probeHp=${controlProbe.hp.toInt}")
    assert(!treatedProbe.alive, "reachable-gated blade never routed around and killed the worker")
    assert(controlProbe.hp == Protoss.Probe.maxTotalHealth, "edge-range control connected through the mineral anyway - the scenario does not discriminate")
  }
}
