package Micro.Actions.Combat.Decisioning

import Micro.Actions.Combat.Decisioning.Formation.FormationHold
import org.scalatest.funsuite.AnyFunSuite

class FormationHoldSuite extends AnyFunSuite {

  // All distances in tiles (1 tile = 32 px, as in Atlantis).

  test("holds the line when the enemy sits two tiles beyond our range") {
    assert(FormationHold.shouldHoldLine(
      tilesBeyondRange  = 2.0,
      melee             = false,
      hasFormation      = true,
      flanking          = false,
      unitEngaged       = false,
      enemyFired        = false))
  }

  test("starts the fight once the enemy is one tile beyond our range") {
    assert( ! FormationHold.shouldHoldLine(
      tilesBeyondRange  = 1.0,
      melee             = false,
      hasFormation      = true,
      flanking          = false,
      unitEngaged       = false,
      enemyFired        = false))
  }

  test("releases the line exactly at the 1.1 tile band edge") {
    assert( ! FormationHold.shouldHoldLine(
      tilesBeyondRange  = FormationHold.holdReleaseTiles,
      melee             = false,
      hasFormation      = true,
      flanking          = false,
      unitEngaged       = false,
      enemyFired        = false))
  }

  test("a dummy past the pursuit horizon gets marched down, not posed at") {
    assert(FormationHold.shouldHoldLine(
      tilesBeyondRange  = FormationHold.holdPursuitTiles,
      melee             = false,
      hasFormation      = true,
      flanking          = false,
      unitEngaged       = false,
      enemyFired        = false))
    assert( ! FormationHold.shouldHoldLine(
      tilesBeyondRange  = FormationHold.holdPursuitTiles + 0.01,
      melee             = false,
      hasFormation      = true,
      flanking          = false,
      unitEngaged       = false,
      enemyFired        = false))
  }

  test("holds just outside the release band") {
    assert(FormationHold.shouldHoldLine(
      tilesBeyondRange  = FormationHold.holdReleaseTiles + 0.1,
      melee             = false,
      hasFormation      = true,
      flanking          = false,
      unitEngaged       = false,
      enemyFired        = false))
  }

  test("releases the line once the enemy is inside our range") {
    assert( ! FormationHold.shouldHoldLine(
      tilesBeyondRange  = -0.5,
      melee             = false,
      hasFormation      = true,
      flanking          = false,
      unitEngaged       = false,
      enemyFired        = false))
  }

  test("melee still closes even when far outranged") {
    assert( ! FormationHold.shouldHoldLine(
      tilesBeyondRange  = 3.0,
      melee             = true,
      hasFormation      = true,
      flanking          = false,
      unitEngaged       = false,
      enemyFired        = false))
  }

  test("equal reach walks into the first volley instead of holding") {
    assert( ! FormationHold.shouldHoldLine(
      tilesBeyondRange  = 3.0,
      melee             = false,
      hasFormation      = true,
      flanking          = false,
      unitEngaged       = false,
      enemyFired        = false,
      enemyOutranges    = false))
  }

  test("longer enemy reach still holds the line") {
    assert(FormationHold.shouldHoldLine(
      tilesBeyondRange  = 3.0,
      melee             = false,
      hasFormation      = true,
      flanking          = false,
      unitEngaged       = false,
      enemyFired        = false,
      enemyOutranges    = true))
  }

  test("nothing to hold without a formation") {
    assert( ! FormationHold.shouldHoldLine(
      tilesBeyondRange  = 3.0,
      melee             = false,
      hasFormation      = false,
      flanking          = false,
      unitEngaged       = false,
      enemyFired        = false))
  }

  test("flankers keep circling instead of holding") {
    assert( ! FormationHold.shouldHoldLine(
      tilesBeyondRange  = 3.0,
      melee             = false,
      hasFormation      = true,
      flanking          = true,
      unitEngaged       = false,
      enemyFired        = false))
  }

  test("joins the fight once this unit is itself engaged") {
    assert( ! FormationHold.shouldHoldLine(
      tilesBeyondRange  = 3.0,
      melee             = false,
      hasFormation      = true,
      flanking          = false,
      unitEngaged       = true,
      enemyFired        = false))
  }

  test("joins the fight once an enemy in range opened fire") {
    assert( ! FormationHold.shouldHoldLine(
      tilesBeyondRange  = 3.0,
      melee             = false,
      hasFormation      = true,
      flanking          = false,
      unitEngaged       = false,
      enemyFired        = true))
  }

  test("breaks formation to attack buildings normally") {
    assert( ! FormationHold.shouldHoldLine(
      tilesBeyondRange  = 3.0,
      melee             = false,
      hasFormation      = true,
      flanking          = false,
      unitEngaged       = false,
      enemyFired        = false,
      targetHoldable    = false))
  }

  test("holds against armed combat units outside the release band") {
    assert(FormationHold.shouldHoldLine(
      tilesBeyondRange  = 3.0,
      melee             = false,
      hasFormation      = true,
      flanking          = false,
      unitEngaged       = false,
      enemyFired        = false,
      targetHoldable    = true))
  }

