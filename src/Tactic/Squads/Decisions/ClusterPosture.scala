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
    dtFightBar: Double = Double.PositiveInfinity): Posture = {
    // DT-opening fight bar (owner order): below the bar the Fight
    // posture is forbidden outright - a forced fight and a held
    // Fight both demote through the band instead of charging.
    val fightAllowed = dtFightBar == Double.PositiveInfinity || armyUnitsScore >= dtFightBar
    if (forceFight && fightAllowed) return Fight
    if ( ! retreatAllowed) return band(current, advantageRatio, inContact, fightAllowed)

    if (coverageFraction < minimumCoverage)
      return if (current == Fight && ! fightAllowed) band(current, advantageRatio, inContact, fightAllowed) else current

    if ( ! canWithdraw) return if (inContact) band(current, advantageRatio, inContact, fightAllowed) else Regroup

    if (current == Withdraw) {
      if (RetreatExtraPenalties.shouldHoldWithdraw(framesSinceWithdraw)) return Withdraw

      if (fightingFraction > stopWithdrawAbove && advantageRatio >= withdrawBelowAdvantage) {
        // Regroup guard (owner order): leaving for a calm Regroup
        // needs the enemy clear of reach plus five - inside the
        // band the run continues. Counterattack and contact
        // holds are not regroups and keep their exits.
        val target = band(current, advantageRatio, inContact, fightAllowed)

        return if (target == Regroup && ! regroupClear) Withdraw else target
      }

      return Withdraw
    }

    if (fightingFraction < startWithdrawBelow) return Withdraw

    band(current, advantageRatio, inContact, fightAllowed)
  }

  private def band(current: Posture, advantage: Double, inContact: Boolean, fightAllowed: Boolean = true): Posture = {
    if (fightAllowed && advantage >= fightAboveAdvantage) return Fight

    if (fightAllowed && current == Fight && advantage >= fightAboveAdvantage - fightHoldDeadband) return Fight

    if (inContact) HoldLine else Regroup
  }
}
