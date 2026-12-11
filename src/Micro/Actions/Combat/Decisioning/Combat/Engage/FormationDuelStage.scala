package Micro.Actions.Combat.Decisioning.Combat.Engage

import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.Combat.Decisioning.Combat.Dress.{ApproachEnemyFormation}
import Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway.KiteAwayBehavior
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Utilities.{DispatchBand}

/**
 * Formation (second claim): a warrior the duel sends to fight with
 * nothing hittable and no contact dresses the line instead of
 * attack-moving - slots when scattered, hold when slotted, creep
 * when dressed with a target past the gun. Fires before Charge so the
 * hold owns outranged frames and the charge only sees duels. Never
 * dresses a kiting hull (owner order): KiteAway owns those frames, so
 * a hull the verdict sends away never steps back into its slot.
 */
private[Decisioning] object FormationDuelStage extends BehaviorStage("Formation", DispatchBand.Medium, UnitIntentionReason.Formation) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  // Any hull may form: the behavior gates the how below.
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = {
    // Yield receipt (owner order): a hull the verdict sends away never
    // steps back into its slot - change-only, one line per hull.
    if (appliesToUnit(unit) && KiteAwayBehavior.wantsKite(unit)) {
      Debugging.Probe.note("KiteGate", unit.id, "formation-yield")

      return false
    }

    appliesToUnit(unit)
  }
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
    UnitControl.claimedIf(ApproachEnemyFormation.run(unit, combat))
}
