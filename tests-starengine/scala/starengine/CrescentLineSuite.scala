package starengine

import Micro.Actions.Combat.Decisioning.Formation.CrescentLine
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Single-rank crescent (owner order, 15Drag_v_16Drag): the line dresses
 * shoulder-to-shoulder on one arc and walks it down at the enemy -
 * never a scattered blob, never two ranks with a donated vanguard,
 * never a pose at twelve and a half while the enemy waits (Zeal_v_Lings
 * parked a formed line 4800 frames). Slots come from the shipped kernel
 * (one shared anchor for the pack, even arc steps, a closing radius);
 * bodies walk their slot in tangent order so the line never crosses
 * itself. Assertions pin the shape and the march, never the score.
 */
class CrescentLineSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Formation.name + StarEngineTags.PvP.name) }

  private class LinePilot extends Pilot {
    var goes = 0
    var plants = 0
    private var frame = 0

    private def shape(world: World): Option[(Body, Seq[(Double, Double)], Double, Double)] = {
      val live = world.foes.filter(_.alive)
      if (live.isEmpty) return None

      val mates = world.ours.filter(o => o.alive && o.kind == Protoss.Dragoon)
      if (mates.isEmpty) return None
      // One shared anchor (production vintage): the nearest enemy to
      // the pack centroid, never per-hull - per-hull anchors dress
      // five crescents instead of one line.
      val cx = mates.map(_.x).sum / mates.size
      val cy = mates.map(_.y).sum / mates.size
      val anchor = live.minBy(f => math.hypot(f.x - cx, f.y - cy))
      // Closing rank (production vintage): the arc radius walks down
      // at the enemy while out of contact - slots are a direction.
      val gaps = mates.map(m => math.hypot(m.x - anchor.x, m.y - anchor.y) / 32.0)
      val radius = CrescentLine.closingRadius(gaps.sum / gaps.size)
      val slots = CrescentLine.slots(
        anchor = (anchor.x, anchor.y),
        facing = (cx, cy),
        count = mates.size,
        radiusTiles = radius,
        spacingTiles = CrescentLine.spacingTiles)
      // Tangent order (no crossing): sort hulls and slots along the
      // arc tangent and pair them in order.
      val tx = -(cy - anchor.y)
      val ty = cx - anchor.x
      val order = mates.sortBy(o => o.x * tx + o.y * ty)
      Some((anchor, slots, cx, cy))
    }

    override def direct(me: Body, world: World): Directive = {
      frame = world.frame
      shape(world) match {
        case None => Hold
        case Some((anchor, slots, cx, cy)) =>
          val mates = world.ours.filter(o => o.alive && o.kind == Protoss.Dragoon)
          val tx = -(cy - anchor.y)
          val ty = cx - anchor.x
          val order = mates.sortBy(o => o.x * tx + o.y * ty)
          val mySlot = slots(order.indexOf(me))
          val distPx = math.hypot(me.x - mySlot._1, me.y - mySlot._2)
          if (distPx <= 16.0) {
            plants += 1

            Hold
          } else {
            goes += 1
            MoveTo(mySlot._1, mySlot._2)
          }
      }
    }
  }

  test("the rank closes on the enemy holding one even line") {
    val foeHp = Protoss.Dragoon.maxTotalHealth * 1000
    val foes = (0 until 4).map(i => new Body(Protoss.Dragoon, 560.0 + i * 40.0, 100.0, foeHp))
    foes.foreach(_.passive = true)
    // Scattered blob far out: two ahead, three behind, split wide.
    val ours = Seq(
      new Body(Protoss.Dragoon, 540.0, 700.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 620.0, 710.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 520.0, 850.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 600.0, 880.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 660.0, 860.0, Protoss.Dragoon.maxTotalHealth))
    val pilot = new LinePilot
    val pilots: Map[Body, Pilot] = ours.map(_ -> (pilot: Pilot)).toMap ++ foes.map(_ -> (new Pilots.Hold: Pilot)).toMap
    val world = new World(ours, foes, pilots, Seq.empty)
    def gap(): Double = {
      val live = foes.filter(_.alive)
      val ax = live.map(_.x).sum / live.size
      val ay = live.map(_.y).sum / live.size
      val alive = ours.filter(_.alive)
      alive.map(o => math.hypot(o.x - ax, o.y - ay) / 32.0).sum / alive.size
    }
    def radialSpread(): Double = {
      val live = foes.filter(_.alive)
      val ax = live.map(_.x).sum / live.size
      val ay = live.map(_.y).sum / live.size
      val radial = ours.filter(_.alive).map(o => math.hypot(o.x - ax, o.y - ay) / 32.0)
      radial.max - radial.min
    }
    val startGap = gap()
    var f = 0
    while (f < 250) {
      world.step()
      f += 1
      // The rank holds while it marches: concentric every checkpoint
      // past the forming window (the blob needs a hundred frames to join
      // the arc first - forming is the old suite's job, marching is
      // this one's).
      if (f >= 100 && f % 25 == 0) assert(radialSpread() <= 2.5, s"f=$f: rank broke while closing")
    }
    val endGap = gap()
    println(s"DIAG goes=${pilot.goes} plants=${pilot.plants} gap ${startGap.toInt} -> ${endGap.toInt}")
    assert(endGap < startGap - 5.0, s"line never closed: $startGap -> $endGap")
    assert(radialSpread() <= 1.5, "two ranks, not one")
    // Neighbor gaps alike (shoulder-to-shoulder, even step).
    val live = foes.filter(_.alive)
    val ax = live.map(_.x).sum / live.size
    val ay = live.map(_.y).sum / live.size
    val alive = ours.filter(_.alive)
    val cx = alive.map(_.x).sum / alive.size
    val cy = alive.map(_.y).sum / alive.size
    val anchor = live.minBy(foe => math.hypot(foe.x - cx, foe.y - cy))
    val tx = -(cy - anchor.y)
    val ty = cx - anchor.x
    val along = alive.sortBy(o => o.x * tx + o.y * ty)
    val gaps = along.sliding(2).map { case Seq(a, b) => math.hypot(a.x - b.x, a.y - b.y) / 32.0 }.toSeq
    assert(gaps.max - gaps.min <= 1.0, s"gaps uneven: ${gaps.map(g => f"$g%.1f").mkString(",")}")
    // Every hull near a slot (one line, no stragglers).
    val slots = CrescentLine.slots(
      anchor = (anchor.x, anchor.y),
      facing = (cx, cy),
      count = alive.size,
      radiusTiles = CrescentLine.closingRadius(along.map(o => math.hypot(o.x - ax, o.y - ay) / 32.0).sum / alive.size),
      spacingTiles = CrescentLine.spacingTiles)
    val siting = alive.map(o =>
      slots.map(s => math.hypot(o.x - s._1, o.y - s._2) / 32.0).min)
    assert(siting.forall(_ <= 1.5), s"hulls off their slots: ${siting.map(_.toInt).mkString(",")}")
  }
}
