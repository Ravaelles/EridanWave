package Micro.Actions.Protoss.DarkTemplar

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.BehaviorContract
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Latch
import Utilities.?

/**
 * DT cannon avoidance (owner order, BetaStar double loss): a Dark
 * Templar absolutely never enters a completed enemy Photon
 * Cannon's ground. The first blade died walking into a cannon
 * it had not scouted; the second KNEW the position - fog of
 * war memory - and still walked to the old 7.15 standoff edge
 * (inside the cannon's eleven-tile eyes), where detection,
 * the nudge and the evade feed traded it to death in twelve
 * frames. One dedicated owner now: remembered completed
 * cannons (likelyStillThere, fog included) keep the blade
 * outside 7.3 tiles edge-to-edge - the same keep-out the army
 * holds - latched until clear past eight, stepping straight
 * back out whenever momentum carries it deeper. Inside the
 * ring it may still swipe prey already at its feet; it never
 * circles, pushes or hunts past the gun. Unfinished cannons
 * are neither guns nor eyes and stay prey for the snipe leg
 * above this one. Fliers and non-DTs never read it.
 */
object DTAvoidCannon extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.DarkTemplar(unit)

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Keep-out edge, in tiles (owner order): inside this of a
    * completed cannon the blade is on the gun's ground. */
  val keepOutTiles: Double = 7.3

  /** Release edge, in tiles: past this the hunt owns the blade
    * again - latch entry at the keep-out, release a stride past. */
  val releaseTiles: Double = 8.0

  /** Inside the keep-out (pure tiles for the suite). */
  def insideKeepOut(distTiles: Double): Boolean =
    distTiles < keepOutTiles

  private val avoiding = new Latch

  /** Latched avoid (per-unit state): enter sharp at the keep-out,
    * hold until clear past the release edge, so boundary
    * breathing never trades hold/step-out frames with the hunt. */
  def avoidLatched(unitId: Int, distTiles: Double): Boolean =
    avoiding(
      unitId,
      fires    = insideKeepOut(distTiles),
      releases = distTiles > releaseTiles,
      initial  = insideKeepOut(distTiles))

  def reset(): Unit = avoiding.reset()

  /** Completed remembered cannon (UnitInfo-level): unfinished
    * shells are prey ground, never keep-out ground. */
  def isCompletedCannon(u: UnitInfo): Boolean =
    Protoss.PhotonCannon(u) && ! DarkTemplarEvade.isUnfinished(DarkTemplarEvade.constructionPercent(u))

  /** Mean half-extent of a unit's box, in pixels (thin game seam,
    * same read as the standoff circle seam). */
  private def halfExtentPx(u: UnitInfo): Double =
    (u.unitClass.dimensionLeft + u.unitClass.dimensionRightExclusive +
      u.unitClass.dimensionUp + u.unitClass.dimensionDownExclusive) / 4.0

  /**
   * Ring slide (review fix): a blade whose goal stands past the
   * cannon walks ALONG the keep-out ring instead of holding face
   * to the gun forever - the tangent kernel from the standoff,
   * re-radiused to the keep-out edge (center distance carries
   * both boxes). Only while the straight road actually crosses
   * the ring; a clear segment declines and the caller holds.
   */
  private def slideAlongRing(unit: FriendlyUnitInfo, cannon: UnitInfo): Boolean = {
    val goal = unit.agent.toAttack.filter(_.alive).map(_.pixel)
      .orElse(unit.agent.destinationFinal.pixel)
    val ringPx = DarkTemplarStaticStandoff.circleRadiusPx(keepOutTiles, halfExtentPx(cannon), halfExtentPx(unit))
    goal.exists(g =>
      DarkTemplarStaticStandoff.beyondGun(cannon.pixelDistanceCenter(g) * Maff.inv32, keepOutTiles) &&
      DarkTemplarStaticStandoff.segmentBlocked(unit.pixel, cannon.pixel, ringPx, g)) match {
      case false => false
      case true =>
        val slide = DarkTemplarStaticStandoff.tangentPoint(unit.pixel, cannon.pixel, ringPx, goal.get)
        unit.agent.forceTo(?(slide.walkable, slide, slide.walkablePixel))
        Commander.move(unit)

        true
    }
  }

  /** Run (thin game seam): the nearest completed remembered cannon
    * within the latched ring owns the frame - prey at the blade's
    * feet dies first, deeper than the edge steps straight back
    * out to the ring, otherwise holds the ring. */
  def run(unit: FriendlyUnitInfo): Boolean = {
    if (unit.flying) return false

    Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && isCompletedCannon(e)))(
      unit.pixelDistanceEdge(_)).filter(cannon =>
      avoidLatched(unit.id, unit.pixelDistanceEdge(cannon) * Maff.inv32)).exists(cannon => {
      val distTiles = unit.pixelDistanceEdge(cannon) * Maff.inv32
      // Prey at the feet dies from the ring too: a worker crossing
      // the blade's reach is a free kill the hull already owns.
      val prey = Maff.minBy(unit.matchups.targetsInRange.filter(t =>
        Micro.Targeting.DarkTemplarTargets.isPrey(t.unitClass) && ! isCompletedCannon(t)))(_.totalHealth)
      prey match {
        case Some(victim) =>
          unit.agent.toAttack = Some(victim)
          unit.agent.act("DarkTemplarCannonAvoid")
          Commander.attack(unit)

          true
        case None =>
          unit.agent.toAttack = None
          unit.agent.act("DarkTemplarCannonAvoid")
          if (insideKeepOut(distTiles)) {
            val back = unit.pixel.project(cannon.pixel, -((keepOutTiles - distTiles) + 0.3) * 32.0)
            unit.agent.forceTo(?(back.walkable, back, back.walkablePixel))
            Commander.move(unit)
          } else if (! slideAlongRing(unit, cannon)) {
            Commander.hold(unit)
          }

          true
      }
    })
  }
}
