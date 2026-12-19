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
    var defendHome = false
    var defendMain = false
    var killPotential = false
    var safePushing = false
    var enemyProximityHigh = false
    var unguardedExpos = false
    var faster = false
    var umsVisibleChase = false
    var allEnemiesVisible = false
    def decide: AttackModeVote.Call = AttackModeVote.decide(
      containNow, punishExpo, yolo, basesOccupied, proxiesFound, umsHunt,
      defendHome, defendMain, killPotential, safePushing, enemyProximityHigh,
      unguardedExpos, faster, umsVisibleChase, allEnemiesVisible)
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

  test("a tiny PvZ force turtles the main instead of staging or trickling out") {
    // Owner order: thin backbone plus a handful turtles; a leaner
    // backbone with a slightly bigger handful turtles too. Nothing
    // else changes - PvP, UMS and grown lines keep today's order.
    assert(AttackModeVote.defendMainArmyUnits == 180.0)
    assert(AttackModeVote.defendMainWarriors == 10)
    assert(AttackModeVote.defendMainDragoons == 1)
    assert(AttackModeVote.defendMainLeanArmyUnits == 150.0)
    assert(AttackModeVote.defendMainLeanWarriors == 15)
    assert(AttackModeVote.defendMainLeanDragoons == 2)
    assert(AttackModeVote.shouldDefendMain(vsZerg = true, baselessMap = false, armyUnits = 180.0, warriors = 10, dragoons = 1))
    assert(AttackModeVote.shouldDefendMain(vsZerg = true, baselessMap = false, armyUnits = 0.0, warriors = 0, dragoons = 0))
    assert(AttackModeVote.shouldDefendMain(vsZerg = true, baselessMap = false, armyUnits = 150.0, warriors = 15, dragoons = 2))
    assert(AttackModeVote.shouldDefendMain(vsZerg = true, baselessMap = false, armyUnits = 100.0, warriors = 15, dragoons = 2))
    assert( ! AttackModeVote.shouldDefendMain(vsZerg = true, baselessMap = false, armyUnits = 180.1, warriors = 10, dragoons = 1))
    assert( ! AttackModeVote.shouldDefendMain(vsZerg = true, baselessMap = false, armyUnits = 180.0, warriors = 11, dragoons = 1))
    assert( ! AttackModeVote.shouldDefendMain(vsZerg = true, baselessMap = false, armyUnits = 180.0, warriors = 10, dragoons = 2))
    assert( ! AttackModeVote.shouldDefendMain(vsZerg = true, baselessMap = false, armyUnits = 150.1, warriors = 15, dragoons = 2))
    assert( ! AttackModeVote.shouldDefendMain(vsZerg = true, baselessMap = false, armyUnits = 150.0, warriors = 16, dragoons = 2))
    assert( ! AttackModeVote.shouldDefendMain(vsZerg = true, baselessMap = false, armyUnits = 150.0, warriors = 15, dragoons = 3))
    assert( ! AttackModeVote.shouldDefendMain(vsZerg = false, baselessMap = false, armyUnits = 0.0, warriors = 0, dragoons = 0))
    assert( ! AttackModeVote.shouldDefendMain(vsZerg = true, baselessMap = true, armyUnits = 0.0, warriors = 0, dragoons = 0))
  }

  test("no middle staging: attacking lines push instead of forming mid-map") {
    // Owner order (reversal): the PvP/PvZ middle-choke staging
    // ceiling is retired - a small attacking line no longer forms
    // at the middle choke below a strength bar; push leaves aim
    // at the enemy base all the way in, and contains/expo punishes
    // stand unsuppressed at any strength again.
    val push = base; push.killPotential = true
    assert(push.decide == AttackModeVote.PushMain)
    val crush = base; crush.safePushing = true; crush.enemyProximityHigh = true
    assert(crush.decide == AttackModeVote.CrushArmy)
    val contain = base; contain.containNow = true; contain.safePushing = true
    assert(contain.decide == AttackModeVote.Contain)
    val punish = base; punish.punishExpo = true
    assert(punish.decide == AttackModeVote.PunishExpo)
  }

  test("the main turtle outranks pushes but never answers and never all-ins") {
    val turtle = base; turtle.defendMain = true; turtle.killPotential = true; turtle.safePushing = true; turtle.enemyProximityHigh = true
    assert(turtle.decide == AttackModeVote.DefendMain)
    assert(turtle.decide.mode == AttackModes.DefendBase)
    val home = base; home.defendMain = true; home.defendHome = true
    assert(home.decide == AttackModeVote.DefendHome)
    val raze = base; raze.defendMain = true; raze.basesOccupied = true
    assert(raze.decide == AttackModeVote.RazeBase)
    val yolo = base; yolo.defendMain = true; yolo.yolo = true
    assert(yolo.decide == AttackModeVote.Yolo)
    val contain = base; contain.defendMain = true; contain.containNow = true
    assert(contain.decide == AttackModeVote.Contain)
  }

  test("the threatened home outranks pushes but never answers and never all-ins") {
    val defend = base; defend.defendHome = true; defend.killPotential = true; defend.safePushing = true; defend.enemyProximityHigh = true
    assert(defend.decide == AttackModeVote.DefendHome)
    assert(defend.decide.mode == AttackModes.DefendBase)
    val raze = base; raze.defendHome = true; raze.basesOccupied = true
    assert(raze.decide == AttackModeVote.RazeBase)
    val yolo = base; yolo.defendHome = true; yolo.yolo = true
    assert(yolo.decide == AttackModeVote.Yolo)
    val contain = base; contain.defendHome = true; contain.containNow = true
    assert(contain.decide == AttackModeVote.Contain)
  }

  test("visible chase and clear map close the ladder") {
    val chase = base; chase.umsVisibleChase = true
    assert(chase.decide == AttackModeVote.ChaseVisible)
    assert(chase.decide.mode == AttackModes.HuntContact)
    assert(base.decide == AttackModeVote.ClearMap)
    assert(base.decide.mode == AttackModes.ClearMap)
  }

  test("an all-visible endgame hunts instead of marching at guesses") {
    // Owner order (2Drag_v_3Zeal): every remaining enemy live and
    // visible means finish it - a dressed pack staring at a tracked
    // foe while the forward leaves aim at stale origins is how
    // endgames time out. Answers keep their say; midgames with hidden
    // enemies keep today's mop-up order below.
    val end = base; end.umsVisibleChase = true; end.allEnemiesVisible = true
    assert(end.decide == AttackModeVote.ChaseVisible)
    end.killPotential = true; end.safePushing = true; end.enemyProximityHigh = true
    end.faster = true; end.unguardedExpos = true
    assert(end.decide == AttackModeVote.ChaseVisible)
    end.yolo = true
    assert(end.decide == AttackModeVote.Yolo)
    end.yolo = false; end.containNow = true
    assert(end.decide == AttackModeVote.Contain)
    val mid = base; mid.umsVisibleChase = true; mid.allEnemiesVisible = false
    mid.killPotential = true
    assert(mid.decide == AttackModeVote.PushMain)
    mid.killPotential = false; mid.safePushing = true; mid.enemyProximityHigh = true
    assert(mid.decide == AttackModeVote.CrushArmy)
  }

  test("the hunt flag stays lazy: earlier leaves never tick the latch") {
    var reads = 0
    def hunt(): Boolean = { reads += 1; true }
    val f = base; f.yolo = true
    assert(AttackModeVote.decide(false, false, true, false, false, hunt, false, false, false, false, false, false, false, false, false) == AttackModeVote.Yolo)
    assert(reads == 0)
  }

}