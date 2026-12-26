package Macro.Actions

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Tile
import Placement.Access.PlacementQuery
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.UnitInfo
import Utilities.UnitFilters.IsWorker

/**
 * Emergency cannon extender (owner order 2026-12-26, DaQin losses):
 * photon cannons placed at the natural choke did not cover the
 * mineral line, enemy Dark Templars camped inside our bases and
 * farmed the back lines while no Robotics/Observer ever came up.
 *
 * When a remembered enemy Dark Templar sits inside fifteen ground
 * tiles of any of our bases, we have no Observatory yet, and our
 * workers or buildings were actually attacked inside the last
 * ten seconds, MacroSim gets one Photon
 * Cannon ordered onto a powered tile in the 4-5.5 tile ring
 * around that blade, biased toward the average of the recent
 * attack positions - close enough that the cannon's seven-tile
 * reach covers the camp spot, far enough that the blade raiding
 * the line does not simply walk it down unsupported. Repeated
 * orders stay affordable-gated: minerals >= 150 + 150 per cannon
 * already in production. With no complete Forge yet the extender
 * orders the Forge first under the same gate (DaQin audits had
 * games with neither Forge nor Robotics). Once an Observatory
 * stands, the observer path owns detection and this extender
 * stands down.
 *
 * Pure kernels beside the caller; the seam reads live game state
 * (rule 43) and issues through the normal MacroSim request
 * channel with a placement preference - no direct build orders.
 */
object EmergencyCannonExtender extends MacroActions {

  /** DT-to-base threat radius, in ground tiles. */
  val dtThreatTiles: Double = 15.0

  /** Recent-attack memory window, in frames (ten seconds). */
  val attackWindowFrames: Int = 10 * 24

  /** Cannon ring around the blade, in center tiles. */
  val cannonRingMinTiles: Double = 4.0
  val cannonRingMaxTiles: Double = 5.5

  /** Cannon price step for the affordability gate. */
  val cannonMineralPrice: Int = 150

  /** Threat read (pure tiles for the suite): a remembered blade
    * inside fifteen ground tiles of a base is a camper, not a
    * passer-by - it will not leave on its own. */
  def dtThreatensBase(distToNearestBaseTiles: Double): Boolean =
    distToNearestBaseTiles < dtThreatTiles

  /** Recent-attack read (pure frames for the suite). */
  def attackedRecently(framesSinceDamage: Int): Boolean =
    framesSinceDamage <= attackWindowFrames

  /** Ring read (pure tiles for the suite). */
  def inCannonRing(distToDtTiles: Double): Boolean =
    distToDtTiles >= cannonRingMinTiles && distToDtTiles <= cannonRingMaxTiles

  /** Affordability gate (pure numbers for the suite): one cannon
    * per 150 banked above the next one's price. */
  def affordable(minerals: Int, cannonsInProduction: Int): Boolean =
    minerals >= cannonMineralPrice * (1 + math.max(0, cannonsInProduction))

  /** Cannon tile pick (pure tiles for the suite): inside the ring,
    * closest to the recent-attack average. Candidates arrive
    * pre-filtered to powered tiles by the seam. */
  def pickCannonTile(candidates: Seq[(Tile, Double, Double)]): Option[Tile] =
    candidates.view
      .filter { case (_, distToDt, _) => inCannonRing(distToDt) }
      .reduceOption((a, b) => if (a._3 <= b._3) a else b)
      .map(_._1)

  def run(): Unit = {
    if ( ! With.self.isProtoss || With.umsMode) return
    if (haveComplete(Protoss.Observatory)) return

    val bases = With.geography.ourBases
    if (bases.isEmpty) return

    // Nearest remembered blade to any of our bases (fog counts:
    // likelyStillThere includes the camp spot we scouted once),
    // with the threatened base it camps.
    val threat = With.units.enemy.view
      .filter(e => e.alive && e.likelyStillThere && Protoss.DarkTemplar(e))
      .flatMap(dt => bases.view.map(base =>
        (dt, base, dt.tile.groundTiles(base.heart.center).toDouble)))
      .reduceOption((a, b) => if (a._3 <= b._3) a else b)
      .filter { case (_, _, dist) => dtThreatensBase(dist) }
    val (dt, threatenedBase) = threat.map(t => (t._1, t._2)).getOrElse(return)

    // Only under real attack AT that base: workers or buildings
    // damaged inside the window within its threat radius,
    // averaged into the reinforce point (a harassed scout probe
    // across the map must not drag the ring).
    val attacked = With.units.ours.view.filter(u =>
      u.alive && (IsWorker(u) || u.unitClass.isBuilding) &&
        u.tile.groundTiles(threatenedBase.heart.center) <= dtThreatTiles &&
        attackedRecently(With.framesSince(u.lastFrameTakingDamage))).map(_.pixel).toSeq
    if (attacked.isEmpty) return

    val cannonsInProduction = With.units.ours.count(u => Protoss.PhotonCannon(u) && ! u.complete)
    if ( ! affordable(With.self.minerals, cannonsInProduction)) return

    // Hard per-base ceiling (owner order 2026-12-26): a base
    // already holding five cannons gets no emergency extension.
    val cannonsAtBase = threatenedBase.ourUnits.count(Protoss.PhotonCannon)
    if (cannonSlotsLeft(cannonsAtBase) <= 0) return

    // Ordering goes through the shared BuildDefense mechanism
    // (review fix 2026-12-26): Forge prerequisite and pylon-first
    // for psi buildings come from there - no parallel ordering
    // path. The ring pick only shapes the placement query: a
    // powered ring tile is REQUIRED for the cannon when one
    // exists; with none powered, the query prefers the ring tile
    // nearest the attack average and BuildDefense's pylon order
    // powers it (the order retries every frame until placement
    // succeeds).
    val center = Maff.centroid(attacked)
    val ring = ringTiles(dt).map(tile =>
      (tile,
        tile.center.pixelDistance(dt.pixel) * Maff.inv32,
        tile.center.pixelDistance(center) * Maff.inv32))
    val poweredPick = pickCannonTile(ring.view
      .filter { case (tile, _, _) => With.grids.psi2Height.isSet(tile) }.toSeq)
    val fallbackTile = ring.view
      .filter { case (_, distToDt, _) => inCannonRing(distToDt) }
      .reduceOption((a, b) => if (a._3 <= b._3) a else b)
      .map(_._1)
    val cannonTile = poweredPick.orElse(fallbackTile).getOrElse(return)
    BuildDefense(1, Protoss.PhotonCannon, cls =>
      if (cls == Protoss.PhotonCannon && poweredPick.isDefined)
        new PlacementQuery(cls).requireTile(cannonTile)
      else new PlacementQuery(cls).preferTile(cannonTile))
  }

  /** Ring tiles around the blade (seam): the 11x11 tile box
    * around its tile - power filtering happens at the pick, so
    * the pylon-first fallback keeps a candidate when the ring
    * has no powered tile yet. */
  private def ringTiles(dt: UnitInfo): Seq[Tile] =
    (for {
      dx <- -6 to 6
      dy <- -6 to 6
      tile = dt.tile.add(dx, dy)
      if tile.valid
    } yield tile).toSeq
}
