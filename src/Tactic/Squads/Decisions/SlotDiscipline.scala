package Tactic.Squads.Decisions

/**
 * Slot discipline (no game access): the single gate every formation leg
 * shares. Dressing, rallying and returning only yield to an actual shot -
 * a hot gun with a hittable target outranks the pose - to fresh wounds,
 * and to a held retreat verdict that already owns the frame. Mere
 * contact no longer vetoes: a target on the ladder, a cooling weapon or
 * a distant threat never stopped PurpleWave from dressing, and the line
 * only exists if it forms while the enemy is still out there.
 */
object SlotDiscipline {

  /** Damage older than this stops vetoing formation legs. */
  val damageSilenceFrames: Int = 60

  /**
   * Dressing stops inside this distance to an enemy building, in tiles:
   * at the wall the breach outvalues the line - every step to a slot
   * is a shot the depot never takes. Single home is MarchDress
   * (staticDressTiles/staticNear) - this alias stays for the suite and
   * the readers, the computation lives in one place.
   */
  val buildingVetoTiles: Double = MarchDress.staticDressTiles

  /**
   * Melee never dresses inside this distance to an enemy, in tiles:
   * a blade on guns or masonry trades the kill for a walk home.
   */
  val meleeEnemyVetoTiles: Double = 4.0

  def nearBuilding(distTiles: Double): Boolean =
    MarchDress.staticNear(distTiles)

  def meleeEngaged(isMelee: Boolean, distTiles: Double): Boolean =
    isMelee && distTiles <= meleeEnemyVetoTiles

  /** Slot-march threat margin, in tiles (owner order): past the
    * enemy's reach plus this nobody marches to formation slots -
    * forming up with nothing that can hit us poses for free. Warriors
    * only (the line owns slots; eyes keep their march). */
  val slotThreatMarginTiles: Double = 8.0

  def marchesSlots(canAttack: Boolean, distTiles: Double, rangeTiles: Double): Boolean =
    canAttack && distTiles <= rangeTiles + slotThreatMarginTiles

  def maySlot(
    firingNow: Boolean,
    framesSinceDamage: Int,
    verdictHeld: Boolean): Boolean =
    ! firingNow &&
      framesSinceDamage >= damageSilenceFrames && ! verdictHeld

  /**
   * Dressing veto (no game access): the pose leg - and only the pose
   * leg - stands down inside eight tiles of an enemy building, or for
   * blades inside four of an enemy. Rallying home and closing ranks
   * keep their own gate above: a scattered pack must still reform,
   * just never pose for the camera in front of the guns.
   */
  def mayDress(
    firingNow: Boolean,
    framesSinceDamage: Int,
    verdictHeld: Boolean,
    nearEnemyBuildingTiles: Double,
    isMelee: Boolean,
    nearEnemyTiles: Double): Boolean =
    maySlot(firingNow, framesSinceDamage, verdictHeld) &&
      ! nearBuilding(nearEnemyBuildingTiles) &&
      ! meleeEngaged(isMelee, nearEnemyTiles)
}
