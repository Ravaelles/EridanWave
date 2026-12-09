package Micro.Actions.Combat.Decisioning.Combat.Engage

import Information.Battles.ArmyStrength
import Lifecycle.With
import Micro.Actions.Combat.Decisioning.Combat.{Combat, EngageAdvance}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.{ClusterPosture, MotionVerdict, RetreatVerdict, SuicideMission}

/**
 * Advance gate (owner order, FightFlow): who duels this frame - the
 * cluster posture, a suicide mission, an explicit yolo charge, the
 * latched feet-owner for postureless squads, or a committed UMS
 * duelist. One narrow seam (game reads) over one pure vote (suite),
 * so the march gate above and the technique below never disagree
 * about whose frame it is. CombatEngagement sequences, never votes.
 */
object AdvanceGate {

  /**
   * Advance vote (pure flags for the suite): a posture reads its own
   * advance (suicide and yolo bypass, marching home vetoes); without
   * a posture the latched verdict rides through the sim seesaw;
   * a committed UMS duelist advances on top of either. No game
   * access - the seam feeds it live rows.
   */
  def decide(
    postureAdvances: Option[Boolean],
    suicideOrYolo: Boolean,
    marchHome: Boolean,
    held: MotionVerdict.Mode,
    fightConsensus: Boolean,
    umsDuelistAdvances: Boolean): Boolean =
    (postureAdvances match {
      case Some(advances) => (advances || suicideOrYolo) && ! marchHome
      case None           => EngageAdvance.posturelessAdvance(held, fightConsensus, marchHome)
    }) || umsDuelistAdvances

  /**
   * Committed UMS duelists advance while no retreat is held (owner
   * order): the sim forecasts trades, but a losing trade the unit can
   * kite is still a duel - without advance the technique never runs
   * and the march walks losing duels out of the map instead of kiting
   * them. Retreating units keep marching home.
   */
  def umsDuelistsAdvance(unit: FriendlyUnitInfo): Boolean =
    With.umsMode && unit.agent.commit &&
      ! (RetreatVerdict.heldArmy(With.frame) && ! ClusterPosture.overrulesRetreat(
        unit.squad.flatMap(_.battlePosture),
        ArmyStrength.score(
          With.battles.globalAttack.us.skimStrengthUnits,
          With.battles.globalAttack.enemy.skimStrengthUnits)))

  /**
   * AdvanceGate needs eyes, in tiles (owner order, Drag_v_LingsUpg
   * endgame): with no visible enemy inside fifteen the duel owns
   * nothing - the march mill at the goal only trades the sweep for
   * posing. The stage stands down instead so WalkStage's roam (or the
   * tail) owns the frame.
   */
  val advanceEnemyTiles: Double = 15.0

  /** Eyes in range (pure tiles for the suite): a visible enemy this
    * close justifies the advance - anything farther belongs to the
    * sweep, never to the gate. */
  def enemyInAdvanceRange(distTiles: Double): Boolean =
    distTiles <= advanceEnemyTiles

  /**
   * AdvanceGate needs guns (owner order, Steamhammer zealot flap): with
   * no live visible enemy able to hit us inside fifteen tiles the duel
   * attack owns every frame - no slot dance, no formation, only engage.
   * Absolute tiles: a farther threat still dresses the line through its
   * own gates.
   */
  def enemyArmedNear(distTiles: Double): Boolean =
    distTiles <= advanceEnemyTiles

  /** Thin seam: reads the world, the vote decides. */
  def advance(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    val posture = unit.squad.flatMap(_.battlePosture)
    decide(
      posture.map(ClusterPosture.advances),
      SuicideMission.held(unit) || With.yolo.active,
      unit.squadIntent.marchHome,
      MotionVerdict.held(unit.id, With.frame),
      combat.fightConsensus,
      umsDuelistsAdvance(unit))
  }
}
