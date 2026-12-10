package Gameplans.Protoss.PvZ.policy

/**
 * Weak-army defense (owner order, PvZ): below 160 backbone skim with at
 * most fifteen warriors and two Dragoons the army holds home instead of
 * attacking - a handful that marches out donates itself, while the same
 * handful behind cannons and the ramp lives to grow. Pure numbers,
 * suite-pinned; callers feed the live census.
 */
object WeakArmyDefense {

  /** Backbone below this never attacks, in skim units. */
  val weakArmyUnits: Double = 160.0

  /** At most this many warriors may march out, total. */
  val weakCombatUnits: Int = 15

  /** At most this many Dragoons may march out, total. */
  val weakDragoons: Int = 2

  def holdHome(armyUnits: Double, combatUnits: Int, dragoons: Int): Boolean =
    armyUnits < weakArmyUnits && combatUnits <= weakCombatUnits && dragoons <= weakDragoons
}
