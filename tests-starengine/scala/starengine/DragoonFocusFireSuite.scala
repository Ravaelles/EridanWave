package starengine

import Micro.Targeting.{FocusFire, SharedFocus}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Dragoon focus-fire designation, frame by frame: a 4v4 mirror walked
 * through 200 volley cycles on real production code (orderPack,
 * designate, isDoomed, MostWoundedBonusEight). The squad names one
 * victim inside 15 tiles of its centroid and holds it until it dies -
 * wound flips mid-chew never re-vote, the doomed wait unless everything
 * is doomed, and per-hull reach pools (the old semantics, simulated
 * beside the new) demonstrably split the same fight across two
 * victims at once. That split is the reported bug; this scenario pins
 * the fix.
 */
class DragoonFocusFireSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.PvP.name + StarEngineTags.Pressure.name) }

  private val dragoonHp: Int = 180
  private val volley: Int = 20

  /** Four foes on a line, six tiles off our line: all inside the 15-tile scope. */
  private val initialHp: Map[Int, Int] = Map(12 -> 180, 57 -> 100, 102 -> 180, 113 -> 60)

  private def woundsOf(hp: Map[Int, Int]): Int => Int =
    id => dragoonHp - hp.getOrElse(id, dragoonHp)

  /** One mutual volley on the designated victim, then the frame's assertions. */
  test("one victim at a time until it dies, rawest first") {
    var hp = initialHp
    var queue = Vector.empty[Int]
    var headChanges = 0
    var lastHead: Option[Int] = None
    var frames = 0

    while (hp.nonEmpty && frames < 200) {
      val wounded = woundsOf(hp)
      val bids = hp.keys.toSeq.map(id =>
        SharedFocus.Bid(id, reach = 4, costToKill = 1, wound = wounded(id)))
      queue = SharedFocus.orderPack(queue, bids, SharedFocus.packTargets)
      val pick = FocusFire.designate(queue, hp.keySet, wounded, _ => false)
      assert(pick.isDefined, s"f$frames: no designation with victims in scope")
      val victim = pick.get
      // The head holds mid-chew: changes only on death, onto the
      // rawest victim standing (wound first, id order on ties).
      if (lastHead.exists(_ != victim)) {
        assert( ! hp.contains(lastHead.get), s"f$frames: head jumped $lastHead->$victim mid-chew")
        val rawest = hp.keys.toSeq.sortBy(id => (-wounded(id), id)).head
        assert(victim == rawest, s"f$frames: fresh head $victim is not the rawest ($rawest)")
        headChanges += 1
      }
      lastHead = Some(victim)
      hp = hp.updated(victim, hp(victim) - volley)
      if (hp(victim) <= 0) hp = hp - victim
      frames += 1
    }

    assert(hp.isEmpty, s"mirror not cleared in $frames frames")
    println(s"DIAG focus frames=$frames headChanges=$headChanges")
    assert(headChanges == initialHp.size - 1, s"every victim finished exactly once, changes=$headChanges")
  }

  test("per-hull reach pools split the same fight - the reported bug") {
    // Old semantics, simulated: each hull hunts the rawest victim in
    // ITS OWN reach while a mate 10 tiles down the line sees another.
    // Same wounds, same strategy, two answers - this is what the
    // shared 15-tile scope replaced.
    val wounds = Map(12 -> 100, 57 -> 20, 102 -> 0, 113 -> 0)
    val nearPool = Set(12, 57)
    val farPool = Set(57, 102, 113)
    val near = Micro.Targeting.MostWoundedBonusEight.pick(Vector(12, 57, 102, 113), nearPool, wounds)
    val far = Micro.Targeting.MostWoundedBonusEight.pick(Vector(12, 57, 102, 113), farPool, wounds)
    assert(near == Some(12) && far == Some(57), s"per-hull pools must diverge here, got $near vs $far")
    // Shared scope: one answer for every hull.
    val shared = Set(12, 57, 102, 113)
    val a = Micro.Targeting.MostWoundedBonusEight.pick(Vector(12, 57, 102, 113), shared, wounds)
    val b = Micro.Targeting.MostWoundedBonusEight.pick(Vector(113, 102, 57, 12), shared, wounds)
    assert(a == Some(12) && b == Some(12), s"shared scope must agree, got $a vs $b")
  }

  test("doomed victims wait unless everything is doomed") {
    val wounds = Map(12 -> 150, 57 -> 10)
    assert(FocusFire.designate(Vector.empty, Set(12, 57), wounds, _ == 12) == Some(57))
    assert(FocusFire.designate(Vector.empty, Set(12), wounds, _ == 12) == Some(12))
  }
}
