package Micro.Actions.Combat.Decisioning.Combat.Engage

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.Combat.Decisioning.Combat.Dress.{ApproachEnemyFormation}
import Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway.KiteAwayBehavior
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Tactic.Squads.Decisions.MarchDress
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
    // No dressing a retreat (owner order, BetaStar flap): while the
    // army holds the retreat the duel never forms - the road home owns
    // those feet, never the dress line. First on purpose, ahead of
    // every gate below.
    if (Tactic.Squads.Decisions.RetreatVerdict.heldArmy(With.frame)) {
      Debugging.Probe.note("KiteGate", unit.id, "formation-retreat")

      return false
    }

    // No formation for fliers (owner order, repeated): slots and the
    // march to them are ground business - the march Walk and the mission
    // brains own flier feet instead. First on purpose, ahead of the kite
    // receipt below: fliers never reach game reads they cannot satisfy.
    // Change-only, one line per hull.
    if (unit.flying) {
      Debugging.Probe.note("KiteGate", unit.id, "formation-flier")

      return false
    }

    // No formation for Dark Templars (owner order): raiders duel
    // alone - the dress claiming their ready frames alternated with
    // the hunt and the blade went stop-start across the map
    // (BetaStar f8204/f9346). The brain owns DT feet outright.
    if (Protoss.DarkTemplar(unit)) {
      Debugging.Probe.note("KiteGate", unit.id, "formation-dt")

      return false
    }

    // Yield receipt (owner order): a hull the verdict sends away never
    // steps back into its slot - change-only, one line per hull.
    if (appliesToUnit(unit) && KiteAwayBehavior.wantsKite(unit)) {
      Debugging.Probe.note("KiteGate", unit.id, "formation-yield")

      return false
    }

    // No formation at nothing (owner order, BetaStar march-out): without
    // a visible enemy warrior inside fifteen tiles the line marches out
    // instead of dressing - the same horizon the march legs read, one
    // rule for the stage and the legs, one behavior in ladder and UMS.
    if (MarchDress.skipsFormation(Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.visible && e.unitClass.isWarrior))(
      unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity))) {
      Debugging.Probe.note("KiteGate", unit.id, "formation-far")

      return false
    }

    appliesToUnit(unit)
  }
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl =
    UnitControl.claimedIf(ApproachEnemyFormation.run(unit, combat))
}
