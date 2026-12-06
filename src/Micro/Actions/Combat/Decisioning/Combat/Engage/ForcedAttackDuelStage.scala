package Micro.Actions.Combat.Decisioning.Combat.Engage

import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat, EngageAdvance}
import Micro.Actions.UnitControl
import Micro.Agency.Commander
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Tactic.Squads.Decisions.{SquadState}
import Utilities.{DispatchBand}
import Debugging.{Probe}

/**
 * Forced attack (owner order, unit-state dispatch): the fight's last
 * word on the approach - a healthy warrior with a hittable victim
 * inside the forced band attacks instead of marching sideways to a
 * slot or terminus. Closing the last tiles deliberately starts the
 * firing solution; a march move only sidesteps it. A fight leg, never
 * a march leg: it fires only where the march releases the approach
 * (no duel advance, or Close squad-vetoed while the duel advances),
 * on the single forced-duel vintage the snapshot wrote - the window
 * the state, the brace and the old march leg all read. Releases the
 * shared brace like the old leg did, so no stale brace fires behind
 * a forced attack. Last in the Close phase: every duel close above
 * already declined, the march below never sees the frame.
 */
private[Decisioning] object ForcedAttackDuelStage extends BehaviorStage("ForceAttack", DispatchBand.Medium, UnitIntentionReason.Duel) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  // Any hull may force: the window gates the how below, never the kind.
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    val duelCannotClose = advance && ! Tactic.Squads.Decisions.SquadState.allows(unit, CloseDuelStage.name)
    val aimingVolley = DuelGate.aimingVolley(unit, combat)
    val meleeStatic = DuelGate.meleeStatic(unit, combat)
    if ( ! EngageAdvance.claimsForcedApproach(advance, duelCannotClose, DuelGate.preyDrive(unit), aimingVolley, meleeStatic)) return UnitControl.Declined
    if ( ! combat.forcedDuel || combat.forcedVictim.isEmpty) return UnitControl.Declined
    // Worth binds blades absolutely (owner order, ZealDrag_v_ZealDrag):
    // a melee hull forcing a kiting gun walks into fire it cannot
    // answer - the duel owns its no, like the Close charge below.
    // Ranged hulls keep forcing without it: the window starts their
    // firing solution, the volley gates judge the rest. Change-only.
    if (unit.unitClass.melee && ! DuelGate.tradeWorth(unit, combat, combat.forcedVictim)) {
      Debugging.Probe.note("CloseGate", unit.id, "force worth=false")

      return UnitControl.Declined
    }

    DuelGate.braceLatch(unit.id, fires = false, releases = true)

    unit.agent.act("ForceAttack")
    // Raw order when the gun is already hot: walking the last tile as
    // part of the attack order starts the windup at once instead of
    // move-cancelling it one frame later. Cooling guns keep the
    // deliberate close-in: walking in early only donates contact.
    Commander.attack(unit, combat.forcedVictim.get, skipCloseIn = unit.readyForAttackOrder(combat.forcedVictim.get))

    UnitControl.Claimed
  }
}
