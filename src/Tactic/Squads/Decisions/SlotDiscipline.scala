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

  /** Near-slot radius, in tiles: inside this of its slot a dueling hull
    * keeps its duel instead of dressing sideways into it. */
  val nearSlotTiles: Double = 2.0

  /**
   * Slot-walk veto (pure flags for the suite, owner order, BetaStar
   * dress/attack flap): a hull with a live victim inside two tiles of
   * its formation slot never walks the slot - the duel owns those feet
   * (close or hold through its own gait). Walking to the slot is for
   * travel, never for duels: victimless walks still arrive, so the
   * rank still forms around hulls with nothing to fight.
   */
  def holdsNearSlot(distSlotTiles: Double, hasVictim: Boolean): Boolean =
    hasVictim && distSlotTiles <= nearSlotTiles
}
