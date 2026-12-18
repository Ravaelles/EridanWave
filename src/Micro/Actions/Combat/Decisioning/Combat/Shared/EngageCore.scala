package Micro.Actions.Combat.Decisioning.Combat.Shared

import Mathematics.Maff
import Micro.Actions.BehaviorContract
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway.KiteAwayBehavior
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Engage core (minimal-core phase 1, owner order): the basic
 * attack in one decision - shoot a loaded gun's victim in
 * reach, chase a distant or fleeing one, delegate a cooling
 * ranged hull's rim work to KiteAway, pass with no victim.
 * This replaces the Engage stage zoo (volley/formation/cooling/
 * contain/forced/rejoin stages + their gates) one deletion at
 * a time in phase 2; until then it stands beside the stack,
 * unwired, proven by its kernel suite and a scenario mirror.
 * Picking today is nearest hittable visible enemy; the shared
 * target ladder is adopted at wiring time (phase 2).
 */
object EngageCore extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.unitClass.isWarrior && ! unit.loaded

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** The one engage answer (pure flags for the suite). */
  sealed trait Move
  object Move {

    /** Victim in reach, gun ready: fire (nearest-shot take). */
    case object Shoot extends Move

    /** Victim distant or fleeing: attack-order chase onto it. */
    case object Chase extends Move

    /** Cooling ranged hull, victim in reach: KiteAway maneuvers. */
    case object Kite extends Move

    /** No victim: this leg wants nothing. */
    case object Pass extends Move
  }

  /** Engage read (pure flags for the suite): loaded in reach
    * shoots (even a fleeing victim - the shot is free), a
    * fleeing victim is chased before any kite, a cooling
    * grounded ranged hull in reach kites, everything else
    * with a victim chases (melee between swings included). */
  def decide(
      hasTarget: Boolean,
      inReach: Boolean,
      gunLoaded: Boolean,
      targetFleeing: Boolean,
      rangedGround: Boolean): Move =
    if ( ! hasTarget) Move.Pass
    else if (inReach && gunLoaded) Move.Shoot
    else if (targetFleeing) Move.Chase
    else if (rangedGround && inReach) Move.Kite
    else Move.Chase

  def run(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    if ( ! appliesToUnit(unit)) return false

    val target = Maff.minBy(unit.matchups.targets.view.filter(t =>
      t.alive && t.visible && unit.canAttack(t)))(unit.pixelDistanceEdge(_))

    target.exists(t => {
      val move = decide(
        hasTarget   = true,
        inReach     = unit.inRangeToAttack(t),
        gunLoaded   = unit.cooldownLeft == 0,
        targetFleeing = t.canMove && Maff.isTowards(unit.pixel, t.pixel, t.angleRadians),
        rangedGround  = ! unit.unitClass.melee && ! unit.flying)
      move match {
        case Move.Shoot =>
          NearestShot.take(unit, "EngageCore", Seq(t))
        case Move.Chase =>
          unit.agent.act("EngageCore")
          unit.agent.toAttack = Some(t)
          unit.agent.toAttackSource = "EngageCore"
          Commander.attack(unit, t)
          true
        case Move.Kite =>
          KiteAwayBehavior.run(unit, combat)
        case Move.Pass =>
          false
      }
    })
  }
}
