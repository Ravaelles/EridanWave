package Micro.Agency

import org.scalatest.funsuite.AnyFunSuite

class AgentActionLogSuite extends AnyFunSuite {

  test("an empty log takes the first action with its frame") {
    assert(AgentActionLog.record(Vector.empty, 89, "KiteAway") == Vector((89, "KiteAway")))
  }

  test("repeating the same action never grows the log") {
    // Change-only like lastAction: a hull holding one verdict for
    // hundreds of frames keeps one entry, so a one-frame flap reads as
    // an alternation instead of drowning in repeats. The kept frame is
    // the first one - when the behavior started, not when it last
    // repeated.
    val once = AgentActionLog.record(Vector((89, "KiteAway")), 90, "KiteAway")
    assert(once == Vector((89, "KiteAway")))
    val twice = AgentActionLog.record(AgentActionLog.record(once, 90, "Volley"), 91, "Volley")
    assert(twice == Vector((89, "KiteAway"), (90, "Volley")))
  }

  test("the log keeps only the last eight, newest last") {
    // Owner order (1Drag_v_1Zeal in-game forensics, Atlantis style):
    // entries carry their frame (89-Walk, 90-Volley) and the HUD shows
    // eight, so a one-frame behavior stays readable instead of
    // flickering past.
    val log = (1 to 10).foldLeft(Vector.empty[(Int, String)])((log, i) => AgentActionLog.record(log, 80 + i, s"A$i"))
    assert(log == (3 to 10).map(i => (80 + i, s"A$i")).toVector)
    assert(AgentActionLog.label(89, "Walk") == "89-Walk")
  }

  test("marker behaviors label by class simple name, trailing $ stripped") {
    assert(AgentActionLog.labelFor(DummyBehavior) == "DummyBehavior")
  }

  test("act chains drop the Idle/FightOrFlee wrapper prefix (owner order 2026-12-27)") {
    assert(AgentActionLog.stripWrapperPrefix("Idle/FightOrFlee/Fight/Settle") == "Fight/Settle")
    assert(AgentActionLog.stripWrapperPrefix("Idle/FightOrFlee/Unstick") == "Unstick")
    assert(AgentActionLog.stripWrapperPrefix("FightOrFlee/Fight/Brawl") == "Fight/Brawl")
    assert(AgentActionLog.stripWrapperPrefix("Idle/Travel") == "Travel")
    // no wrapper prefix: untouched
    assert(AgentActionLog.stripWrapperPrefix("Fight/Settle") == "Fight/Settle")
    assert(AgentActionLog.stripWrapperPrefix("Unstick") == "Unstick")
    assert(AgentActionLog.stripWrapperPrefix("") == "")
    // wrappers mid-chain are not display noise at the front: kept
    assert(AgentActionLog.stripWrapperPrefix("Fight/Idle") == "Fight/Idle")
    // wrappers-only chains keep their text instead of logging empty
    assert(AgentActionLog.stripWrapperPrefix("Idle") == "Idle")
    assert(AgentActionLog.stripWrapperPrefix("Idle/FightOrFlee") == "Idle/FightOrFlee")
    assert(AgentActionLog.stripWrapperPrefix("FightOrFlee") == "FightOrFlee")
  }

  test("shuttle chains drop the Transport/BeShuttle/ShuttleDitchPassengers prefix (owner order 2026-12-29)") {
    assert(AgentActionLog.stripWrapperPrefix(
      "Transport/BeShuttle/ShuttleDitchPassengers/ShuttleAdoptPassenger/Deliver") == "ShuttleAdoptPassenger/Deliver")
    assert(AgentActionLog.stripWrapperPrefix(
      "Transport/BeShuttle/ShuttleDitchPassengers/ShuttleAdoptPassenger/Fight/BeFlier/WalkToSlot") == "ShuttleAdoptPassenger/Fight/BeFlier/WalkToSlot")
    assert(AgentActionLog.stripWrapperPrefix("Transport/BeShuttle/Deliver") == "Deliver")
    // wrappers-only shuttle chain keeps its text
    assert(AgentActionLog.stripWrapperPrefix(
      "Transport/BeShuttle/ShuttleDitchPassengers") == "Transport/BeShuttle/ShuttleDitchPassengers")
  }

