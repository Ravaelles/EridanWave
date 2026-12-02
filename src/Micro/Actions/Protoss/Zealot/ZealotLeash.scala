package Micro.Actions.Protoss.Zealot

/**
 * Zealot leash (no game access): a Zealot never operates further than
 * this from our Dragoons. A lone Zealot charging three Dragoons while
 * ours fall back is not pressure, it is a donation - the line fights
 * and retreats as one, and the Zealot's job is the Dragoons' flank,
 * not a solo duel a screen away.
 */
object ZealotLeash {

  /** Farthest a Zealot may operate from our Dragoons, in tiles. */
  val leashTiles: Double = 5.5

  /**
   * Release band, in tiles: a latched Zealot walks the leash all the way
   * back inside this before the slot leg may take it again, so the two
   * legs cannot trade the unit every frame on the boundary.
   */
  val leashReleaseTiles: Double = 4.5

  /**
   * Blade share below which the tight leash binds: when Zealots are a
   * minority of the pack they screen the guns instead of roaming, so
   * the leash pulls them back to the Dragoons.
   */
  val tightShareMax: Double = 0.75

  /** Tight leash: minority blades hold this close to their Dragoon. */
  val tightLeashTiles: Double = 3.8

  /** Tight release: one tile inside the tight leash, same band shape. */
  val tightReleaseTiles: Double = 2.8

  /** Close escort, in tiles: with guns mustered the blades glue to them
    * instead of roaming - a Zealot that leaves its Dragoons against
    * Terran guns donates itself alone. */
  val escortLeashTiles: Double = 0.5

  /** Mirror glue, in tiles: Protoss blades never operate past this
    * from their Dragoon - the pack fights and retreats as one, and a
    * blade standing in Close while the pack's guns chew its target
    * donates the volley window (ZDZD grind, watched game). */
  val pvpLeashTiles: Double = 1.0

  /** Combat-building veto, in tiles: rejoining across static guns
    * donates the blade - a Sunken or Cannon inside this band owns the
    * leash's frame, so the duel (or the hold) keeps it instead.
    * One band with the dress veto (same wall, same number): the leash
    * reads the march's home so the two never drift apart. */
  val staticVetoTiles: Double = Tactic.Squads.Decisions.MarchDress.staticDressTiles

  /** Static veto (pure tiles for the suite): a combat building this
    * close means walking home walks through its guns. */
  def staticVetoed(nearCombatBuildingTiles: Double): Boolean =
    nearCombatBuildingTiles <= staticVetoTiles

  /** Guns that anchor an escort: this many Dragoons mustered and the
    * blades never leave them. */
  val escortDragoons: Int = 2

  /**
   * Leash for this pack shape: the escort leash while Terran guns are
   * mustered, the mirror glue in Protoss mirrors, the tight one while
   * blades are a minority, the open one otherwise. Pure numbers for
   * the suite.
   */
  def leashFor(bladeShare: Double, dragoons: Int = 0, vsTerran: Boolean = false, vsProtoss: Boolean = false): Double =
    if (vsTerran && dragoons >= escortDragoons) escortLeashTiles
    else if (vsProtoss) pvpLeashTiles
    else if (bladeShare < tightShareMax) tightLeashTiles
    else leashTiles

  /** Release for this leash: one tile inside, whichever leash binds. */
  def releaseFor(leashTilesBound: Double): Double =
    leashTilesBound - 1.0

  /**
   * Rejoin when the nearest Dragoon is past the leash. Pure numbers for
   * the suite; the caller measures, exempts scouts/commits/suicides and
   * attackers, and walks the leg.
   */
  def shouldRejoin(nearestDragoonTiles: Double, leash: Double = leashTiles): Boolean =
    nearestDragoonTiles > leash
}
