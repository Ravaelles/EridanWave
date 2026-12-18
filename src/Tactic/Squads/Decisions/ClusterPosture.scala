package Tactic.Squads.Decisions

/**
 * One verdict per fighting cluster per frame (no game access): the whole
 * cluster shares a posture instead of each unit asking its own sim. Per-unit
 * sims survive as inputs (fighting fraction, penalized advantage) but never
 * as verdicts - that is what ends the half-flees-half-fights split. The
 * hysteresis is load-bearing: leaving Withdraw takes the floor plus sim
 * agreement plus parity, and the Fight edge carries a deadband, so neither
 * line flaps on its own boundary.
 */
object ClusterPosture {

  sealed trait Posture

  /** Close and kill; roles split the spearhead, the flanks, the support. */
  case object Fight extends Posture

  /** Hold formation and let the enemy come; melee still closes. */
  case object HoldLine extends Posture

  /** The whole cluster leaves; re-entry takes the floor plus agreement. */
  case object Withdraw extends Posture

  /** No battle yet or reforming; march dressed, never pose. */
  case object Regroup extends Posture

  /** Duel permission: Fight and HoldLine duel, Withdraw and Regroup
    * walk the march. One predicate so the engage gate and the technique
    * dispatch never disagree on what the posture allows. */
  def advances(posture: Posture): Boolean = posture == Fight || posture == HoldLine

  /** Penalized advantage below parity argues for leaving. */
  val withdrawBelowAdvantage: Double = 1.0

  /** Penalized advantage clearly superior argues for closing. */
  val fightAboveAdvantage: Double = 1.5

  /**
   * Overwhelming line overrules a held retreat vote (pure flags for the
   * suite): when the unit's own squad votes Fight from a clearly
   * superior skim, a stale bus vote - re-armed by fog flicker faster
   * than it expires - must not rout a stronger army that has nothing
   * in front of it. Skim score runs 100 at parity (ArmyStrength.score).
   */
  def overrulesRetreat(posture: Option[Posture], skimScore: Double): Boolean =
    posture.exists(advances) && skimScore / 100.0 >= fightAboveAdvantage

  /** Leaving Fight takes a clear drop, not the edge itself. */
  val fightHoldDeadband: Double = 0.2

  /** DT-hold bar, in ArmyStrengthUnits (owner order): on our own
    * DT plan with no Dark Templar complete yet, Fight exists only
    * at or past this score - below it the cluster holds the main
    * choke instead of walking into a standard opening and dying
    * there. */
  val dtHoldArmyUnits: Double = 400.0

  /** DT-opening bar, in ArmyStrengthUnits (owner order): in an
    * opening that builds Dark Templars, with fewer than two ever
    * produced, Fight exists only at or past this score. */
  val dtOpeningArmyUnits: Double = 245.0

  /** DT fight bar (pure flags/counts for the suite): the hold bar
    * while the plan's first blade is still missing, the opening
    * bar until two DTs were ever produced, none after. */
  def dtFightBar(onDtPlan: Boolean, completeDarkTemplars: Int, dtOpening: Boolean, darkTemplarsEver: Int): Double =
    if (onDtPlan && completeDarkTemplars == 0) dtHoldArmyUnits
    else if (dtOpening && darkTemplarsEver < 2) dtOpeningArmyUnits
    else Double.PositiveInfinity

  /** Army-strength attack bar (owner order, PvP/PvZ ladder): at
    * or past this ArmyStrength score (total skim ratio, 100 at
    * parity) the cluster attacks - numerical advantage is the
    * whole go-signal, no sim band consulted. */
  val armyAttackScore: Double = 300.0

  /** Army-strength return bar (owner order): at or under this
    * score the cluster holds the deploy anchor. The gap to the
    * attack bar is the latch: between the bars the previous
    * side stands, so one number crossing never flaps the army
    * forward and back. */
  val armyReturnScore: Double = 260.0

