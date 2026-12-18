package Tactic.Squads.Decisions

import Tactic.Squads.Decisions.ClusterPosture._
import org.scalatest.funsuite.AnyFunSuite

class ClusterPostureSuite extends AnyFunSuite {

  private def next(
    current: Posture = Fight,
    fighting: Double = 1.0,
    coverage: Double = 1.0,
    advantage: Double = 2.0,
    inContact: Boolean = true,
    sinceWithdraw: Int = 1000,
    retreatAllowed: Boolean = true,
    forceFight: Boolean = false,
    regroupClear: Boolean = true,
    armyUnitsScore: Double = 0.0,
    dtFightBar: Double = Double.PositiveInfinity,
    armyStrengthScore: Double = 0.0,
    armyStrengthGate: Boolean = false): Posture =
    ClusterPosture.next(current, fighting, coverage, advantage, inContact, sinceWithdraw, retreatAllowed = retreatAllowed, forceFight = forceFight, regroupClear = regroupClear, armyUnitsScore = armyUnitsScore, dtFightBar = dtFightBar, armyStrengthScore = armyStrengthScore, armyStrengthGate = armyStrengthGate)

  test("no forecast never flips anything") {
    assert(next(Fight, coverage = 0.4) == Fight)
    assert(next(Withdraw, coverage = 0.4, sinceWithdraw = 0) == Withdraw)
    assert(next(HoldLine, coverage = 0.0) == HoldLine)
    assert(next(Regroup, coverage = 0.49) == Regroup)
  }

  test("a collapsing sim vote withdraws from any posture") {
    assert(next(Fight, fighting = 0.2) == Withdraw)
    assert(next(HoldLine, fighting = 0.0) == Withdraw)
    assert(next(Regroup, fighting = 0.34, inContact = false) == Withdraw)
  }

  test("the floor holds the withdrawal against any forecast") {
    assert(next(Withdraw, fighting = 1.0, advantage = 10.0, sinceWithdraw = 0) == Withdraw)
    assert(next(Withdraw, fighting = 1.0, advantage = 10.0, sinceWithdraw = 47) == Withdraw)
    assert(next(Withdraw, fighting = 1.0, advantage = 10.0, sinceWithdraw = 48) == Fight)
  }

  test("leaving takes sim agreement plus parity, then reads the band") {
    assert(next(Withdraw, fighting = 0.5, advantage = 5.0, sinceWithdraw = 500) == Withdraw)
    assert(next(Withdraw, fighting = 0.9, advantage = 0.9, sinceWithdraw = 500) == Withdraw)
    assert(next(Withdraw, fighting = 0.9, advantage = 1.2, sinceWithdraw = 500) == HoldLine)
    assert(next(Withdraw, fighting = 0.9, advantage = 1.2, sinceWithdraw = 500, inContact = false) == Regroup)
    assert(next(Withdraw, fighting = 0.9, advantage = 2.0, sinceWithdraw = 500) == Fight)
  }

  test("regroup waits while a foe still reaches the line") {
    // Owner order (regroup guard): leaving Withdraw for a calm
    // Regroup needs the enemy clear of reach plus five - inside
    // the band the run continues. Counterattack (Fight) and
    // standing in contact (HoldLine) are not regroups.
    assert(next(Withdraw, fighting = 0.9, advantage = 1.2, sinceWithdraw = 500, inContact = false, regroupClear = false) == Withdraw)
    assert(next(Withdraw, fighting = 0.9, advantage = 1.2, sinceWithdraw = 500, inContact = false, regroupClear = true) == Regroup)
    assert(next(Withdraw, fighting = 0.9, advantage = 2.0, sinceWithdraw = 500, regroupClear = false) == Fight)
    assert(next(Withdraw, fighting = 0.9, advantage = 1.2, sinceWithdraw = 500, regroupClear = false) == HoldLine)
  }

  test("superiority fights, parity holds the line, calm regroups") {
    assert(next(Fight, advantage = 2.0) == Fight)
    assert(next(Regroup, fighting = 0.8, advantage = 2.0) == Fight)
    assert(next(Fight, fighting = 0.8, advantage = 1.2) == HoldLine)
    assert(next(HoldLine, fighting = 0.8, advantage = 1.2) == HoldLine)
    assert(next(HoldLine, fighting = 0.8, advantage = 1.2, inContact = false) == Regroup)
  }

