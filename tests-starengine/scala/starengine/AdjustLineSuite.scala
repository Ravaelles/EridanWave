package starengine

import Micro.Actions.Combat.Decisioning.Formation.{AdjustLineBack, AdjustLineVerdict}
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * AdjustLine: while the line is still forming, a hull standing ahead of
 * its squad average walks straight back to average-minus-tolerance
 * instead of posing out front alone. Four dragoons start staggered
 * (one ~2.5 tiles ahead of the pack average) against a passive foe;
 * the shipped rule owns every step, the engine only moves bodies.
 * A hold-everything control run proves the scenario is sensitive: with
 * no adjustment the outlier stays ahead, with it the line converges.
 */
class AdjustLineSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Formation.name + StarEngineTags.Dragoon.name) }

  private val tiles = 32.0

  /** Shipped rule: fall back to average-minus-tolerance inside the anchor, else hold. */
  private class AdjustPilot extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val foes = world.foes.filter(_.alive)
      val ours = world.ours.filter(_.alive)
      if (foes.isEmpty || ours.size < 2) return Hold
      val gaps = ours.map(o => (o, foes.map(o.dist).min / tiles)).toMap
      val avg = gaps.values.sum / gaps.size
      val own = gaps.getOrElse(me, avg)
      if ( ! AdjustLineVerdict.inAnchorReach(own)) return Hold
      // Yield gate (was a shouldYield kernel, deleted with the production
      // kernel as dead code): ahead past tolerance yields, the rest holds.
      // Tolerance still reads the shipped knob, so the pilot tracks it.
      if ( ! (avg - own > AdjustLineBack.toleranceTiles)) return Hold
      val foe = foes.minBy(me.dist)
      val step = AdjustLineBack.fallbackTiles(own, avg) * tiles
      val dx = me.x - foe.x
      val dy = me.y - foe.y
      val d = Math.sqrt(dx * dx + dy * dy)
      if (d <= 0) Hold else MoveTo(me.x + dx / d * step, me.y + dy / d * step)
    }
  }

  private def runLine(pilot: Pilot, oursGaps: Seq[Double] = Seq(4.5, 6.5, 7.0, 7.5), frames: Int = 400): (Seq[Body], Body) = {
    val foe = new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    foe.passive = true
    val ours = oursGaps.map(gapTiles =>
      new Body(Protoss.Dragoon, gapTiles * tiles, 0.0, Protoss.Dragoon.maxTotalHealth))
    val world = new World(ours, Seq(foe), (ours.map(_ -> pilot) ++ Map(foe -> new Pilots.Hold)).toMap, Seq.empty)
    var f = 0
    while (f < frames && ours.exists(_.alive)) {
      world.step()
      f += 1
    }

    (ours, foe)
  }

  private def gapsOf(ours: Seq[Body], foe: Body): Seq[Double] =
    ours.filter(_.alive).map(_.dist(foe) / tiles)

  test("an ahead hull falls back to the line instead of posing out front") {
    val (ours, foe) = runLine(new AdjustPilot)
    val gaps = gapsOf(ours, foe)
    val avg = gaps.sum / gaps.size
    val deviation = gaps.map(g => math.abs(g - avg)).max
    println(f"DIAG gaps=${gaps.map(g => f"$g%.2f").mkString(",")} avg=$avg%.2f maxDev=$deviation%.2f")
    assert(deviation <= AdjustLineBack.toleranceTiles + 1.0, f"outlier never rejoined the line: $deviation%.2f")
    assert(gaps.min >= 4.5 - 0.01, "a hull advanced past its start instead of holding or yielding")
  }

  test("without the rule the outlier stays ahead (control)") {
    val (ours, foe) = runLine(new Pilots.Hold)
    val gaps = gapsOf(ours, foe)
    val avg = gaps.sum / gaps.size
    val deviation = gaps.map(g => math.abs(g - avg)).max
    println(f"DIAG control gaps=${gaps.map(g => f"$g%.2f").mkString(",")} maxDev=$deviation%.2f")
    assert(deviation > AdjustLineBack.toleranceTiles, "control should keep the outlier ahead")
  }

  test("past the anchor the outlier holds its ground, never dresses to a far ghost") {
    val (ours, foe) = runLine(new AdjustPilot, oursGaps = Seq(21.0, 24.5, 25.0, 25.5))
    val gaps = gapsOf(ours, foe)
    val avg = gaps.sum / gaps.size
    val deviation = gaps.map(g => math.abs(g - avg)).max
    println(f"DIAG far gaps=${gaps.map(g => f"$g%.2f").mkString(",")} maxDev=$deviation%.2f")
    assert(deviation > AdjustLineBack.toleranceTiles, "the anchor must stand the leg down past twenty tiles")
    assert(gaps.min >= 21.0 - 0.01, "a hull walked at a foe past the anchor")
  }
}
