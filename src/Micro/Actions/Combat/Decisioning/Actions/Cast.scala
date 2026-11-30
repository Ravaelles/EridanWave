package Micro.Actions.Combat.Decisioning.Actions

import Micro.Actions.UnitControl
import Lifecycle.With
import Micro.Actions.Action
import Micro.Actions.Combat.Spells.Protoss._
import Micro.Actions.Combat.Spells.Spell
import Micro.Actions.Combat.Spells.Terran._
import ProxyBwapi.Races.Zerg
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object Cast extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.energyMax > 0
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.energyMax > 0
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true

  override def allowed(unit: FriendlyUnitInfo): Boolean = unit.energyMax > 0

  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    if (unit.cooldownSpell < With.latency.remainingFrames) {
      spells.foreach(_(unit))
    }
    // Energy-users fight only while one of our spells can fire: a dry
    // caster retreats instead of trading its cooldown for nothing. The
    // gate reads the spells' own caster and energy rules, so a new spell
    // needs zero edits here. Defiler and Queen have no Spell action yet,
    // so they keep the legacy energy rule instead of fighting dry.
    if (unit.ready && (spells.exists(_.isCaster(unit)) || Zerg.Defiler(unit) || Zerg.Queen(unit))) {
      val spellReady = spells.exists(_.canCast(unit))
      val legacyReady = (Zerg.Defiler(unit) || Zerg.Queen(unit)) &&
        unit.unitClass.spells.exists(s => s() && unit.energy >= s.energyCost - 2)
      unit.agent.decideFight(unit.agent.shouldFight && (spellReady || legacyReady))
    }
    UnitControl.Declined
  }

  val spells: Array[Action with Spell] = Array(
    Heal,
    Cloak,
    Yamato,
    Irradiate,
    DefensiveMatrix,
    PsionicStorm,
    Stasis,
    DisruptionWeb,
    MindControl,
    Maelstrom,
    Feedback,
    TacticalNuke,
    Lockdown
  )
}