  test("the Fight edge carries a deadband, never the line itself") {
    assert(next(Fight, fighting = 0.8, advantage = 1.4) == Fight)
    assert(next(Fight, fighting = 0.8, advantage = 1.2) == HoldLine)
    assert(next(HoldLine, fighting = 0.8, advantage = 1.4) == HoldLine)
  }

  test("baseless maps never withdraw, but a losing line holds instead of charging; calm regroups") {
    assert(ClusterPosture.next(Withdraw, 0.0, 1.0, 2.0, inContact = true, 0, canWithdraw = false) == Fight)
    assert(ClusterPosture.next(Fight, 0.0, 1.0, 0.5, inContact = true, 500, canWithdraw = false) == HoldLine)
    assert(ClusterPosture.next(Fight, 0.8, 1.0, 2.0, inContact = false, 500, canWithdraw = false) == Regroup)
    assert(ClusterPosture.next(Regroup, 0.0, 1.0, 0.5, inContact = true, 0, canWithdraw = false) == HoldLine)
    assert(ClusterPosture.next(Regroup, 0.8, 1.0, 2.0, inContact = true, 0, canWithdraw = false) == Fight)
  }

  test("only Fight and HoldLine duel") {
    assert(ClusterPosture.advances(Fight))
    assert(ClusterPosture.advances(HoldLine))
    assert( ! ClusterPosture.advances(Withdraw))
    assert( ! ClusterPosture.advances(Regroup))
  }

  test("an overwhelming line overrules a stale retreat vote") {
    assert(ClusterPosture.overrulesRetreat(Some(Fight), skimScore = 150.0))
    assert(ClusterPosture.overrulesRetreat(Some(HoldLine), skimScore = 200.0))
    assert( ! ClusterPosture.overrulesRetreat(Some(Fight), skimScore = 149.9))
    assert( ! ClusterPosture.overrulesRetreat(Some(Withdraw), skimScore = 500.0))
    assert( ! ClusterPosture.overrulesRetreat(None, skimScore = 500.0))
  }

  test("a forbidden retreat reads the band instead of withdrawing") {
    assert(next(Fight, fighting = 0.2, retreatAllowed = false) == Fight)
    assert(next(HoldLine, fighting = 0.0, advantage = 1.2, retreatAllowed = false) == HoldLine)
    assert(next(Regroup, fighting = 0.0, advantage = 1.2, inContact = false, retreatAllowed = false) == Regroup)
    assert(next(Withdraw, fighting = 0.0, advantage = 1.2, sinceWithdraw = 0, retreatAllowed = false) == HoldLine)
    assert(next(Withdraw, fighting = 1.0, advantage = 10.0, sinceWithdraw = 0, retreatAllowed = false) == Fight)
  }

  test("the DT-opening bar forbids Fight below 245 ArmyStrengthUnits, forced or held") {
    // Owner order: in a Dark Templar opening with fewer than two DTs
    // ever produced, Fight exists only at score >= 245 - band wins,
    // deadband holds and forced fights all demote through the band.
    assert(next(Fight, advantage = 3.0, armyUnitsScore = 244.9, dtFightBar = 245.0) == HoldLine)
    assert(next(Fight, advantage = 3.0, armyUnitsScore = 245.0, dtFightBar = 245.0) == Fight)
    assert(next(Fight, advantage = 1.4, armyUnitsScore = 100.0, dtFightBar = 245.0) == HoldLine)
    assert(next(Regroup, advantage = 3.0, inContact = false, armyUnitsScore = 100.0, dtFightBar = 245.0) == Regroup)
    assert(next(Fight, coverage = 0.4, armyUnitsScore = 100.0, dtFightBar = 245.0) == HoldLine)
    assert(next(Withdraw, fighting = 0.0, coverage = 0.0, advantage = 0.1, inContact = false, sinceWithdraw = 0, forceFight = true, armyUnitsScore = 100.0, dtFightBar = 245.0) == Withdraw)
    assert(next(Withdraw, fighting = 0.0, coverage = 0.0, advantage = 0.1, inContact = false, sinceWithdraw = 0, forceFight = true, armyUnitsScore = 245.0, dtFightBar = 245.0) == Fight)
    // No bar passed: today's band exactly as before.
    assert(next(Fight, advantage = 3.0, armyUnitsScore = 100.0) == Fight)
  }

