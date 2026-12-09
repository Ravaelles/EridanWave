package Micro.Coordination.Pushing

/**
 * Dragoon make-room (owner order, Drag_v_LingsUpg): a dragoon that
 * must get out cannot stay wedged in its own pack - mates stacked on
 * top back off through the traffic system instead of standing on the
 * escape. One predicate, no game reads: the caller feeds live counts
 * and issues the push itself, so the rule stays unit-testable and
 * the traffic stays in one home.
 */
object DragoonMakeRoom {

  /** Dying shields: below this the hull must move, whatever the duel says. */
  val dyingShields: Int = 10

  /** Crowd radius, in tiles: mates inside this stack on the escape. */
  val crowdTiles: Double = 0.2

  /** Press radius, in tiles: melee inside this presses the hull. */
  val pressTiles: Double = 2.2

  /** Press count that opens the escape in PvZ: three blades. */
  val pressCountPvz: Int = 3

  /** Press count that opens the escape in PvP: two blades. */
  val pressCountPvp: Int = 2

  /**
   * Make-room verdict (pure flags for the suite): a dying hull always
   * gets the corridor - shields under ten mean move, never hold. A
   * healthy hull gets it too when the press sits on it: three melee
   * in PvZ, two in PvP. Anything less keeps the formation instead of
   * milling around a scratch.
   */
  def needsRoom(shieldPoints: Int, meleeFoesNear: Int, pvpRules: Boolean, zergRules: Boolean): Boolean =
    shieldPoints < dyingShields ||
      (zergRules && meleeFoesNear >= pressCountPvz) ||
      (pvpRules && meleeFoesNear >= pressCountPvp)
}
