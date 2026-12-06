package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class AttackModeVoteSuite extends AnyFunSuite {

  private def base = new {
    var containNow = false
    var punishExpo = false
    var yolo = false
    var basesOccupied = false
    var proxiesFound = false
    var umsHunt = false
    var killPotential = false
    var safePushing = false
    var enemyProximityHigh = false
    var unguardedExpos = false
    var faster = false
    var umsVisibleChase = false
    def decide: AttackModeVote.Call = AttackModeVote.decide(
      containNow, punishExpo, yolo, basesOccupied, proxiesFound, umsHunt,
      killPotential, safePushing, enemyProximityHigh, unguardedExpos,
      faster, umsVisibleChase)
  }

  test("contain and expo punish outrank everything") {
    val contain = base; contain.containNow = true; contain.punishExpo = true; contain.yolo = true
    assert(contain.decide == AttackModeVote.Contain)
    assert(contain.decide.mode == AttackModes.ContainArmy)
    val punish = base; punish.punishExpo = true; punish.yolo = true; punish.basesOccupied = true
    assert(punish.decide == AttackModeVote.PunishExpo)
  }

  test("yolo, raze and hunt follow in ladder order") {
    val yolo = base; yolo.yolo = true; yolo.basesOccupied = true
    assert(yolo.decide == AttackModeVote.Yolo)
    val raze = base; raze.basesOccupied = true; raze.proxiesFound = true
    assert(raze.decide == AttackModeVote.RazeBase)
    val proxy = base; proxy.proxiesFound = true; proxy.killPotential = true
    assert(proxy.decide == AttackModeVote.RazeProxy)
    val hunt = base; hunt.umsHunt = true; hunt.killPotential = true
    assert(hunt.decide == AttackModeVote.HuntMemory)
    assert(hunt.decide.mode == AttackModes.HuntContact)
  }

  test("push, crush and backstab read the safe-pushing ladder") {
    val push = base; push.killPotential = true
    assert(push.decide == AttackModeVote.PushMain)
    val crush = base; crush.safePushing = true; crush.enemyProximityHigh = true
    assert(crush.decide == AttackModeVote.CrushArmy)
    val expo = base; expo.safePushing = true; expo.enemyProximityHigh = false; expo.unguardedExpos = true
    assert(expo.decide == AttackModeVote.PushExpoUnguarded)
    assert(expo.decide.mode == AttackModes.PushExpo)
    val hold = base; hold.safePushing = true
    assert(hold.decide == AttackModeVote.Contain)
    val back = base; back.faster = true; back.enemyProximityHigh = true
    assert(back.decide == AttackModeVote.Backstab)
  }

  test("visible chase and clear map close the ladder") {
    val chase = base; chase.umsVisibleChase = true
    assert(chase.decide == AttackModeVote.ChaseVisible)
    assert(chase.decide.mode == AttackModes.HuntContact)
    assert(base.decide == AttackModeVote.ClearMap)
    assert(base.decide.mode == AttackModes.ClearMap)
  }

  test("the hunt flag stays lazy: earlier leaves never tick the latch") {
    var reads = 0
    def hunt(): Boolean = { reads += 1; true }
    val f = base; f.yolo = true
    assert(AttackModeVote.decide(false, false, true, false, false, hunt, false, false, false, false, false, false) == AttackModeVote.Yolo)
    assert(reads == 0)
  }
}
