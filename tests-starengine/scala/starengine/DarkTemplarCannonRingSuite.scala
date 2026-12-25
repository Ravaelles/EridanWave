package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Protoss.DarkTemplar.{DTAvoidCannon, DarkTemplarEvade}
import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Cannon-ring slide + detector evade (owner order 2026-12-24,
 * Stardust trace f10536+: a Dark Templar whose goal stood past a
 * Photon Cannon traded Approach/Retreat every 12 frames standing
 * at the ring edge instead of walking around it to buildings the
 * gun does not cover). Pilots mirror the shipped seams: the
 * DTAvoidCannon latch (7.65 edge tiles in, 8.0 out, wound bonus
 * zero here) with tangentPoint/segmentBlocked ring slides, and
 * the DarkTemplarEvade latch (sight + 2 tiles in, +2 more out)
 * with straight flee-away. Point bodies cannot body-block; the
 * pinned defect is the destination logic: straight pilots enter
 * the gun's ground / the detector's sight, ring/evade pilots
 * route around / stay out.
 */
class DarkTemplarCannonRingSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.DT.name + StarEngineTags.Formation.name) }

  private def halfExtent(kind: ProxyBwapi.UnitClasses.UnitClass): Double =
    (kind.dimensionLeft + kind.dimensionRightExclusive + kind.dimensionUp + kind.dimensionDownExclusive) / 4.0

  private class RingPilot(cannon: => Body, goal: (Double, Double), useRing: Boolean) extends Pilot {
    private var lastX = Double.NaN
    private var lastY = Double.NaN
    private var stillCount = 0
    override def direct(me: Body, world: World): Directive = {
      val still = me.x == lastX && me.y == lastY
      stillCount = if (still) stillCount + 1 else 0
      lastX = me.x
      lastY = me.y
      if (!useRing) return MoveTo(goal._1, goal._2)

      val ringPx = DTAvoidCannon.circleRadiusPx(DTAvoidCannon.keepOutTiles, halfExtent(cannon.kind), halfExtent(me.kind))
      val edgeTiles = (me.dist(cannon) - halfExtent(cannon.kind)*2 - halfExtent(me.kind)*2) / 32.0
      val goalPx = Pixel(goal._1.toInt, goal._2.toInt)
      val cannonPx = Pixel(cannon.x.toInt, cannon.y.toInt)
      if (DTAvoidCannon.avoidLatched(11, edgeTiles, 0.0)) {
        if (me.dist(cannon) < ringPx) {
          val away = Pixel(me.x.toInt, me.y.toInt).project(cannonPx, -160.0)
          MoveTo(away.x.toDouble, away.y.toDouble)
        } else if (DTAvoidCannon.segmentBlocked(Pixel(me.x.toInt, me.y.toInt), cannonPx, ringPx, goalPx)) {
          val slide = DTAvoidCannon.tangentPoint(Pixel(me.x.toInt, me.y.toInt), cannonPx, ringPx, goalPx)
          MoveTo(slide.x.toDouble, slide.y.toDouble)
        } else if (stillCount >= DTAvoidCannon.stillFrames) {
          // shipped stillness step-back: rooted at the ring, ease out
          val away = Pixel(me.x.toInt, me.y.toInt).project(cannonPx, -DTAvoidCannon.stillStepTiles * 32.0)
          MoveTo(away.x.toDouble, away.y.toDouble)
        } else Hold
      } else MoveTo(goal._1, goal._2)
    }
  }

  test("a blade bound past a cannon slides along the ring instead of entering its ground") {
    def run(useRing: Boolean): (Double, Double) = {
      DTAvoidCannon.reset()
      val cannon = new Body(Protoss.PhotonCannon, 800.0, 0.0, Protoss.PhotonCannon.maxTotalHealth)
      cannon.passive = true
      val dt = new Body(Protoss.DarkTemplar, 0.0, 0.0, Protoss.DarkTemplar.maxTotalHealth)
      val goal = (1600.0, 80.0)
      def pilot = new RingPilot(cannon, goal, useRing)
      val world = new World(Seq(dt), Seq(cannon), Map(dt -> pilot, cannon -> new Pilots.Hold), Seq.empty)
      var minDist = Double.PositiveInfinity
      while (world.frame < 3000) {
        world.step()
        minDist = math.min(minDist, dt.dist(cannon))
      }
      (minDist, math.hypot(dt.x - goal._1, dt.y - goal._2))
    }
    val ringPx = DTAvoidCannon.circleRadiusPx(DTAvoidCannon.keepOutTiles, halfExtent(Protoss.PhotonCannon), halfExtent(Protoss.DarkTemplar))
    val (treatedMin, treatedGoal) = run(useRing = true)
    val (controlMin, controlGoal) = run(useRing = false)
    println(s"DIAG ring treatedMin=${treatedMin.toInt}px ring=${ringPx.toInt}px goalDist=${treatedGoal.toInt}px controlMin=${controlMin.toInt}px controlGoal=${controlGoal.toInt}px")
    assert(treatedGoal < 64.0, "ring pilot never reached the building past the cannon")
    assert(treatedMin >= ringPx - 32.0, s"ring pilot entered the cannon keep-out (min ${treatedMin.toInt}px < ring ${ringPx.toInt}px)")
    assert(controlMin < ringPx - 100.0, "straight control never entered the ring - the scenario does not discriminate")
  }

  private class EvadePilot(overlord: => Body, goal: (Double, Double), useEvade: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      if (!useEvade) return MoveTo(goal._1, goal._2)

      val sight = overlord.kind.sightPixels.toDouble
      if (DarkTemplarEvade.evadeLatched(23, me.dist(overlord), sight)) {
        val away = Pixel(me.x.toInt, me.y.toInt).project(Pixel(overlord.x.toInt, overlord.y.toInt), -160.0)
        MoveTo(away.x.toDouble, away.y.toDouble)
      } else MoveTo(goal._1, goal._2)
    }
  }

  test("the evade latch keeps a blade out of a remembered overlord's sight") {
    def run(useEvade: Boolean): (Double, Double) = {
      DarkTemplarEvade.reset()
      val overlord = new Body(Zerg.Overlord, 500.0, 0.0, Zerg.Overlord.maxTotalHealth)
      overlord.passive = true
      val dt = new Body(Protoss.DarkTemplar, 500.0, 320.0, Protoss.DarkTemplar.maxTotalHealth)
      val goal = (500.0, -800.0)
      def pilot = new EvadePilot(overlord, goal, useEvade)
      val world = new World(Seq(dt), Seq(overlord), Map(dt -> pilot, overlord -> new Pilots.Hold), Seq.empty)
      var minDist = Double.PositiveInfinity
      while (world.frame < 900) {
        world.step()
        minDist = math.min(minDist, dt.dist(overlord))
      }
      (minDist, math.hypot(dt.x - goal._1, dt.y - goal._2))
    }
    val sight = Zerg.Overlord.sightPixels.toDouble
    val (treatedMin, treatedGoal) = run(useEvade = true)
    val (controlMin, controlGoal) = run(useEvade = false)
    println(s"DIAG evade treatedMin=${treatedMin.toInt}px sight=${sight.toInt}px goalDist=${treatedGoal.toInt}px controlMin=${controlMin.toInt}px controlGoal=${controlGoal.toInt}px")
    assert(treatedMin > sight, "evading blade entered the overlord's sight")
    assert(treatedGoal > 400.0, "evading blade walked through the overlord to its goal anyway")
    assert(controlMin < sight && controlGoal < 64.0, "straight control never crossed the sight - the scenario does not discriminate")
  }
}
