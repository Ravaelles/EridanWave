package starengine

import Micro.Actions.Protoss.Corsair.BeCorsair
import ProxyBwapi.Races.{Protoss, Zerg}
import Utilities.Latch
import org.scalatest.funsuite.AnyFunSuite

/**
 * Corsair overlord dance latch, regression guard (adapted from the
 * f/dropped CorsairDanceStallSuite to this tree's kernels): the
 * latched standoff must not stall the kill. One Corsair runs the
 * production rule shape (shipped shouldDance/dueling behind the
 * shipped Latch: fires on the dance edge, releases on a ready
 * gun or a dead duel) against a drifting Overlord; it must
 * close, dance the cooldowns and finish the duel instead of
 * milling at the ring. sporeCover is held true (the old suite's
 * isolation): the latch logic is what is on trial here, not
 * spore DPS.
 */
class CorsairDanceStallSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Corsair.name) }

  private class DriftPilot extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val foe = world.ours.find(_.alive).get
      val dx = me.x - foe.x
      val dy = me.y - foe.y
      val dist = math.hypot(dx, dy)
      if (dist > 0) MoveTo(me.x + dx / dist * 200.0, me.y + dy / dist * 200.0)
      else Hold
    }
  }

  private class LatchedCorsair extends Pilot {
    val latched = new Latch
    var flips: Int = 0
    var holding: Boolean = false
    private var lastShotFrame = -100000

    override def direct(me: Body, world: World): Directive = {
      if (me.cooldownLeft > 0) lastShotFrame = world.frame
      val foe = world.foes.view.filter(f => f.alive && f.kind == Zerg.Overlord).sortBy(me.dist).headOption
      if (foe.isEmpty) return Hold

      val target = foe.get
      val distTiles = me.dist(target) / 32.0
      val sporeCover = true
      val duelingNow = BeCorsair.dueling(me.cooldownLeft, world.frame - lastShotFrame)
      val dance = latched(1,
        fires    = duelingNow && BeCorsair.shouldDance(me.cooldownLeft, distTiles, me.lossFraction, sporeCover),
        releases = me.cooldownLeft == 0 || ! duelingNow)
      if (dance != holding) flips += 1
      holding = dance
      if (dance) {
        val minTiles = 3.0 + me.lossFraction * 2.0
        if (distTiles < minTiles) {
          val dx = me.x - target.x
          val dy = me.y - target.y
          val dist = math.hypot(dx, dy)
          if (dist > 0) {
            val destX = me.x + dx / dist * (minTiles - distTiles) * 32.0
            val destY = me.y + dy / dist * (minTiles - distTiles) * 32.0

            return MoveTo(destX, destY)
          }

        }

        Hold
      } else Chase(target)
    }
  }

  test("the latched standoff still closes and kills a spore-covered drifting overlord") {
    val corsair = new Body(Protoss.Corsair, 0.0, 500.0, Protoss.Corsair.maxTotalHealth)
    val overlord = new Body(Zerg.Overlord, 7.0 * 32.0, 500.0, Zerg.Overlord.maxTotalHealth)
    val pilot = new LatchedCorsair
    val world = new World(Seq(corsair), Seq(overlord),
      Map(corsair -> pilot, overlord -> new DriftPilot), Seq.empty)
    while (world.frame < 3000 && corsair.alive && overlord.alive) world.step()
    println(s"DIAG flips=${pilot.flips} frames=${world.frame} overlordHp=${overlord.hp.toInt} corsairHp=${corsair.hp.toInt}")
    assert(! overlord.alive, "latched duel never killed the drifting overlord")
  }
}
