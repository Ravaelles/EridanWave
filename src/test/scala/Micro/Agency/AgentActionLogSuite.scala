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
}

private object DummyBehavior extends UnitBehavior
