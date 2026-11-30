package starengine

import Micro.Targeting.{FocusFire, SharedFocus}
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.mutable

/**
 * Focus hold, step by step: a dragoon line meets dragoon packs and the
 * pack's committed queue rides through reach churn. The pilot calls the
 * shipped kernels exactly like production does (SharedFocus.orderPack
 * for the queue, first-in-reach assignment per hull, strive toward the
 * head otherwise) and every hull chases through the same queue instead
 * of dueling alone. The tests pin the temporal guarantees no
 * single-frame row can: a committed queue survives max-reach churn,
 * dead picks drop together, and a walk-in free kill waits its turn
 * instead of jumping the grind.
 */
class FocusHoldScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Targeting.name + StarEngineTags.Dragoon.name + StarEngineTags.Zealot.name + StarEngineTags.PvP.name) }

  /** Pack brain (one object for the whole line, like a squad): the shipped kernels decide, legs chase. */
  private class PackBrain(val ours: Seq[Body], foes: Seq[Body]) {

    var committed: Vector[Int] = Vector.empty
    val history = new mutable.ArrayBuffer[Int]()
    val assignedByFrame = new mutable.HashMap[Int, mutable.Set[Int]]()
    private var lastFrame = -1

    private def bids(): Seq[SharedFocus.Bid] =
      foes.zipWithIndex.collect { case (f, i) if f.alive =>
        val reach = ours.count(o => o.alive && o.dist(f) <= o.rangeAgainst(f))
        val damages = ours.filter(_.alive).map(_.damageAgainst(f))
        val avg = if (damages.nonEmpty) damages.sum.toDouble / damages.size else 0.0
        val cost = if (avg <= 0) Int.MaxValue else Math.max(1, Math.ceil(f.hp / avg).toInt)
        SharedFocus.Bid(i, reach, cost)
      }.toSeq

    /** One ordered queue per frame, recorded once no matter how many hulls ask. */
    def queue(world: World): Vector[Int] = {
      val shooters = ours.count(_.alive)
      val liveTargets = foes.count(_.alive)
      if (shooters < FocusFire.minShooters || liveTargets < FocusFire.minTargets) committed = Vector.empty
      else committed = SharedFocus.orderPack(committed, bids(), SharedFocus.packTargets)
      if (world.frame != lastFrame) {
        lastFrame = world.frame
        history += committed.headOption.getOrElse(-1)
      }

      committed
    }
  }

  private class FocusPilot(brain: PackBrain, foes: Seq[Body]) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      // First pack target this hull can hit; the head even when out of
      // reach (strive toward it instead of dueling alone).
      val ordered = brain.queue(world)
      val byId = foes.zipWithIndex.map { case (f, i) => (i, f) }.toMap
      val assigned = ordered.flatMap(byId.get).find(f => f.alive && me.dist(f) <= me.rangeAgainst(f))
        .orElse(ordered.headOption.flatMap(byId.get).filter(_.alive))
      assigned.foreach(a => brain.assignedByFrame.getOrElseUpdate(world.frame, mutable.Set.empty[Int]) += foes.indexOf(a))

      assigned.map(Chase).getOrElse {
        // No quorum yet: the pack marches at one foe together (nearest
        // to the pack centroid), never nearest-per-hull - per-hull
        // chase splits the line before contact and no target ever
        // musters quorum, which is exactly the disease under test.
        val live = world.ours.filter(_.alive)
        val cx = live.map(_.x).sum / live.size
        val cy = live.map(_.y).sum / live.size
        foes.filter(_.alive).sortBy(f => (f.x - cx) * (f.x - cx) + (f.y - cy) * (f.y - cy))
          .headOption.map(Chase).getOrElse(Hold)
      }
    }
  }

  private def segments(picks: Seq[Int]): Int = {
    val live = picks.filter(_ >= 0)
    if (live.isEmpty) 0
    else live.sliding(2).count(w => w(0) != w(1)) + 1
  }

  test("the line holds one pick through closing reach churn") {
    val ours = (0 until 4).map(i => new Body(Protoss.Dragoon, i * 40.0, 900.0, Protoss.Dragoon.maxTotalHealth))
    // Staggered static pack: the line walks in and hulls enter reach on
    // different frames, so the max-reach crown moves while nobody dies.
    val foes = (0 until 3).map(i => new Body(Protoss.Dragoon, i * 40.0, 100.0, Protoss.Dragoon.maxTotalHealth))
    val brain = new PackBrain(ours, foes)
    val world = new World(ours, foes,
      (ours.map(_ -> new FocusPilot(brain, foes)) ++ foes.map(_ -> new Pilots.Hold)).toMap, Seq.empty)
    while (world.frame < 6000 && foes.exists(_.alive) && ours.exists(_.alive)) world.step()
    val kills = 3 - foes.count(_.alive)
    println(s"DIAG churn picks=${brain.history.distinct} segments=${segments(brain.history.toSeq)} kills=$kills")
    assert(kills == 3, s"the focused line must finish a static pack, kills=$kills")
    // Entry plus one switch per kill, no churn beyond the transitions.
    assert(segments(brain.history.toSeq) <= kills + 1, "the pack re-voted past its kills")
  }

  /** Late straggler: walks at the line from far away, arriving mid-grind. */
  private class LateStragglerPilot extends Pilot {
    override def direct(me: Body, world: World): Directive =
      world.ours.filter(_.alive).sortBy(me.dist).headOption.map(Chase).getOrElse(Hold)
  }

  test("the grind never yields its head to a walk-in free kill") {
    // Already in contact: the grind commits on frame zero, so the only
    // storyline is the hold - the straggler walks into the ball mid-chew
    // and the queue must not jump (owner order, no mid-chew jumps: the
    // pack rotated targets and finished nothing). The free kill waits
    // its turn; finishing owns the frame.
    val ours = (0 until 3).map(i => new Body(Protoss.Dragoon, i * 40.0, 200.0, Protoss.Dragoon.maxTotalHealth))
    // Bullet sponges: the grind never ends inside the test window, so the
    // only storyline is the hold while the straggler walks in.
    val grindA = new Body(Protoss.Dragoon, 0.0, 100.0, 3.0 * Protoss.Dragoon.maxTotalHealth)
    val grindB = new Body(Protoss.Dragoon, 80.0, 100.0, 3.0 * Protoss.Dragoon.maxTotalHealth)
    // Five hit points far off to the side: out of reach at first
    // contact, walking into the grind once it is joined.
    val straggler = new Body(Protoss.Zealot, 600.0, 200.0, 5.0)
    val foes = Seq(grindA, grindB, straggler)
    val brain = new PackBrain(ours, foes)
    val world = new World(ours, foes,
      (ours.map(_ -> new FocusPilot(brain, foes)) ++
        Seq(grindA -> new Pilots.Hold, grindB -> new Pilots.Hold, straggler -> new LateStragglerPilot)).toMap, Seq.empty)
    // Per-frame record: queue head plus the quorum that owns it, so the
    // hold is judged only while the queue is live - below quorum the
    // pack has no pack, and the test pins the queue, not the wipe.
    val records = new mutable.ArrayBuffer[(Int, Int)]()
    while (world.frame < 6000 && ours.exists(_.alive) && (grindA.alive || grindB.alive)) {
      world.step()
      records += ((brain.history.lastOption.getOrElse(-2), ours.count(_.alive)))
    }
    val live = records.filter { case (_, shooters) => shooters >= FocusFire.minShooters }.map(_._1)
    println(s"DIAG hold heads=${live.distinct} segments=${segments(live)} stragglerAlive=${straggler.alive} liveFrames=${live.size}")
    assert(live.nonEmpty, "the grind never formed a live queue")
    // The head is the grind in every live frame: the walk-in never
    // reaches the front while the grind lives and the pack holds quorum.
    assert(live.forall(_ == 0), "the queue jumped mid-chew")
    // No churn beyond the transitions: survivors hold order, the
    // newcomer appends behind instead of re-voting the line.
    assert(segments(live) <= 1, "the pack re-voted past its kills")
  }
}