  test("the DT-hold bar reads 400 until the first blade completes, then the opening tail") {
    // Owner order (vs standard openings): on our DT plan with no
    // Dark Templar complete, Fight needs 400 ArmyStrengthUnits;
    // after the first completion the <2-ever opening bar (245)
    // rules the tail; from two ever produced the bar is gone.
    assert(ClusterPosture.dtHoldArmyUnits == 400.0)
    assert(ClusterPosture.dtOpeningArmyUnits == 245.0)
    assert(ClusterPosture.dtFightBar(onDtPlan = true, completeDarkTemplars = 0, dtOpening = true, darkTemplarsEver = 0) == 400.0)
    assert(ClusterPosture.dtFightBar(onDtPlan = true, completeDarkTemplars = 0, dtOpening = true, darkTemplarsEver = 1) == 400.0)
    assert(ClusterPosture.dtFightBar(onDtPlan = true, completeDarkTemplars = 1, dtOpening = true, darkTemplarsEver = 1) == 245.0)
    assert(ClusterPosture.dtFightBar(onDtPlan = true, completeDarkTemplars = 2, dtOpening = true, darkTemplarsEver = 2) == Double.PositiveInfinity)
    assert(ClusterPosture.dtFightBar(onDtPlan = false, completeDarkTemplars = 0, dtOpening = true, darkTemplarsEver = 0) == 245.0)
    assert(ClusterPosture.dtFightBar(onDtPlan = false, completeDarkTemplars = 0, dtOpening = false, darkTemplarsEver = 0) == Double.PositiveInfinity)
    // Through the kernel: below 400 no Fight even band-won, at 400 it frees.
    assert(next(Regroup, advantage = 3.0, inContact = false, armyUnitsScore = 399.9, dtFightBar = 400.0) == Regroup)
    assert(next(Regroup, advantage = 3.0, inContact = false, armyUnitsScore = 400.0, dtFightBar = 400.0) == Fight)
  }

  test("the army-strength gate attacks at 300, holds at 260, latches between") {
    // Owner order (PvP/PvZ ladder simplification): at or past
    // 300 ArmyStrength the cluster attacks whatever the sim
    // band says; at or under 260 it holds; between the bars
    // the previous side stands - Fight keeps attacking, every
    // other posture holds. Gate off: today's stack exactly.
    assert(ClusterPosture.armyAttackScore == 300.0)
    assert(ClusterPosture.armyReturnScore == 260.0)
    assert(ClusterPosture.armyStrengthPosture(Regroup, 300.0, gateOn = true).contains(Fight))
    assert(ClusterPosture.armyStrengthPosture(Fight, 260.0, gateOn = true).contains(HoldLine))
    assert(ClusterPosture.armyStrengthPosture(Fight, 280.0, gateOn = true).contains(Fight))
    assert(ClusterPosture.armyStrengthPosture(Regroup, 280.0, gateOn = true).contains(HoldLine))
    assert(ClusterPosture.armyStrengthPosture(Withdraw, 280.0, gateOn = true).contains(HoldLine))
    assert(ClusterPosture.armyStrengthPosture(Fight, 500.0, gateOn = false).isEmpty)
    // Through the kernel: the gate rides above band, coverage
    // and collapsing sims - crushing strength attacks, weakness
    // holds the deploy anchor instead of charging or routing.
    assert(next(Regroup, fighting = 0.0, coverage = 0.0, advantage = 0.1, inContact = false, armyStrengthScore = 300.0, armyStrengthGate = true) == Fight)
    assert(next(Fight, fighting = 1.0, advantage = 3.0, armyStrengthScore = 260.0, armyStrengthGate = true) == HoldLine)
    assert(next(Fight, fighting = 0.0, advantage = 0.1, armyStrengthScore = 280.0, armyStrengthGate = true) == Fight)
    assert(next(Regroup, fighting = 1.0, advantage = 3.0, inContact = false, armyStrengthScore = 280.0, armyStrengthGate = true) == HoldLine)
    // The DT bar still demotes a gated Fight through the band.
    assert(next(Fight, advantage = 0.5, inContact = false, armyUnitsScore = 100.0, dtFightBar = 400.0, armyStrengthScore = 350.0, armyStrengthGate = true) == Regroup)
    // Gate off: the sim band alone decides, as before.
    assert(next(Regroup, fighting = 0.0, coverage = 0.0, advantage = 0.1, inContact = false, armyStrengthScore = 350.0) == Regroup)
  }

