package starengine

import Micro.Actions.Combat.Decisioning.Formation.CrescentLine
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Single-rank crescent (owner order, 15Drag_v_16Drag): the line dresses
 * shoulder-to-shoulder on one arc at ten to fifteen tiles from the
 * nearest enemy - never a scattered blob, never two ranks with a
 * donated vanguard. Slots come from the shipped kernel (one shared
 * anchor for the pack, even arc steps); bodies walk their slot in
 * tangent order so the line never crosses itself. Assertions pin the
 * shape, never the score: every hull near its slot, neighbor gaps
 * alike, one rank only.
 */
class CrescentLineSuite extends AnyFunSuite with StarEngineSuite {

  private class LinePilot extends Pilot {
    var goes = 0
    var plants = 0
    private var frame = 0

    override def direct(me: Body, world: World): Directive = {
      frame = world.frame
      val live = world.foes.filter(_.alive)
      if (live.isEmpty) return Hold

      val mates = world.ours.filter(o => o.alive && o.kind == Protoss.Dragoon)
      // One shared anchor (production vintage): the nearest enemy to
      // the pack centroid, never per-hull - per-hull anchors dress
      // five crescents instead of one line.
      val cx = mates.map(_.x).sum / mates.size
      val cy = mates.map(_.y).sum / mates.size
      val anchor = live.minBy(f => math.hypot(f.x - cx, f.y - cy))
      val slots = CrescentLine.slots(
        anchor = (anchor.x, anchor.y),
        facing = (cx, cy),
        count = mates.size,
        radiusTiles = CrescentLine.radiusTiles,
        spacingTiles = CrescentLine.spacingTiles)
      // Tangent order (no crossing): sort hulls and slots along the
      // arc tangent and pair them in order.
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

  test("five hulls form one even rank on the crescent") {
    val foes = (0 until 4).map(i => new Body(Protoss.Dragoon, 560.0 + i * 40.0, 100.0, Protoss.Dragoon.maxTotalHealth))
    foes.foreach(_.passive = true)
    // Scattered blob: two ahead, three behind, split wide.
    val ours = Seq(
      new Body(Protoss.Dragoon, 540.0, 250.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 620.0, 260.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 520.0, 600.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 600.0, 630.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 660.0, 610.0, Protoss.Dragoon.maxTotalHealth))
    val pilot = new LinePilot
    val pilots: Map[Body, Pilot] = ours.map(_ -> (pilot: Pilot)).toMap ++ foes.map(_ -> (new Pilots.Hold: Pilot)).toMap
    val world = new World(ours, foes, pilots, Seq.empty)
    world.run(150)
    val live = foes.filter(_.alive)
    require(live.nonEmpty, "foes wiped, nothing to dress around")
    val cx = ours.filter(_.alive).map(_.x).sum / ours.count(_.alive)
    val cy = ours.filter(_.alive).map(_.y).sum / ours.count(_.alive)
    val anchor = live.minBy(f => math.hypot(f.x - cx, f.y - cy))
    val slots = CrescentLine.slots(
      anchor = (anchor.x, anchor.y),
      facing = (cx, cy),
      count = ours.count(_.alive),
      radiusTiles = CrescentLine.radiusTiles,
      spacingTiles = CrescentLine.spacingTiles)
    println(s"DIAG goes=${pilot.goes} plants=${pilot.plants}")
    // Every hull near a slot (one line, no stragglers).
    val siting = ours.filter(_.alive).map(o =>
      slots.map(s => math.hypot(o.x - s._1, o.y - s._2) / 32.0).min)
    assert(siting.forall(_ <= 1.5), s"hulls off their slots: ${siting.map(_.toInt).mkString(",")}")
    // Neighbor gaps alike (shoulder-to-shoulder, even step).
    val tx = -(cy - anchor.y)
    val ty = cx - anchor.x
    val along = ours.filter(_.alive).sortBy(o => o.x * tx + o.y * ty)
    val gaps = along.sliding(2).map { case Seq(a, b) => math.hypot(a.x - b.x, a.y - b.y) / 32.0 }.toSeq
    assert(gaps.max - gaps.min <= 1.0, s"gaps uneven: ${gaps.map(g => f"$g%.1f").mkString(",")}")
    // One rank only (no second row behind the line).
    val radial = ours.filter(_.alive).map(o => math.hypot(o.x - anchor.x, o.y - anchor.y) / 32.0)
    assert(radial.max - radial.min <= 1.5, s"two ranks, not one: ${radial.map(g => f"$g%.1f").mkString(",")}")
    // The rank sits on the ordered band (ten to fifteen tiles out).
    assert(radial.forall(r => r >= CrescentLine.innerTiles && r <= CrescentLine.outerTiles),
      s"rank off the band: ${radial.map(g => f"$g%.1f").mkString(",")}")
  }
}
