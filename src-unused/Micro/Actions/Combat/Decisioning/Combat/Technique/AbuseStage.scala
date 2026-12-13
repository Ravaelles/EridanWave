package Micro.Actions.Combat.Decisioning.Combat.Technique

import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.Combat.Decisioning.Combat.Dress.DressSnapshot
import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques._
import Micro.Actions.Combat.Decisioning.Combat.Dress.{AbuseBehavior, ApproachEnemyFormation}
import Micro.Actions.Combat.Decisioning.Combat.Shared.{AttackIfReadyBehavior, VolleyHold}
import Micro.Actions.UnitControl
import Micro.Agency.Commander
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Utilities.DispatchBand
import Utilities.?

/**
 * Abuse owns range: kits that outrange the duel poke instead of
 * trading volleys. Only hulls the doctrine covers - the ladder
 * whitelists abusers, everyone else fights fair.
 */
@deprecated("Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.", "EridanWave-core")
private[Decisioning] object AbuseStage extends BehaviorStage("Abuse", DispatchBand.Medium, UnitIntentionReason.Duel) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.unitClass.abuseAllowed

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    // Core-cut 2026-12-12: disabled, micro core is Retreat/Formation/Dress/Engage.
    if (true) return UnitControl.Declined
    UnitControl.claimedIf(combat.technique == Abuse && advance && {
      // Winners plant (owner order): a duel billed three-to-two with
      // the longer gun and no blades on top shoots from the line
      // instead of poking - the poke's in-out cadence dithers against
      // fast closers and the won trade dies loading. Cooling hulls
      // keep the poke (the kite owns cooling feet); loaded hittable
      // guns plant through the shared volley verdict below.
      val plants = combat.target.exists(t => DressSnapshot.winsStanding(unit, t)) &&
        VolleyHold.shouldVolley(
          retreating = combat.shouldRetreat,
          cooldownLeft = unit.cooldownLeft,
          hasHittable = unit.matchups.targetsInRange.nonEmpty)
      if (plants) {
        if (AttackIfReadyBehavior.run(unit, combat)) true
        else { Commander.hold(unit); true }
      } else AbuseBehavior.run(unit, combat)
    })
  }
}
