package Tactic.Corsair

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Combat.Maneuvering.{AirFlee, CornerAntiStuckGuard, FleeRelocation}
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.support.SquadAcePilots

/**
 * Ranged-threat flee (first claim in the brain): a Corsair inside the
 * reach of any enemy unit that can hit it breaks off instead of trading
 * hull for nothing - a dying hull turns a full ten tiles out, a fresh
 * one skates at three. Survival outranks hunting, relocating and
 * exploring. Runs on the shared scored AirFlee rule (plain-distance
 * penetration, sharp edge, worst threat sets the focus) so air doctrines
 * cannot drift apart on where safety ends.
 */
object CorsairRangedFlee {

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
    val away = focus.map(focused =>
      if (CornerAntiStuckGuard.inCornerZone(unit.pixel, With.mapPixelWidth, With.mapPixelHeight, CornerAntiStuckGuard.corsairTiles))
        CornerAntiStuckGuard.blendedEscape(unit.pixel, focused, corner, marginPixels)
      else
        unit.pixel.project(focused, -marginPixels))
    away.exists(away => {
      // Aired out: fleeing the same line without getting anywhere means
      // cornered or herded, so rotate the escape instead of milling.
      val dest = CornerAntiStuckGuard.guard(
        FleeRelocation.relocate(unit.id, unit.pixel, away, With.frame),
        With.mapPixelWidth,
        With.mapPixelHeight,
        CornerAntiStuckGuard.corsairTiles)
      unit.squadIntend(squad).setTerminus(dest)
      unit.agent.act("CorsairFleeRanged")
      true
    })
  }
}
