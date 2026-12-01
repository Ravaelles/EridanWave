package Micro.Actions.Combat.Decisioning.Combat.Dress

import Lifecycle.With
import Mathematics.Maff
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.{ClusterCohesion, MotionVerdict, SquadRally, SuicideMission}
import Utilities.Latch
import Utilities.?
import Micro.Actions.Combat.Decisioning.Combat.Combat

/**
 * Cluster rejoin (one question: has this warrior drifted past fourteen
 * tiles from its centroid?): a warrior moving without a victim, neither
 * retreating nor cooling under fire, never drifts past fourteen tiles
 * from its cluster's centroid. Warriors only; the explicit orders, the
 * battle state and the contact exemptions gate below.
 */
object ClusterRejoinBehavior extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    Micro.Actions.UnitSubsets.LineArmy.contains(unit.unitClass) && ! unit.loaded
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    Micro.Actions.UnitSubsets.LineArmy.contains(unit.unitClass) && ! unit.loaded
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /**
   * Operate latch (auto-registered, reset per game): the chase and the
   * leash share one actuator, so a raw eight-tile boundary trades the
   * blade every few frames instead of committing to either leg.
   */
  private val operateLatch = new Latch

  def run(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    val squad = unit.squad.getOrElse(return false)
    if (unit.agent.isScout || unit.agent.commit || With.yolo.active || SuicideMission.held(unit)) return false
    // Lone raiders never rejoin: hunters, skirmishers, transports and
    // eyes do not fight in the pack line, so the centroid means nothing
    // to them - E_16:11:02 showed a Templar traded every other frame
    // against its own hunt before this gate existed.
    if ( ! Micro.Actions.UnitSubsets.LineArmy.contains(unit.unitClass)) return false
    if (unit.loaded) return false
    // Loaded casters hold the front, never rejoin it: yanking a
    // near-double-cast Templar back to the centroid every other frame
    // means it never reaches storm range in the first place (owner
    // order: always close to the most forward units on 120+ energy).
    // Ladder only, like the push itself - UMS keeps today's legs.
    if ( ! With.umsMode && Protoss.HighTemplar(unit) && SquadRally.shouldPush(unit.energy)) return false
    // A committed cast walk owns the frame: yanking a Templar with a
    // picked victim back to the centroid every other frame means the
    // four-frame stand never happens and a full battery circles forever.
    // The squadIntent expires on its own if the walk goes stale, and the
    // rejoin resumes - no stuck casters.
    if (unit.agent.spellIntent.isDefined) return false

    // Catch-up owns trailing reinforcements (owner order: one decider
    // for join-vs-rejoin): a hull the march sprints at the pack never
    // walks home through the duel on the same frame - the two latches
    // trade it every other frame instead of committing to either leg
    // (ladder Crona: CatchUp/ForceRejoin alternating for 2000+ frames
    // while the pack fought without it). Same latch and same anchor
    // math as the march gate, so gate and leg agree by construction.
    // The rejoin keeps every other shape: the march never sprints
    // scouts, suicides, loaded hulls or non-warriors home.
    val (catchUpAnchor, alphaAnchorTiles) = Tactic.Squads.MarchOrders.catchUpAnchors()
    if (Tactic.Squads.Decisions.CatchUpMarch.catchUp(
      unit.id,
      Tactic.Squads.Decisions.CatchUpMarch.behindAlphaTiles(unit, catchUpAnchor, alphaAnchorTiles))) return false

    val centroid = ?(unit.flying, squad.centroidAir, squad.centroidGround)
    val contactTiles = 2.0
    val distTiles = unit.pixelDistanceCenter(centroid) * Maff.inv32
    val hasLocalContact = unit.matchups.enemies.exists(e => unit.pixelDistanceEdge(e) < unit.pixelRangeMax + contactTiles * 32.0)
    val verdictDuel = Tactic.Squads.Decisions.MotionVerdict.held(unit.id, With.frame) == Tactic.Squads.Decisions.MotionVerdict.Duel
    // Forced return (owner order): past eight tiles a lone chase is a
    // donation, victim or not - the hull walks home even with a victim
    // assigned instead of dueling alone a screen away. Clears the stale
    // pick so the chase cannot drag it straight back out; the release
    // band below re-arms the duel once the hull is back inside.
    if (operateLatch(unit.id,
      fires = ClusterCohesion.mustRejoin(
        isWarrior         = unit.unitClass.isWarrior,
        retreating        = combat.shouldRetreat,
        coolingUnderFire  = unit.cooldownLeft > 0 && unit.matchups.threatsInRange.nonEmpty,
        inBattle          = unit.battle.isDefined,
        macroGame         = ! With.umsMode,
        hasLocalContact   = hasLocalContact,
        verdictDuel       = verdictDuel,
        distTiles         = distTiles),
      releases = distTiles < ClusterCohesion.operateReleaseTiles)) {
      unit.agent.act("ForceRejoin")
      unit.agent.toAttack = None
      unit.agent.toAttackSource = ""
      unit.agent.forceTo(centroid)
      Commander.move(unit)

      return true
    }

    if ( ! ClusterCohesion.shouldRejoin(
      isWarrior         = unit.unitClass.isWarrior,
      hasTarget         = unit.agent.toAttack.isDefined,
      retreating        = combat.shouldRetreat,
      coolingUnderFire  = unit.cooldownLeft > 0 && unit.matchups.threatsInRange.nonEmpty,
      inBattle          = unit.battle.isDefined,
      macroGame         = ! With.umsMode,
      hasLocalContact   = hasLocalContact,
      verdictDuel       = verdictDuel,
      distTiles         = distTiles)) return false

    unit.agent.act("ClusterRejoin")
    unit.agent.forceTo(centroid)
    Commander.move(unit)

    true
  }
}
