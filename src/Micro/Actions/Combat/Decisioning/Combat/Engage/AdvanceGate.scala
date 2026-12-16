package Micro.Actions.Combat.Decisioning.Combat.Engage

import Information.Battles.ArmyStrength
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Combat.{Combat, EngageAdvance}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.{ClusterPosture, MotionVerdict, RetreatVerdict, SquadRally, SuicideMission}
import Utilities.?

/**
 * Advance gate (owner order, FightFlow): who duels this frame - the
 * cluster posture, a suicide mission, an explicit yolo charge, the
 * latched feet-owner for postureless squads, or a committed UMS
 * duelist. One narrow seam (game reads) over one pure vote (suite),
 * so the march gate above and the technique below never disagree
 * about whose frame it is. CombatEngagement sequences, never votes.
 *
 * Frame menu (owner order: one question, one decider): every combat
 * frame answers exactly one posture, and legs only execute it - never
 * vote a second one. Fight hands the feet to the duel (Close, Volley,
 * Kite and the rest inside); Formation dresses, rallies and holds
 * slots (the Dress behavior owns all three); Rally rejoins the pack
 * centroid (loners past six tiles with fewer than two mates); Retreat
 * marches home on the held verdict. KiteAway stays a duel technique
 * inside Fight, never a top-level split. The vote below names the
 * posture, the probe chain shows it; execution migrates posture by
 * posture, each with its own A/B - never by rewriting the dispatch.
 */
object AdvanceGate {

  /** Frame posture (owner order): the only answers a frame may give. */
  sealed trait Posture { def key: String }

  case object Fight extends Posture { val key: String = "Fight" }

  case object Formation extends Posture { val key: String = "Formation" }

  case object Rally extends Posture { val key: String = "Rally" }

  case object Retreat extends Posture { val key: String = "Retreat" }

  /**
   * Posture vote (pure flags for the suite): survival first, then the
   * duel, then the rejoin, then the dress - one answer, no abstains.
   * The seam feeds it the advance vote above plus the straggler and
   * retreat reads; legs never re-derive it.
   */
  def decidePosture(advance: Boolean, straggler: Boolean, retreatHeld: Boolean): Posture =
    if (retreatHeld) Retreat
    else if (advance) Fight
    else if (straggler) Rally
    else Formation

  /**
   * Posture vote (pure flags for the suite): a posture reads its own
   * advance (suicide and yolo bypass, marching home vetoes, a quiet
   * drill vetoes everything) - without a posture the latched verdict
   * rides through the sim seesaw; a committed UMS duelist advances on
   * top of either vote. No game access - the seam feeds it live rows.
   */
  def decide(
    postureAdvances: Option[Boolean],
    suicideOrYolo: Boolean,
    marchHome: Boolean,
    held: MotionVerdict.Mode,
    fightConsensus: Boolean,
    committedAdvance: Boolean,
    drillQuiet: Boolean = false): Boolean =
    ! drillQuiet && ((postureAdvances match {
      case Some(advances) => (advances || suicideOrYolo) && ! marchHome
      case None           => EngageAdvance.posturelessAdvance(held, fightConsensus, marchHome)
    }) || committedAdvance)

  /**
   * Committed duelists advance while no retreat is held (owner
   * order): the sim forecasts trades, but a losing trade the unit can
   * kite is still a duel - without advance the technique never runs
   * and the march walks losing duels out of the map instead of kiting
   * them. Retreating units keep marching home. One behavior on
   * every map (conventions rule 31): the commit is the situation.
   */
  def committedAdvance(unit: FriendlyUnitInfo): Boolean =
    unit.agent.commit &&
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
    // Quiet drill stands the duel down (owner order): while the pack
    // forms with no contact the line dresses instead of dueling -
    // AdvanceGate never fights Formation over the opening, on every
    // map (conventions rule 31): drilling, unfought and untouched
    // is the whole gate.
    val drillQuiet = Tactic.Squads.MarchOrders.isDrilling(unit) &&
      ! unit.agent.shouldFight && unit.matchups.threatsInRange.isEmpty && unit.matchups.targetsInRange.isEmpty
    decide(
      posture.map(ClusterPosture.advances),
      SuicideMission.held(unit) || With.yolo.active,
      unit.squadIntent.marchHome,
      MotionVerdict.held(unit.id, With.frame),
      combat.fightConsensus,
      committedAdvance(unit),
      drillQuiet)
  }

  /**
   * Posture seam (thin game reads over the pure vote above): the
   * straggler read mirrors MarchLegs' rally leg bit for bit (six tiles,
   * fewer than two mates in two), so the vote and the feet never
   * disagree about who rejoins. Retreat reads the shared held verdict.
   */
  def posture(unit: FriendlyUnitInfo, advance: Boolean): Posture = {
    val straggler = unit.squad.exists(squad => {
      val pack = ?(unit.flying, squad.centroidAir, squad.centroidGround)
      val matesNear = squad.units.count(o => o != unit && o.alive && o.unitClass.isWarrior &&
        unit.tileDistanceCenter(o.pixel) < SquadRally.rallyPackMateTiles)
      SquadRally.shouldRallyPack(unit.pixelDistanceCenter(pack) * Maff.inv32, matesNear)
    })
    decidePosture(advance, straggler, RetreatVerdict.held(unit.id, With.frame))
  }
}
