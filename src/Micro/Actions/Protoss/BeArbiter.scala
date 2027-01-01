package Micro.Actions.Protoss

import Debugging.Visualizations.Forces
import Lifecycle.With
import Mathematics.{Maff, Separation}
import Mathematics.Physics.ForceMath
import Micro.Actions.Action
import Micro.Actions.Combat.Maneuvering.Retreat
import Micro.Actions.Combat.Tactics.Potshot
import Micro.Actions.Protoss.DarkTemplar.DTAvoidCannon
import Micro.Agency.Commander
import Micro.Coordination.Pathing.MicroPathing
import Micro.Heuristics.Potential
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Latch

/**
 * Arbiter driver (Fight chain, after Cast and BeFlier): spell
 * casting (Stasis) and flier fleeing outrank this brain by chain
 * order; inside it, the wounded-retreat leg outranks spreading,
 * and spreading (owner order 2026-12-27: junior Arbiters keep
 * 8 tiles from seniors, detector-spread style) outranks the
 * umbrella positioning below.
 */
object BeArbiter extends Action {

  override def allowed(unit: FriendlyUnitInfo): Boolean = Protoss.Arbiter(unit)
  
  protected def needsUmbrella(target: UnitInfo): Boolean = target.isNone(
    Protoss.Arbiter,
    Protoss.DarkTemplar,
    Protoss.Interceptor,
    Protoss.Observer)

  val cloakRadiusPixels: Int = 64

  /** Shield-wound floor for the retreat leg (owner order
    * 2026-12-26): an Arbiter with near-whole shields (wound at
    * most 4) does not flee - it holds the umbrella in place. */
  val shieldWoundRetreatMin: Double = 4.0

  /** Entanglement line for the retreat leg: inside this many
    * pixels of threat range the umbrella breaks off. */
  val retreatEntangledLine: Double = -16.0

  /** Retreat read (pure numbers for the suite): wounded past the
    * floor AND entangled inside the line. */
  def retreatApplies(shieldWound: Double, pixelsEntangled: Double): Boolean =
    shieldWound > shieldWoundRetreatMin && pixelsEntangled > retreatEntangledLine

  /** Retreat release (pure numbers for the suite, review fix):
    * near-whole shields again, or clearly clear of the threat ring
    * (8px past the entry line) - the band between holds the
    * previous side instead of flapping Retreat<->Umbrella as
    * shield regen and spacing forces oscillate both axes. */
  val retreatReleaseEntangledLine: Double = retreatEntangledLine - 8.0

  def retreatReleases(shieldWound: Double, pixelsEntangled: Double): Boolean =
    shieldWound <= shieldWoundRetreatMin || pixelsEntangled <= retreatReleaseEntangledLine

  /** Minimum spacing between Arbiters, in center tiles (owner
    * order 2026-12-27): junior hulls spread off seniors detector-
    * style so cloaks/stasis coverage does not stack on one point. */
  val spreadMinTiles: Double = 8.0

  /** Static-defense keep-out base, in edge tiles (owner order
    * 2027-01-01): Missile Turret / Photon Cannon / Spore Colony
    * range is seven tiles - the eye never closes inside this
    * plus its wound bonus. */
  val staticKeepOutTiles: Double = 7.5

  /** Keep-out radius for a wound bonus (pure tiles for the
    * suite): base plus unit.woundPercentBonus(0, 5) at the seam. */
  def staticKeepOutTilesFor(woundBonusTiles: Double): Double =
    staticKeepOutTiles + woundBonusTiles

  /** Inside-keep-out read (pure tiles for the suite). */
  def insideStaticKeepOut(nearestStaticTiles: Double, woundBonusTiles: Double): Boolean =
    nearestStaticTiles < staticKeepOutTilesFor(woundBonusTiles)

