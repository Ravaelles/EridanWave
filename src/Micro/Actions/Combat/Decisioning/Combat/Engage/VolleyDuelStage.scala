package Micro.Actions.Combat.Decisioning.Combat.Engage

import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.UnitControl
import Micro.Agency.Commander
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Utilities.{DispatchBand}
import Micro.Actions.Combat.Decisioning.Combat.Shared.{VolleyHold, AttackIfReadyBehavior}
import Micro.Actions.Combat.Decisioning.Kiting.KiteVolley
import Tactic.Squads.Decisions.SuicideMission

/**
 * Loaded volley first (owner order, FightFlow SHOOT): a loaded gun
 * with the designated victim truly in range holds instead of
 * charging, kiting or pushing - volleys fire from the line, feet
 * stay out of it. Cooling guns, retreating hulls and victimless
 * frames keep the legs below. Non-dancers only: Wraiths and Mutalisks
 * dance through SuperKite instead of planting.
 */
private[Decisioning] object VolleyDuelStage extends BehaviorStage("Volley", DispatchBand.Medium, UnitIntentionReason.Duel) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  // Any hull may plant except the dancers: their air dance owns the
  // frame through SuperKite instead.
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = ! unit.isAny(Terran.Wraith, Zerg.Mutalisk)

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    // Stand and shoot (owner order): a loaded gun with the designated
    // victim truly in range holds instead of charging or pushing -
    // volleys fire from the line, feet stay out of it. Cooling guns,
    // retreating hulls and victimless frames keep the old legs below.
    // Reads the shared vintage on Combat: the march gate above holds
    // for exactly the volleys this gate spends, never for grid blips.
    // Permission runs through the single gate (rule 11): vetoed
    // volleys (one-touch, blown slowlot margin) never reach the order.
    if (VolleyHold.isAllowedToVolley(
      retreating = combat.shouldRetreat,
      cooldownLeft = unit.cooldownLeft,
      designatedInRange = combat.designatedInRange,
      oneTouchVeto = DuelGate.oneTouchVeto(unit, combat.target),
      marginHold = combat.marginHold,
      crowdedHold = combat.crowdedHold)) {
      if (AttackIfReadyBehavior.run(unit, combat)) {
        return UnitControl.Claimed
      }

      Commander.hold(unit)

      return UnitControl.Claimed
    }

    // Plant instead of chasing past the shot (owner order, 16Drag_v_16Drag):
    // a healthy loaded dragoon in a live non-masonry duel with a warrior
    // hittable holds and spends instead of marching past the volley -
    // the Shoot phase runs for every state, so this catches the loaded
    // walks the duel legs below never see (designated out of reach while
    // someone else stands hittable). Scouts and suicide missions keep
    // their orders; the walk resumes on its own once the gun cools.
    // (Same bar as the Attack action; one knob in KiteVolley.)
    if ( ! unit.agent.isScout && ! Tactic.Squads.Decisions.SuicideMission.assign(unit) && KiteVolley.plantsInsteadOfChasing(
      Protoss.Dragoon(unit),
      unit.totalHealth,
      unit.cooldownLeft,
      unit.agent.shouldFight,
      combat.target.exists(t => t.alive && ! t.unitClass.isBuilding),
      unit.matchups.targetsInRange.exists(_.unitClass.isWarrior)) && ! combat.marginHold && ! combat.crowdedHold) {
      Commander.hold(unit)
      Debugging.Probe.note("Plant", unit.id, "plantvolley")

      return UnitControl.Claimed
    }

    UnitControl.Declined
  }
}
