package Micro.Agency

import org.scalatest.funsuite.AnyFunSuite

class OrderContinueSuite extends AnyFunSuite {

  test("a far goal on the current heading holds its course") {
    assert(OrderContinue.holdsCourse(distTiles = 50.0, headingAligned = true))
    assert(OrderContinue.holdsCourse(distTiles = 4.01, headingAligned = true))
    assert( ! OrderContinue.holdsCourse(distTiles = 50.0, headingAligned = false))
  }

  test("a near goal never cruises: arrival owns it") {
    assert( ! OrderContinue.holdsCourse(distTiles = 4.0, headingAligned = true))
    assert( ! OrderContinue.holdsCourse(distTiles = 0.5, headingAligned = true))
  }

  test("a frozen hull never continues: re-issue instead of sleeping on a stale point") {
    // 1DragWounded f434-476: a 178px move goal with a stale order kept
    // the hull sleeping through volley windows (hold-gap dedup) while
    // the chaser closed in - the unit had not moved for two frames but
    // counted as "continuing". Immobile hulls keep today's coast.
    assert(OrderContinue.continuesMove(orderIsMove = true, movedRecently = true, orderNearGoal = true, holdsCourse = false))
    assert(OrderContinue.continuesMove(orderIsMove = true, movedRecently = true, orderNearGoal = false, holdsCourse = true))
    assert( ! OrderContinue.continuesMove(orderIsMove = false, movedRecently = true, orderNearGoal = true, holdsCourse = true))
    assert( ! OrderContinue.continuesMove(orderIsMove = true, movedRecently = false, orderNearGoal = true, holdsCourse = true))
    assert( ! OrderContinue.continuesMove(orderIsMove = true, movedRecently = true, orderNearGoal = false, holdsCourse = false))
  }

  test("a cruising attack-move keeps cruising instead of resetting acceleration") {
    // Owner order (5Drag_v_Lings): a cruising attack-move keeps
    // cruising - re-issuing on a drifting goal resets acceleration
    // every wake and the chase never closes. Same rule as the move
    // door; auto-acquire keeps the shot either way.
    assert(OrderContinue.attackMoveContinues(onGoal = true, movedRecently = true, holdsCourse = true, stuck = false))
    assert( ! OrderContinue.attackMoveContinues(onGoal = true, movedRecently = true, holdsCourse = false, stuck = false))
    assert( ! OrderContinue.attackMoveContinues(onGoal = false, movedRecently = true, holdsCourse = true, stuck = false))
    assert( ! OrderContinue.attackMoveContinues(onGoal = true, movedRecently = false, holdsCourse = true, stuck = false))
    assert( ! OrderContinue.attackMoveContinues(onGoal = true, movedRecently = true, holdsCourse = true, stuck = true))
  }

  test("a walking Move order re-issues at most every third frame, staggered by hull") {
    // Owner order: re-issuing resets BW acceleration, so a column
    // re-deciding every frame never builds speed. Fresh orders start
    // at once; walking hulls wait for their staggered tick so the
    // army never bursts onto one frame.
    assert(OrderContinue.moveThrottleAllows(orderIsMove = false, frame = 1, unitId = 7))
    assert(OrderContinue.moveThrottleAllows(orderIsMove = true, frame = 2, unitId = 7))
    assert( ! OrderContinue.moveThrottleAllows(orderIsMove = true, frame = 1, unitId = 7))
    assert( ! OrderContinue.moveThrottleAllows(orderIsMove = true, frame = 3, unitId = 7))
    assert(OrderContinue.moveThrottleAllows(orderIsMove = true, frame = 0, unitId = 0))
    assert( ! OrderContinue.moveThrottleAllows(orderIsMove = true, frame = 0, unitId = 1))
  }