  test("the PvZ main-choke hold releases only at 215 strength with four combat units") {
    // Owner order: in PvZ the army does not leave the main
    // choke until ArmyStrength (total) reaches 215 AND at
    // least four combat units stand - either leg missing
    // keeps the hold.
    assert(ClusterPosture.pvzLeaveArmyStrength == 215.0)
    assert(ClusterPosture.pvzLeaveCombatUnits == 4)
    assert(ClusterPosture.mainChokeHold(armed = true, armyStrengthScore = 215.0, combatUnits = 4) == false)
    assert(ClusterPosture.mainChokeHold(armed = true, armyStrengthScore = 214.9, combatUnits = 4))
    assert(ClusterPosture.mainChokeHold(armed = true, armyStrengthScore = 215.0, combatUnits = 3))
    assert(ClusterPosture.mainChokeHold(armed = true, armyStrengthScore = 1000.0, combatUnits = 3))
    assert(ClusterPosture.mainChokeHold(armed = true, armyStrengthScore = 0.0, combatUnits = 0))
    assert(ClusterPosture.mainChokeHold(armed = false, armyStrengthScore = 0.0, combatUnits = 0) == false)
  }

  test("fewer than four zealots hold six tiles off the main toward the choke") {
    // Owner order (Steamhammer early ling attack): while the
    // zealot count is under four the line forms close to the
    // main (six tiles toward the main choke, worker support in
    // reach) instead of a lone blade posing on the choke mouth.
    assert(ClusterPosture.earlyZealotHoldTiles == 6.0)
    assert(ClusterPosture.earlyZealotCount == 4)
    assert(ClusterPosture.earlyZealotHold(armed = true, zealotCount = 0))
    assert(ClusterPosture.earlyZealotHold(armed = true, zealotCount = 3))
    assert( ! ClusterPosture.earlyZealotHold(armed = true, zealotCount = 4))
    assert( ! ClusterPosture.earlyZealotHold(armed = false, zealotCount = 1))
    // Release (owner order, Atlantis-style): any of our buildings
    // attacked within the last 120 frames opens the forward
    // fight - the line leaves the six-tile ground to defend the
    // pylon instead of posing while lings chew it down.
    assert(ClusterPosture.buildingAttackWindowFrames == 120)
    assert(ClusterPosture.buildingAttackedRecently(lastAttackFrame = 1000, frame = 1120))
    assert( ! ClusterPosture.buildingAttackedRecently(lastAttackFrame = 1000, frame = 1121))
    assert( ! ClusterPosture.buildingAttackedRecently(lastAttackFrame = -1, frame = 100))
    assert( ! ClusterPosture.earlyZealotHold(armed = true, zealotCount = 2, buildingAttackedRecently = true))
    assert(ClusterPosture.earlyZealotHold(armed = true, zealotCount = 2, buildingAttackedRecently = false))
  }

  test("a forced fight fights from any posture, any forecast") {
    assert(next(Withdraw, fighting = 0.0, coverage = 0.0, advantage = 0.1, inContact = false, sinceWithdraw = 0, forceFight = true) == Fight)
    assert(next(Regroup, fighting = 0.2, coverage = 0.4, advantage = 0.5, inContact = true, forceFight = true) == Fight)
    assert(next(HoldLine, fighting = 1.0, coverage = 1.0, advantage = 3.0, inContact = true, forceFight = true) == Fight)
  }
}