  test("high-level posture labels group leg acts into go-to-slot / hold / attack (owner order 2026-12-29)") {
    // Temp-log samples carry dozens of leg acts (Push, AttackWalk,
    // WalkToSlot, Engage, HoldShot...); the posture is the small
    // state vocabulary the owner asked to read per unit instead:
    // now going to slots, now standing firing, now attacking,
    // now regrouping, now retreating, now marching.
    def p(act: String): String = AgentActionLog.postureFor(act)
    assert(p("WalkToSlot") == "GO_TO_SLOT")
    assert(p("Push") == "GO_TO_SLOT")
    assert(p("AttackWalk") == "GO_TO_SLOT")
    assert(p("HoldShot") == "HOLD_FIRE")
    assert(p("Aim") == "HOLD_FIRE")
    assert(p("Engage") == "ATTACK")
    assert(p("ChargeHold") == "ATTACK")
    assert(p("Chase") == "ATTACK")
    assert(p("Approach") == "ATTACK")
    assert(p("Potshot") == "ATTACK")
    assert(p("Snipe") == "ATTACK")
    assert(p("RallyToPack") == "REGROUP")
    assert(p("Assemble") == "REGROUP")
    assert(p("Reposition") == "REGROUP")
    assert(p("MeleeLeash") == "REGROUP")
    assert(p("Retreat") == "RETREAT")
    assert(p("Fallback") == "RETREAT")
    assert(p("Flee") == "RETREAT")
    assert(p("Walk") == "MARCH")
    assert(p("Fight") == "ATTACK")
    assert(p("Charge") == "ATTACK")
    assert(p("SomethingUnknown") == "OTHER")
    assert(p("") == "OTHER")
    // chains read their tail: the leg that owned the frame
    assert(p("Fight/Engage/Push") == "GO_TO_SLOT")
    assert(p("Fight/WalkToSlot/Attack") == "ATTACK")
  }

  test("concrete Dodge/Walk/Move legs keep their posture (owner order 2027-01-01)") {
    // Bare "Dodge" and bare "Walking"/"Move" frames said nothing
    // about which case owned the frame - the legs now name the
    // push cause / march destination, and the posture groups
    // follow the prefix.
    def p(act: String): String = AgentActionLog.postureFor(act)
    assert(p("DodgeStorm") == "RETREAT")
    assert(p("DodgeScarab") == "RETREAT")
    assert(p("Fight/DodgeSpiderMineBlast") == "RETREAT")
    assert(p("WalkToTerminus") == "MARCH")
    assert(p("WalkCrush") == "MARCH")
    assert(p("WalkTilePath") == "MARCH")
    assert(p("WalkPushed") == "MARCH")
    assert(p("WalkHold") == "MARCH")
    assert(p("MoveToTerminus") == "MARCH")
    assert(p("MoveMarch") == "MARCH")
    assert(p("Fight/WalkToSlot") == "GO_TO_SLOT")
    assert(p("Fight(Yes)/Engage/MoveToSlot") == "GO_TO_SLOT")
    assert(p("Fight/WalkYield") == "REGROUP")
  }

  test("retreat AS/CE tails still read as RETREAT posture (owner order 2027-01-01)") {
    def p(act: String): String = AgentActionLog.postureFor(act)
    assert(p("Fight(No)/Retreat/AS:141/CE:0.86") == "RETREAT")
    assert(p("Fight(Yes)/Retreat/AS:600/CE:1.23") == "RETREAT")
    assert(p("Fight(SquadChokeRetreat)/Retreat/AS:374/CE:0.42") == "RETREAT")
  }

  test("a bare Fight act is never recorded raw - it carries its reason (owner order 2026-12-30)") {
    // Iron Bot trace: hull histories alternated bare "Fight"
    // with "Fight/AlwaysAttack" - the bare frames said nothing
    // about why the hull fought or what owned the frame.
    assert(AgentActionLog.displayAct("Fight", "HugTank") == "Fight(HugTank)")
    assert(AgentActionLog.displayAct("Fight", "Yes") == "Fight(Yes)")
    assert(AgentActionLog.displayAct("Fight", "") == "Fight(Unreasoned)")
    assert(AgentActionLog.displayAct("Fight", "Technique") == "Fight(Technique)")
    // reasons stay single tokens for space-separated log columns
    assert(AgentActionLog.displayAct("Fight", "some reason") == "Fight(some_reason)")
    // every other act passes through untouched
    assert(AgentActionLog.displayAct("Push", "Yes") == "Push")
    assert(AgentActionLog.displayAct("WalkToSlot", "") == "WalkToSlot")
    assert(AgentActionLog.displayAct("Fight/AlwaysAttack", "Yes") == "Fight/AlwaysAttack")
  }

  test("posture reads chains by any segment, always-attack legs included (owner order 2026-12-30)") {
    def p(act: String): String = AgentActionLog.postureFor(act)
    assert(p("Fight/AlwaysAttack") == "ATTACK")
    assert(p("Fight/ReaverAlwaysAttack") == "ATTACK")
    assert(p("Fight/HugTank") == "ATTACK")
    assert(p("AlwaysAttack") == "ATTACK")
    assert(p("HugTank") == "ATTACK")
    assert(p("Fight(Unreasoned)") == "ATTACK")
    // Reason-aware tails (review fix): No is not an attack,
    // Dodging/Walking name their own posture.
    assert(p("Fight(No)") == "OTHER")
    assert(p("Fight(Dodging)") == "RETREAT")
    assert(p("Fight(Walking)") == "MARCH")
    assert(p("Fight(Yes)") == "ATTACK")
    // specific tails still win over the Fight wrapper
    assert(p("Fight/Push") == "GO_TO_SLOT")
    assert(p("Fight/WalkToSlot") == "GO_TO_SLOT")
    assert(p("Fight/HoldShot") == "HOLD_FIRE")
    assert(p("Fight/Retreat") == "RETREAT")
  }
}

private object DummyBehavior extends UnitBehavior
