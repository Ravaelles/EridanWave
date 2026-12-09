package Micro.Actions.Protoss.DarkTemplar

/**
 * Dark Templar escort stand (owner order, Steamhammer mass retreat):
 * two unsupported blades plus a ninety-strong backbone answer the enemy
 * alone - with no Observer the duel is already won, so the line never
 * walks home from it, however the sim prices the trade. Pure numbers,
 * suite-pinned; the game read lives in NoRetreat beside the other
 * never-walk-away fights.
 */
object DarkTemplarEscort {

  /** Blades that answer the enemy alone, unsupported: this many. */
  val escortTemplars: Int = 2

  /** Backbone that must hold the line behind them, in skim units. */
  val escortArmyUnits: Double = 90.0

  def standsGround(vsProtoss: Boolean, templars: Int, armyUnits: Double, enemyHasObserver: Boolean): Boolean =
    vsProtoss && templars >= escortTemplars && armyUnits >= escortArmyUnits && ! enemyHasObserver
}
