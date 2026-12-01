package Micro.Actions.Combat.Decisioning

import Tactic.Squads.Decisions.MotionVerdict
import org.scalatest.funsuite.AnyFunSuite
import Micro.Actions.Combat.Decisioning.Combat.EngageAdvance

class EngageAdvanceSuite extends AnyFunSuite {

  test("a held duel advances through a dead consensus, never marching home") {
    assert(EngageAdvance.posturelessAdvance(MotionVerdict.Duel, fightConsensus = false, marchHome = false))
    assert(EngageAdvance.posturelessAdvance(MotionVerdict.Duel, fightConsensus = true, marchHome = false))
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Duel, fightConsensus = true, marchHome = true))
  }

  test("a held retreat never duels on the way out") {
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Withdraw, fightConsensus = true, marchHome = false))
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Withdraw, fightConsensus = false, marchHome = false))
  }

  test("dress and the open march keep the old consensus gate") {
    assert(EngageAdvance.posturelessAdvance(MotionVerdict.Dress, fightConsensus = true, marchHome = false))
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Dress, fightConsensus = false, marchHome = false))
    assert(EngageAdvance.posturelessAdvance(MotionVerdict.Advance, fightConsensus = true, marchHome = false))
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Advance, fightConsensus = false, marchHome = false))
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Advance, fightConsensus = true, marchHome = true))
  }

  test("the outlier rally stands down on a held withdraw, never on drill or duel holds") {
    assert(EngageAdvance.outlierRallyStandsDown(MotionVerdict.Withdraw))
    assert( ! EngageAdvance.outlierRallyStandsDown(MotionVerdict.Duel))
    assert( ! EngageAdvance.outlierRallyStandsDown(MotionVerdict.Dress))
    assert( ! EngageAdvance.outlierRallyStandsDown(MotionVerdict.Advance))
  }

  test("arrived holds break on live contact (Drag_v_LingsUpg f12/f29 HoldPosition with AttackUnit f15+)") {
    // A hull that reached its drill terminus or its rally home holds
    // only pre-contact - standing on HoldPosition while lings chew it
    // donates the hull. Under live fire the feet keep moving instead.
    assert(EngageAdvance.shouldHoldOnArrival(hasLiveContact = false, movedRecently = true, outgunsBadly = false, armedNear = true))
    assert( ! EngageAdvance.shouldHoldOnArrival(hasLiveContact = true, movedRecently = true, outgunsBadly = false, armedNear = true))
  }

  test("arrived holds break when the hull sat still (owner order: no Hold parking)") {
    // Even pre-contact, a hull that has not moved for two frames must
    // not be parked on HoldPosition - the march owns the feet instead,
    // or a stale terminus (or a pocket) freezes the army into a timeout.
    // Immobile hulls keep today's hold: the gate is about feet that
    // could walk (callers fold canMove into movedRecently).
    assert( ! EngageAdvance.shouldHoldOnArrival(hasLiveContact = false, movedRecently = false, outgunsBadly = false, armedNear = true))
    assert( ! EngageAdvance.shouldHoldOnArrival(hasLiveContact = true, movedRecently = false, outgunsBadly = false, armedNear = true))
  }

  test("arrived holds break on outgunning odds or an empty belt (owner order: +150% or 15 tiles clear)") {
    // Holding a won fight donates nothing - at half as much again our
    // skim the line walks instead of posing. And with no armed enemy
    // inside fifteen tiles there is nothing to brace for, so the march
    // owns the feet even pre-contact.
    assert( ! EngageAdvance.shouldHoldOnArrival(hasLiveContact = false, movedRecently = true, outgunsBadly = true, armedNear = true))
    assert( ! EngageAdvance.shouldHoldOnArrival(hasLiveContact = false, movedRecently = true, outgunsBadly = false, armedNear = false))
    assert(EngageAdvance.shouldHoldOnArrival(hasLiveContact = false, movedRecently = true, outgunsBadly = false, armedNear = true))
  }

  test("outgunning reads the local forecast, never ghosts") {
    assert(EngageAdvance.outgunsBadly(usSkim = 150.0, foeSkim = 100.0))
    assert(EngageAdvance.outgunsBadly(usSkim = 200.0, foeSkim = 100.0))
    assert( ! EngageAdvance.outgunsBadly(usSkim = 149.0, foeSkim = 100.0))
    assert( ! EngageAdvance.outgunsBadly(usSkim = 0.0, foeSkim = 0.0))
    assert(EngageAdvance.outgunsBadly(usSkim = 10.0, foeSkim = 0.0))
    assert( ! EngageAdvance.outgunsBadly(usSkim = 100.0, foeSkim = 200.0))
  }

  test("targetless UMS hulls walk the nearest visible enemy down (Drag_v_LingsUpg mill)") {
    // No pick while a ling stands visible means the march owns feet
    // that belong to the fight - the pack milled at the terminus and
    // roamed ghosts instead of engaging. Ladder columns ride the
    // march; the dress, the duel and retreats keep theirs.
    assert(EngageAdvance.shouldChaseVisible(
      umsMode = true, isWarrior = true, hasTarget = false,
      hasVisibleEnemy = true, dressEligible = false, retreating = false))
    assert( ! EngageAdvance.shouldChaseVisible(
      umsMode = true, isWarrior = true, hasTarget = true,
      hasVisibleEnemy = true, dressEligible = false, retreating = false))
    assert( ! EngageAdvance.shouldChaseVisible(
      umsMode = false, isWarrior = true, hasTarget = false,
      hasVisibleEnemy = true, dressEligible = false, retreating = false))
    assert( ! EngageAdvance.shouldChaseVisible(
      umsMode = true, isWarrior = false, hasTarget = false,
      hasVisibleEnemy = true, dressEligible = false, retreating = false))
    assert( ! EngageAdvance.shouldChaseVisible(
      umsMode = true, isWarrior = true, hasTarget = false,
      hasVisibleEnemy = false, dressEligible = false, retreating = false))
    assert( ! EngageAdvance.shouldChaseVisible(
      umsMode = true, isWarrior = true, hasTarget = false,
      hasVisibleEnemy = true, dressEligible = true, retreating = false))
    assert( ! EngageAdvance.shouldChaseVisible(
      umsMode = true, isWarrior = true, hasTarget = false,
      hasVisibleEnemy = true, dressEligible = false, retreating = true))
  }

  test("an out-of-range dragoon walks the nearest visible foe down instead of milling") {
    // ZDZD grind: loaded + designated out of reach + hittable nearby
    // withholds every volley (16/17 loaded frames). Focus is already
    // broken for a hull that cannot reach it, so the march walks the
    // near foe down instead of rallying home to mill. One-touch hulls
    // keep the kite (no suicide chases); the band keeps it local.
    assert(EngageAdvance.shouldChaseLocal(
      umsMode = true, isDragoon = true, designatedInRange = false,
      nearestFoeTiles = 3.0, chaseTiles = 7.0, totalHp = 100,
      nearestMeleeTiles = 5.0, dressEligible = false, retreating = false))
    assert( ! EngageAdvance.shouldChaseLocal(
      umsMode = false, isDragoon = true, designatedInRange = false,
      nearestFoeTiles = 3.0, chaseTiles = 7.0, totalHp = 100,
      nearestMeleeTiles = 5.0, dressEligible = false, retreating = false))
    assert( ! EngageAdvance.shouldChaseLocal(
      umsMode = true, isDragoon = false, designatedInRange = false,
      nearestFoeTiles = 3.0, chaseTiles = 7.0, totalHp = 100,
      nearestMeleeTiles = 5.0, dressEligible = false, retreating = false))
    assert( ! EngageAdvance.shouldChaseLocal(
      umsMode = true, isDragoon = true, designatedInRange = true,
      nearestFoeTiles = 3.0, chaseTiles = 7.0, totalHp = 100,
      nearestMeleeTiles = 5.0, dressEligible = false, retreating = false))
    assert( ! EngageAdvance.shouldChaseLocal(
      umsMode = true, isDragoon = true, designatedInRange = false,
      nearestFoeTiles = 9.0, chaseTiles = 7.0, totalHp = 100,
      nearestMeleeTiles = 5.0, dressEligible = false, retreating = false))
    assert( ! EngageAdvance.shouldChaseLocal(
      umsMode = true, isDragoon = true, designatedInRange = false,
      nearestFoeTiles = 3.0, chaseTiles = 7.0, totalHp = 15,
      nearestMeleeTiles = 2.0, dressEligible = false, retreating = false))
    assert( ! EngageAdvance.shouldChaseLocal(
      umsMode = true, isDragoon = true, designatedInRange = false,
      nearestFoeTiles = 3.0, chaseTiles = 7.0, totalHp = 100,
      nearestMeleeTiles = 5.0, dressEligible = true, retreating = false))
    assert( ! EngageAdvance.shouldChaseLocal(
      umsMode = true, isDragoon = true, designatedInRange = false,
      nearestFoeTiles = 3.0, chaseTiles = 7.0, totalHp = 100,
      nearestMeleeTiles = 5.0, dressEligible = false, retreating = true))
  }
}
