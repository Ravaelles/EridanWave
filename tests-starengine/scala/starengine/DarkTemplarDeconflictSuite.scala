package starengine

import Micro.Actions.Protoss.BeDarkTemplar
import ProxyBwapi.Races.{Protoss, Terran}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Dark Templar target deconfliction (BetaStar trace 2026-12-23:
 * two DTs chain identical decisions frame-for-frame and stand
 * stacked for ~1400 frames doing nothing). The engine's point
 * bodies cannot model BWAPI body-blocking, so the wedge itself
 * is not reproduced - what is pinned is the decision shape that
 * caused the lockstep: both hulls picking the same weakest
 * worker. Treatment pilots pick through the shipped
 * pickByHealthSkippingMateTargets kernel (a mate-claimed worker
 * loses to a free one) and must never hold the same pick while
 * both workers live; control pilots pick weakest-first like the
 * pre-fix legs and pile onto one worker for many frames.
 */
class DarkTemplarDeconflictSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.DT.name + StarEngineTags.Worker.name) }

  /** Shared pick registry: counts decisions where a pilot's pick
    * equals the sibling pilot's current pick while both workers live. */
  private class Tracker(workers: Seq[Body]) {
    val claimedBy = scala.collection.mutable.Map.empty[Body, Pilot]
    val currentPick = scala.collection.mutable.Map.empty[Pilot, Body]
    var overlapDecisions = 0

    def record(pilot: Pilot, pick: Body): Unit = {
      if (workers.forall(_.alive) && currentPick.exists { case (p, b) => p != pilot && b == pick }) overlapDecisions += 1
      currentPick(pilot) = pick
      claimedBy(pick) = pilot
    }

    def mateClaimed(pilot: Pilot, target: Body): Boolean =
      claimedBy.get(target).exists(_ != pilot)
  }

  private class DtPilot(tracker: Tracker, deconflict: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val inRange = world.foes.view.filter(f => f.alive && f.kind.isWorker && me.dist(f) <= me.rangeAgainst(f)).toSeq
      val pick =
        if (deconflict) BeDarkTemplar.pickByHealthSkippingMateTargets(inRange, (w: Body) => tracker.mateClaimed(this, w), (w: Body) => w.hp.toInt)
        else inRange.reduceOption((a, b) => if (a.hp <= b.hp) a else b)
      pick match {
        case Some(target) =>
          tracker.record(this, target)
          Chase(target)
        case None =>
          // approach mirror: close on the nearest worker first
          world.foes.view.filter(f => f.alive && f.kind.isWorker).reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b) match {
            case Some(target) => Chase(target)
            case None         => Hold
          }
      }
    }
  }

  private def run(deconflict: Boolean): (Int, Int) = {
    val dt1 = new Body(Protoss.DarkTemplar, 0.0, 0.0, Protoss.DarkTemplar.maxTotalHealth)
    val dt2 = new Body(Protoss.DarkTemplar, 0.0, 8.0, Protoss.DarkTemplar.maxTotalHealth)
    dt1.cloaked = true
    dt2.cloaked = true
    val weak = new Body(Terran.SCV, 12.0, 0.0, 120.0)
    weak.passive = true
    val strong = new Body(Terran.SCV, 12.0, 8.0, 200.0)
    strong.passive = true
    val tracker = new Tracker(Seq(weak, strong))
    val world = new World(Seq(dt1, dt2), Seq(weak, strong),
      Map(dt1 -> new DtPilot(tracker, deconflict), dt2 -> new DtPilot(tracker, deconflict),
        weak -> new Pilots.Hold, strong -> new Pilots.Hold), Seq.empty)
    while (world.frame < 900 && (weak.alive || strong.alive)) world.step()
    val bothDeadAt = if (! weak.alive && ! strong.alive) world.frame else -1
    (bothDeadAt, tracker.overlapDecisions)
  }

  test("deconflicted DTs never hold the same pick; shared-target DTs pile onto one worker") {
    val (treatedDeadAt, treatedOverlap) = run(deconflict = true)
    val (controlDeadAt, controlOverlap) = run(deconflict = false)
    println(s"DIAG treated bothDeadAt=$treatedDeadAt overlapDecisions=$treatedOverlap")
    println(s"DIAG control bothDeadAt=$controlDeadAt overlapDecisions=$controlOverlap")
    assert(treatedDeadAt > 0, "deconflicted DTs never finished both workers")
    assert(controlDeadAt > 0, "control DTs never finished both workers - the scenario does not discriminate")
    assert(treatedOverlap == 0, "deconflicted DTs still held the same pick while both workers lived")
    assert(controlOverlap >= 10, "shared-target control never overlapped - the scenario does not discriminate")
  }
}
