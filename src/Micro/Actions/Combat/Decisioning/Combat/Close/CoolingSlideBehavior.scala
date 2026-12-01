package Micro.Actions.Combat.Decisioning.Combat.Close

import Debugging.Visualizations.Forces
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Kiting.{KiteEngine, KiteProfiles}
import Micro.Agency.Commander
import Micro.Heuristics.Potential
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Micro.Actions.Combat.Decisioning.Combat.Shared.{VolleyDiscipline, AttackIfReadyBehavior}
import Micro.Actions.Combat.Decisioning.Combat.Combat

/**
 * Cooling slide (was the fallback branch of CombatEngagement.engage):
 * cooling units slide toward the target with urgency while soft-avoiding
 * threat range; loaded hulls with something hittable stand and fire
 * instead of shuffling. Fires when the weapon is not ready to approach
 * with, or loaded with a hittable target and no retreat to run.
 */
object CoolingSlideBehavior extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = slideEnabled
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /**
   * Kill-switch (owner order, temporarily off): the slide runs every
   * frame and donates the duel, so it stands down until diagnosed.
   * Flip back on to restore the terminal slide.
   */
  var slideEnabled: Boolean = false

  /**
   * Slide urgency (pure frames): elapsed share of the target domain's
   * cooldown - fresh shots push in, cooling guns hang back. The domain
   * matters, not the max of both: a split-cooldown hull must weight the
   * duel it fights, never the sharper half it cannot use. Floored at
   * one frame so a domain the hull cannot shoot never NaNs the forces.
   */
  def urgency01(cooldownMax: Int, cooldownLeft: Int): Double = {
    val domain = Math.max(1, cooldownMax)
    Math.max(0.0, (domain - cooldownLeft).toDouble / domain)
  }

  /**
   * Terminal volley (pure flags and frames for the suite): a repositioning
   * hull with a loaded gun and something hittable shoots instead of
   * shuffling - standing volleys used to die by design here (the
   * terminal only moved), never by cooldown. Retreating hulls keep
   * moving: the fallback potshot owns their shots, never this line.
   * This is the test that would have caught the silent duel. Answers
   * through the shared volley verdict now - one question, one owner.
   */
  def shouldVolley(retreating: Boolean, cooldownLeft: Int, hasHittable: Boolean): Boolean =
    VolleyDiscipline.shouldVolley(retreating, cooldownLeft, hasHittable)

  def run(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    if ( ! slideEnabled) return false

    unit.agent.act("CoolingSlide")
    // Bleeding hulls never start that volley with blades on top (owner
    // order, 1DragWounded): the fallback potshot below still spends
    // aimed shots, but the standing hold yields to footwork instead -
    // and only at the edge, never into contact.
    val nearestMeleeTiles = Maff.minBy(unit.matchups.threats.view.filter(t => t.likelyStillThere && t.unitClass.melee))(
      unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val profile = KiteProfiles.forUnit(unit)
    val dragoon = KiteProfiles.asDragoon(profile)
    val atEdge = combat.target.exists(t => profile.holdsTheEdge( unit.pixelDistanceEdge(t) * Maff.inv32, unit.pixelRangeAgainst(t) * Maff.inv32))
    if (shouldVolley(retreating = combat.shouldRetreat, cooldownLeft = unit.cooldownLeft, hasHittable = unit.matchups.targetsInRange.nonEmpty) && dragoon.holdsShot( unit.totalHealth, nearestMeleeTiles) && dragoon.plantsFromEdge( unit.totalHealth, nearestMeleeTiles, atEdge) &&
      combat.target.exists(t => VolleyDiscipline.geometricallyInRange(unit.pixelDistanceEdge(t), unit.pixelRangeAgainst(t)))) {
      if (AttackIfReadyBehavior.run(unit, combat)) return true
      // Loaded and hittable but not yet aimed: hold the volley instead
      // of footworking past it - same rule as the dance and the charge.
      Commander.hold(unit)

      return true
    }
    // Ghost hold: never walk a gun at a memory - a remembered mobile
    // target is not a direction, and the slide strands the hull out of
    // range in silence while the gun stays loaded. Blind hulls hold
    // instead. Buildings keep sliding: their remembered pixels do not
    // move, so the walk still arrives.
    val ghostTarget = combat.target.exists(t =>
      ! t.unitClass.isBuilding &&
        ! unit.matchups.targetsInRange.exists(_.id == t.id) &&
        (! t.likelyStillThere || ! t.visible))
    if (ghostTarget) {
      unit.agent.act("GhostHold")
      Commander.hold(unit)

      return true
    }

    val urgency = urgency01(
      combat.target.map(unit.cooldownMaxAgainst).getOrElse(unit.cooldownMaxAirGround),
      unit.cooldownLeft)
    // Haven't tried this out; might help with sliding into formation
    // engageFormation.flatMap(_(unit)).foreach(f => applyForce(Forces.travel, Potential.towards(unit, f)))
    // Loaded guns close at overwhelming pull: the shared towardsTarget attenuates
    // with distance, so a loaded hull balances threat-avoidance outside
    // its own reach and hovers there forever - loaded, silent, never
    // firing, while the ledger counts the moving. Matching the avoid
    // merely parks the equilibrium at the edge, so the close-in must
    // outpull it and step into range. Cooling hulls keep the attenuated
    // slide, and retreats, dogfights and bleeding hulls keep their own
    // legs.
    val closing = ! combat.shouldRetreat && unit.cooldownLeft <= 0 &&
      unit.matchups.targetsInRange.isEmpty &&
      dragoon.holdsShot( unit.totalHealth, nearestMeleeTiles) &&
      combat.target.exists(t => t.likelyStillThere && t.visible &&
        unit.pixelDistanceCenter(t.pixel) <= profile.chaseTiles * 32.0)
    val pull = if (closing) Potential.towards(unit, combat.target.get.pixel) * 1.5 else Potential.towardsTarget(unit)
    combat.maneuvers.applyForce(Forces.target,   pull * urgency)
    combat.maneuvers.applyForce(Forces.threat,   Potential.softAvoidThreatRange(unit))
    combat.maneuvers.applyForce(Forces.leaving,  Potential.towards(unit, unit.agent.safety) * combat.ground10 * (1 - urgency))
    combat.maneuvers.moveForcefully()
    true
  }
}
