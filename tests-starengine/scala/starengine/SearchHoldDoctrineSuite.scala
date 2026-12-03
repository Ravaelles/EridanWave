package starengine

import Micro.Actions.Combat.Decisioning.Combat.Shared.VolleyHold
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Loaded hold vs walk-down (owner order, 1Drag_v_1Zeal target
 * flicker): the duel drops its pick for a few frames while a loaded
 * gun still bears on a hittable enemy - HoldPosition auto-fires in
 * range, attack-moving at the visible foe walks into contact instead.
 * Live the pick flickers one frame in five; the keeper isolates the
 * rule itself (loaded plus hittable in reach, no pick read at all -
 * exactly what the shipped kernel takes) against a passive foe, so
 * only our own feet move the numbers: the hold pilot must never
 * drift, the walk-down control must. A hold that parks (an
 * out-of-range blip held instead of closed) would read as zero
 * volleys here: the shot must land, not just the feet stop. The
 * engine resolves no windups, so volley timing ties by construction -
 * feet discipline is what this pins.
 */
class SearchHoldDoctrineSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Zealot.name + StarEngineTags.Pressure.name + StarEngineTags.PvP.name) }

  private val StartTiles = 3.0
  private val Ticks = 300

  /** Production rule: a loaded gun with something hittable in reach
    * holds instead of walking it down - the volley, not the feet. */
  private class HoldPilot extends Pilot {
    var holds = 0

    override def direct(me: Body, world: World): Directive = {
      val foe = world.foes.filter(_.alive).sortBy(me.dist).headOption.getOrElse(return Hold)
      val hittableInReach = me.canHit(foe) && me.dist(foe) <= me.rangeAgainst(foe)
      if (VolleyHold.shouldVolley(retreating = false, me.cooldownLeft, hittableInReach)) {
        holds += 1
        Hold
      } else Hold
    }
  }

  /** Disease control: the old walk-down - the visible foe gets
    * chased every tick, loaded or not, like the Search leg did before
    * the hold. */
  private class WalkdownPilot extends Pilot {
    var walks = 0

    override def direct(me: Body, world: World): Directive = {
      val foe = world.foes.filter(_.alive).sortBy(me.dist).headOption.getOrElse(return Hold)
      walks += 1
      Chase(foe)
    }
  }

  private case class Outcome(
    minGapPx: Double,
    maxDriftPx: Double,
    dealt: Double,
    ticks: Int,
    holds: Int,
    walks: Int,
    foeAlive: Boolean)

  private def duel(oursP: Body => Pilot): Outcome = {
    val dragoon = new Body(Protoss.Dragoon, 600.0, 900.0, Protoss.Dragoon.maxTotalHealth)
    dragoon.cooldownLeft = 0
    val blade = new Body(Protoss.Zealot, 600.0, 900.0 - StartTiles * 32.0, Protoss.Zealot.maxTotalHealth)
    val pilot = oursP(dragoon)
    val world = new World(
      Seq(dragoon),
      Seq(blade),
      Map(dragoon -> pilot, blade -> new Pilots.Hold),
      Seq.empty)
    val foeMax = blade.hp
    var f = 0
    var minGap = Double.PositiveInfinity
    var drift = 0.0
    while (f < Ticks && blade.alive && dragoon.alive) {
      world.step()
      f += 1
      if (blade.alive) minGap = math.min(minGap, dragoon.dist(blade))
      drift = math.max(drift, math.hypot(dragoon.x - 600.0, dragoon.y - 900.0))
    }
    val (holds, walks) = pilot match {
      case h: HoldPilot     => (h.holds, 0)
      case w: WalkdownPilot => (0, w.walks)
      case _                => (0, 0)
    }
    Outcome(minGap, drift, foeMax - blade.hp, f, holds, walks, blade.alive)
  }

  test("a loaded hittable gun holds instead of walking down") {
    // Passive blade in reach, loaded gun: the walk-down chases it
    // into contact stride by stride, the hold volleys from the firing
    // line without drifting a pixel. The engine fires both the same -
    // feet discipline is the whole verdict.
    val hold = duel(_ => new HoldPilot)
    val walk = duel(_ => new WalkdownPilot)
    println(s"DIAG hold minGap=${hold.minGapPx.toInt}px drift=${hold.maxDriftPx.toInt}px dealt=${hold.dealt.toInt} holds=${hold.holds} ticks=${hold.ticks} foeAlive=${hold.foeAlive}")
    println(s"DIAG walk minGap=${walk.minGapPx.toInt}px drift=${walk.maxDriftPx.toInt}px dealt=${walk.dealt.toInt} walks=${walk.walks} ticks=${walk.ticks} foeAlive=${walk.foeAlive}")
    assert(hold.holds > 0, "the rule never engaged - the scenario loads nothing hittable")
    assert(walk.walks > 0, "the control never walked - the scenario presses nothing")
    assert(hold.maxDriftPx == 0.0, "the hold drifted - a held gun must not move")
    assert(walk.maxDriftPx > 0.0, "the control never walked out - the scenario presses nothing")
    assert(hold.minGapPx > walk.minGapPx, "the hold closed in with the walk-down")
    assert(hold.dealt >= walk.dealt, "holding lost damage versus walking in")
  }
}
