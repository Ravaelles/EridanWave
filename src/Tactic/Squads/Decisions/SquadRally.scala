package Tactic.Squads.Decisions

import Mathematics.Points.Pixel
import Utilities.?
import Utilities.Latch

/**
 * Straggler rally (Stardust UnitCluster.move): units lagging far behind the
 * pack do not walk to their own destination - they rejoin the pack centroid
 * first instead of travelling alone.
 *
 * Slow hulls hold the line from further back: a Reaver keeps its own slot
 * (and its shot) instead of chasing the pack until five tiles past the
 * rally radius - being behind is fine, never shooting is not.
 *
 * Pure decision so it stays unit-testable without a game: given the unit's
 * position, the pack centroid and the terminus it would otherwise take,
 * answer which pixel it should head for.
 */
object SquadRally {

  /** Stragglers beyond this distance from the centroid rejoin instead of travelling. Mirrors Stardust's 128px rule. */
  val rallyRadiusPixels: Int = 128

  /** Extra leash for slow hulls (Reavers), in tiles: they walk their slot instead of chasing the pack inside it. */
  val slowUnitBonusTiles: Double = 5.0

  /** March leash in pixels: the rally radius, plus the slow-hull bonus where asked. */
  def rallyRadiusFor(slow: Boolean): Double =
    rallyRadiusPixels + ?(slow, slowUnitBonusTiles * 32, 0.0)

  def rallyFor(unitPixel: Pixel, centroid: Pixel, terminus: Pixel): Pixel = {
    rallyFor(unitPixel, centroid, terminus, rallyRadiusPixels)
  }

  @deprecated("Rally into pack disabled by owner order 2026-12-10: the pack mill traded won fights for rejoin laps. Kept for reference; the march walks slots and goals instead.", "2026-12-10")
  def rallyFor(unitPixel: Pixel, centroid: Pixel, terminus: Pixel, radiusPixels: Double): Pixel = {
    if (true) return terminus

    if (isRallying(unitPixel, centroid, radiusPixels)) centroid else terminus
  }

  @deprecated("Rally into pack disabled by owner order 2026-12-10: the pack mill traded won fights for rejoin laps. Kept for reference; the march walks slots and goals instead.", "2026-12-10")
  def isRallying(unitPixel: Pixel, centroid: Pixel): Boolean = {
    if (true) return false

    isRallying(unitPixel, centroid, rallyRadiusPixels)
  }

  @deprecated("Rally into pack disabled by owner order 2026-12-10: the pack mill traded won fights for rejoin laps. Kept for reference; the march walks slots and goals instead.", "2026-12-10")
  def isRallying(unitPixel: Pixel, centroid: Pixel, radiusPixels: Double): Boolean = {
    if (true) return false

    unitPixel.pixelDistance(centroid) > radiusPixels
  }

  /** Rally hysteresis band, in tiles: enter past the radius, release a tile inside it. */
  val rallyBandTiles: Double = 1.0

  private val rallying = new Utilities.Latch

  /**
   * Latched rally (per-unit state, same band shape as the LoneMarch
   * latch): a straggler breathing on the rally radius holds its side
   * instead of flip-flopping between rejoining and marching every time
   * the pack centroid breathes. The pure gate above stays for callers
   * that decide, not hold.
   */
  @deprecated("Rally into pack disabled by owner order 2026-12-10: the pack mill traded won fights for rejoin laps. Kept for reference; the march walks slots and goals instead.", "2026-12-10")
  def isRallyingLatched(unitId: Int, distTiles: Double, radiusTiles: Double): Boolean = {
    if (true) return false

    rallying(
      unitId,
      fires    = distTiles > radiusTiles + rallyBandTiles / 2,
      releases = distTiles < radiusTiles - rallyBandTiles / 2,
      initial  = distTiles > radiusTiles)
  }

  /**
   * Rally-to-pack (owner order): further than this from the pack
   * centroid the hull walks home instead of milling alone - but only
   * loners: a hull with packmates nearby holds its leg, and firing
   * guns spend their volleys first.
   */
  val rallyPackTiles: Double = 6.0

  /** Pack company, in tiles: this many live warrior mates nearby means
    * the hull is not alone, whatever the centroid says. */
  val rallyPackMates: Int = 2

  /** Mate radius, in tiles: warriors this close count as company -
    * a hull with two mates inside two tiles holds its leg. */
  val rallyPackMateTiles: Double = 2.0

