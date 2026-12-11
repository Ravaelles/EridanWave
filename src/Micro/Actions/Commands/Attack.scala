package Micro.Actions.Commands

import Lifecycle.With
import Micro.Actions.UnitControl
import Micro.Actions.Action
import Micro.Agency.Commander
import Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway.KiteAwayBehavior
import Micro.Actions.Combat.Decisioning.Combat.Dress.DressSnapshot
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
  // No attacks while the squad sets its formation (owner order,
  // 15Drag_v_16Drag): a hull in a drilling or formed-holding squad
  // never walks a far designation out - the feet stay with the line
  // (formation slots when dressed, march feet otherwise) instead of
  // trading the concave for a solo duel. Contact flips the squad to
  // Fighting by itself, retreats never form, and lone hulls keep
  // their duel (nothing to form with). The drill is time-bounded and
  // contact-released; Ready holding is the receive, never a parking
  // lot - the duel phases still advance a hull that is closing itself.
  private def formingHoldsAttack(unit: FriendlyUnitInfo): Boolean =
    ! DressSnapshot.isLone(unit) && unit.squad.exists(squad => {
      val state = SquadState.update(squad, With.frame)
      state == SquadState.FormationPending || state == SquadState.FormationReady
    })
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.canAttack && unit.agent.toAttack.isDefined && survivesContact(unit) && ! KiteAwayBehavior.wantsKite(unit) && ! formingHoldsAttack(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def allowed(unit: FriendlyUnitInfo): Boolean =
    unit.canAttack && unit.agent.toAttack.isDefined && survivesContact(unit) && ! KiteAwayBehavior.wantsKite(unit) && ! formingHoldsAttack(unit)
  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    Commander.attack(unit)

    UnitControl.claimedIf(! unit.ready)
  }
}
