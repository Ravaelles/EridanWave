package Micro.Agency

import org.scalatest.funsuite.AnyFunSuite

class AgentActionLogSuite extends AnyFunSuite {

  test("an empty log takes the first action") {
    assert(AgentActionLog.record(Vector.empty, "KiteAway") == Vector("KiteAway"))
  }

  test("repeating the same action never grows the log") {
    // Change-only like lastAction: a hull holding one verdict for
    // hundreds of frames keeps one entry, so a one-frame flap reads as
    // an alternation instead of drowning in repeats.
    val once = AgentActionLog.record(Vector("KiteAway"), "KiteAway")
    assert(once == Vector("KiteAway"))
    val twice = AgentActionLog.record(AgentActionLog.record(once, "Volley"), "Volley")
    assert(twice == Vector("KiteAway", "Volley"))
  }

  test("the log keeps only the last five, newest last") {
    // Owner order (1Drag_v_1Zeal in-game forensics): a one-frame
    // behavior is invisible on the HUD, so the label shows the last
    // five instead of the current one.
    val log = Seq("A", "B", "C", "D", "E", "F", "G").foldLeft(Vector.empty[String])((log, a) => AgentActionLog.record(log, a))
    assert(log == Vector("C", "D", "E", "F", "G"))
  }
}
