package Micro.Actions.Combat.Decisioning.Combat

import Micro.Actions.Combat.Decisioning.Combat.Engage.{CloseDuelStage, ClusterRejoinStage, FormationDuelStage, VolleyDuelStage}
import Micro.Actions.Combat.Decisioning.Combat.Technique.{ForceRallyToPackStage, RetreatStage, WalkStage}
import org.scalatest.funsuite.AnyFunSuite

/**
 * State-exclusive walk: the dispatcher runs the pre-gates first, then
 * only the state's own family in table order - no hint, no fallback
 * into alien phases. A fighting hull never marches, a kiting hull
 * never dresses, an advancing hull never duels. The walk-technique
 * exemption keeps the old Dodge-plus-March gait whatever the state
 * says: the march gait never duels past its victims.
 */
class FightDispatcherSuite extends AnyFunSuite {

  test("fighting walks survival, then shoot and close - no dress, no march") {
    val walked = FightDispatcher.groupsFor(UnitState.Fighting, walkTechnique = false).map(_._1)
    assert(walked == Vector(FightPhase.Dodge, FightPhase.Retreat, FightPhase.Shoot, FightPhase.Close))
  }

  test("kiting walks survival, then kite alone") {
    val walked = FightDispatcher.groupsFor(UnitState.Kiting, walkTechnique = false).map(_._1)
    assert(walked == Vector(FightPhase.Dodge, FightPhase.Retreat, FightPhase.Kite))
  }

  test("closing walks survival, then close") {
    val walked = FightDispatcher.groupsFor(UnitState.Closing, walkTechnique = false).map(_._1)
    assert(walked == Vector(FightPhase.Dodge, FightPhase.Retreat, FightPhase.Close))
  }

  test("advancing walks survival, then dress and march - no duel") {
    val walked = FightDispatcher.groupsFor(UnitState.Advancing, walkTechnique = false).map(_._1)
    assert(walked == Vector(FightPhase.Dodge, FightPhase.Retreat, FightPhase.Dress, FightPhase.March))
  }

  test("fleeing walks survival only - no duel, no dress, no march") {
    val walked = FightDispatcher.groupsFor(UnitState.Fleeing, walkTechnique = false).map(_._1)
    assert(walked == Vector(FightPhase.Dodge, FightPhase.Retreat))
  }

  test("idle walks survival, then march only") {
    val walked = FightDispatcher.groupsFor(UnitState.Idle, walkTechnique = false).map(_._1)
    assert(walked == Vector(FightPhase.Dodge, FightPhase.Retreat, FightPhase.March))
  }

  test("the walk gait keeps dodge plus march whatever the state says") {
    Seq(UnitState.Fighting, UnitState.Kiting, UnitState.Closing, UnitState.Advancing, UnitState.Fleeing).foreach(state =>
      assert(FightDispatcher.groupsFor(state, walkTechnique = true).map(_._1) == Vector(FightPhase.Dodge, FightPhase.March)))
  }

  test("past eight tiles only survival, retreat and rally claim") {
    // Owner order: the far hull rallies instead of dueling - survival
    // and retreat keep their claims, everything else stands down. The
    // Formation duel stage carries the rally walk, the cluster rejoins
    // beside it, the march owns the feet.
    assert(FightDispatcher.farAllowed(FightPhase.Dodge, WalkStage))
    assert(FightDispatcher.farAllowed(FightPhase.Retreat, RetreatStage))
    assert(FightDispatcher.farAllowed(FightPhase.Retreat, ForceRallyToPackStage))
    assert(FightDispatcher.farAllowed(FightPhase.March, WalkStage))
    assert(FightDispatcher.farAllowed(FightPhase.Dress, FormationDuelStage))
    assert(FightDispatcher.farAllowed(FightPhase.Dress, ClusterRejoinStage))
    assert( ! FightDispatcher.farAllowed(FightPhase.Shoot, VolleyDuelStage))
    assert( ! FightDispatcher.farAllowed(FightPhase.Close, CloseDuelStage))
  }

  test("the march backstops far closes, never contact declines") {
    // Owner order (unit-state follow-up N1): a duel state with no claim
    // and no foe in the contact band strands the hull - the duel has no
    // local business, so the march roams instead of standing (Drag_v_Lings
    // f349: 4400 terminal-declined frames, three hulls stuck 2200f).
    // Contact frames never backstop: the duel owns them even abstaining
    // (explicit hold). Kiting never backstops either: the kite owns
    // yielding absolutely, the march must not roam a cooling hull into
    // its presser. Claimed frames never backstop by construction.
    assert(UnitState.backstopMarch(UnitState.Closing, claimed = false, foeNearContact = false))
    assert( ! UnitState.backstopMarch(UnitState.Closing, claimed = false, foeNearContact = true))
    assert( ! UnitState.backstopMarch(UnitState.Closing, claimed = true, foeNearContact = false))
    assert( ! UnitState.backstopMarch(UnitState.Fighting, claimed = false, foeNearContact = false))
    assert( ! UnitState.backstopMarch(UnitState.Kiting, claimed = false, foeNearContact = false))
    assert( ! UnitState.backstopMarch(UnitState.Fleeing, claimed = false, foeNearContact = false))
    assert( ! UnitState.backstopMarch(UnitState.Advancing, claimed = false, foeNearContact = false))
    assert( ! UnitState.backstopMarch(UnitState.Idle, claimed = false, foeNearContact = false))
  }
}
