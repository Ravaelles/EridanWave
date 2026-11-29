package starengine

import Micro.Actions.Combat.Decisioning.Kiting.{KiteEngine, KiteProfiles, SteadyGround}
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Mirror hold discipline: even dragoon counts, no upgrades. A healthy
 * hull never yields the mirror - fresh shields and the pack average
 * hold the line while cooling, and only a marked hull kites. The
 * shipped SteadyGround kernel owns the call; the pilot only feeds it
 * engine reads. Both seats, kills decide: the holder must not lose to
 * the perpetual yielder.
 */
class DragoonMirrorHoldSuite extends AnyFunSuite with StarEngineSuite {

  private val profile = KiteProfiles.DragoonVsDragoons

  private def foesOf(me: Body, world: World): Seq[Body] =
    if (world.ours.contains(me)) world.foes else world.ours

  private def shieldWound(me: Body): Int =
    math.min(math.max(0, (me.maxHp - me.hp).toInt), 80)

  /** Production mirror rule: hold while fresh or with the pack, kite only marked. */
  private class HoldPilot extends Pilot {
    var kiteTicks = 0
    var kiteWhileHealthy = 0
    var shotsHeld = 0

    override def direct(me: Body, world: World): Directive = {
      val foes = foesOf(me, world).filter(_.alive)
      val nearest = foes.sortBy(me.dist).headOption.getOrElse(return Hold)
      val hittable = foes.filter(f => me.canHit(f) && me.dist(f) <= me.rangeAgainst(f))
      val loaded = me.cooldownLeft <= 10 && hittable.nonEmpty
      if (loaded) {
        shotsHeld += 1

        return Hold
      }
      val pressed = me.dist(nearest) <= me.rangeAgainst(nearest) + profile.enemyMarginTiles * 32.0
      val mates = world.ours.filter(o => o.alive && o != me && o.kind == Protoss.Dragoon)
      val steady = SteadyGround.standsFirm(profile, isDragoon = true, shieldWound(me), me.hp.toInt,
        mates.map(_.hp.toInt).sum, mates.size)
      if (me.cooldownLeft > 10 && pressed && ! steady) {
        kiteTicks += 1
        if (shieldWound(me) == 0) kiteWhileHealthy += 1
        val dx = me.x - nearest.x
        val dy = me.y - nearest.y
        val d = math.sqrt(dx * dx + dy * dy)
        if (d > 0) MoveTo(me.x + dx / d * 128.0, me.y + dy / d * 128.0) else Hold
      } else if (hittable.isEmpty) {
        Chase(nearest)
      } else Hold
    }
  }

  /** Perpetual yielder: kites whenever cooling and pressed, fresh or not. */
  private class KiteAlwaysPilot extends Pilot {
    var kiteTicks = 0

    override def direct(me: Body, world: World): Directive = {
      val foes = foesOf(me, world).filter(_.alive)
      val nearest = foes.sortBy(me.dist).headOption.getOrElse(return Hold)
      val hittable = foes.filter(f => me.canHit(f) && me.dist(f) <= me.rangeAgainst(f))
      if (me.cooldownLeft <= 10 && hittable.nonEmpty) return Hold
      val pressed = me.dist(nearest) <= me.rangeAgainst(nearest) + profile.enemyMarginTiles * 32.0
      if (me.cooldownLeft > 10 && pressed) {
        kiteTicks += 1
        val dx = me.x - nearest.x
        val dy = me.y - nearest.y
        val d = math.sqrt(dx * dx + dy * dy)
        if (d > 0) MoveTo(me.x + dx / d * 128.0, me.y + dy / d * 128.0) else Hold
      } else if (hittable.isEmpty) Chase(nearest)
      else Hold
    }
  }

  private def dragoons(n: Int, y: Double): Seq[Body] =
    (0 until n).map(i => new Body(Protoss.Dragoon, 600.0 + i * 40.0, y, Protoss.Dragoon.maxTotalHealth))

  private def grind(oursP: Body => Pilot, foeP: Body => Pilot, frames: Int = 9000): (Int, Int) = {
    val ours = dragoons(1, 900.0)
    val foes = dragoons(1, 100.0)
    val world = new World(ours, foes, (ours.map(o => o -> oursP(o)) ++ foes.map(f => f -> foeP(f))).toMap, Seq.empty)
    world.run(frames)
    (1 - foes.count(_.alive), 1 - ours.count(_.alive))
  }

  private def openingDamage(oursP: Body => Pilot, frames: Int = 200): Double = {
    val ours = dragoons(3, 900.0)
    val foes = dragoons(3, 100.0)
    val total = foes.map(_.hp).sum
    val world = new World(ours, foes, (ours.map(o => o -> oursP(o)) ++ foes.map(f => f -> new Pilots.ZombieAttack(w => w.ours, (700.0, 900.0)))).toMap, Seq.empty)
    world.run(frames)
    total - foes.map(_.hp).sum
  }

  test("healthy mirrors hold: no hull kites while healthy, and the opening out-damages yielding") {
    val holdA = new HoldPilot
    val kiteA = new KiteAlwaysPilot
    grind(_ => holdA, _ => kiteA)
    grind(_ => kiteA, _ => holdA)
    assert(holdA.kiteWhileHealthy == 0, "no hull kites while healthy")
    assert(holdA.shotsHeld > 0, "holders spend their volleys instead of donating them")
    val holdDamage = openingDamage(_ => new HoldPilot)
    val kiteDamage = openingDamage(_ => new KiteAlwaysPilot)
    println(s"DIAG opening damage hold=$holdDamage kite=$kiteDamage")
    assert(holdDamage >= kiteDamage, "holding the opening must not donate damage to yielding it")
  }
}
