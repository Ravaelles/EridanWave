package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Protoss.Corsair.BeCorsair
import Micro.Actions.Protoss.Corsair.BeCorsair.{forcedRelocateApplies, forcedRelocatePick, nextStillFrames}
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Corsair post-kill idle (owner order 2026-12-24, live incident):
 * corsairs killed their overlord, then sat through
 * Engage/Approach flicker with no movement (trace f10221-10264,
 * chain leaf BeFlier) - nothing hunted, nothing in range, the
 * 7-second relocate gate not yet open and generic flight dressed
 * on the monitor slot forever. The pilot mirrors the shipped
 * BeCorsair order stripped to the stall: flee/dance have no actors
 * here, so the contest is the forced-relocate watchdog (shipped kernels
 * nextStillFrames/forcedRelocateApplies/forcedRelocatePick) executing the
 * FULL hunt behavior at idle - fly the picked prey when the sky
 * has prey, search toward the picked enemy base only when it does
 * not - vs the pre-fix shape (hold in place, the flicker).
 */
class CorsairStallSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Corsair.name + StarEngineTags.Hunt.name) }

  private val enemyBase = Pixel(600, 800)
  private val preyPixel = Pixel(300, 300)

  private class StallPilot(id: Int, preyKnown: Boolean, watchdogEnabled: Boolean) extends Pilot {
    private var lastX: Double = Double.NaN
    private var lastY: Double = Double.NaN
    private var stillFrames: Int = 0
    var stallFires: Int = 0

    override def direct(me: Body, world: World): Directive = {
      val moved = !lastX.isNaN && (me.x != lastX || me.y != lastY)
      stillFrames = nextStillFrames(stillFrames, moved)
      lastX = me.x
      lastY = me.y

      if (watchdogEnabled && forcedRelocateApplies(
        stillFrames = stillFrames,
        dancingNow = false)) {
        stallFires += 1
        // Forced pick (owner order 2026-12-30): a far base by
        // rotation, never the ground already sat on - prey is
        // the hunt legs' business, not the stall watchdog's.
        val baseDist = math.hypot(me.x - enemyBase.x, me.y - enemyBase.y) / 32.0
        forcedRelocatePick(Seq((enemyBase, baseDist)), preferredIndex = 0)
          .foreach(d => return MoveTo(d.x.toDouble, d.y.toDouble))
      }

      Hold
    }
  }

  private def run(preyKnown: Boolean, watchdogEnabled: Boolean): (Body, Int) = {
    val corsair = new Body(Protoss.Corsair, 0.0, 0.0, Protoss.Corsair.maxTotalHealth)
    val pilot = new StallPilot(id = 1, preyKnown, watchdogEnabled)
    val world = new World(Seq(corsair), Seq.empty, Map(corsair -> pilot), Seq.empty)
    while (world.frame < 900) world.step()
    (corsair, pilot.stallFires)
  }

  private def distTo(b: Body, p: Pixel): Double = math.hypot(b.x - p.x, b.y - p.y)

  test("a stalled corsair flies at least ten tiles instead of idling") {
    val (treated, fires) = run(preyKnown = true, watchdogEnabled = true)
    val (control, controlFires) = run(preyKnown = true, watchdogEnabled = false)
    println(s"DIAG hunt treatment fires=$fires baseDist=${distTo(treated, enemyBase).toInt}px control fires=$controlFires x=${control.x.toInt}")
    assert(distTo(treated, enemyBase) < 64.0, "the watchdog never flew the stalled corsair at least ten tiles away")
    assert(fires >= 1, "the stall watchdog never fired")
    assert(control.x == 0.0 && controlFires == 0, "the pre-fix shape hunted anyway - the scenario does not discriminate")
  }

  test("with an empty sky the stalled corsair searches toward its picked enemy base") {
    val (treated, _) = run(preyKnown = false, watchdogEnabled = true)
    println(s"DIAG search treatment baseDist=${distTo(treated, enemyBase).toInt}px preyDist=${distTo(treated, preyPixel).toInt}px")
    assert(distTo(treated, enemyBase) < 64.0, "the watchdog never sent the stalled corsair searching to an enemy base")
  }
}
