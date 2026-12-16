package Micro.Targeting.FiltersRequired

import Information.Battles.ArmyStrength
import Lifecycle.With
import Micro.Targeting.{CannonDiscipline, TargetFilter}
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.ForceGlobalAttack

/**
 * Cannon discipline (required filter, owner order, BetaStar grind):
 * a dragoon's Photon Cannon pick waits for +50% local combat eval -
 * the line chews what it can already hit instead of trading hulls
 * into an outranging gun. Globally weak lines chew only with a
 * crushing +100% local edge. Free shots stay legal: a cannon already
 * in our range dies to the volley it is eating. Dragoons own this
 * rule the way the wall-bust owns theirs; reavers keep their launch
 * band and other masonry keeps today's filters.
 */
object TargetFilterCannonDiscipline extends TargetFilter {

  override def legal(attacker: FriendlyUnitInfo, target: UnitInfo): Boolean = {
    if ( ! Protoss.Dragoon(attacker)) return true

    val localScore = attacker.combatEval() * 100.0
    val globalScore = ArmyStrength.score(
      With.battles.globalAttack.us.skimStrengthUnits,
      With.battles.globalAttack.enemy.skimStrengthUnits)
    CannonDiscipline.mayPickCannon(
      isCannon   = Protoss.PhotonCannon(target),
      advantaged = ForceGlobalAttack.staticAdvantaged(
        ForceGlobalAttack.globallyWeak(globalScore),
        CannonDiscipline.advantaged(localScore),
        localScore),
      inOurRange = attacker.inRangeToAttack(target))
  }
}
