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
    var weakHold = false
    var killPotential = false
    var holdMid = false
    var safePushing = false
    var enemyProximityHigh = false
    var unguardedExpos = false
    var faster = false
    var umsVisibleChase = false
    var allEnemiesVisible = false
    def decide: AttackModeVote.Call = AttackModeVote.decide(
      containNow, punishExpo, yolo, basesOccupied, proxiesFound, umsHunt,
      defendHome, defendMain, weakHold, holdMid, killPotential, safePushing, enemyProximityHigh,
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

  test("a small PvP or PvZ army stages at the middle choke instead of marching out") {
    // Owner order: below the backbone and supply ceilings an attacking
    // line forms mid-map instead of trickling into the enemy.
    // Crushing packs push instead: at nearly twice the enemy's mobile
    // skim the line finishes the game instead of holding the middle.
    assert(AttackModeVote.holdMidArmyUnits == 170.0)
    assert(AttackModeVote.holdMidSupply == 120)
    assert(AttackModeVote.holdMidAdvantage == 190.0)
    assert(AttackModeVote.shouldHoldMid(vsProtoss = true, vsZerg = false, baselessMap = false, middleChokeKnown = true, armyUnits = 0.0, supplyUsed = 0, advantageScore = 100.0, defendHome = false, attacking = true))
    assert(AttackModeVote.shouldHoldMid(vsProtoss = false, vsZerg = true, baselessMap = false, middleChokeKnown = true, armyUnits = 0.0, supplyUsed = 0, advantageScore = 100.0, defendHome = false, attacking = true))
    assert(AttackModeVote.shouldHoldMid(vsProtoss = true, vsZerg = false, baselessMap = false, middleChokeKnown = true, armyUnits = 170.0, supplyUsed = 119, advantageScore = 100.0, defendHome = false, attacking = true))
    assert( ! AttackModeVote.shouldHoldMid(vsProtoss = true, vsZerg = false, baselessMap = false, middleChokeKnown = true, armyUnits = 170.1, supplyUsed = 0, advantageScore = 100.0, defendHome = false, attacking = true))
    assert( ! AttackModeVote.shouldHoldMid(vsProtoss = true, vsZerg = false, baselessMap = false, middleChokeKnown = true, armyUnits = 0.0, supplyUsed = 120, advantageScore = 100.0, defendHome = false, attacking = true))
    assert( ! AttackModeVote.shouldHoldMid(vsProtoss = false, vsZerg = true, baselessMap = false, middleChokeKnown = true, armyUnits = 0.0, supplyUsed = 120, advantageScore = 100.0, defendHome = false, attacking = true))
    assert( ! AttackModeVote.shouldHoldMid(vsProtoss = true, vsZerg = false, baselessMap = false, middleChokeKnown = true, armyUnits = 0.0, supplyUsed = 0, advantageScore = 190.0, defendHome = false, attacking = true))
    assert( ! AttackModeVote.shouldHoldMid(vsProtoss = true, vsZerg = false, baselessMap = false, middleChokeKnown = true, armyUnits = 0.0, supplyUsed = 0, advantageScore = 732.0, defendHome = false, attacking = true))
    assert( ! AttackModeVote.shouldHoldMid(vsProtoss = true, vsZerg = false, baselessMap = false, middleChokeKnown = true, armyUnits = 0.0, supplyUsed = 0, advantageScore = 100.0, defendHome = true, attacking = true))
    assert( ! AttackModeVote.shouldHoldMid(vsProtoss = true, vsZerg = false, baselessMap = false, middleChokeKnown = true, armyUnits = 0.0, supplyUsed = 0, advantageScore = 100.0, defendHome = false, attacking = false))
    assert( ! AttackModeVote.shouldHoldMid(vsProtoss = true, vsZerg = false, baselessMap = false, middleChokeKnown = false, armyUnits = 0.0, supplyUsed = 0, advantageScore = 100.0, defendHome = false, attacking = true))
    assert( ! AttackModeVote.shouldHoldMid(vsProtoss = true, vsZerg = false, baselessMap = true, middleChokeKnown = true, armyUnits = 0.0, supplyUsed = 0, advantageScore = 100.0, defendHome = false, attacking = true))
    assert( ! AttackModeVote.shouldHoldMid(vsProtoss = false, vsZerg = false, baselessMap = false, middleChokeKnown = true, armyUnits = 0.0, supplyUsed = 0, advantageScore = 100.0, defendHome = false, attacking = true))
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

  test("the main turtle outranks staging but never answers and never all-ins") {
    val turtle = base; turtle.defendMain = true; turtle.holdMid = true; turtle.killPotential = true; turtle.safePushing = true; turtle.enemyProximityHigh = true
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

  test("an intruder past the line sends the pack home to defend") {
    // Owner order: an enemy land warrior closer to one of our bases
    // than the pack has walked past the staged line - the pack defends
    // its bases instead of posing mid-map.
    assert(AttackModeVote.intruderPastUs(enemyBaseDistPixels = 100.0, ourBaseDistPixels = 1000.0))
    assert( ! AttackModeVote.intruderPastUs(enemyBaseDistPixels = 1000.0, ourBaseDistPixels = 1000.0))
    assert( ! AttackModeVote.intruderPastUs(enemyBaseDistPixels = 1000.0, ourBaseDistPixels = 100.0))
  }

  test("the threatened home outranks staging but never answers and never all-ins") {
    val defend = base; defend.defendHome = true; defend.holdMid = true; defend.killPotential = true; defend.safePushing = true; defend.enemyProximityHigh = true
    assert(defend.decide == AttackModeVote.DefendHome)
    assert(defend.decide.mode == AttackModes.DefendBase)
    val raze = base; raze.defendHome = true; raze.basesOccupied = true
    assert(raze.decide == AttackModeVote.RazeBase)
    val yolo = base; yolo.defendHome = true; yolo.yolo = true
    assert(yolo.decide == AttackModeVote.Yolo)
    val contain = base; contain.defendHome = true; contain.containNow = true
    assert(contain.decide == AttackModeVote.Contain)
  }

  test("the mid hold outranks pushes but never answers and never all-ins") {
    val hold = base; hold.holdMid = true; hold.killPotential = true; hold.safePushing = true; hold.enemyProximityHigh = true
    assert(hold.decide == AttackModeVote.HoldMid)
    assert(hold.decide.mode == AttackModes.HoldMid)
    val raze = base; raze.holdMid = true; raze.basesOccupied = true
    assert(raze.decide == AttackModeVote.RazeBase)
    val yolo = base; yolo.holdMid = true; yolo.yolo = true
    assert(yolo.decide == AttackModeVote.Yolo)
    val contain = base; contain.holdMid = true; contain.containNow = true
    assert(contain.decide == AttackModeVote.Contain)
  }

  test("a weak hold outranks contain and expo punish, never answers and all-ins") {
    // Owner order (Crona flap): a weak army that holds the middle does
    // not contain a stronger Zerg or punish its expos - Yolo, razes and
    // base defense keep their say; everything else waits behind the line.
    val weak = base; weak.weakHold = true; weak.holdMid = true; weak.containNow = true; weak.punishExpo = true
    assert(weak.decide == AttackModeVote.HoldMid)
    val yolo = base; yolo.weakHold = true; yolo.holdMid = true; yolo.yolo = true
    assert(yolo.decide == AttackModeVote.Yolo)
    val defend = base; defend.weakHold = true; defend.holdMid = true; defend.defendHome = true
    assert(defend.decide == AttackModeVote.DefendHome)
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
    assert(AttackModeVote.decide(false, false, true, false, false, hunt, false, false, false, false, false, false, false, false, false, false, false) == AttackModeVote.Yolo)
    assert(reads == 0)
  }

  test("a weak PvZ push holds the middle instead of donating into statics") {
    // Owner order (Crona grind): without clear superiority a push into
    // fortified Zerg donates itself - total at most 160 or mobile at
    // most 230 with supply at most 160 stages the middle choke instead
    // of attacking. Either strength bar releases; maxed lines push.
    assert(AttackModeVote.weakZergTotal == 160.0)
    assert(AttackModeVote.weakZergUnits == 230.0)
    assert(AttackModeVote.weakZergSupply == 160)
    assert(AttackModeVote.shouldHoldWeakZerg(vsZerg = true, baselessMap = false, middleChokeKnown = true, strengthTotal = 110.0, strengthUnits = 208.0, supplyUsed = 150))
    assert(AttackModeVote.shouldHoldWeakZerg(vsZerg = true, baselessMap = false, middleChokeKnown = true, strengthTotal = 100.0, strengthUnits = 500.0, supplyUsed = 100))
    assert(AttackModeVote.shouldHoldWeakZerg(vsZerg = true, baselessMap = false, middleChokeKnown = true, strengthTotal = 500.0, strengthUnits = 100.0, supplyUsed = 100))
    assert( ! AttackModeVote.shouldHoldWeakZerg(vsZerg = true, baselessMap = false, middleChokeKnown = true, strengthTotal = 161.0, strengthUnits = 231.0, supplyUsed = 100))
    assert( ! AttackModeVote.shouldHoldWeakZerg(vsZerg = true, baselessMap = false, middleChokeKnown = true, strengthTotal = 110.0, strengthUnits = 208.0, supplyUsed = 161))
    assert( ! AttackModeVote.shouldHoldWeakZerg(vsZerg = false, baselessMap = false, middleChokeKnown = true, strengthTotal = 110.0, strengthUnits = 208.0, supplyUsed = 100))
    assert( ! AttackModeVote.shouldHoldWeakZerg(vsZerg = true, baselessMap = true, middleChokeKnown = true, strengthTotal = 110.0, strengthUnits = 208.0, supplyUsed = 100))
    assert( ! AttackModeVote.shouldHoldWeakZerg(vsZerg = true, baselessMap = false, middleChokeKnown = false, strengthTotal = 110.0, strengthUnits = 208.0, supplyUsed = 100))
  }
}