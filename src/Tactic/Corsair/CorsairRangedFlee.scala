package Tactic.Corsair

import Lifecycle.{PerGame, With}
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Combat.Maneuvering.{AirFlee, CornerAntiStuckGuard, FleeRelocation}
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.support.SquadAcePilots

import scala.collection.mutable

/**
 * Ranged-threat flee (first claim in the brain): a Corsair inside the
 * reach of any enemy unit that can hit it breaks off instead of trading
 * hull for nothing - a dying hull turns a full ten tiles out, a fresh
 * one skates at three. Survival outranks hunting, relocating and
 * exploring. Runs on the shared scored AirFlee rule (plain-distance
 * penetration, sharp edge, worst threat sets the focus) so air doctrines
 * cannot drift apart on where safety ends.
 */
object CorsairRangedFlee extends PerGame {

  override def reset(): Unit = edgeCornerOf.clear()

  /**
   * Flee focus, in tiles (owner order): only guns inside ten tiles bend
   * the run - further ones are not yet a threat worth turning for.
   */
  val fleeFocusTiles: Double = 10.0

  /** Flee focus, in hulls (owner order): the escape runs straight off
    * the centroid of the three nearest guns, never the whole sky - a
    * distant fourth must not drag it sideways. */
  val fleeFocusFoes: Int = 3

  /**
   * Flee focus (pure pixels for the suite): the centroid of the three
   * nearest foes inside ten tiles. Nothing in range means nothing to
   * run from - the caller holds its hunt instead.
   */
  def fleeFocus(ownPixel: Pixel, foePixels: Seq[Pixel]): Option[Pixel] = {
    val near = foePixels
      .filter(p => ownPixel.pixelDistance(p) <= fleeFocusTiles * 32.0)
      .sortBy(p => ownPixel.pixelDistance(p))
      .take(fleeFocusFoes)
    AirFlee.focus(near)
  }

  /**
   * Edge-trap width, in tiles (owner order): pinned between the guns and
   * the side edge the escape mills up and down and dies - inside it the
   * focus blends the corner in and the leg runs really far instead of a
   * short hop against the edge. Corners keep their own wider guard below;
   * this owns the side edges the corner zone never reaches.
   */
  val edgeTrapTiles: Double = 5.0

  /** Edge escape reach, in tiles (owner order): inside the trap the
    * destination lands at least this far from the blended focus - the
    * point the escape bends off, not a flight length. */
  val edgeEscapeTiles: Double = 15.0

  /** Minimum escape run, in tiles (owner order, Steamhammer edge mill):
    * a shorter run means the map edge ate the escape - the hull would
    * stand at the edge and die for free, so it falls back to the main
    * base instead. */
  val minRunTiles: Double = 5.0

  /** Too short to run (pure tiles for the suite): the escape lands
    * inside the minimum run, so the main base owns the frame instead. */
  def shouldFleeHome(distTiles: Double): Boolean = distTiles < minRunTiles

  /** Distance to the nearest map edge, in tiles (pure pixels for the suite). */
  def edgeDistTiles(own: Pixel, mapWpx: Int, mapHpx: Int): Double =
    Math.min(Math.min(own.x, mapWpx - own.x), Math.min(own.y, mapHpx - own.y)) * Maff.inv32

  /** Inside the edge trap (pure pixels for the suite): nearer than five
    * tiles to any map edge. */
  def inEdgeTrap(own: Pixel, mapWpx: Int, mapHpx: Int): Boolean =
    edgeDistTiles(own, mapWpx, mapHpx) < edgeTrapTiles

  /**
   * Edge-blended focus (pure pixels for the suite): the average of the
   * enemy centroid and the latched trap corner - the point the escape
   * bends off, sliding along the edge instead of into it.
   */
  def edgeBlendFocus(focus: Pixel, corner: Pixel): Pixel =
    Pixel((focus.x + corner.x) / 2, (focus.y + corner.y) / 2)

  /**
   * Latched trap corner (pure pixels for the suite): the first corner
   * seen on entry, held for the whole visit - the quadrant corner flips
   * the frame the hull crosses the midline, and an unlatched blend swings
   * the escape 180 degrees and mills it in place (StarEngine: crossing
   * y=1024 flipped the leg north-south until the guns closed in). Entry
   * latches, leaving the trap releases (the shell drops the hold).
   */
  def latchedEdgeCorner(prev: Option[Pixel], own: Pixel, mapWpx: Int, mapHpx: Int): Pixel =
    prev.getOrElse(CornerAntiStuckGuard.nearestCorner(own, mapWpx, mapHpx))

  /** Trap-corner holds, per hull (thin shell over the pure kernel above):
    * reset per game with the rest of the per-unit watches. */
  private val edgeCornerOf = new mutable.HashMap[Int, Pixel]()

  /** Edge escape leg, in pixels (pure numbers for the suite): the wound
    * margin, stretched just enough to land the destination fifteen tiles
    * from the blended focus - a full fifteen-tile flight from the edge
    * overshoots the map and the corner guard throws it through the pack
    * (StarEngine: the literal leg charged west through three Hydralisks
    * and died at f414), so distance-from-threat owns the leg, not pride. */
  def edgeEscapeLegPixels(marginPixels: Double, ownFocusPixels: Double): Double =
    Math.max(marginPixels, edgeEscapeTiles * 32.0 - ownFocusPixels)

