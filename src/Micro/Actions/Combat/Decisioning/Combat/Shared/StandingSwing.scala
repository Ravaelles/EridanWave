package Micro.Actions.Combat.Decisioning.Combat.Shared

import Mathematics.Maff
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.PackCohesion

/**
 * Standing swing (owner order, BetaStar): a hull the pack-cohesion
 * recall would walk home - past five tiles of the anchor, or mateless
 * - with a hittable enemy already inside its own weapon reach does
 * not walk: it swings. The trace showed a Zealot standing beside a
 * Dragoon, back turned to the rally centroid, taking free shots
 * frame after frame (ForceRally/CoherePack alternating with the
 * march's Rallying to pack centroid): both rally writers now stand
 * down on the in-range flag (the PackCohesion kernel row), and this
 * leg - running in the Dodge pre-gate, ahead of every gait - issues
 * the actual attack so no phase table can starve it. Retreating
 * verdicts keep their flee (the swing never pins a hull meant to
 * run); solo doctrines keep their own brains (the rider and the
 * blade never reach this dispatch, and the gate says so anyway).
 * The recall latch is ticked here with the no-victim inputs - the
 * would-be verdict; the march and duel writers tick it again with
 * the victim flag and stand down, so the latch ends the frame
 * released and the walk re-enters once the reach clears.
 */
object StandingSwing extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.unitClass.isWarrior && unit.canMove
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  def run(unit: FriendlyUnitInfo, retreating: Boolean): Boolean = {
    if (retreating) return false
    if (unit.flying || ! unit.unitClass.isWarrior || ! unit.canMove || unit.loaded) return false
    if (Protoss.Reaver(unit) || Protoss.DarkTemplar(unit)) return false
    if (unit.agent.spellIntent.isDefined) return false

    val victims = unit.matchups.targetsInRange.view.filter(unit.canAttack(_)).toVector
    if (victims.isEmpty) return false

    val squad = unit.squad.getOrElse(return false)
    val anchor = PackCohesion.recallDestination(squad, unit)
    val inSlot = unit.stationEngage.exists(station =>
      unit.pixelDistanceCenter(station) * Maff.inv32 <= PackCohesion.slotExemptTiles)
    val nearestMateTiles = squad.units.view.filter(o => o != unit && o.alive && o.unitClass.isWarrior)
      .map(o => unit.tileDistanceCenter(o.pixel)).reduceOption(_ min _)
      .getOrElse(Double.PositiveInfinity)
    val recallWouldFire = PackCohesion.holdRejoin(
      unit.id,
      retreating = false,
      inSlot,
      unit.pixelDistanceCenter(anchor) * Maff.inv32,
      nearestMateTiles,
      unit.combatEval() * 100.0,
      hasTargetInRange = false)
    if ( ! recallWouldFire) return false

    NearestShot.take(unit, "StandingSwing", victims)
  }
}