  /** Army-strength posture (pure score/posture for the suite):
    * the simplified two-state read - Fight at the attack bar,
    * HoldLine at the return bar, the previous side inside the
    * band (Fight keeps attacking; anything else holds). None
    * when the gate is off (PvT and baseless/UMS play keep the
    * sim-band stack below untouched). */
  def armyStrengthPosture(current: Posture, armyStrengthScore: Double, gateOn: Boolean): Option[Posture] =
    if ( ! gateOn) None
    else if (armyStrengthScore >= armyAttackScore) Some(Fight)
    else if (armyStrengthScore <= armyReturnScore) Some(HoldLine)
    else Some(if (current == Fight) Fight else HoldLine)

  /** PvZ leave bar, in ArmyStrength (owner order): the army
    * does not step past the main choke until total strength
    * reaches this score AND the combat-unit floor below
    * stands - either leg missing keeps the hold. */
  val pvzLeaveArmyStrength: Double = 215.0

  /** PvZ leave floor, in combat units (owner order): warriors
    * standing, ours, alive (the count the PvZ pressure vote
    * already reads). */
  val pvzLeaveCombatUnits: Int = 4

  /** Main-choke hold (pure score/count for the suite): armed
    * (PvZ ladder, caller-decided) with either leave leg
    * missing means the cluster stays pinned to the main choke
    * anchor - recomputed per frame, so a rebuilt army resumes
    * leaving the moment both legs stand again. */
  def mainChokeHold(armed: Boolean, armyStrengthScore: Double, combatUnits: Int): Boolean =
    armed && ! (armyStrengthScore >= pvzLeaveArmyStrength && combatUnits >= pvzLeaveCombatUnits)

  /** Early zealot hold distance, in tiles (owner order): while
    * the zealot count below stands unmet, the line forms this
    * far off the main heart toward the main choke - worker
    * support in reach, never a lone blade on the choke mouth. */
  val earlyZealotHoldTiles: Double = 6.0

  /** Early zealot count bar (owner order): fewer zealots than
    * this, the early hold stands. */
  val earlyZealotCount: Int = 4

  /** Building-attack window, in frames (owner order,
    * Atlantis-style): any of our buildings attacked inside
    * this window releases the early hold forward - the line
    * leaves the six-tile ground to defend the pylon being
    * chewed instead of posing while it burns the economy. */
  val buildingAttackWindowFrames: Int = 120

  /** Building attacked recently (pure frames for the suite):
    * the last under-attack frame of any of our buildings sits
    * inside the window (-1 = never). */
  def buildingAttackedRecently(lastAttackFrame: Int, frame: Int): Boolean =
    lastAttackFrame >= 0 && frame - lastAttackFrame <= buildingAttackWindowFrames

  /** Early zealot hold (pure count for the suite): armed
    * (ladder Protoss, caller-decided) below the zealot bar,
    * released forward while any building attack is fresh. */
  def earlyZealotHold(armed: Boolean, zealotCount: Int, buildingAttackedRecently: Boolean = false): Boolean =
    armed && zealotCount < earlyZealotCount && ! buildingAttackedRecently

  /** Sim agreement, asymmetric: flee below, rejoin above. */
  val startWithdrawBelow: Double = 0.35

  /** Sim agreement, asymmetric: flee below, rejoin above. */
  val stopWithdrawAbove: Double = 0.65

  /** Without this much of the squad judged, no forecast flips anything. */
  val minimumCoverage: Double = 0.5

