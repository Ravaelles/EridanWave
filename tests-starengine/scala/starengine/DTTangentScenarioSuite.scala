package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Protoss.DarkTemplar.DarkTemplarStaticStandoff
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Tangent circumnavigation (owner order): a Dark Templar whose
 * prey stands past a Photon Cannon slides along the approach
 * circle on the tangent instead of walking the diameter into
 * the standoff and stopping. The pilot replicates the shipped
 * seam (approach band from the kernel, tangent step from the
 * kernel) against a straight-line control pilot.
 */
class DTTangentScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Retreat.name) }

  private class TangentPilot(cannon: Body, target: Body) extends Pilot {
    var minCannonDist = Double.PositiveInfinity

    override def direct(me: Body, world: World): Directive = {
      minCannonDist = math.min(minCannonDist, me.dist(cannon))
      val wound = (1.0 - me.hp / me.maxHp) * 0.3
      val approach = DarkTemplarStaticStandoff.approachTiles(7.0, wound)
      // Center-to-center rim: edge band plus both boxes (owner order) -
      // the bare edge tiles circled inside the cannon's reach.
      val rimPx = DarkTemplarStaticStandoff.circleRadiusPx(approach, gunHalfPx = 32.0, ownHalfPx = 16.0)
      val beyond = DarkTemplarStaticStandoff.beyondGun(target.dist(cannon) / 32.0, approach)
      val blocked = DarkTemplarStaticStandoff.segmentBlocked(
        Pixel(me.x.toInt, me.y.toInt), Pixel(cannon.x.toInt, cannon.y.toInt), rimPx,
        Pixel(target.x.toInt, target.y.toInt))
      if (beyond && blocked && me.dist(cannon) <= rimPx + DarkTemplarStaticStandoff.latchGapTiles * 32.0) {
        val tangent = DarkTemplarStaticStandoff.tangentPoint(
          Pixel(me.x.toInt, me.y.toInt), Pixel(cannon.x.toInt, cannon.y.toInt), rimPx,
          Pixel(target.x.toInt, target.y.toInt))
        MoveTo(tangent.x.toDouble, tangent.y.toDouble)
      } else Chase(target)
    }
  }

  private class StraightPilot extends Pilot {
    var minCannonDist = Double.PositiveInfinity

    override def direct(me: Body, world: World): Directive = {
      val cannon = world.foes.sortBy(me.dist).head
      minCannonDist = math.min(minCannonDist, me.dist(cannon))

      Chase(cannon)
    }
  }

  private def run(pilotFor: (Body, Body) => Pilot, frames: Int = 3000): (Double, Double) = {
    val dt = new Body(Protoss.DarkTemplar, 100.0, 240.0, Protoss.DarkTemplar.maxTotalHealth)
    val cannon = new Body(Protoss.PhotonCannon, 480.0, 240.0, Protoss.PhotonCannon.maxTotalHealth)
    cannon.passive = true
    val target = new Body(Protoss.Nexus, 860.0, 240.0, Protoss.Nexus.maxTotalHealth)
    target.passive = true
    val pilot = pilotFor(cannon, target)
    val world = new World(Seq(dt), Seq(cannon, target), Map(dt -> pilot), Seq.empty)
    world.run(frames)
    (dt.dist(target), pilot match {
      case p: TangentPilot  => p.minCannonDist
      case p: StraightPilot => p.minCannonDist
    })
  }

  test("the blade circles the cannon on the tangent and reaches the far building") {
    val (tangentReach, tangentMin) = run((cannon, target) => new TangentPilot(cannon, target))
    val (straightReach, straightMin) = run((_, target) => new StraightPilot)

    println(s"DIAG dt-tangent reach tangent=$tangentReach straight=$straightReach minCannon tangent=$tangentMin straight=$straightMin")
    assert(tangentReach < 64.0, "the circling blade reaches the building past the cannon")
    assert(tangentMin >= 7.0 * 32.0, "the circling blade never enters the cannon band")
    assert(straightMin < tangentMin - 150.0, "the straight pilot walks the diameter through the cannon - the scenario discriminates")
  }
}