  /** Alone and far (pure tiles for the suite): past the rally radius
    * with fewer mates than the company the hull rejoins the pack. */
  def shouldRallyPack(distTiles: Double, matesNear: Int): Boolean =
    distTiles > rallyPackTiles && matesNear < rallyPackMates

  /** Far-off rally radius, in tiles (owner order): past this from the
    * pack centroid the hull is out of the line, company or not - half
    * the army chasing lings across the map never rallies on mates
    * alone, so the chase must also lose its slot. */
  val rallyFarTiles: Double = 8.0

  /** Off-slot radius, in tiles (owner order): past this from its own
    * station the hull is not dressing, it is wandering - the feet
    * belong to the pack, not to the chase. */
  val rallySlotTiles: Double = 4.0

  /** Far and off-slot (pure tiles for the suite): past the far radius
    * from the centroid and past the slot radius from its station the
    * hull rallies the pack instead of chasing - no station reads as
    * no slot, so formation-less hulls rally on the centroid alone.
    * Contact still duels and firing guns still spend: the caller keeps
    * hittable targets out, this kernel only reads distances. */
  def shouldRallyFar(distCentroidTiles: Double, distSlotTiles: Double): Boolean =
    distCentroidTiles > rallyFarTiles && distSlotTiles > rallySlotTiles

  /** Far-pack clamp (pure flags for the suite): past eight tiles from
    * the pack centroid the dispatch keeps only survival, retreat, the
    * always-attack answer and the rally walk - everything else stands
    * down so no leg poses, chases or mills instead of rejoining.
    * Squadless hulls keep today's dispatch (no pack means no leash to
    * measure) and marching gaits keep theirs (the march never duels). */
  def clampsFar(hasPack: Boolean, walkTechnique: Boolean, distTiles: Double): Boolean =
    hasPack && ! walkTechnique && distTiles > rallyFarTiles

  /**
   * Force-rally bar, in tiles (owner order, Crona scatter): past this
   * from the pack centroid a scattered hull is not fighting, it is
   * lost - the line reclaims it before any attack.
   */
  val forceRallyTiles: Double = 8.0

  /** Force-rally company, in tiles: warriors this close count as the
    * pack around the hull - a hull with two mates inside four tiles
    * duels with them, never walks home. */
  val forceRallyMateTiles: Double = 4.0

  /** Force-rally company: this many live warrior mates nearby means
    * the hull is not alone, whatever the centroid says. */
  val forceRallyMates: Int = 2

  /**
   * Force-rally need (pure tiles for the suite, owner order, Crona
   * scatter): past eight tiles from the centroid with fewer than two
   * warrior mates inside four tiles the hull walks the centroid -
   * second only to survival and retreat, ahead of every attack. No
   * contact exemption: a lone blade trading alone donates the ball.
   */
  def forceRallyPack(distCentroidTiles: Double, matesNear4: Int, retreating: Boolean): Boolean =
    ! retreating && distCentroidTiles > forceRallyTiles && matesNear4 < forceRallyMates

  /**
   * Pack attack (pure flags for the suite, owner order): the pack fights
   * with consensus and a live hittable duel - stragglers advance instead
   * of rallying home and nobody poses, so half the pack never rallies
   * while the other half duels. Without consensus the line forms;
   * without contact there is nothing to join.
   */
  def packAttacking(fightConsensus: Boolean, squadHasHittableDuel: Boolean): Boolean =
    fightConsensus && squadHasHittableDuel

  /** Clear-of-foes radius, in tiles (owner order): with an enemy warrior
    * inside this the rally walk would cross the duel - the duel owns
    * those frames, the rally only walks clear ground. Workers and
    * Overlords never pin the walk: only warriors threaten it. */
  val rallyFoeTiles: Double = 5.0

  /** Clear to rally (pure tiles for the suite): no enemy warrior inside
    * the foe radius - past it the walk home never crosses contact. */
  def rallyClear(nearestFoeTiles: Double): Boolean =
    nearestFoeTiles > rallyFoeTiles
  /** Close ranks (pure tiles for the suite): a unit adrift from its nearest
    * ally rejoins instead of milling - consensus only, so guards and
    * defenders keep their posts instead of bunching up. */
  val allyJoinTiles: Double = 0.6

  def shouldJoinAlly(distTiles: Double): Boolean =
    distTiles >= allyJoinTiles

