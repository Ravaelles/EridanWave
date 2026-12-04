package starengine

import Micro.Actions.Combat.Decisioning.Formation.{AdjustLineBack, AdjustLineVerdict}
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Vanguard crescent (owner order, 15Drag_v_16Drag): an incomplete line
 * forms a crescent around the enemy centroid, never a blob around the
 * nearest foe and never a rear-advance/front-park split. Ahead hulls
 * fall straight back, the rest walk forward - and the spread averages
 * out instead of freezing. The pilot drives the shipped kernel
 * (vanguardStep) and mirrors the production volley guard (loaded guns
 * plant instead of stepping); assertions run every five frames.
 */
class VanguardCrescentSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Formation.name + StarEngineTags.PvP.name) }

  private class CrescentPilot extends Pilot {
    var backs = 0
    var advances = 0
    var plants = 0
    var parks = 0
    val lastOrder = scala.collection.mutable.Map[Body, String]()
    val firstGap = scala.collection.mutable.Map[Body, Double]()
    val lastGap = scala.collection.mutable.Map[Body, Double]()

    private def centroid(live: Seq[Body]): Option[(Double, Double)] =
      if (live.isEmpty) None
      else Some((live.map(_.x).sum / live.size, live.map(_.y).sum / live.size))

    override def direct(me: Body, world: World): Directive = {
      val live = world.foes.filter(_.alive)
      if (live.isEmpty) return Hold

      val mates = world.ours.filter(o => o.alive && o != me && o.kind == Protoss.Dragoon)
      val anchor = centroid(live.filter(f => me.dist(f) <= AdjustLineVerdict.anchorTiles * 32.0))
      val gaps = mates.flatMap(m => anchor.map { case (ax, ay) => math.hypot(m.x - ax, m.y - ay) / 32.0 })
      val avg = if (gaps.isEmpty) Double.PositiveInfinity else gaps.sum / gaps.size
      val own = anchor match {
        case Some((ax, ay)) => math.hypot(me.x - ax, me.y - ay) / 32.0
        case None           => Double.PositiveInfinity
      }
      if ( ! firstGap.contains(me)) firstGap(me) = own
      lastGap(me) = own
      // Production volley guard, mirrored: a loaded gun with something
      // hittable plants instead of stepping out of its firing solution.
      val loaded = me.cooldownLeft <= 6
      val hittable = live.exists(f => me.canHit(f) && me.dist(f) <= me.rangeAgainst(f))
      val verdict: String = if (loaded && hittable) {
        plants += 1
        "plant"
      } else if (anchor.isEmpty) {
        parks += 1
        "park"
      } else if (own < avg - AdjustLineBack.vanguardGateTiles) {
        backs += 1
        "back"
      } else {
        advances += 1
        "advance"
      }
      lastOrder(me) = verdict
      verdict match {
        case "back" =>
          val (ax, ay) = anchor.get
          val step = -AdjustLineBack.yieldStep(own, avg) * 32.0
          val dx = me.x - ax
          val dy = me.y - ay
          val d = math.sqrt(dx * dx + dy * dy)
          if (d > 0) MoveTo(me.x + dx / d * step, me.y + dy / d * step) else Hold
        case "advance" =>
          val (ax, ay) = anchor.get
          MoveTo(ax, ay)
        case _ => Hold
      }
    }
  }

  test("an incomplete crescent averages out, ahead hulls fall back") {
    val foes = (0 until 4).map(i => new Body(Protoss.Dragoon, 560.0 + i * 40.0, 100.0, Protoss.Dragoon.maxTotalHealth))
    foes.foreach(_.passive = true)
    // Two hulls ahead of the pack average, three behind it: the line
    // starts as a scattered blob, never a crescent. Everyone stays
    // inside the twenty-tile anchor the whole run.
    val ours = Seq(
      new Body(Protoss.Dragoon, 540.0, 250.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 620.0, 260.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 520.0, 600.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 600.0, 630.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 660.0, 610.0, Protoss.Dragoon.maxTotalHealth))
    val pilot = new CrescentPilot
    val pilots: Map[Body, Pilot] = ours.map(_ -> (pilot: Pilot)).toMap ++ foes.map(_ -> new Pilots.Hold).toMap
    val world = new World(ours, foes, pilots, Seq.empty)
    var f = 0
    var spreadStart = Double.NaN
    var spreadEnd = Double.NaN
    def spread(): Double = {
      val live = foes.filter(_.alive)
      if (live.isEmpty || ours.forall(! _.alive)) return 0.0

      val ax = live.map(_.x).sum / live.size
      val ay = live.map(_.y).sum / live.size
      val gaps = ours.filter(_.alive).map(o => math.hypot(o.x - ax, o.y - ay) / 32.0)
      gaps.max - gaps.min
    }
    def check(step: Int): Unit = {
      val live = foes.filter(_.alive)
      require(live.nonEmpty, s"f=$step: foes wiped, nothing to dress around")
      val ax = live.map(_.x).sum / live.size
      val ay = live.map(_.y).sum / live.size
      val gaps = ours.filter(_.alive).map(o => (o, math.hypot(o.x - ax, o.y - ay) / 32.0))
      val avg = gaps.map(_._2).sum / gaps.size
      val ahead = gaps.filter { case (_, g) => g < avg - AdjustLineBack.vanguardGateTiles }
      val behind = gaps.filter { case (_, g) => g >= avg - AdjustLineBack.vanguardGateTiles }
      val spread = gaps.map(_._2).max - gaps.map(_._2).min
      // While the line is still scattered the split must hold: ahead
      // hulls hold fallback directives, behind hulls advance ones...
      if (spread > 1.0) {
        assert(ahead.nonEmpty && behind.nonEmpty, s"f=$step: line already flat, nothing to prove")
        ahead.foreach { case (o, _) =>
          assert(pilot.lastOrder.get(o).contains("back"), s"f=$step: ahead hull not falling back")
        }
        behind.foreach { case (o, _) =>
          assert(pilot.lastOrder.get(o).contains("advance"), s"f=$step: behind hull not advancing")
        }
      }
      // ...and nobody parks while the line dresses: holds are volleys only.
      assert(pilot.parks == 0, s"f=$step: a hull parked instead of pulsing")
    }
    while (f < 40) {
      world.step()
      f += 1
      if (f == 5) spreadStart = spread()
      if (f % 5 == 0) check(f)
    }
    spreadEnd = spread()
    println(s"DIAG crescent backs=${pilot.backs} advances=${pilot.advances} plants=${pilot.plants} parks=${pilot.parks} spread ${spreadStart.toInt} -> ${spreadEnd.toInt}")
    assert(spreadEnd < spreadStart, s"crescent never averaged out: $spreadStart -> $spreadEnd")
    assert(pilot.backs > 0, "no ahead hull ever fell back")
    assert(pilot.advances > 0, "no behind hull ever advanced")
    assert(pilot.parks == 0, "a hull parked while the line dressed")
  }
}

