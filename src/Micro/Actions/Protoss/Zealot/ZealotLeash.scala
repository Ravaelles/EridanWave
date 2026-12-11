package Micro.Actions.Protoss.Zealot

import Mathematics.Points.Pixel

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

  /**
   * Hard leash cap, in tiles (owner order): no blade ever operates past
   * a tile and a half from its nearest Dragoon while leashing,
   * supporting or screening - past it every leg walks home instead.
   * The escort and mirror glues sit inside the cap untouched.
   */
  val maxLeashTiles: Double = 1.5

  /** Close escort, in tiles: with guns mustered the blades glue to them
    * instead of roaming - a Zealot that leaves its Dragoons against
    * Terran guns donates itself alone. */
  val escortLeashTiles: Double = 0.5

  /** Mirror glue, in tiles: Protoss blades never operate past this
    * from their Dragoon - the pack fights and retreats as one, and a
    * blade standing in Close while the pack's guns chew without it
    * donates the volley window (ZDZD grind, watched game). */
  val pvpLeashTiles: Double = 1.0

  /** Screen break, in tiles: enemy melee this close to any dragoon
    * breaks the screen - blades attack instead of holding behind the
    * line while the pack's guns are already in range. */
  val meleeTriggerTiles: Double = 3.0

  /** Screen break (pure tiles for the suite): the closest blade to the
    * guns decides, not the closest blade to us. */
  def breaksScreen(nearestMeleeTiles: Double): Boolean =
    nearestMeleeTiles <= meleeTriggerTiles

  /** Structure chase, in tiles: walk down buildings this close to a
    * dragoon instead of screening past them - but never into static
    * guns (the veto above owns those frames). */
  val structureChaseTiles: Double = 7.0

  /** Structure chase (pure tiles for the suite): same shape as the
    * screen break, own band. */
  def chasesStructure(nearestStructureTiles: Double): Boolean =
    nearestStructureTiles <= structureChaseTiles

  /** Leash radius, in tiles: the leash guards the zealot's own guns,
    * never a march across the map - past ten tiles no dragoon owns
    * this hull and every verdict stands down instead. */
  val leashDragoonTiles: Double = 10.0

  /** Leash scope (pure tiles for the suite): a dragoon this close or
    * closer owns the hull; farther out the leash never applies. */
  def holdsLeash(anchorTiles: Double): Boolean =
    anchorTiles <= leashDragoonTiles

  /** Screen anchor, in tiles (owner order): a blade screens only
    * glued to its Dragoon - past a tile and a half it stands down and
    * rejoins through the pack instead of screening from afar. Same bar
    * as the hard leash cap above. */
  val screenAnchorTiles: Double = 1.5

  /** Screen scope (pure tiles for the suite): the anchor this close or
    * closer owns a screen; farther out the blade stands down. */
  def holdsScreenAnchor(anchorTiles: Double): Boolean =
    anchorTiles <= screenAnchorTiles

  /** Screen offset, in tiles: leashed blades hold this closer to the
    * enemy than the dragoons' average gap, so the line starts the duel
    * together instead of parking behind it. */
  val screenAheadTiles: Double = 1.0

  /**
   * Screen spot (pure geometry for the suite): the point past the foe
   * on our own ray at the dragoons' average gap minus the offset - a
   * hull ahead of the line falls back through it, a hull behind
   * advances to it. Same Int truncation as radiateRadians, so the leg
   * lands where the kernel points.
   */
  def screenSpot(foe: Pixel, own: Pixel, gapTiles: Double): Pixel = {
    val dx = own.x - foe.x
    val dy = own.y - foe.y
    val dist = math.hypot(dx, dy)
    if (dist <= 0) own
    else foe.add((dx / dist * gapTiles * 32).toInt, (dy / dist * gapTiles * 32).toInt)
  }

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
   * blades are a minority, the open one otherwise - all capped at a
   * tile and a half from the nearest Dragoon. Pure numbers for
   * the suite.
   */
  def leashFor(bladeShare: Double, dragoons: Int = 0, vsTerran: Boolean = false, vsProtoss: Boolean = false): Double =
    math.min(
      if (vsTerran && dragoons >= escortDragoons) escortLeashTiles
      else if (vsProtoss) pvpLeashTiles
      else if (bladeShare < tightShareMax) tightLeashTiles
      else leashTiles,
      maxLeashTiles)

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
