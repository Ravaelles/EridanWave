package Micro.Actions.Commands

import Lifecycle.With
import Micro.Actions.UnitControl
import Micro.Actions.Action
import Micro.Agency.Commander
import Micro.Actions.Combat.Decisioning.Combat.Kernels.TechniqueLadder
import Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway.KiteAwayBehavior
import Micro.Actions.Combat.Decisioning.Kiting.KiteProfiles
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object Attack extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canAttack
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  // No far duels (owner order, 15Drag_v_16Drag): on UMS a hull with no
  // attackable enemy inside thirteen tiles never enters Attack - the
  // formation owns those frames instead of a walk at a far designated
  // victim. One bar with the technique ladder, so the action and the
  // dispatch never disagree about whose frame a far victim owns.
  // Ladder keeps today's chase (needs its own owner call).
  def hasAttackableNear(unit: FriendlyUnitInfo): Boolean =
    ! With.umsMode || unit.matchups.targets.exists(t => t.alive && unit.pixelDistanceEdge(t) <= TechniqueLadder.farDuelTiles * 32.0)
  // Dying dragoons never enter Attack (owner order, 1DragWounded):
  // below the contact-survival floor the hull cannot trade contact,
  // so standing to load and shoot donates it - kite or march, never
  // plant. wantsKite below answers the live verdict; this gate owns
  // the hopeless hulls outright.
  private def survivesContact(unit: FriendlyUnitInfo): Boolean =
    ! (Protoss.Dragoon(unit) && unit.totalHealth < KiteProfiles.DragoonVsDragoons.contactHp)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.canAttack && unit.agent.toAttack.isDefined && survivesContact(unit) && ! KiteAwayBehavior.wantsKite(unit) && hasAttackableNear(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def allowed(unit: FriendlyUnitInfo): Boolean =
    unit.canAttack && unit.agent.toAttack.isDefined && survivesContact(unit) && ! KiteAwayBehavior.wantsKite(unit) && hasAttackableNear(unit)
  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    Commander.attack(unit)

    UnitControl.claimedIf(! unit.ready)
  }
}
