package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Protoss.DarkTemplar.DTAvoidCannon
import Micro.Formation.FormationExempt
import Micro.Actions.Protoss.BeDarkTemplar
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
    var shellFires: Int = 0
    private var lastX: Double = Double.NaN
    private var lastY: Double = Double.NaN
    private var stillCount: Int = 0

    override def direct(me: Body, world: World): Directive = {
      val still = me.x == lastX && me.y == lastY
      stillCount = if (still) stillCount + 1 else 0
      lastX = me.x
      lastY = me.y
      // The shipped fix as the treated/control split (review
      // fix): treated runs the DT brain (Stealth stands down
      // for brain-owned hulls, DTAvoidCannon owns the ring);
      // control runs the generic Stealth loop (detected inside
      // cannon sight -> all the way home, undetected -> walk
      // back in). Reverting the Stealth guard flips treated
      // into the control arm.
      val brainOwned = treated && FormationExempt.brainOwnedApplies(isDarkTemplar = me.kind == Protoss.DarkTemplar)
      if ( ! brainOwned) {
        val detected = me.dist(cannon) <= cannon.kind.sightPixels.toDouble
        if (detected) MoveTo(-700.0, 0.0)
        else {
          shellFires += 1
          Chase(depot)
        }
      } else {
        // Shipped DTAvoidCannon.run order: prey at the feet
        // (targetsInRange, no slack), step straight out when
        // inside the keep-out, slide along the ring toward a
        // blocked goal, ease out when rooted, else hold.
        val ringPx = DTAvoidCannon.circleRadiusPx(DTAvoidCannon.keepOutTiles, halfExtent(cannon.kind), halfExtent(me.kind))
        val edgeTiles = (me.dist(cannon) - halfExtent(cannon.kind) * 2 - halfExtent(me.kind) * 2) / 32.0
        val cannonPx = Pixel(cannon.x.toInt, cannon.y.toInt)
        val goalPx = Pixel(depot.x.toInt, depot.y.toInt)
        val mePx = Pixel(me.x.toInt, me.y.toInt)
        if (DTAvoidCannon.avoidLatched(11, edgeTiles, 0.0)) {
          // Edge->center conversion (shipped targetsInRange
          // is edge-based; engine range is center-based):
          // the depot's half-extent stands in for its box.
          if (me.dist(depot) <= me.rangeAgainst(depot) + halfExtent(depot.kind) * 2 + halfExtent(me.kind) * 2) {
            shellFires += 1
            MoveTo(depot.x, depot.y)
          } else if (DTAvoidCannon.insideKeepOut(edgeTiles, 0.0)) {
            val back = mePx.project(cannonPx, -((DTAvoidCannon.effectiveKeepOut(0.0) - edgeTiles) + 0.3) * 32.0)
            MoveTo(back.x.toDouble, back.y.toDouble)
          } else if (DTAvoidCannon.segmentBlocked(mePx, cannonPx, ringPx, goalPx)) {
            val slide = DTAvoidCannon.tangentPoint(mePx, cannonPx, ringPx, goalPx)
            MoveTo(slide.x.toDouble, slide.y.toDouble)
          } else if (me.dist(depot) <= BeDarkTemplar.shellingClaimTiles * 32.0) {
            // Segment clear: the shipped latch releases past
            // the ring (stillness ease-out) and the shelling
            // claim takes the building within claim reach -
            // mirrored as one step (system-equivalent order).
            shellFires += 1
            MoveTo(depot.x, depot.y)
          } else if (stillCount >= DTAvoidCannon.stillFrames) {
            val back = mePx.project(cannonPx, -DTAvoidCannon.stillStepTiles * 32.0)
            MoveTo(back.x.toDouble, back.y.toDouble)
          } else Hold
        } else MoveTo(depot.x, depot.y)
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
    assert(treatedDepot.hp < Terran.SupplyDepot.maxTotalHealth * 0.5,
      s"treated blade never worked the uncovered depot down (hp ${treatedDepot.hp.toInt})")
    assert(controlDepot.hp >= Terran.SupplyDepot.maxTotalHealth - 1,
      "control damaged the depot - the traced loop is not reproduced")
    assert(treatedDt.alive && treatedDt.hp >= Protoss.DarkTemplar.maxTotalHealth - 1,
      "treated blade took cannon fire on the ring - the go-around must stay out of the gun's ground")
  }
}
