package Tactic.Squads.Decisions

/**
 * Early-army stick (owner order, Crona scatter): while the army is
 * small the line never splits - scattered blades and guns die alone
 * before any doctrine engages. Zealots leash to the pack centroid
 * itself (two tiles, victim or not); dragoons recall past eight.
 * Pure numbers for the suite; callers feed the live census, the
 * centroid gap and the retreat vote.
 */
object StickEarlyArmy {

  /** Early-army bar, in warriors: at most this many out the line sticks instead of chasing. */
  val earlyArmyUnits: Int = 6

  /** Zealot leash, in tiles: past this from the pack centroid a blade
    * walks home instead of dueling alone - wherever the pack stands. */
  val zealotStickTiles: Double = 2.0

  /** Dragoon recall, in tiles: past this from the centroid a gun walks
    * home while the army is small - no mate exemption, the early line
    * has no split to hold. */
  val dragoonRecallTiles: Double = 8.0

  /**
   * Zealot stick (pure flags for the suite): a blade in a small army
   * past its leash walks the centroid - above attack orders, never
   * above survival and retreat (the callers keep those frames).
   */
  def sticksZealot(isZealot: Boolean, combatUnits: Int, distCentroidTiles: Double): Boolean =
    isZealot && combatUnits <= earlyArmyUnits && distCentroidTiles > zealotStickTiles

  /**
   * Dragoon recall (pure flags for the suite): a gun in a small army
   * past eight walks the centroid - the lonely-gun rally below owns
   * scattered mid-game packs, this owns the early line whole.
   */
  def recallsDragoon(isDragoon: Boolean, combatUnits: Int, distCentroidTiles: Double): Boolean =
    isDragoon && combatUnits <= earlyArmyUnits && distCentroidTiles > dragoonRecallTiles
}
