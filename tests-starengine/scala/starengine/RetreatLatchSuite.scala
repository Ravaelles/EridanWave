package starengine

import Micro.Actions.Combat.Decisionmaking.FightOrFlee
import ProxyBwapi.Races.{Protoss, Terran}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Retreat jitter (owner order 2026-12-24, MadMixT trace f5652-5680):
 * early zealots flipped Fight/Retreat every 2-8 frames against a
 * few marines at the range edge - never escaping, never closing,
 * eating free damage in place.
 *
 * The pilot mirrors Combat technique selection stripped to the
 * duel: judgment says flee while a marine can hit the hull from
 * inside its range, fight otherwise - the raw verdict flips at
 * the edge every crossing. Treatment latches the retreat through
 * the shipped retreatLatched kernel (50-frame floor while threats
 * remain); the control is the pre-fix shape (verdict applied raw).
 * Point bodies cannot show the damage taken mid-jitter; the
 * pinned defect is the retreat cadence itself.
 */
class RetreatLatchSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Zealot.name + StarEngineTags.Retreat.name) }

  private class LatchPilot(lathed: Boolean) extends Pilot {
    private var fleeStartFrame: Int = Int.MinValue
    private var fleeStretch: Int = 0
    val stretches: scala.collection.mutable.ArrayBuffer[Int] = scala.collection.mutable.ArrayBuffer.empty

    override def direct(me: Body, world: World): Directive = {
      val marine = world.foes.minBy(me.dist)
      val inMarineRange = me.dist(marine) <= marine.rangeAgainst(me)
      var flee = inMarineRange
      if (flee) {
        if (fleeStartFrame == Int.MinValue) fleeStartFrame = world.frame
      } else {
        val latched = lathed && fleeStartFrame != Int.MinValue &&
          FightOrFlee.retreatLatched(framesSinceFleeStart = world.frame - fleeStartFrame, threatsRemain = true, committed = false)
        if (latched) flee = true
        else fleeStartFrame = Int.MinValue
      }
      if (flee) {
        fleeStretch += 1
        val dx = me.x - marine.x
        val dy = me.y - marine.y
        val d = math.max(1.0, math.sqrt(dx * dx + dy * dy))
        MoveTo(me.x + dx / d * 320.0, me.y + dy / d * 320.0)
      } else {
        if (fleeStretch > 0) stretches += fleeStretch
        fleeStretch = 0
        Chase(marine)
      }
    }
  }

  private def run(lathed: Boolean): (Body, Seq[Int]) = {
    val marine = new Body(Terran.Marine, 320.0, 0.0, Terran.Marine.maxTotalHealth)
    marine.passive = true
    // 112px from the marine: just inside its 128px ground range, at the edge where judgment flips.
    val zealot = new Body(Protoss.Zealot, 320.0 - 112.0, 0.0, Protoss.Zealot.maxTotalHealth)
    val pilot = new LatchPilot(lathed)
    val world = new World(Seq(zealot), Seq(marine), Map(zealot -> pilot, marine -> new Pilots.Hold), Seq.empty)
    while (world.frame < 2000 && zealot.alive) world.step()
    (zealot, pilot.stretches.toSeq)
  }

  test("a retreat lasts at least fifty frames: no jitter at the enemy range edge") {
    val (_, treated) = run(lathed = true)
    val (_, control) = run(lathed = false)
    println(s"DIAG treatment stretches=${treated.take(6)} control stretches=${control.take(6)}")
    assert(treated.nonEmpty && treated.forall(_ >= 50), s"latched retreats ended early: ${treated.take(6)}")
    assert(control.exists(_ < 50), "the unlatched control never jittered - the scenario does not discriminate")
  }
}
