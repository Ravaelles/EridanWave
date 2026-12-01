package Micro.Actions.Combat.Decisioning.Kiting

/**
 * Entry gates (owner order): the duel opens only for hulls that may
 * fight it - PvP lobby holds its fresh shields, steady ground holds
 * fresh hulls and the stronger pack, and nobody duels without a
 * victim. Pressed hulls skip the steady hold: the bar already spoke.
 */
object KiteEntryGates {

  def gate(dragoon: DragoonDuel, zergRules: Boolean, pvpRules: Boolean, terranPure: Boolean, f: KiteSituation): Option[KiteVerdict] = {
    val cooling = ! dragoon.holdsForVolley(f.cooldownLeft)
    val pvzKite = f.isDragoon && zergRules &&
      KiteEngine.kitesZergDuel(f.shieldWound, f.meleeWithin2Tiles)
    val coolingEarly = KiteEngine.pressesEarly(zergRules, cooling, f.meleeChase)
    val hydraPress = f.isDragoon &&
      KiteEngine.fleesHydras(zergRules, f.shieldPoints, f.cooldownLeft, f.hydraClosing)
    val terranPress = f.isDragoon &&
      KiteEngine.pressesTerran(terranPure, cooling, f.gunsNear)
    val pressExempt = pvzKite || (f.isDragoon && (coolingEarly || terranPress)) || hydraPress

    // Fresh shields hold their ground in PvP (lobby read, verbatim).
    if (f.pureProtossLobby && f.isDragoon &&
      ((f.shieldPoints >= 5 && ! f.meleeClose27) ||
        (f.shieldPoints >= 20 && ! f.meleeVeryClose25))) return Some(StandDown)

    // Steady ground: fresh shields or above the pack average never move backward.
    if ( ! pressExempt && SteadyGround.standsFirm(
      dragoon,
      f.isDragoon,
      f.shieldWound,
      f.totalHealth,
      f.dragoonMatesHpTotal,
      f.dragoonMatesCount)) return Some(StandDown)

    if ( ! f.hasVictim) return Some(StandDown)

    None
  }
}