  /**
   * Arrival radius, in tiles: inside six of the centroid the hull is
   * home - the rally hands back to the march instead of milling past it.
   */
  val rallyArriveTiles: Double = 6.0

  /**
   * Contact release, in tiles: an enemy warrior this close owns the
   * frame instead - the duel answers contact, never the walk home.
   */
  val rallyFoeReleaseTiles: Double = 15.0

  private val rallyHold = new Latch

  /**
   * Latched rally (per-unit state, owner order, walk-stop-walk march
   * flap): once rallying, the hull keeps walking home until an enemy
   * warrior closes inside fifteen or it arrives inside six of the
   * centroid - a breathing destination never trades the walk for a
   * slot mid-stride. Entry mirrors today's sharp gates; the hold is
   * the latch. Fresh ids start wherever the gates say.
   */
  def rallyHeld(
    unitId: Int,
    distCentroidTiles: Double,
    matesNear: Int,
    distSlotTiles: Double,
    nearestFoeTiles: Double,
    targetsInRangeEmpty: Boolean): Boolean =
    rallyHold(
      unitId,
      fires    = (shouldRallyPack(distCentroidTiles, matesNear) ||
          (targetsInRangeEmpty && shouldRallyFar(distCentroidTiles, distSlotTiles))) &&
        nearestFoeTiles >= rallyFoeReleaseTiles,
      releases = nearestFoeTiles < rallyFoeReleaseTiles || distCentroidTiles < rallyArriveTiles,
      initial  = (shouldRallyPack(distCentroidTiles, matesNear) ||
          (targetsInRangeEmpty && shouldRallyFar(distCentroidTiles, distSlotTiles))) &&
        nearestFoeTiles >= rallyFoeReleaseTiles)

  /**
   * Compact pack (owner order, outlier-rally retry): the rejoin commits
   * only inside a packed pack - on a scattered line the walk home is
   * the v2 donation (long walks veto the kite/duel while the hull
   * mills across the map). Pure tiles for the suite.
   */
  val outlierCompactTiles: Double = 8.0

  def packCompact(spreadTiles: Double): Boolean =
    spreadTiles <= outlierCompactTiles

  /** Templar escort standoff, in tiles: the anchor sits this far behind
    * the pack centroid away from the nearest threat - close enough to
    * cast over the pack and be covered by it, far enough that a storm
    * box on the pack's edge never catches the caster (the friendly-fire
    * veto would mute every cast from inside the ball). */
  val templarBehindTiles: Double = 3.0

  /** Loaded push bar, in energy: a caster that can nearly double-cast
    * walks with the spearhead instead of dressing behind it. */
  val templarPushEnergy: Int = 120

  /** Push with the spearhead (pure energy for the suite): loaded
    * casters hold the front line, never the escort standoff or the
    * rejoin - an unspent battery belongs forward, hunting casts. */
  def shouldPush(energy: Int): Boolean = energy >= templarPushEnergy

  /**
   * Escort anchor (pure pixels for the suite): the centroid pushed away
   * from the nearest threat by the standoff. No threat, no foe-axis -
   * the escort holds the centroid itself. A threat standing on the
   * centroid has no away to push to, so the anchor stays put.
   */
  def templarAnchor(centroid: Pixel, foe: Option[Pixel], behindTiles: Double = templarBehindTiles): Pixel =
    foe.filter(f => f != centroid).map(f => centroid.project(f, -behindTiles * 32.0)).getOrElse(centroid)

  /**
   * Retreat never rallies (pure flags for the suite): a warrior falling
   * back walks its own way out instead of rejoining the pack centroid -
   * rallying into the line it just left feeds the guns it fled. Non-warriors
   * keep their legs: probes and shuttles do not fight, so no verdict gates them.
   */
  def mayRally(isWarrior: Boolean, wantsFight: Boolean): Boolean =
    ! isWarrior || wantsFight

  /**
   * Join discipline (owner order): flying support never rejoins - a
   * Shuttle or Observer pulled back to its nearest ally ping-pongs
   * against its own flee and dies standing. Guns and ground crews
   * keep today's close-ranks join. Pure flags for the suite.
   */
  def mayJoin(isWarrior: Boolean, flying: Boolean, wantsFight: Boolean): Boolean =
    mayRally(isWarrior, wantsFight) && ( ! flying || isWarrior)
}