  /**
   * Next posture (pure numbers for the suite): the caller penalizes the
   * advantage through RetreatExtraPenalties first, so a fresh wound reads
   * weaker than the sim claims without this kernel knowing about frames.
   * Baseless maps never withdraw, but they may hold: with nowhere to
   * regroup to, contact reads the same band as everywhere else - an
   * even or losing line holds instead of charging into a superior one.
   * Calm still regroups: with no contact there is nothing to hold
   * against, so the line dresses out instead of posing.
   * A forbidden retreat (RetreatAllowed) skips everything and reads the
   * band straight away: no floor to sit, no agreement to wait for.
   * A forced fight (UMS micro maps) skips everything too: the whole
   * point of the map is the duel, so the line promotes fighting and
   * leaves local withdrawals to the technique's own margins.
   * The DT-opening bar (owner order) rides above all of it: when the
   * caller passes a finite `dtFightBar`, Fight - forced, held or
   * band-won - exists only at or past that ArmyStrengthUnits score.
   * The army-strength gate (owner order, PvP/PvZ ladder) reads
   * above the band the same way: attack at 300 ArmyStrength,
   * hold at 260, latch between - the sim stack below still owns
   * every matchup where the caller leaves the gate off.
   */
  def next(
    current: Posture,
    fightingFraction: Double,
    coverageFraction: Double,
    advantageRatio: Double,
    inContact: Boolean,
    framesSinceWithdraw: Int,
    canWithdraw: Boolean = true,
    retreatAllowed: Boolean = true,
    forceFight: Boolean = false,
    regroupClear: Boolean = true,
    armyUnitsScore: Double = 0.0,
    dtFightBar: Double = Double.PositiveInfinity,
    armyStrengthScore: Double = 0.0,
    armyStrengthGate: Boolean = false): Posture = {
    // DT-opening fight bar (owner order): below the bar the Fight
    // posture is forbidden outright - a forced fight and a held
    // Fight both demote through the band instead of charging.
    val fightAllowed = dtFightBar == Double.PositiveInfinity || armyUnitsScore >= dtFightBar
    // Army-strength gate (owner order, PvP/PvZ ladder): the
    // simplified posture read rides above the sim band - attack
    // at 300, hold the anchor at 260, latch between. A gated
    // Fight the DT bar forbids demotes through the band like
    // any other forbidden Fight; the caller's DT pin and forced
    // withdraw still compose above this kernel.
    armyStrengthPosture(current, armyStrengthScore, armyStrengthGate) match {
      case Some(Fight) => return if (fightAllowed) Fight else band(current, advantageRatio, inContact, fightAllowed)
      case Some(posture) => return posture
      case None => ()
    }
    if (forceFight && fightAllowed) return Fight
    if ( ! retreatAllowed) return band(current, advantageRatio, inContact, fightAllowed)

    if (coverageFraction < minimumCoverage)
      return if (current == Fight && ! fightAllowed) band(current, advantageRatio, inContact, fightAllowed) else current

    if ( ! canWithdraw) return if (inContact) band(current, advantageRatio, inContact, fightAllowed) else Regroup

    if (current == Withdraw)
      return withdrawPosture(current, fightingFraction, advantageRatio, inContact, framesSinceWithdraw, regroupClear, fightAllowed)

    if (fightingFraction < startWithdrawBelow) return Withdraw

    band(current, advantageRatio, inContact, fightAllowed)
  }

  /** Withdrawal stage (pure numbers for the suite): the floor
    * holds the run, sim agreement plus parity frees it through
    * the band - leaving for a calm Regroup additionally needs
    * the enemy clear of reach plus five (the regroup guard);
    * counterattacks and contact holds keep their exits. */
  private def withdrawPosture(
      current: Posture,
      fightingFraction: Double,
      advantageRatio: Double,
      inContact: Boolean,
      framesSinceWithdraw: Int,
      regroupClear: Boolean,
      fightAllowed: Boolean): Posture = {
    if (RetreatExtraPenalties.shouldHoldWithdraw(framesSinceWithdraw)) return Withdraw

    if (fightingFraction > stopWithdrawAbove && advantageRatio >= withdrawBelowAdvantage) {
      val target = band(current, advantageRatio, inContact, fightAllowed)

      return if (target == Regroup && ! regroupClear) Withdraw else target
    }

    Withdraw
  }

  private def band(current: Posture, advantage: Double, inContact: Boolean, fightAllowed: Boolean = true): Posture = {
    if (fightAllowed && advantage >= fightAboveAdvantage) return Fight

    if (fightAllowed && current == Fight && advantage >= fightAboveAdvantage - fightHoldDeadband) return Fight

    if (inContact) HoldLine else Regroup
  }
}
