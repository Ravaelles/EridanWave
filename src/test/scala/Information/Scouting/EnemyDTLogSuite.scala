package Information.Scouting

import org.scalatest.funsuite.AnyFunSuite

class EnemyDTLogSuite extends AnyFunSuite {

  test("timeline lines are greppable: ENEMY_DT prefix, event, frame") {
    // Owner order (vs BetaStar): the stamps are the grep contract -
    // detection, suspicion, Forge and cannon links each read
    // `ENEMY_DT:<event> at <frame>` on the CherryVis channel.
    assert(EnemyDTLog.line("Detected DT", 3409) == "ENEMY_DT:Detected DT at 3409")
    assert(EnemyDTLog.line("Forge finished", 3480) == "ENEMY_DT:Forge finished at 3480")
    assert(EnemyDTLog.line("Cannon requested", 3481) == "ENEMY_DT:Cannon requested at 3481")
    assert(EnemyDTLog.line("Cannon started warping", 3520) == "ENEMY_DT:Cannon started warping at 3520")
  }

  test("every chain link has its event, in chain order") {
    assert(EnemyDTLog.events == Seq(
      "Detected DT",
      "Suspected DT",
      "Forge builder dispatched",
      "Forge started",
      "Forge finished",
      "Cannon requested",
      "Cannon queued",
      "Cannon builder dispatched",
      "Cannon started warping",
      "Cannon finished",
      "Choke pylon warping",
      "Choke pylon powered"))
    assert(EnemyDTLog.events.forall(e => EnemyDTLog.line(e, 0).startsWith("ENEMY_DT:")))
  }
}
