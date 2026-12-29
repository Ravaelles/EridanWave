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
}

private object DummyBehavior extends UnitBehavior
