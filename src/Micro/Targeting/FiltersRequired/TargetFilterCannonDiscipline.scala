package Micro.Targeting.FiltersRequired

import Information.Battles.ArmyStrength
import Lifecycle.With
import Micro.Targeting.{CannonDiscipline, TargetFilter}
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.ForceGlobalAttack
import Tactic.Squads.Decisions.MarchDress

import scala.collection.mutable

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

  /**
   * Per-hull local eval, cached per frame (owner order, local +50%):
   * the bar reads the fight at the hull, not the map. Same window and
   * the same warrior-plus-guns skim as the wall push.
   */
  private val localScores = new mutable.HashMap[Int, (Int, Double)]()
  private var frame: Int = -1

  private def localAdvantage(attacker: FriendlyUnitInfo): Double =
    localScores.get(attacker.id).filter(_._1 == With.frame).map(_._2).getOrElse {
      if (With.frame < frame) localScores.clear()
      frame = With.frame
      val us = attacker.matchups.alliesInclSelf.view.filter(o =>
        o.alive && o.unitClass.isWarrior &&
          attacker.pixelDistanceEdge(o) <= MarchDress.pushLocalTiles * 32.0).map(_.subjectiveValue).sum
      val foe = attacker.matchups.enemies.view.filter(e =>
        e.alive && (e.unitClass.isWarrior || e.unitClass.isStaticDefense) &&
          attacker.pixelDistanceEdge(e) <= MarchDress.pushLocalTiles * 32.0).map(_.subjectiveValue).sum
      val score = ArmyStrength.score(us, foe)
      localScores(attacker.id) = (With.frame, score)
      score
    }

  override def legal(attacker: FriendlyUnitInfo, target: UnitInfo): Boolean = {
    if ( ! Protoss.Dragoon(attacker)) return true

    val localScore = localAdvantage(attacker)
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
