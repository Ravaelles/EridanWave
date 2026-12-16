package Micro.Targeting.FiltersRequired

import Information.Battles.ArmyStrength
import Lifecycle.With
import Micro.Targeting.TargetFilter
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.ForceGlobalAttack
import Tactic.Squads.Decisions.RetreatHome
import Utilities.Latch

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
      val localScore = attacker.combatEval() * 100.0
      val globalScore = ArmyStrength.score(
        With.battles.globalAttack.us.skimStrengthUnits,
        With.battles.globalAttack.enemy.skimStrengthUnits)
      // Sunken proximity (owner order): a live colony inside
      // fifteen tiles raises the whole latch band fifty points.
      val sunkenNear = With.units.enemy.exists(e =>
        e.alive && Zerg.SunkenColony(e) &&
          attacker.pixelDistanceEdge(e) <= ForceGlobalAttack.sunkenNearTiles * 32.0)
      val latched = zergStaticPush(
        attacker.id,
        fires    = ForceGlobalAttack.zergStaticEnter(localScore, sunkenNear),
        releases = ForceGlobalAttack.zergStaticExit(localScore, sunkenNear),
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

    frame = With.frame
    forceActive = ForceGlobalAttack.shouldForce(
      enemyIsProtoss     = With.enemies.exists(_.isProtoss),
      enemyIsTerran      = With.enemies.exists(_.isTerran),
      haveDarkTemplar    = With.units.ours.exists(o => o.alive && Protoss.DarkTemplar(o)),
      enemyHasDetection  = With.units.enemy.exists(e => e.alive && e.isAny(Protoss.Observer, Terran.ScienceVessel)),
      macroGame          = ! RetreatHome.baselessMap)
    advantaged = ArmyStrength.score(
      With.battles.globalAttack.us.skimStrengthUnits,
      With.battles.globalAttack.enemy.skimStrengthUnits) >= ForceGlobalAttack.staticAttackScore
  }
}
