package Micro.Targeting.FiltersRequired

import Information.Battles.ArmyStrength
import Lifecycle.With
import Micro.Targeting.TargetFilter
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.ForceGlobalAttack
import Tactic.Squads.Decisions.MarchDress
import Utilities.Latch

import scala.collection.mutable

/**
 * Forced-attack static discipline (required filter): while the unseen
 * blade forces the global attack, covered static defense is not an
 * objective without advantage - the army walks at units, workers and
 * bases instead of chewing a cannon line even. Free shots inside our own
 * range stay legal, and a static already hitting us answers itself.
 * Outside the force everything passes through untouched.
 */
object TargetFilterForceStatic extends TargetFilter {

  private var frame: Int = -1
  private var forceActive: Boolean = false
  private var advantaged: Boolean = false

  /**
   * Per-hull local eval, cached per frame (owner order, local +50%):
   * the +50% bar reads the fight at the hull, not the map - a far
   * push and the home guard never share one number. Same window and
   * the same warrior-plus-guns skim as the wall push.
   */
  private val localScores = new mutable.HashMap[Int, (Int, Double)]()

  private def localAdvantage(attacker: FriendlyUnitInfo): Double =
    localScores.get(attacker.id).filter(_._1 == With.frame).map(_._2).getOrElse {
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

  /**
   * Zerg static push latch, per hull (owner order): each hull commits
   * and stands down on its own local fight - same inputs per
   * (attacker, target) pair, so the vote is idempotent per frame.
   * Self-registers, cleared per game with the latch family.
   */
  private val zergStaticPush = new Latch

  override def legal(attacker: FriendlyUnitInfo, target: UnitInfo): Boolean = {
    if ( ! target.unitClass.isStaticDefense) return true

    refresh()
    // Zerg static discipline (owner order): covered masonry waits for a
    // real line advantage - the line chews what it can already hit
    // instead of walking into a Sunken line piecemeal. Same free-shot
    // principle as the force above.
    if (forceActive)
      ForceGlobalAttack.mayHitStatic(
        forceActive             = true,
        targetIsStaticDefense   = true,
        advantaged              = advantaged,
        inOurRange              = attacker.inRangeToAttack(target))
    else {
      // Local +50% (owner order): the bar reads the fight at the hull.
      // Globally weak lines chew only with a crushing +100% local edge.
      val localScore = localAdvantage(attacker)
      val globalScore = ArmyStrength.score(
        With.battles.globalAttack.us.skimStrengthUnits,
        With.battles.globalAttack.enemy.skimStrengthUnits)
      val latched = zergStaticPush(
        attacker.id,
        fires    = ForceGlobalAttack.zergStaticEnter(localScore),
        releases = ForceGlobalAttack.zergStaticExit(localScore),
        initial  = false)
      ForceGlobalAttack.mayHitZergStatic(
        vsZerg      = With.enemies.exists(_.isZerg),
        advantaged  = ForceGlobalAttack.staticAdvantaged(
          ForceGlobalAttack.globallyWeak(globalScore),
          latched,
          localScore),
        inOurRange  = attacker.inRangeToAttack(target))
    }
  }

  private def refresh(): Unit = {
    if (frame == With.frame) return

    if (With.frame < frame) localScores.clear()
    frame = With.frame
    forceActive = ForceGlobalAttack.shouldForce(
      enemyIsProtoss     = With.enemies.exists(_.isProtoss),
      enemyIsTerran      = With.enemies.exists(_.isTerran),
      haveDarkTemplar    = With.units.ours.exists(o => o.alive && Protoss.DarkTemplar(o)),
      enemyHasDetection  = With.units.enemy.exists(e => e.alive && e.isAny(Protoss.Observer, Terran.ScienceVessel)),
      macroGame          = ! With.umsMode)
    advantaged = ArmyStrength.score(
      With.battles.globalAttack.us.skimStrengthUnits,
      With.battles.globalAttack.enemy.skimStrengthUnits) >= ForceGlobalAttack.staticAttackScore
  }
}
