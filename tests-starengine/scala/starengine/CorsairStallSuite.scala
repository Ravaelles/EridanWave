package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Protoss.Corsair.BeCorsair
import Micro.Actions.Protoss.Corsair.BeCorsair.{nextStillFrames, stallLegApplies}
import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Corsair post-kill idle (owner order 2026-12-24, live incident):
 * corsairs killed their overlord, then sat through
 * Engage/Approach flicker with no movement (trace f10221-10264,
 * chain leaf BeFlier) - nothing hunted, nothing in range, the
 * 7-second relocate gate not yet open and generic flight with no
 * destination to dress on. The pilot mirrors the shipped BeCorsair
 * order stripped to the stall: dance/flee have no actors here, so
 * the contest is the anti-stall watchdog (shipped kernels
 * nextStillFrames/stallLegApplies) flying the hull to its picked
 * enemy base vs the pre-fix shape (hold in place, the flicker).
 */
class CorsairStallSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Corsair.name + StarEngineTags.Hunt.name) }

  private val enemyBase = Pixel(600, 800)

  private class StallPilot(id: Int, watchdogEnabled: Boolean) extends Pilot {
    private var lastX: Double = Double.NaN
    private var lastY: Double = Double.NaN
    private var stillFrames: Int = 0
    var stallFires: Int = 0

    override def direct(me: Body, world: World): Directive = {
      val moved = !lastX.isNaN && (me.x != lastX || me.y != lastY)
      stillFrames = nextStillFrames(stillFrames, moved)
      lastX = me.x
      lastY = me.y

      if (watchdogEnabled && stallLegApplies(
        stillFrames = stillFrames,
        hasHuntTarget = false,
        targetsInRangeEmpty = true,
        chilled = false,
        terminusEnemyWard = true)) {
        stallFires += 1
        BeCorsair.relocateDest(id, Seq(enemyBase)).foreach(dest => return MoveTo(dest.x.toDouble, dest.y.toDouble))
      }

      Hold
    }
  }

  private def run(watchdogEnabled: Boolean): (Body, Int) = {
    val corsair = new Body(Protoss.Corsair, 0.0, 0.0, Protoss.Corsair.maxTotalHealth)
    val pilot = new StallPilot(id = 1, watchdogEnabled)
    val world = new World(Seq(corsair), Seq.empty, Map(corsair -> pilot), Seq.empty)
    while (world.frame < 900) world.step()
    (corsair, pilot.stallFires)
  }

  test("a stalled corsair breaks for the picked enemy base within two still frames") {
    val (treated, fires) = run(watchdogEnabled = true)
    val (control, controlFires) = run(watchdogEnabled = false)
    val treatedDist = math.hypot(treated.x - enemyBase.x, treated.y - enemyBase.y)
    println(s"DIAG treatment fires=$fires dist=${treatedDist.toInt}px control fires=$controlFires x=${control.x.toInt}")
    assert(treatedDist < 64.0, "the watchdog never flew the stalled corsair to its enemy base")
    assert(fires >= 1, "the stall watchdog never fired")
    assert(control.x == 0.0 && controlFires == 0, "the pre-fix shape moved anyway - the scenario does not discriminate")
  }
}
