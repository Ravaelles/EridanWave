package Micro.Actions.Commands

import Micro.Actions.UnitControl
import Micro.Actions.Action
import Micro.Agency.Commander
import Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway.KiteAwayBehavior
import Micro.Actions.Combat.Decisioning.Kiting.KiteProfiles
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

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
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.canAttack && unit.agent.toAttack.isDefined && survivesContact(unit) && ! KiteAwayBehavior.wantsKite(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def allowed(unit: FriendlyUnitInfo): Boolean =
    unit.canAttack && unit.agent.toAttack.isDefined && survivesContact(unit) && ! KiteAwayBehavior.wantsKite(unit)
  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    Commander.attack(unit)

    UnitControl.claimedIf(! unit.ready)
  }
}
