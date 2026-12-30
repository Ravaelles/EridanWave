package Micro.Actions.Basic

import org.scalatest.funsuite.AnyFunSuite

class UnstickSuite extends AnyFunSuite {

  test("unstick fires only on a genuinely wedged hull: stuck and still") {
    // Owner order 2026-12-30: twelve-frame stillness window -
    // any position change inside the last twelve frames means
    // the hull is maneuvering, never wedged.
    assert(Unstick.wedgeWindowFrames == 12)
    // stuck detector quiet: never
    assert( ! Unstick.isWedged(seeminglyStuck = false, movedRecently = false))
    assert( ! Unstick.isWedged(seeminglyStuck = false, movedRecently = true))
    // stuck and still for the whole window: wedged, stop applies
    assert(Unstick.isWedged(seeminglyStuck = true, movedRecently = false))
    // stuck by the attack counter while maneuvering (position changed
    // inside the window): NOT wedged - the stop would only interrupt
    // the maneuver (owner order 2026-12-22)
    assert( ! Unstick.isWedged(seeminglyStuck = true, movedRecently = true))
    // queued behind a friendly hull at a choke (owner order
    // 2026-12-26, Terminus trace): still and stuck by the counters,
    // but the stop would only reset the creep every cycle. The
    // allyAhead argument is by-name (review fix): these calls pass
    // plain booleans, production passes the lazy seam.
    assert( ! Unstick.isWedged(seeminglyStuck = true, movedRecently = false, allyAhead = true))
  }

  test("unstick fires at most once per hundred frames per hull (owner order 2026-12-30)") {
    // Steamhammer choke trace: Unstick rows 82 frames apart
    // (f11776 -> f11858) with the army wedged at the choke -
    // the stop every cycle only churns the queue. Cooldown:
    // a hull that unstuck less than 100 frames ago never
    // unsticks again, whatever the wedge counters say.
    assert(Unstick.unstickCooldownFrames == 100)
    assert(Unstick.unstickCooldownReady(framesSinceLastUnstick = 100))
    assert(Unstick.unstickCooldownReady(framesSinceLastUnstick = 500))
    assert( ! Unstick.unstickCooldownReady(framesSinceLastUnstick = 99))
    assert( ! Unstick.unstickCooldownReady(framesSinceLastUnstick = 0))
    // never unstuck (seam sentinel): ready immediately
    assert(Unstick.unstickCooldownReady(framesSinceLastUnstick = Int.MaxValue))
  }

  test("queue read: an ally ahead toward the destination within two tiles is a queue, not a wedge") {
    // destination due east; ally east-north-east at 40px: queued
    assert(Unstick.queuedBehindAlly(allyDx = 36.0, allyDy = 12.0, destDx = 100.0, destDy = 0.0))
    // ally directly ahead at the 64px edge: queued
    assert(Unstick.queuedBehindAlly(allyDx = 64.0, allyDy = 0.0, destDx = 100.0, destDy = 0.0))
    // ally behind the hull: not ahead, wedge logic applies
    assert( ! Unstick.queuedBehindAlly(allyDx = -40.0, allyDy = 0.0, destDx = 100.0, destDy = 0.0))
    // ally abeam (perpendicular): not toward the destination
    assert( ! Unstick.queuedBehindAlly(allyDx = 0.0, allyDy = 40.0, destDx = 100.0, destDy = 0.0))
    // ally beyond two tiles: may be dressing on a slot, not queueing
    assert( ! Unstick.queuedBehindAlly(allyDx = 90.0, allyDy = 0.0, destDx = 100.0, destDy = 0.0))
    // no destination vector (own pixel): never queued
    assert( ! Unstick.queuedBehindAlly(allyDx = 40.0, allyDy = 0.0, destDx = 0.0, destDy = 0.0))
  }

  test("a stamp from a previous game's frames reads as never unstuck") {
    assert(Unstick.framesSinceUnstickStamp(lastStampFrame = 100, frame = 250) == 150)
    assert(Unstick.framesSinceUnstickStamp(lastStampFrame = 250, frame = 250) == 0)
    assert(Unstick.framesSinceUnstickStamp(lastStampFrame = 9000, frame = 120) == Int.MaxValue)
  }
}
