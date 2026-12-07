package Micro.Actions.Combat.Decisioning.Combat.Engage

import Debugging.Probe
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.BehaviorContract
import Micro.Actions.Combat.Decisioning.Combat.{Combat, UnitState}
import Micro.Actions.Combat.Decisioning.Combat.Shared.GuardBreak
import Micro.Agency.Commander
import ProxyBwapi.Orders
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.SquadState
import Tactic.Squads.MarchOrders

/**
 * Engagement tail (owner order): whoever the dispatch leaves behind
 * cools down through it - vs Zerg and Terran it stands down and the
 * frame falls through to whoever runs after Combat, exactly like the
 * old dispatch tail did. Cover, never doctrine: the dispatch owns
 * every claimed frame, so this only fires where nothing claimed.
 * CombatEngagement sequences, never covers.
 */
object EngagementTail extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /**
   * Tail net (verbatim terminal): stale-guard cover, then the
   * designated-victim cover, then the explicit hold in contact.
   * Returns whether the tail claimed the frame.
   */
  def run(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean, unitState: UnitState): Boolean = {
    // Stale-guard cover (owner order, Dragoons_v_Zealots): an unclaimed
    // warrior still holding its spawn PlayerGuard order with something
    // hittable attacks the nearest hittable foe instead of standing
    // through the frame. The act credits GuardBreak and the probe names
    // the last owner, so the stall stays counted while the deeper
    // unclaimed-frame hole is diagnosed. Never retreats, never boards,
    // never touches workers.
    val guardVictim = Maff.minBy(unit.matchups.targetsInRange)(unit.pixelDistanceEdge)
    val guardBroken = guardVictim.exists(victim =>
      GuardBreak.shouldBreak(
        isWarrior = unit.unitClass.isWarrior,
        loaded = unit.loaded,
        hasGuardOrder = unit.order == Orders.PlayerGuard,
        retreating = combat.shouldRetreat,
        hasHittable = true,
        totalHealth = unit.totalHealth,
        contactHp = GuardBreak.guardBreakContactHp) && {
        Probe.note("GuardBreak", unit.id, s"last=${unit.agent.lastAction.getOrElse("none")} order=${unit.order} target=$victim")
        unit.agent.act("GuardBreak")
        Commander.attack(unit, victim)
        true
      })
    // Live victims only (owner order): a stale fog memory or a
    // corpse never earns a walk - the tail would chase a ghost out
    // of the line instead of holding the concave. Edge-based
    // distance, the same vintage the forced window reads.
    val forceVictim = combat.target.filter(t => t.alive && t.visible &&
      GuardBreak.shouldForceDesignated(
        isWarrior = unit.unitClass.isWarrior,
        canMove = unit.canMove,
        advance = advance,
        mayFight = unit.squad.map(s => SquadState.mayFight(s, With.frame)).getOrElse(true),
        drilling = MarchOrders.isDrilling(unit),
        retreating = combat.shouldRetreat,
        totalHp = unit.totalHealth,
        designatedBeyondTiles = unit.pixelsToGetInRange(t) * Maff.inv32))
    // Designated-victim cover (owner order, 4+3Zeal): an unclaimed
    // hull with a designated victim just out of reach walks it down
    // instead of posing - the duel abstained and the march never
    // picked it up, but the pick sits two tiles out. Closein walk,
    // never a chase order: attack orders follow deserters out of the
    // line and feed the grind piecemeal (A/B: direct attacks fed lone
    // chasers, k2), while a firing position holds the concave.
    // Drilling hulls hold the line instead. Same cover shape as the
    // guard break: only unclaimed frames, act names the owner.
    val forceBroken = forceVictim.exists(victim => {
      Probe.note("DesignatedAttack", unit.id, s"last=${unit.agent.lastAction.getOrElse("none")} order=${unit.order} target=$victim")
      unit.agent.act("DesignatedAttack")
      Commander.attack(unit, victim)

      true
    })
    val tailClaimed = guardBroken || forceBroken || (SquadState.allows(unit, CoolingSlideDuelStage.name) && CoolingSlideDuelStage.shouldRun(unit, combat, advance).claimed)
    if ( ! tailClaimed) {
      Probe.note("Duel", unit.id, s"terminal-declined advance=$advance tech=${combat.technique}")
      // Explicit hold in contact (owner order, unit-state dispatch):
      // the state owned the frame, the family abstained, the tail
      // abstained too, and a live visible warrior stands inside our
      // reach plus two - the hull keeps its orders instead of falling
      // through to whoever runs after Combat. Probe only, never an
      // order: issuing here would cancel the firing solution the
      // volley above may spend next frame. Change-only. Same vintage
      // the snapshot wrote, never a second read.
      if (combat.foeNearContact)
        Probe.note("UnitHold", unit.id, s"contact-abstain state=${unitState.key}")
    }

    tailClaimed
  }
}
