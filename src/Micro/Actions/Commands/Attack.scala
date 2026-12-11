package Micro.Actions.Commands

import Lifecycle.With
import Micro.Actions.UnitControl
import Micro.Actions.Action
import Micro.Agency.Commander
import Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway.KiteAwayBehavior
import Micro.Actions.Combat.Decisioning.Kiting.KiteProfiles
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.SquadState

object Attack extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canAttack
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  // Dying dragoons never enter Attack (owner order, 1DragWounded):
  // below the contact-survival floor the hull cannot trade contact,
  // so standing to load and shoot donates it - kite or march, never
  // plant. wantsKite below answers the live verdict; this gate owns
  // the hopeless hulls outright.
  private def survivesContact(unit: FriendlyUnitInfo): Boolean =
    ! (Protoss.Dragoon(unit) && unit.totalHealth < KiteProfiles.DragoonVsDragoons.contactHp)
  // No attacks out of the drill (owner order, 15Drag_v_16Drag): while
  // the squad drills, no hull duels - a far designation never pulls a
  // hull out of the forming line through this sequential fallback. The
  // drill is time-bounded with contact release, retreats never drill,
  // and in-range volleys keep flowing through holds; only walked-out
  // duels stand down.
  private def drillHoldsAttack(unit: FriendlyUnitInfo): Boolean =
    unit.squad.exists(squad => SquadState.update(squad, With.frame) == SquadState.FormationPending)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.canAttack && unit.agent.toAttack.isDefined && survivesContact(unit) && ! KiteAwayBehavior.wantsKite(unit) && ! drillHoldsAttack(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def allowed(unit: FriendlyUnitInfo): Boolean =
    unit.canAttack && unit.agent.toAttack.isDefined && survivesContact(unit) && ! KiteAwayBehavior.wantsKite(unit) && ! drillHoldsAttack(unit)
  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    Commander.attack(unit)

    UnitControl.claimedIf(! unit.ready)
  }
}
