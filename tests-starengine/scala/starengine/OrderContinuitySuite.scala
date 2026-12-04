package starengine

import Micro.Agency.OrderLatch
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Order continuity (owner order: the door owns the frame): a StarEngine
 * mirror of the shipped latch kernel. The ledger and the latch share
 * one verdict - the latch is "never issue what the ledger would
 * count". The naive pilot plants at grid ghosts the way the 15Drag
 * legs did (bonus-band plants while closing); it must trip the ledger
 * every run, or this suite proves nothing. The latched pilot reads the
 * shipped kernel; it must hold continuity with geometric plants.
 * Assertions run on the kind ledger, never on W-L: continuity is a
 * frame property, not a score. Firing itself is engine-automatic here,
 * so the suite judges movement continuity (plant vs step), never dps.
 */
class OrderContinuitySuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.March.name + StarEngineTags.PvP.name) }

  private val bonusPx: Double = 4.0 * 32.0
  private val epsilonPx: Double = 0.05 * 32.0

  private class ContinuityPilot(latched: Boolean) extends Pilot {
    var stands = 0
    var goes = 0
    var releases = 0
    val violations = scala.collection.mutable.ListBuffer[String]()
    private val lastKind = scala.collection.mutable.Map[Body, (String, Int)]()
    private val prevPos = scala.collection.mutable.Map[Body, (Double, Double)]()
    private var frame = 0

    private def trueHittable(me: Body, live: Seq[Body]): Boolean =
      live.exists(f => me.canHit(f) && me.dist(f) <= me.rangeAgainst(f))

    private def geoLoaded(me: Body, live: Seq[Body]): Boolean =
      live.exists(f =>
        me.canHit(f) &&
          me.dist(f) <= me.rangeAgainst(f) - epsilonPx &&
          me.cooldownLeft <= 0)

    private def bandHittable(me: Body, live: Seq[Body]): Boolean =
      live.exists(f => me.canHit(f) && me.dist(f) <= me.rangeAgainst(f) + bonusPx)

    override def direct(me: Body, world: World): Directive = {
      frame = world.frame
      val live = world.foes.filter(_.alive)
      if (live.isEmpty) return Hold

      val foe = live.minBy(me.dist)
      // Standoff (production closeIn mirror): never walk into the foe,
      // hold the rim at true range minus a step - MoveTo piles onto the
      // pixel and reads as standing forever after.
      val dx = me.x - foe.x
      val dy = me.y - foe.y
      val d = math.hypot(dx, dy).max(1.0)
      val rim = me.rangeAgainst(foe) - 8.0
      val gx = foe.x + dx / d * rim
      val gy = foe.y + dy / d * rim
      val candidate: String =
        if (latched) {
          if (geoLoaded(me, live)) "Stand" else "Go"
        } else {
          if (bandHittable(me, live)) "Stand" else "Go"
        }
      val (last, lastFrame) = lastKind.getOrElse(me, ("Go", Int.MinValue / 2))
      val since = frame - lastFrame
      val (px, py) = prevPos.getOrElse(me, (me.x, me.y))
      val wasMoving = math.hypot(me.x - px, me.y - py) > 1.0
      prevPos(me) = (me.x, me.y)
      val arrived = math.hypot(me.x - gx, me.y - gy) <= 3 * 32.0
      val enemyInRange = trueHittable(me, live)
      val sinceStand = last match {
        case "Stand" => since
        case _       => Int.MaxValue
      }
      // One shared verdict (ledger == latch): a stand on a fresh go's
      // heels needs a release; a stand needs a moving hull spaced past
      // five. The latch only refuses to issue what the ledger counts.
      val unreleased = last == "Go" && since <= OrderLatch.flapWindowFrames &&
        ! OrderLatch.releasesGo(arrived, enemyInRange, stuck = false, retreating = false)
      val mayPlant = wasMoving || (arrived && enemyInRange)
      val starved = ! OrderLatch.allowsHold(mayPlant, arrived, enemyInRange, sinceStand)
      val verdict: String = candidate match {
        case "Stand" if unreleased || starved =>
          if (last == "Go" && since <= OrderLatch.flapWindowFrames && ! unreleased) releases += 1
          violations += s"f=$frame unreleased=$unreleased starved=$starved"
          if (latched) "Go" else "Stand"
        case "Stand" =>
          if (last == "Go" && since <= OrderLatch.flapWindowFrames) releases += 1

          "Stand"
        case other => other
      }
      lastKind(me) = (verdict, frame)
      verdict match {
        case "Stand" =>
          stands += 1

          Hold
        case _ =>
          goes += 1
          MoveTo(gx, gy)
      }
    }
  }

  private def duel(latched: Boolean, frames: Int): ContinuityPilot = {
    val foes = (0 until 3).map(i => new Body(Protoss.Dragoon, 560.0 + i * 40.0, 100.0, Protoss.Dragoon.maxTotalHealth))
    val ours = (0 until 3).map(i =>
      new Body(Protoss.Dragoon, 500.0 + i * 60.0, 420.0, Protoss.Dragoon.maxTotalHealth))
    val pilot = new ContinuityPilot(latched)
    val pilots: Map[Body, Pilot] =
      ours.map(_ -> (pilot: Pilot)).toMap ++ foes.map(_ -> (new Pilots.Hold: Pilot)).toMap
    val world = new World(ours, foes, pilots, Seq.empty)
    world.run(frames)

    pilot
  }

  test("the naive plant flips without release, every run") {
    val pilot = duel(latched = false, frames = 200)
    println(s"DIAG naive stands=${pilot.stands} goes=${pilot.goes} violations=${pilot.violations.size}")
    assert(pilot.stands > 0, "naive never planted, nothing to judge")
    assert(pilot.goes > 0, "naive never stepped, nothing to judge")
    assert(pilot.violations.nonEmpty, "naive never tripped the latch - the suite proves nothing")
  }

  test("the latched line holds continuity, plants stay geometric") {
    val pilot = duel(latched = true, frames = 200)
    println(s"DIAG latched stands=${pilot.stands} goes=${pilot.goes} releases=${pilot.releases} violations=${pilot.violations.size}")
    assert(pilot.stands > 0, "latched never planted, nothing to judge")
    assert(pilot.goes > 0, "latched never stepped, nothing to judge")
    assert(pilot.releases > 0, "no release ever fired, the latch never worked")
    assert(pilot.violations.isEmpty, s"continuity broke: ${pilot.violations.take(3).mkString("; ")}")
  }
}