  def act(squad: SquadAcePilots, unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Corsair(unit)) return false

    // Never abandon an uncovered Overlord (owner order): the hunt chain
    // owns kills inside eighteen tiles, so a flee that fires on every
    // firing position strands the kill while the guns watch - the wider
    // fourteen-tile trigger would otherwise veto every volley against a
    // covered-by-nothing Overlord. Covered Overlords keep the old flee:
    // visiting means dying.
    if (CorsairHuntKnownOverlords.overlord(unit).exists(o =>
      CorsairRelocateWhenIdle.keepOverlord(o.pixelDistanceCenter(unit.pixel) * Maff.inv32))) return false

    val threats = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.canAttack(unit)).map(_.pixel).toSeq
    val marginPixels = AirFlee.marginTiles(unit.woundPercent(), AirFlee.marginLowTiles, AirFlee.marginHighTiles) * 32.0
    // Focused escape (owner order): the run bends straight off the
    // centroid of the three nearest guns inside ten tiles instead of a
    // scored blend of the whole sky. Cornered corsairs still bend off
    // the corner together with the focus. Nothing focused means nothing
    // to run from - the hunt owns the frame.
    val focus = fleeFocus(unit.pixel, threats)
    val corner = CornerAntiStuckGuard.nearestCorner(unit.pixel, With.mapPixelWidth, With.mapPixelHeight)
    // Leaving the trap releases the corner hold (latch entry AND release):
    // a stale hold would bend the next visit off last game's corner.
    if ( ! inEdgeTrap(unit.pixel, With.mapPixelWidth, With.mapPixelHeight)) edgeCornerOf.remove(unit.id)
    val away = focus.map(focused => {
      // Cornered (zone or the trap square itself): the zone circle never
      // covers the square's far edges, and an edge slide marching into it
      // eats the guard's teleport - the corner blend owns the whole square.
      val cornered = CornerAntiStuckGuard.inCornerZone(unit.pixel, With.mapPixelWidth, With.mapPixelHeight, CornerAntiStuckGuard.corsairTiles) ||
        CornerAntiStuckGuard.inCornerSquare(unit.pixel, With.mapPixelWidth, With.mapPixelHeight, CornerAntiStuckGuard.corsairTiles)
      val raw =
        if (cornered)
          CornerAntiStuckGuard.blendedEscape(unit.pixel, focused, corner, marginPixels)
        // Side-edge trap (owner order): corners keep their guard above,
        // the edge blends the latched corner into the focus and lands
        // fifteen tiles from it - a literal fifteen-tile flight overshoots
        // the map and the guard throws it through the pack.
        else if (inEdgeTrap(unit.pixel, With.mapPixelWidth, With.mapPixelHeight)) {
          val edgeCorner = latchedEdgeCorner(edgeCornerOf.get(unit.id), unit.pixel, With.mapPixelWidth, With.mapPixelHeight)
          edgeCornerOf.put(unit.id, edgeCorner)
          val edgeBlend = edgeBlendFocus(focused, edgeCorner)
          unit.pixel.project(edgeBlend, -edgeEscapeLegPixels(marginPixels, unit.pixel.pixelDistance(edgeBlend)))
        }
        // Open field bends off both (owner order, Steamhammer edge mill):
        // the run answers the guns and the nearest corner together, so a
        // northward escape past the top edge bends off before the map
        // ends instead of milling under it.
        else
          CornerAntiStuckGuard.blendedEscape(unit.pixel, focused, corner, marginPixels)
      // Square-bound raw destinations teleport under the guard (a wounded
      // ten-tile leg reaches the square from deep in the trap) - the
      // corner blend owns every square-bound escape, never the slide.
      if (cornered || ! CornerAntiStuckGuard.inCornerSquare(raw, With.mapPixelWidth, With.mapPixelHeight, CornerAntiStuckGuard.corsairTiles)) raw
      else CornerAntiStuckGuard.blendedEscape(unit.pixel, focused, corner, marginPixels)
    })
    away.exists(away => {
      // Aired out: fleeing the same line without getting anywhere means
      // cornered or herded, so rotate the escape instead of milling.
      val dest = CornerAntiStuckGuard.guard(
        FleeRelocation.relocate(unit.id, unit.pixel, away, With.frame),
        With.mapPixelWidth,
        With.mapPixelHeight,
        CornerAntiStuckGuard.corsairTiles)
      // Minimum run (owner order, Steamhammer edge mill): an escape that
      // lands inside five tiles means the edge ate the run - standing to
      // die for free is not an option, so the hull falls back to the
      // main base instead. Flying hulls need no pathing: the base heart
      // always takes a flyer.
      val goal =
        if (shouldFleeHome(unit.pixelDistanceCenter(dest) * Maff.inv32)) With.geography.ourMain.heart.center
        else dest
      unit.squadIntend(squad).setTerminus(goal)
      unit.agent.act("CorsairFleeRanged")
      true
    })
  }
}
