package Micro.Actions.Protoss.Zealot

import org.scalatest.funsuite.AnyFunSuite

class DuelDecisionSuite extends AnyFunSuite {

  import DuelDecision._

  private def facts(
      outnumbered : Boolean = false,
      dying       : Boolean = false,
      duelling    : Boolean = false,
      outnumbering: Boolean = false,
      umsDuel     : Boolean = false,
      armyShare   : Double = 0.0): DuelFacts =
    DuelFacts(outnumbered, dying, duelling, outnumbering, umsDuel, armyShare)

  test("no rule firing keeps previous orders") {
    assert(decide(facts()) == Undecided)
  }

  test("each rule fires alone") {
    assert(decide(facts(outnumbered = true)) == FallbackOutnumbered)
    assert(decide(facts(dying = true)) == FallbackDying)
    assert(decide(facts(duelling = true)) == EngageEven)
    assert(decide(facts(outnumbering = true)) == EngageAsNumerous)
  }

  test("priority follows the historical order") {
    assert(decide(facts(outnumbered = true, dying = true, duelling = true, outnumbering = true)) == FallbackOutnumbered)
    assert(decide(facts(dying = true, duelling = true, outnumbering = true)) == FallbackDying)
    assert(decide(facts(duelling = true, outnumbering = true)) == EngageEven)
  }

  test("UMS blades hold the line to minus five percent, mobbed or bleeding") {
    // Owner order (4+3Zeal_v_4+3Zeal): same speed, no cannons - a
    // routing blade donates its swings walking home, so the per-hull
    // fallback waits until the army trails past five percent. Past it
    // the fallback resumes; the sim vote below owns the deeper grind.
    assert(DuelDecision.fightShareFloor == 0.475)
    // Even shares: the table abstains and the sim vote fights.
    assert(decide(facts(outnumbered = true, umsDuel = true, armyShare = 0.50)) == Undecided)
    assert(decide(facts(dying = true, umsDuel = true, armyShare = 0.50)) == Undecided)
    // At the floor they still hold; a hair past it they fall back.
    assert(decide(facts(outnumbered = true, umsDuel = true, armyShare = 0.475)) == Undecided)
    assert(decide(facts(outnumbered = true, umsDuel = true, armyShare = 0.47)) == FallbackOutnumbered)
    assert(decide(facts(dying = true, umsDuel = true, armyShare = 0.47)) == FallbackDying)
    // Ladder keeps the old per-hull verdict at any share.
    assert(decide(facts(outnumbered = true, umsDuel = false, armyShare = 0.90)) == FallbackOutnumbered)
    assert(decide(facts(dying = true, umsDuel = false, armyShare = 0.90)) == FallbackDying)
  }

  test("UMS doubles the fight margin: four blades to rout, half the hp to die") {
    assert(DuelDecision.outnumberedLimit(umsMode = false) == 1)
    assert(DuelDecision.outnumberedLimit(umsMode = true) == 3)
    assert( ! DuelDecision.outnumberedBy(2, umsMode = true))
    assert(DuelDecision.outnumberedBy(4, umsMode = true))
    assert(DuelDecision.outnumberedBy(2, umsMode = false))
    assert(DuelDecision.dyingBelowHp(umsMode = false) == 14)
    assert(DuelDecision.dyingBelowHp(umsMode = true) == 7)
  }

  test("UMS fallbacks stay per-hull: the army OR never opens on them") {
    // Owner order (4+3Zeal): one hull's one-frame FallbackDying walked
    // six fighting hulls home - the set below is exactly the verdicts
    // the army bus ignores on baseless maps.
    assert(DuelDecision.perHullFallbackReasons == Set("FallbackOutnumbered", "FallbackDying"))
  }
}
