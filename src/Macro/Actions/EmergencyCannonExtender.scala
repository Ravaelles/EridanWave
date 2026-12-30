package Macro.Actions

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Tile
import Placement.Access.PlacementQuery
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitClasses.UnitClass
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

  /** Cannon price step for the affordability gate: the class price,
    * single-homed (review fix A7 - was a hardcoded 150). */
  val cannonMineralPrice: Int = Protoss.PhotonCannon.mineralPrice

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
    // Stand down once an Observatory is STARTED (owner order
    // 2026-12-30): the warp completes faster than a Forge plus
    // cannon ring could be ordered, built and powered - paying
    // for both detection paths on a confirmed DT sighting is
    // the waste. A cancelled/destroyed Observatory drops have()
    // back to false and the extender resumes on its own gates.
    if (have(Protoss.Observatory)) return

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

    // Affordability counts THIS base's in-production cannons
    // (review fix M14): production at another base must not block
    // this base's emergency cannon.
    val cannonsInProduction = threatenedBase.ourUnits.count(u => Protoss.PhotonCannon(u) && ! u.complete)
    if ( ! affordable(With.self.minerals, cannonsInProduction)) return

    // Hard per-base ceiling (owner order 2026-12-26): a base
    // already holding five cannons gets no emergency extension.
    val cannonsAtBase = threatenedBase.ourUnits.count(Protoss.PhotonCannon)
    if (cannonSlotsLeft(cannonsAtBase) <= 0) return

    // Ordering goes through the shared BuildDefense mechanism
    // (review fix 2026-12-26): Forge prerequisite and pylon-first
    // for psi buildings come from there - no parallel ordering
    // path. The ring pick only shapes the placement query.
    //
    // Foundation intersection (review fix): MacroSim can only place
    // on template foundations, so an arbitrary ring tile almost
    // never satisfied requireTile and the powered path was dead.
    // Candidates are the placement system's OWN accepted cannon
    // foundations (probe query = the query MacroSim will run), ring
    // -filtered; a powered one is REQUIRED exactly, an unpowered
    // one is preferred (BuildDefense's pylon order may power it on
    // a later cycle - no longer claimed to guarantee it). No
    // foundation in the ring: no order this frame.
    val center = Maff.centroid(attacked)
    val probe = new PlacementQuery(Protoss.PhotonCannon).requireBase(threatenedBase)
    val candidates = With.placement.get(Protoss.PhotonCannon).view
      .filter(f => probe.accept(f) && inCannonRing(f.tile.center.pixelDistance(dt.pixel) * Maff.inv32))
      .map(f =>
        (f.tile,
          f.tile.center.pixelDistance(dt.pixel) * Maff.inv32,
          f.tile.center.pixelDistance(center) * Maff.inv32,
          powered(f)))
      .toSeq
    val poweredPick = pickCannonTile(candidates.view.filter(_._4).map(c => (c._1, c._2, c._3)).toSeq)
    val fallbackPick = pickCannonTile(candidates.map(c => (c._1, c._2, c._3)))
    // Anti-jitter remembered pick (review fix): the sliding attack
    // centroid used to re-pick the tile every frame, issuing
    // duplicate orders before a probe started. The pick sticks per
    // blade while it stays a valid candidate; a new blade (or a
    // vanished candidate) re-picks.
    val chosen =
      if (rememberedDtId == dt.id) rememberedTile.filter(t => candidates.exists(_._1 == t))
      else None
    val cannonTile = chosen.orElse(poweredPick).orElse(fallbackPick).getOrElse(return)
    rememberedDtId = dt.id
    rememberedTile = Some(cannonTile)
    val cannonPowered = candidates.view.exists(c => c._1 == cannonTile && c._4)
    // Route the quantity through the shared cap helper (review fix
    // Major 1): desired total 1 clamped against the query's own
    // accepted existing (the requireTile tile set when powered).
    val cannonQuery = (cls: UnitClass) =>
      if (cls == Protoss.PhotonCannon && cannonPowered)
        new PlacementQuery(cls).requireTile(cannonTile)
      else new PlacementQuery(cls).preferTile(cannonTile)
    val effective = cannonQuantityForQuery(1, Protoss.PhotonCannon, cannonQuery(Protoss.PhotonCannon))
    if (effective > 0) BuildDefense(effective, Protoss.PhotonCannon, cannonQuery)
  }

  // Remembered ring pick (single camper processed per run - the
  // nearest threatening blade; revalidated against live candidates
  // every frame before reuse).
  private var rememberedDtId: Int = -1
  private var rememberedTile: Option[Tile] = None

  /** Per-game reset (review fix M14): wired into CherryVis.initialize
    * with the other memos - a stale pick must not survive into the
    * next game of a reused JVM (ladder/scbw sessions). */
  def reset(): Unit = {
    rememberedDtId = -1
    rememberedTile = None
  }

  /** Powered read (seam): every footprint tile of the foundation
    * sits in a psi field. */
  private def powered(foundation: Placement.Access.Foundation): Boolean = {
    val req = foundation.point.requirement
    (for {
      dx <- 0 until req.width
      dy <- 0 until req.height
    } yield foundation.tile.add(dx, dy)).forall(t => t.valid && With.grids.psi2Height.isSet(t))
  }
}