  test("only what shoots ground holds the line") {
    // Marine: warrior, shoots ground, not a building - holdable.
    assert(FormationHold.isHoldableTarget(isWarrior = true, attacksGround = true, isBuilding = false, isCombatBuilding = false))
    // Sunken: warrior building that shoots ground - holdable.
    assert(FormationHold.isHoldableTarget(isWarrior = true, attacksGround = true, isBuilding = true, isCombatBuilding = true))
    // Missile Turret: combat building, air-only - marched down, never posed against.
    assert( ! FormationHold.isHoldableTarget(isWarrior = true, attacksGround = false, isBuilding = true, isCombatBuilding = true))
    // Spore Colony: same air-only story on the Zerg side.
    assert( ! FormationHold.isHoldableTarget(isWarrior = true, attacksGround = false, isBuilding = true, isCombatBuilding = true))
    // Unarmed or non-combat masonry never holds the line either.
    assert( ! FormationHold.isHoldableTarget(isWarrior = false, attacksGround = true, isBuilding = false, isCombatBuilding = false))
    assert( ! FormationHold.isHoldableTarget(isWarrior = true, attacksGround = true, isBuilding = true, isCombatBuilding = false))
  }

  test("advances only once every unit sits in its slot") {
    assert(FormationHold.shouldAdvanceInFormation(1.0, 100.0))
    assert( ! FormationHold.shouldAdvanceInFormation(0.99, 100.0))
    assert( ! FormationHold.shouldAdvanceInFormation(0.0, 100.0))
  }

  test("advance factor runs weak-even-strong through the orientational pins") {
    // Owner order (mighty architecture): +150% local doubles the pace,
    // even steps at three-fifths, weak crawls at one fifth - piecewise
    // linear between the pins, clamped past them.
    assert(FormationHold.strongAdvanceAdvantage == 250.0)
    assert(FormationHold.evenAdvanceAdvantage == 100.0)
    assert(FormationHold.weakAdvanceAdvantage == 50.0)
    assert(FormationHold.advanceFactor(250.0) == 2.0)
    assert(FormationHold.advanceFactor(50.0) == 0.2)
    assert(FormationHold.advanceFactor(1000.0) == 2.0)
    assert(FormationHold.advanceFactor(0.0) == 0.2)
    // Piecewise-linear midpoints, floating-point tolerant by design.
    assert(Math.abs(FormationHold.advanceFactor(100.0) - 0.6) < 1e-9)
    assert(Math.abs(FormationHold.advanceFactor(75.0) - 0.4) < 1e-9)
    assert(Math.abs(FormationHold.advanceFactor(175.0) - 1.3) < 1e-9)
  }

  test("advance cadence follows the reciprocal, monotone in the odds") {
    // A hotter duel never steps less often: every frame crushing,
    // every second even, every fifth weak.
    assert(FormationHold.advanceCadenceFrames(2.0, vsStaticDefense = false) == 1)
    assert(FormationHold.advanceCadenceFrames(1.3, vsStaticDefense = false) == 1)
    assert(FormationHold.advanceCadenceFrames(0.6, vsStaticDefense = false) == 2)
    assert(FormationHold.advanceCadenceFrames(0.2, vsStaticDefense = false) == 5)
    assert(FormationHold.advanceStepDue(frame = 7, cadenceFrames = 1))
    assert(FormationHold.advanceStepDue(frame = 8, cadenceFrames = 2))
    assert( ! FormationHold.advanceStepDue(frame = 7, cadenceFrames = 2))
    assert(FormationHold.advanceStepDue(frame = 10, cadenceFrames = 5))
    assert( ! FormationHold.advanceStepDue(frame = 11, cadenceFrames = 5))
  }

  test("masonry always crawls, whatever the odds") {
    // Cannons and Sunkens punish the eager: slowest pace even crushing.
    assert(FormationHold.staticCrawlFrames == 8)
    assert(FormationHold.advanceCadenceFrames(2.0, vsStaticDefense = true) == 8)
    assert(FormationHold.advanceCadenceFrames(0.2, vsStaticDefense = true) == 8)
  }

  test("a crushing line may step half-formed, nothing else may") {
    // The double pace is the missing wait: at +150% local the line
    // does not stand for its stragglers, below it the full line owns
    // every step.
    assert(FormationHold.halfFormedAdvanceFraction == 0.5)
    assert(FormationHold.shouldAdvanceInFormation(0.5, 250.0))
    assert( ! FormationHold.shouldAdvanceInFormation(0.49, 250.0))
    assert( ! FormationHold.shouldAdvanceInFormation(0.5, 249.9))
    assert( ! FormationHold.shouldAdvanceInFormation(0.99, 100.0))
  }

  test("fraction in slot counts units inside one tile of their slot") {
    assert(FormationHold.fractionInSlot(Seq(0.0, 10.0, 31.0)) == 1.0)
    assert(FormationHold.fractionInSlot(Seq(0.0, 10.0, 33.0)) == 2.0 / 3.0)
    assert(FormationHold.fractionInSlot(Seq.empty) == 1.0)
  }
}
