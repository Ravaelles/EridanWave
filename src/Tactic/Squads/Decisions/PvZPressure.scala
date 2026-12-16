package Tactic.Squads.Decisions

/**
 * PvZ pressure force (owner order, no game access): a real PvZ
 * army - 160+ army-strength units behind twenty-plus combat
 * units - votes posture Fight whatever the sims say, instead
 * of posing while the Zerg techs. Both bars are floors: the
 * skim strength alone with a thin roster still forms up, and
 * numbers without muscle still dress. The caller feeds race,
 * skim strength and the combat-unit count; this only combines
 * them. Sits inside the posture forcing chain - a front-band
 * retreat escalation still outranks it, the sacred-ground
 * floor still vetoes home soil.
 */
object PvZPressure {

  /** Army-strength units bar (skim units, global read). */
  val armyUnitsBar: Double = 160.0

  /** Combat units bar (live warriors of ours). */
  val combatUnitsBar: Int = 20

  def shouldForceFight(vsZerg: Boolean, armyUnits: Double, combatUnits: Int): Boolean =
    vsZerg && armyUnits >= armyUnitsBar && combatUnits >= combatUnitsBar
}