  test("a drilling hull finishes its recent move or attack order instead of trading it") {
    // Owner order (drill order commitment): a move/attack order issued
    // inside the window is still being carried out - re-issuing a twin
    // resets BW acceleration and the hull never builds speed. Holds and
    // stops end frames instead of starting them, so they never wait.
    assert(OrderContinue.drillCommitFrames == 2)
    assert(OrderContinue.holdsDrillOrder(drilling = true, lastWasTravelOrAttack = true, framesSinceOrder = 0))
    assert(OrderContinue.holdsDrillOrder(drilling = true, lastWasTravelOrAttack = true, framesSinceOrder = 1))
    assert( ! OrderContinue.holdsDrillOrder(drilling = true, lastWasTravelOrAttack = true, framesSinceOrder = 2))
    assert( ! OrderContinue.holdsDrillOrder(drilling = true, lastWasTravelOrAttack = false, framesSinceOrder = 0))
    assert( ! OrderContinue.holdsDrillOrder(drilling = false, lastWasTravelOrAttack = true, framesSinceOrder = 0))
    assert(OrderContinue.isTravelOrAttackOrder(ProxyBwapi.Orders.Move))
    assert(OrderContinue.isTravelOrAttackOrder(ProxyBwapi.Orders.AttackMove))
    assert(OrderContinue.isTravelOrAttackOrder(ProxyBwapi.Orders.Patrol))
    assert(OrderContinue.isTravelOrAttackOrder(ProxyBwapi.Orders.AttackUnit))
    assert(OrderContinue.isTravelOrAttackOrder(ProxyBwapi.Orders.AttackTile))
    assert( ! OrderContinue.isTravelOrAttackOrder(ProxyBwapi.Orders.HoldPosition))
    assert( ! OrderContinue.isTravelOrAttackOrder(ProxyBwapi.Orders.Stop))
    assert( ! OrderContinue.isTravelOrAttackOrder(ProxyBwapi.Orders.Guard))
  }

  test("an ordered volley holds its solution through micro-drifts (1Drag_v_1Zeal f23-f31)") {
    // Owner order: f23 attack in range, f29 closein 5px re-aim cancelled
    // the windup, damage f49 instead of ~f35 - re-moving to re-aim resets
    // turn and windup and the volley never leaves. In range holds as
    // before; out of range holds only inside the forced band while the
    // victim closes (a fleeing victim still gets chased, a far one
    // walked down).
    assert(OrderContinue.holdsFiringSolution(inRange = true, beyondTiles = -1.0, closingOnUs = false, framesToReady = 0, latencyFrames = 2, bandTiles = 1.0))
    assert(OrderContinue.holdsFiringSolution(inRange = false, beyondTiles = 0.16, closingOnUs = true, framesToReady = 0, latencyFrames = 2, bandTiles = 1.0))
    assert( ! OrderContinue.holdsFiringSolution(inRange = false, beyondTiles = 0.16, closingOnUs = false, framesToReady = 0, latencyFrames = 2, bandTiles = 1.0))
    assert( ! OrderContinue.holdsFiringSolution(inRange = false, beyondTiles = 1.1, closingOnUs = true, framesToReady = 0, latencyFrames = 2, bandTiles = 1.0))
    assert( ! OrderContinue.holdsFiringSolution(inRange = true, beyondTiles = -1.0, closingOnUs = false, framesToReady = 30, latencyFrames = 2, bandTiles = 1.0))
  }

  test("the drill freeze never vetoes a rejoin: a goal nearer the pack walks home") {
    // Owner order (16Drag rear deadlock): while the squad drills, march
    // goals closing on the foe stand down - but a goal nearer to the
    // own pack than the hull stands is a rejoin, not a charge. Rear
    // hulls (u37/u119 f0-91) crawled at 1.5px/f because every march
    // Move closed on the foe past the pack and froze into Hold.
    assert( ! OrderContinue.drillFreezeVetoes(closesOnFoe = true, toPackDistTiles = 2.0, unitPackDistTiles = 8.0))
    assert(OrderContinue.drillFreezeVetoes(closesOnFoe = true, toPackDistTiles = 8.0, unitPackDistTiles = 2.0))
    assert(OrderContinue.drillFreezeVetoes(closesOnFoe = true, toPackDistTiles = 5.0, unitPackDistTiles = 5.0))
    assert( ! OrderContinue.drillFreezeVetoes(closesOnFoe = false, toPackDistTiles = 8.0, unitPackDistTiles = 2.0))
    assert( ! OrderContinue.drillFreezeVetoes(closesOnFoe = false, toPackDistTiles = 2.0, unitPackDistTiles = 8.0))
  }
}