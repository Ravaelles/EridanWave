package starengine

import Mathematics.Maff
import Micro.Actions.Protoss.DarkTemplar.{DTAvoidCannon, DarkTemplarEvade}
import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * DT cannon avoidance (owner order, BetaStar double loss): the
 * second blade knew the cannon's position from fog and still
 * walked onto the gun. The pilot mirrors the shipped leg
 * stripped to the raid: the avoid latch owns the frame inside
 * its ring (step back out deeper than the edge, hold at the
 * ring, prey at the feet dies), the march owns the walk in
 * from outside. The control pilot is the old road: straight
 * at the goal through the cannon's ground. Cannon sight and
 * range are the real UnitType numbers; the engine owns the
 * loop only, distances center-to-center like the other
 * scenario mirrors.
 */
class DTAvoidCannonScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.DT.name + StarEngineTags.Detector.name) }

  private class AvoidPilot(cannon: Body, goal: (Double, Double)) extends Pilot {
    var minCannonDist: Double = Double.PositiveInfinity
    var latchedFrames: Int = 0

    override def direct(me: Body, world: World): Directive = {
      val dist = me.dist(cannon)
      minCannonDist = math.min(minCannonDist, dist)
      val distTiles = dist / 32.0
      val woundBonus = Maff.woundBonus(1.0 - me.hp / me.maxHp, 0.0, DTAvoidCannon.woundBonusMaxTiles)
      if (DTAvoidCannon.avoidLatched(99001, distTiles, woundBonus)) {
        latchedFrames += 1
        val prey = world.foes.filter(f =>
          f.alive && f.kind != Protoss.PhotonCannon && me.canHit(f) && me.dist(f) <= me.rangeAgainst(f))
          .sortBy(me.dist).headOption
        prey match {
          case Some(victim) => return Chase(victim)
          case None         =>
        }
        if (DTAvoidCannon.insideKeepOut(distTiles, woundBonus)) {
          val dx = me.x - cannon.x
          val dy = me.y - cannon.y
          val d = math.max(1.0, math.hypot(dx, dy))
          val step = ((DTAvoidCannon.effectiveKeepOut(woundBonus) - distTiles) + 0.3) * 32.0
          MoveTo(me.x + dx / d * step, me.y + dy / d * step)
        } else Hold
      } else MoveTo(goal._1, goal._2)
    }
  }

  private class MarchPilot(goal: (Double, Double)) extends Pilot {
    override def direct(me: Body, world: World): Directive = MoveTo(goal._1, goal._2)
  }

  private def run(avoid: Boolean): (Body, Body, Double, Int) = {
    DTAvoidCannon.reset()
    val dt = new Body(Protoss.DarkTemplar, -700.0, 0.0, Protoss.DarkTemplar.maxTotalHealth)
    dt.cloaked = true
    val cannon = new Body(Protoss.PhotonCannon, 0.0, 0.0, Protoss.PhotonCannon.maxTotalHealth)
    val pilot: Pilot = if (avoid) new AvoidPilot(cannon, (700.0, 0.0)) else new MarchPilot((700.0, 0.0))
    val world = new World(Seq(dt), Seq(cannon), Map(dt -> pilot, cannon -> new Pilots.Hold), Seq.empty)
    var f = 0
    while (f < 900 && dt.alive) { world.step(); f += 1 }
    val minDist = pilot match {
      case p: AvoidPilot => p.minCannonDist
      case _             => dt.dist(cannon)
    }
    val latched = pilot match {
      case p: AvoidPilot => p.latchedFrames
      case _             => 0
    }
    (dt, cannon, minDist, latched)
  }

  test("the avoiding blade never enters the cannon's reach and keeps its hull") {
    val (avoidDt, _, avoidMin, latched) = run(avoid = true)
    val (marchDt, _, marchMin, _) = run(avoid = false)
    val cannonRange = Protoss.PhotonCannon.pixelRangeMax.toDouble
    println(s"DIAG avoid alive=${avoidDt.alive} hp=${avoidDt.hp.toInt} minCannon=${avoidMin.toInt} latched=$latched x=${avoidDt.x.toInt}")
    println(s"DIAG march alive=${marchDt.alive} hp=${marchDt.hp.toInt} minCannon=${marchMin.toInt} x=${marchDt.x.toInt}")
    assert(latched > 0, "the avoid latch never owned a frame")
    assert(avoidDt.alive, "the avoiding blade died to the cannon it knew about")
    assert(avoidDt.hp == Protoss.DarkTemplar.maxTotalHealth, "the avoiding blade took cannon fire inside the ring")
    assert(avoidMin > cannonRange, "the avoiding blade entered gun reach")
    assert(avoidDt.x < 0.0, "the avoiding blade passed the cannon it was ordered to keep")
    assert(marchDt.hp < Protoss.DarkTemplar.maxTotalHealth, "the control blade walked through untouched - the scenario does not discriminate")
  }

  test("fleeing a cannon cluster bends out of every ring, not just the nearest gun") {
    // Review fix (BetaStar triple-cannon choke, DT189/DT181): the
    // blade starts between two cannons 120px apart, already inside
    // both reaches. Plain flee-from-nearest trades one gun for the
    // other forever; the shipped fleeAway bends its destination
    // out of EVERY completed cannon's keep-out ring first.
    class FleePilot(cannons: Seq[Body], adjust: Boolean) extends Pilot {
      override def direct(me: Body, world: World): Directive = {
        val aliveCannons = cannons.filter(_.alive)
        val nearest = aliveCannons.sortBy(me.dist).head
        val dx = me.x - nearest.x
        val dy = me.y - nearest.y
        val d = math.max(1.0, math.hypot(dx, dy))
        var destX = me.x + dx / d * 160.0
        var destY = me.y + dy / d * 160.0
        if (adjust) {
          val cx = aliveCannons.map(_.x).sum / aliveCannons.size
          val cy = aliveCannons.map(_.y).sum / aliveCannons.size
          val clusterRadius = aliveCannons.map(c => math.hypot(c.x - cx, c.y - cy)).max
          val ringPx = DTAvoidCannon.keepOutTiles * 32.0 + clusterRadius + 48.0
          if (math.hypot(destX - cx, destY - cy) < ringPx) {
            val dx2 = me.x - cx
            val dy2 = me.y - cy
            val len = math.max(1.0, math.hypot(dx2, dy2))
            val (dirX, dirY) =
              if (len > 1.0) (dx2 / len, dy2 / len)
              else {
                val ax = destX - cx
                val ay = destY - cy
                val alen = math.max(1.0, math.hypot(ax, ay))
                (ax / alen, ay / alen)
              }
            destX = cx + dirX * ringPx
            destY = cy + dirY * ringPx
          }
        }
        MoveTo(destX, destY)
      }
    }

    def runCluster(adjust: Boolean): Body = {
      val dt = new Body(Protoss.DarkTemplar, 0.0, 0.0, Protoss.DarkTemplar.maxTotalHealth)
      dt.cloaked = true
      val cannons = Seq(-60.0, 60.0).map(y =>
        new Body(Protoss.PhotonCannon, 0.0, y, Protoss.PhotonCannon.maxTotalHealth))
      val pilots: Map[Body, Pilot] = Map[Body, Pilot](dt -> new FleePilot(cannons, adjust)) ++
        cannons.map(c => c -> new Pilots.Hold).toMap
      val world = new World(Seq(dt), cannons, pilots, Seq.empty)
      var f = 0
      while (f < 900 && dt.alive) { world.step(); f += 1 }
      dt
    }

    val treated = runCluster(adjust = true)
    val control = runCluster(adjust = false)
    println(s"DIAG cluster treated alive=${treated.alive} hp=${treated.hp.toInt} pos=(${treated.x.toInt},${treated.y.toInt})")
    println(s"DIAG cluster control alive=${control.alive} hp=${control.hp.toInt} pos=(${control.x.toInt},${control.y.toInt})")
    assert(treated.alive, "the cluster-aware flee still fed the blade between the guns")
    assert( ! control.alive, "the plain flee survived between the guns - the scenario does not discriminate")
  }

  test("rooted at the ring, the blade eases a tenth tile out instead of breathing on the edge") {
    // Owner order: latched at the ring and unchanged for two
    // frames, the blade steps back 0.1 tiles - the hold branch
    // of the shipped leg. Control holds at the first edge point.
    class StillPilot(cannon: Body, withStillStep: Boolean) extends Pilot {
      private val history = scala.collection.mutable.ArrayBuffer.empty[(Double, Double)]
      var settleDist: Double = -1.0

      override def direct(me: Body, world: World): Directive = {
        history += ((me.x, me.y))
        val dist = me.dist(cannon)
        val distTiles = dist / 32.0
        val woundBonus = Maff.woundBonus(1.0 - me.hp / me.maxHp, 0.0, DTAvoidCannon.woundBonusMaxTiles)
        if (DTAvoidCannon.avoidLatched(99003, distTiles, woundBonus)) {
          if (DTAvoidCannon.insideKeepOut(distTiles, woundBonus)) {
            val dx = me.x - cannon.x
            val dy = me.y - cannon.y
            val d = math.max(1.0, math.hypot(dx, dy))
            val step = ((DTAvoidCannon.effectiveKeepOut(woundBonus) - distTiles) + 0.3) * 32.0

            return MoveTo(me.x + dx / d * step, me.y + dy / d * step)
          }

          if (settleDist < 0) settleDist = dist
          val movedTiles =
            if (world.frame >= DTAvoidCannon.stillFrames) {
              val (px, py) = history(world.frame - DTAvoidCannon.stillFrames)
              math.hypot(me.x - px, me.y - py) / 32.0
            } else 1.0
          if (withStillStep && DTAvoidCannon.stillEnough(movedTiles)) {
            val dx = me.x - cannon.x
            val dy = me.y - cannon.y
            val d = math.max(1.0, math.hypot(dx, dy))
            val step = DTAvoidCannon.stillStepTiles * 32.0

            return MoveTo(me.x + dx / d * step, me.y + dy / d * step)
          }

          return Hold
        }

        Hold
      }
    }

    def runStill(withStillStep: Boolean): (Body, Double, Double) = {
      DTAvoidCannon.reset()
      val dt = new Body(Protoss.DarkTemplar, -236.8, 0.0, Protoss.DarkTemplar.maxTotalHealth)
      dt.cloaked = true
      val cannon = new Body(Protoss.PhotonCannon, 0.0, 0.0, Protoss.PhotonCannon.maxTotalHealth)
      val pilot = new StillPilot(cannon, withStillStep)
      val world = new World(Seq(dt), Seq(cannon), Map(dt -> pilot, cannon -> new Pilots.Hold), Seq.empty)
      var f = 0
      while (f < 600) { world.step(); f += 1 }
      (dt, pilot.settleDist, dt.dist(cannon))
    }

    val (treated, treatedSettle, treatedDist) = runStill(withStillStep = true)
    val (control, controlSettle, controlDist) = runStill(withStillStep = false)
    println(s"DIAG stillstep treated settle=${treatedSettle.toInt} final=${treatedDist.toInt} control settle=${controlSettle.toInt} final=${controlDist.toInt}")
    assert(treatedSettle > 0 && controlSettle > 0, "the blade never settled at the ring - the scenario does not discriminate")
    assert(treatedDist >= treatedSettle + 0.25 * 32.0, "the rooted blade never eased out from its hold point")
    assert(math.abs(controlDist - controlSettle) <= 4.0, "the control hold point drifted - the scenario does not discriminate")
  }

  test("the dying blade's flee order reaches farther than a fresh blade's") {
    // Owner order vs Sunken Colonies: shot repeatedly while
    // skirting the gun until nearly dead - the flee destination
    // grows with the wound, full margin at the brink. The pilot
    // mirrors fleeAway's destination arithmetic (5 tiles base +
    // wound margin) with the shipped kernel.
    class FleePilot(sunken: Body, withMargin: Boolean) extends Pilot {
      var fleeDestDist: Double = -1.0

      override def direct(me: Body, world: World): Directive = {
        val marginPx =
          if (withMargin) DarkTemplarEvade.woundEscapeMarginTiles(me.hp.toInt, Protoss.DarkTemplar.maxTotalHealth.toInt) * 32.0
          else 0.0
        val dx = me.x - sunken.x
        val dy = me.y - sunken.y
        val d = math.max(1.0, math.hypot(dx, dy))
        val destX = me.x + dx / d * (5.0 * 32.0 + marginPx)
        val destY = me.y + dy / d * (5.0 * 32.0 + marginPx)
        if (fleeDestDist < 0) fleeDestDist = math.hypot(destX - sunken.x, destY - sunken.y)
        MoveTo(destX, destY)
      }
    }

    def runFlee(withMargin: Boolean, hp: Double): Double = {
      val dt = new Body(Protoss.DarkTemplar, -150.0, 0.0, hp)
      dt.cloaked = true
      val sunken = new Body(Zerg.SunkenColony, 0.0, 0.0, Zerg.SunkenColony.maxTotalHealth)
      val pilot = new FleePilot(sunken, withMargin)
      val world = new World(Seq(dt), Seq(sunken), Map(dt -> pilot, sunken -> new Pilots.Hold), Seq.empty)
      var f = 0
      while (f < 60) { world.step(); f += 1 }
      pilot.fleeDestDist
    }

    val treatedDest = runFlee(withMargin = true, hp = 40.0)
    val freshDest = runFlee(withMargin = true, hp = Protoss.DarkTemplar.maxTotalHealth.toDouble)
    val controlDest = runFlee(withMargin = false, hp = 40.0)
    println(s"DIAG woundflee treatedDest=${treatedDest.toInt} freshDest=${freshDest.toInt} controlDest=${controlDest.toInt}")
    assert(treatedDest >= controlDest + 1.5 * 32.0, "the dying blade's flee order reached no farther than the base run")
    assert(freshDest == controlDest, "a fresh blade gained margin it should not have")
  }
}
