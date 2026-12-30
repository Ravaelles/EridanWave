package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Protoss.DarkTemplar.DTAvoidCannon
import ProxyBwapi.Races.{Protoss, Terran}
import org.scalatest.funsuite.AnyFunSuite

/**
 * DT vs cannon-ring loop (owner order 2026-12-30, BetaStar PvP
 * trace f10481-10538: Fight/Stealth/WalkToSlot <-> Retreat
 * forever at the main-base cannons - the blade was held by the
 * ring while buildings outside cannon coverage stood open).
 * Root cause mirrored here: the Stealth leg's generic Retreat
 * fired whenever the blade was detected-not-closable inside
 * cannon sight, overwriting the DTAvoidCannon ring slide every
 * cycle. The treated pilot mirrors the shipped post-fix seams:
 * DTAvoidCannon latch + tangent slide around the ring, shells
 * on prey already at its feet, then closes on the depot once
 * the segment clears the ring. The control mirrors the traced
 * Stealth loop: detected inside cannon sight -> move away
 * home, undetected -> walk back in. Outcome read: building
 * damage and an untouched blade.
 */
class DarkTemplarCannonLoopSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.DT.name + StarEngineTags.Formation.name) }

  private def halfExtent(kind: ProxyBwapi.UnitClasses.UnitClass): Double =
    (kind.dimensionLeft + kind.dimensionRightExclusive + kind.dimensionUp + kind.dimensionDownExclusive) / 4.0

  private class LoopPilot(cannon: => Body, depot: => Body, treated: Boolean) extends Pilot {
    var shellFires: Int = 0 // chase-depot frames (sanity read only; the depot outcome discriminates)

    override def direct(me: Body, world: World): Directive = {
      if ( ! treated) {
        // Stealth-loop mirror: detected inside cannon sight ->
        // generic Retreat all the way home (the start point
        // stands in for safety/origin); undetected -> walk the
        // depot down again. Same corridor every cycle.
        val detected = me.dist(cannon) <= cannon.kind.sightPixels.toDouble
        if (detected) MoveTo(-700.0, 0.0)
        else {
          shellFires += 1
          Chase(depot)
        }
      } else {
      val ringPx = DTAvoidCannon.circleRadiusPx(DTAvoidCannon.keepOutTiles, halfExtent(cannon.kind), halfExtent(me.kind))
      val edgeTiles = (me.dist(cannon) - halfExtent(cannon.kind) * 2 - halfExtent(me.kind) * 2) / 32.0
      val cannonPx = Pixel(cannon.x.toInt, cannon.y.toInt)
      val goalPx = Pixel(depot.x.toInt, depot.y.toInt)
      if (DTAvoidCannon.avoidLatched(11, edgeTiles, 0.0)) {
        if (me.dist(depot) <= me.rangeAgainst(depot) + 32.0) {
          shellFires += 1
          Chase(depot)
        } else if (me.dist(cannon) < ringPx) {
          val away = Pixel(me.x.toInt, me.y.toInt).project(cannonPx, -160.0)
          MoveTo(away.x.toDouble, away.y.toDouble)
        } else if (DTAvoidCannon.segmentBlocked(Pixel(me.x.toInt, me.y.toInt), cannonPx, ringPx, goalPx)) {
          val slide = DTAvoidCannon.tangentPoint(Pixel(me.x.toInt, me.y.toInt), cannonPx, ringPx, goalPx)
          MoveTo(slide.x.toDouble, slide.y.toDouble)
        } else {
          shellFires += 1
          Chase(depot)
        }
      } else {
        Chase(depot)
      }
      }
    }
  }

  private def run(treated: Boolean): (Body, Body, Int) = {
    DTAvoidCannon.reset()
    val cannon = new Body(Protoss.PhotonCannon, 0.0, 0.0, Protoss.PhotonCannon.maxTotalHealth)
    val depot = new Body(Terran.SupplyDepot, 520.0, 360.0, Terran.SupplyDepot.maxTotalHealth)
    val dt = new Body(Protoss.DarkTemplar, -700.0, 0.0, Protoss.DarkTemplar.maxTotalHealth)
    val pilot = new LoopPilot(cannon, depot, treated)
    val world = new World(Seq(dt), Seq(cannon, depot),
      Map(dt -> pilot, cannon -> new Pilots.Hold, depot -> new Pilots.Hold), Seq.empty)
    while (world.frame < 2400 && depot.alive && dt.alive) world.step()
    (dt, depot, pilot.shellFires)
  }

  test("the ring-going blade shells the uncovered building; the Stealth-loop control never lands a swing") {
    val (treatedDt, treatedDepot, fires) = run(treated = true)
    val (controlDt, controlDepot, controlFires) = run(treated = false)
    println(s"DIAG dt-loop treated depotHp=${treatedDepot.hp.toInt}/${Terran.SupplyDepot.maxTotalHealth} dtHp=${treatedDt.hp.toInt} fires=$fires " +
      s"control depotHp=${controlDepot.hp.toInt} dtHp=${controlDt.hp.toInt} fires=$controlFires")
    assert(fires >= 20, s"the ring pilot shelled only $fires times - the scenario does not exercise the go-around")
    assert(treatedDepot.hp < Terran.SupplyDepot.maxTotalHealth * 0.5,
      s"treated blade never worked the uncovered depot down (hp ${treatedDepot.hp.toInt})")
    assert(controlDepot.hp >= Terran.SupplyDepot.maxTotalHealth - 1,
      "control damaged the depot - the traced loop is not reproduced")
    assert(treatedDt.alive && treatedDt.hp >= Protoss.DarkTemplar.maxTotalHealth - 1,
      "treated blade took cannon fire on the ring - the go-around must stay out of the gun's ground")
  }
}