  /** Static-defense avoidance (owner order 2027-01-01, the
    * Corsair spore-clearance shape applied to the eye itself):
    * inside the keep-out ring of a complete enemy static
    * defense that can hit air, slide straight out to the ring
    * instead of drifting into range on umbrella positioning.
    * Runs after the retreat-latch poll, before every
    * positioning leg below. */
  private def avoidStaticDefense(unit: FriendlyUnitInfo): Boolean = {
    val woundBonusTiles = unit.woundPercentBonus(0.0, 5.0)
    Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.complete &&
        e.unitClass.isStaticDefense && e.unitClass.attacksAir))(
      b => unit.pixelDistanceEdge(b) * Maff.inv32)
      .exists(building => {
        val nearestTiles = unit.pixelDistanceEdge(building) * Maff.inv32
        if ( ! insideStaticKeepOut(nearestTiles, woundBonusTiles)) false
        else {
          // Ring geometry (review fix): the keep-out is an
          // EDGE distance - the destination center sits the
          // ring past both box halves, or the eye parks inside
          // the gun's reach; coincident centers fall back to
          // the safety direction.
          val ringPx = DTAvoidCannon.circleRadiusPx(
            staticKeepOutTilesFor(woundBonusTiles),
            DTAvoidCannon.halfExtentPx(building),
            DTAvoidCannon.halfExtentPx(unit))
          val dest =
            if (building.pixel.pixelDistance(unit.pixel) > 0)
              building.pixel.project(unit.pixel, ringPx).clamp(32)
            else
              building.pixel.project(unit.agent.safety, ringPx).clamp(32)
          unit.agent.act("ArbiterAvoidStatic")
          unit.agent.decision.set(dest)
          Commander.move(unit)
          true
        }
      })
  }

  private val retreating = new Latch

  def reset(): Unit = retreating.reset()

  override protected def perform(arbiter: FriendlyUnitInfo): Unit = {
    val retreat = retreating(arbiter.id,
      fires = retreatApplies(arbiter.shieldWound, arbiter.matchups.pixelsEntangled),
      releases = retreatReleases(arbiter.shieldWound, arbiter.matchups.pixelsEntangled))
    if (avoidStaticDefense(arbiter)) return

    if (retreat) {
      arbiter.agent.act("ArbiterRetreat")
      Retreat.delegate(arbiter)

      return
    }

    // Seniority total order (review fix): squadAge, then id - two
    // Arbiters joining the same frame both counted non-senior
    // under strict >, chasing the same umbrellable.
    val seniorArbiters                    = arbiter.alliesSquad.filter(u => Protoss.Arbiter(u) &&
      (u.squadAge > arbiter.squadAge || (u.squadAge == arbiter.squadAge && u.id < arbiter.id)))

    // Spread (owner order 2026-12-27): a junior Arbiter inside eight
    // tiles of a senior slides out along the ray (detector-spread
    // shape) instead of stacking cloaks on one point. Retreat above
    // and Cast/Stasis ahead of this brain in the Fight chain keep
    // precedence; exactly stacked hulls never claim move-to-self.
    val nearestSenior = Maff.minBy(seniorArbiters)(s => arbiter.pixelDistanceCenter(s.pixel) * Maff.inv32)
    var spreadClaimed = false
    nearestSenior
      .filter(senior => arbiter.pixelDistanceCenter(senior.pixel) * Maff.inv32 < spreadMinTiles)
      .foreach(senior => {
        val dest = Separation.awayFrom(arbiter.pixel, senior.pixel, spreadMinTiles).clamp(32)
        // Spread safety (review fix): never slide into enemy ground
        // coverage (the detector expansionDestAllowed lesson - the
        // front junior's ray points enemy-ward), and never claim a
        // clamped destination that fell back inside the gate.
        val destSafe = dest.tile.enemyRangeGround == 0 &&
          dest.pixelDistance(senior.pixel) >= (spreadMinTiles - 1.0) * 32.0
        if (dest != arbiter.pixel && destSafe) {
          arbiter.agent.act("ArbiterSpread")
          arbiter.agent.decision.set(dest)
          Commander.move(arbiter)
          spreadClaimed = true
        }
      })
    if (spreadClaimed) return

    val goal                              = arbiter.team.map(_.vanguardAll()).getOrElse(arbiter.agent.destinationNext())
    val goalDistanceSquared               = arbiter.pixelDistanceSquared(goal)
    val umbrellables                      = arbiter.alliesSquad.filter(needsUmbrella)
    val umbrellablesUncovered             = umbrellables.filterNot(u => seniorArbiters.exists(_.pixelDistanceCenter(u) < cloakRadiusPixels))
    val umbrellable                       = Maff.minBy(umbrellablesUncovered)(_.pixelDistanceSquared(goal))
    arbiter.agent.act("ArbiterUmbrella")
    arbiter.agent.station.set(umbrellable.map(_.pixel).getOrElse(arbiter.agent.destinationNext()))
    arbiter.agent.forces(Forces.travel)   = Potential.towardsDestination(arbiter)
    arbiter.agent.forces(Forces.spacing)  = Potential.hardAvoidThreatRange(arbiter)
    if (seniorArbiters.nonEmpty) {
      arbiter.agent.forces(Forces.threat) = ForceMath
        .sum(seniorArbiters.map(s => Potential.towardsUnit(arbiter, s, Math.min(0, arbiter.pixelDistanceCenter(s) - cloakRadiusPixels))))
        .clipAtMost(1.0)
    }
    MicroPathing.setWaypointForcefully(arbiter)
    if (arbiter.pixelDistanceCenter(arbiter.agent.destinationNext()) < 48 && arbiter.matchups.pixelsEntangled < 0) {
      Potshot.delegate(arbiter)
    }
    Commander.move(arbiter)
  }
}
