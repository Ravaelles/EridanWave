package Micro.Actions.Protoss.Detector

import Lifecycle.With
import Mathematics.{Maff, Separation, WoundMargin}
import Mathematics.Points.{Pixel, Tile}
import Micro.Actions.Combat.Tactics.{Recharge, Spot}
import Micro.Agency.Commander
import Micro.Targeting.Target
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Latch

/**
 * Detector driver (port of the old branch's BeDetector):
 * eyes never belonged in Fight - they cannot shoot, so a combat
 * chain dispatching on them is a category error. This runs in
 * Agent.execute below Combat.tryDodge and above intent/Fight,
 * and it owns every Observer frame it can move in: static-gun
 * keep-off first (latched 8 in / 12 out, owner order from
 * BetaStar), then mobile-gun flee, fast-hunter flee, templar
 * watch, army escort, the UMS overmind roam, spread, detector
 * standoff, the forward scout post (10 past the foremost hull,
 * Zerg leash 7 off the pack centroid), then the Spot/Recharge
 * duties and an own movement tail (squad scout tiles, else the
 * intent destination stack, else hold). The standard
 * Idle/Fight chain never executes for an Observer: unready or
 * immobile frames return false, and every standard Action gates
 * on readiness, so nothing standard runs in those frames either
 * (a loaded eye rides its shuttle). UMS endgame roam here is
 * overmind; UmsSearch covers warriors only.
 */
object BeDetector {

  /** Static-gun keep-off entry, in edge tiles. */
  val gunKeepOffTiles: Double = 8.0

  /** Static-gun keep-off release, in edge tiles (hysteresis band). */
  val gunReleaseTiles: Double = 12.0

  /** Fast-hunter flee radius, in edge tiles. */
  val hunterFleeTiles: Double = 11.0

  /** Fast-hunter latch release, in edge tiles (entry/exit band). */
  val hunterReleaseTiles: Double = 16.0

  /** Escort claim radius to the nearest friendly warrior, in tiles. */
  val escortTiles: Double = 12.0

  /** Forward scout post distance past the foremost hull, in tiles. */
  val scoutForwardTiles: Double = 10.0

  /** Zerg leash: scout post never leaves this many tiles of the pack
    * centroid against Zerg (scourge/mutalisk answers). */
  val scoutLeashTiles: Double = 7.0

  /** Hold-in-place radius around a post, in tiles. */
  val postHoldTiles: Double = 2.0

  def gunFires(distTiles: Double): Boolean = distTiles < gunKeepOffTiles

  def gunReleases(distTiles: Double): Boolean = distTiles >= gunReleaseTiles

  def hunterFleeApplies(distTiles: Double): Boolean = distTiles <= hunterFleeTiles

  def hunterReleases(distTiles: Double): Boolean = distTiles >= hunterReleaseTiles

  def escortApplies(nearestWarriorTiles: Double): Boolean = nearestWarriorTiles <= escortTiles

  def holdsPost(distTiles: Double): Boolean = distTiles <= postHoldTiles

  /** Mobile-gun flee margin band (old-branch eye values): a fresh
    * eye skates at six tiles, a dying one turns at twelve. */
  val fleeMarginLowTiles: Double = 6.0
  val fleeMarginHighTiles: Double = 12.0

  /** Reach buffer past the longest answering gun, in tiles. */
  val fleeReachBufferTiles: Double = 2.0

  /** Flee margin (pure numbers for the suite): the wound band, but
    * never inside the worst gun's reach plus the buffer - a fresh
    * eye fleeing a seven-tile cannon to six tiles would sit inside
    * its reach and die standing. */
  def fleeMarginTiles(wound01: Double, worstReachTiles: Double): Double =
    math.max(WoundMargin(fleeMarginLowTiles, fleeMarginHighTiles).tiles(wound01), worstReachTiles + fleeReachBufferTiles)

  /** Nearest squad scout tile center (pure pixels for the suite):
    * the movement tail's first destination when the squad wrote
    * scout tiles (expansion checks), None when it wrote none.
    * Unexplored tiles win (review fix): the nearest tile overall
    * becomes explored the moment the eye reaches it, and picking
    * it again parked the eye there forever instead of sweeping
    * the remaining tiles. All-explored falls back to nearest. */
  def nearestScoutPixel(own: Pixel, tiles: Seq[(Pixel, Boolean)]): Option[Pixel] = {
    val unexplored = tiles.filter(! _._2)
    val pool = if (unexplored.nonEmpty) unexplored else tiles
    pool.map(_._1).reduceOption((a, b) => if (own.pixelDistance(a) <= own.pixelDistance(b)) a else b)
  }

  /** Mobile-gun flee destination (pure pixels for the suite): on
    * the away-from-attacker ray at the attacker's OWN margin ring
    * (absolute, like the static-gun leg), never a fixed stride
    * from the eye's current pixel (review fix). */
  def mobileGunDest(attacker: Pixel, own: Pixel, marginTiles: Double, distTiles: Double): Pixel =
    attacker.project(own, attacker.pixelDistance(own) + (marginTiles - distTiles) * 32.0)

  /** Overmind supply bar (200-scale): past this with no building
    * position the eye goes looking even while bodies are tracked. */
  val overmindSupply: Int = 150

  /** Overmind arrival band, in tiles: this close the spot counts checked. */
  val arriveTiles: Double = 3.0

  /** Overmind trigger (pure flags for the suite): no known enemies -
    * nobody visible and no live tracks - or maxed with no building
    * position. Remembered-but-unseen bodies do not count. */
  def oversees(isObserver: Boolean, hasKnownEnemies: Boolean, supplyUsed200: Int, hasBuildingPosition: Boolean): Boolean =
    isObserver && (! hasKnownEnemies || (supplyUsed200 > overmindSupply && ! hasBuildingPosition))

  /** Arrived (pure tiles for the suite): close enough to look. */
  def arrived(distTiles: Double): Boolean = distTiles <= arriveTiles

  /** Last-seen pick (pure tiles for the suite): the freshest trail. */
  def lastSeenSpot(spots: Seq[(Int, Int, Int)]): Option[(Int, Int)] =
    spots.sortBy(-_._3).headOption.map(s => (s._1, s._2))

  /** Roam pick (pure tiles for the suite): any map tile, fliers welcome. */
  def roamTile(randX: Double, randY: Double, mapTilesW: Int, mapTilesH: Int): Tile =
    Tile(
      Math.min(mapTilesW - 1, Math.max(0, (randX * mapTilesW).toInt)),
      Math.min(mapTilesH - 1, Math.max(0, (randY * mapTilesH).toInt)))

  /** Same-type eye spacing, in edge tiles (DetectorSpread). */
  val spreadMinTiles: Double = 15.0

  /** Margin past a mobile detector's own sight, in tiles. */
  val detectorSightMarginTiles: Double = 2.0

  /** Standoff release past sight+margin, in tiles (latch band). */
  val detectorReleaseTiles: Double = 2.0

  /** Inside sight plus margin the eye backs away. */
  def shouldYieldToDetector(distTiles: Double, detectorSightTiles: Double): Boolean =
    distTiles < detectorSightTiles + detectorSightMarginTiles

  /** Past sight plus both margins the eye resumes. */
  def standOffReleaseTiles(detectorSightTiles: Double): Double =
    detectorSightTiles + detectorSightMarginTiles + detectorReleaseTiles

  /** Templar-watch entry, in ground tiles from the nearest base. */
  val templarFollowTiles: Double = 20.0

  /** Templar-watch release, in ground tiles. */
  val templarReleaseTiles: Double = 26.0

  def templarInRange(distTiles: Double): Boolean = distTiles <= templarFollowTiles

  def templarReleased(distTiles: Double): Boolean = distTiles > templarReleaseTiles

  /** Scout post (pure pixels for the suite): ten past the foremost
    * hull toward the foe centroid, leashed vs Zerg. */
  /** Forward-push dragoon proximity, in edge tiles: the eye glued
    * this close behind the dragoons pushes instead of sitting. */
  val forwardPushMaxDragoonTiles: Double = 2.0

  /** Forward-push quiet window, in frames since last damage taken. */
  val forwardPushQuietFrames: Int = 300

  /** Forward-push stop line: a friendly combat unit this close to
    * the enemy (edge tiles) means the front is engaged - resume escort. */
  val forwardPushEngagedTiles: Double = 4.0

  /** Forward-push kernel (pure flags for the suite, owner order
    * 2026-12-23): glued behind dragoons, shield-whole, long
    * unattacked, and no friendly combat unit yet within four
    * tiles of the enemy. Survival legs above always outrank it. */
  def forwardPushApplies(
    nearestDragoonTiles: Double,
    shieldHealthy: Boolean,
    framesSinceDamaged: Int,
    nearestFriendlyToEnemyTiles: Double): Boolean =
    nearestDragoonTiles < forwardPushMaxDragoonTiles &&
    shieldHealthy &&
    framesSinceDamaged > forwardPushQuietFrames &&
    nearestFriendlyToEnemyTiles > forwardPushEngagedTiles

  def scoutPost(foremost: Pixel, foeCentroid: Pixel, packCentroid: Pixel, vsZerg: Boolean): Pixel = {
    val anchor = foremost.project(foeCentroid, scoutForwardTiles * 32.0)
    if (vsZerg && anchor.pixelDistance(packCentroid) > scoutLeashTiles * 32.0)
      packCentroid.project(anchor, scoutLeashTiles * 32.0)
    else anchor
  }

  private val gunLatch = new Latch
  private val hunterLatch = new Latch
  private val detectorLatch = new Latch
  private val templarLatch = new Latch

  // Latched overmind spots by unit (reset per game from
  // CherryVis.initialize, the diagnostics reset seam).
  private val overmindSpots = scala.collection.mutable.HashMap[Int, Pixel]()
  private val roamRng = new scala.util.Random()

  def reset(): Unit = {
    overmindSpots.clear()
    friendlyNearFrame = Int.MinValue
  }

  // Nearest friendly-warrior-to-enemy distance, memoized per frame:
  // the forward-push stop line is army-wide, eyes are few.
  private var friendlyNearFrame: Int = Int.MinValue
  private var friendlyNearCache: Double = Double.PositiveInfinity

  private def nearestFriendlyToEnemyTiles: Double = {
    if (friendlyNearFrame != With.frame) {
      friendlyNearFrame = With.frame
      val warriors = With.units.ours.view.filter(u => u.alive && u.unitClass.isWarrior).toSeq
      val foes = With.units.enemy.view.filter(e => e.alive && e.likelyStillThere).toSeq
      friendlyNearCache =
        if (warriors.isEmpty || foes.isEmpty) Double.PositiveInfinity
        else warriors.view.flatMap(w => foes.view.map(e => w.pixelDistanceEdge(e) * Maff.inv32))
          .reduceOption((a: Double, b: Double) => Math.min(a, b)).getOrElse(Double.PositiveInfinity)
    }
    friendlyNearCache
  }

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Observer(unit) || ! unit.canMove || ! unit.ready) return false

    // Static guns first: no eye closes inside eight tiles of an
    // anti-air gun; the latch owns the 8-12 band. Pool is by class
    // (Target.isPointBlankThreat for flyers), NOT canAttack(unit):
    // a cloaked eye is unhittable until detected, and pooling on
    // canAttack made the operative radius detection range - the
    // 8/12 band never existed as written.
    val nearestGun = Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && Target.isPointBlankThreat(e.unitClass, attackerFlying = true)))(e => unit.pixelDistanceEdge(e))
    val gunTiles = nearestGun.map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val gunHold = gunLatch(unit.id, gunFires(gunTiles), gunReleases(gunTiles))
    if (gunHold && nearestGun.isDefined) {
      val gun = nearestGun.get.pixel

      return claimMove(unit, gun.project(unit.pixel, gun.pixelDistance(unit.pixel) + 4 * 32.0).clamp(32))
    }

    // Mobile guns (old-branch fleeAttackers-lite): any enemy whose
    // class can hit a flyer inside ITS OWN reach-aware margin
    // steers the eye off that attacker - the escort and scout legs
    // below must never pull a defenseless eye inside gun reach to
    // sit there. Per-attacker margins (review fix): the old leg
    // maxed reach over every attacker in the battle, so a distant
    // Carrier inflated the margin against a nearby Marine into
    // false flees, and the dest was a relative stride from the
    // eye's current pixel instead of the attacker's margin ring.
    // Class-pooled like the gun leg (canAttack on the cloaked eye
    // would only read detection range).
    val wound01 = unit.woundPercent()
    val violators = unit.matchups.enemies.view
      .filter(e => e.alive && e.unitClass.canAttack(unit.unitClass))
      .flatMap(attacker => {
        val marginTiles = fleeMarginTiles(wound01, attacker.pixelRangeAgainst(unit) * Maff.inv32)
        val distTiles = unit.pixelDistanceCenter(attacker) * Maff.inv32
        if (distTiles <= marginTiles) Some((attacker, marginTiles, distTiles)) else None
      })
    violators.reduceOption((a, b) => if (a._3 - a._2 <= b._3 - b._2) a else b).foreach { case (attacker, marginTiles, distTiles) =>
      return claimMove(unit, mobileGunDest(attacker.pixel, unit.pixel, marginTiles, distTiles).clamp(32))
    }

    // Fast hunters: class-pooled (no canAttack gate - same cloaked-eye
    // reasoning as the guns above), latched 11-in/16-out so the eye
    // does not flap between pack centroid and scout post at the edge.
    val pack = friendlyWarriors(unit)
    val nearestHunterTiles = unit.matchups.enemies.view
      .filter(e => e.alive && e.isAny(Zerg.Scourge, Zerg.Mutalisk, Terran.Wraith, Protoss.Corsair))
      .map(e => unit.pixelDistanceEdge(e) * Maff.inv32)
      .reduceOption((a: Double, b: Double) => Math.min(a, b)).getOrElse(Double.PositiveInfinity)
    val hunterHold = hunterLatch(unit.id, hunterFleeApplies(nearestHunterTiles), hunterReleases(nearestHunterTiles))
    if (hunterHold && pack.nonEmpty) {

      return claimMove(unit, Maff.centroid(pack.view.map(_.pixel)))
    }

    // Templar watch: the senior eye sticks to the DT nearest any of
    // our bases while one works inside twenty ground tiles of it.
    if (isSeniorEye(unit) && With.geography.ourBases.nonEmpty) {
      val hearts = With.geography.ourBases.map(_.heart.center)
      def distToNearestBase(t: UnitInfo): Double =
        hearts.view.map(h => t.tile.groundPixels(h) * Maff.inv32)
          .reduceOption((a: Double, b: Double) => Math.min(a, b)).getOrElse(Double.PositiveInfinity)
      val blade = Maff.minBy(With.units.enemy.view.filter(e =>
        e.alive && e.likelyStillThere && Protoss.DarkTemplar(e)))(distToNearestBase)
      val bladeTiles = blade.map(distToNearestBase).getOrElse(Double.PositiveInfinity)
      val follow = templarLatch(unit.id, templarInRange(bladeTiles), templarReleased(bladeTiles))
      if (follow && blade.isDefined) {

        return claimMove(unit, blade.get.pixel)
      }
    }

    // Army escort: glue to the pack centroid while warriors are near.
    // Senior pick only (nearest eye to the centroid) - junior eyes
    // spread/scout instead of stacking on the same point.
    val nearestWarriorTiles = pack.view
      .map(u => unit.pixelDistanceEdge(u) * Maff.inv32)
      .reduceOption((a: Double, b: Double) => Math.min(a, b)).getOrElse(Double.PositiveInfinity)
    if (escortApplies(nearestWarriorTiles) && isEscortPick(unit, pack)) {
      val post = Maff.centroid(pack.view.map(_.pixel))

      // Forward push: glued behind the dragoons, shield-whole and
      // long unattacked, the eye flies at the enemy centroid for
      // extra vision until a friendly combat unit closes to four
      // tiles of the enemy - then escort resumes. Survival legs
      // above already claimed threatened frames.
      val nearestDragoonTiles = pack.view
        .filter(u => Protoss.Dragoon(u))
        .map(u => unit.pixelDistanceEdge(u) * Maff.inv32)
        .reduceOption((a: Double, b: Double) => Math.min(a, b)).getOrElse(Double.PositiveInfinity)
      val foePixels = With.units.enemy.view.filter(e =>
        e.alive && e.likelyStillThere
          && (e.unitClass.attacksOrCastsOrDetectsOrTransports || e.unitClass.isBuilding)).map(_.pixel).toSeq
      if (forwardPushApplies(
          nearestDragoonTiles = nearestDragoonTiles,
          shieldHealthy = unit.shieldHealthy,
          framesSinceDamaged = With.framesSince(unit.lastFrameTakingDamage),
          nearestFriendlyToEnemyTiles = nearestFriendlyToEnemyTiles) && foePixels.nonEmpty) {

        return claimMove(unit, Maff.centroid(foePixels))
      }

      return claimPost(unit, post)
    }

    // Overmind roam (UMS endgames): no live enemies tracked - go
    // looking at last-seen trails, then roam tiles (latched spot).
    overmindSpot(unit).foreach(dest => {
      unit.agent.act("ObserverOvermind")
      unit.agent.decision.set(dest)
      Commander.move(unit)
    })
    if (overmindSpots.contains(unit.id)) return true

    // Spread: only older neighbors count; the newer eye slides out
    // along the ray while the older holds its watch.
    val partners = friendlyEyes(unit).view.filter(_.id != unit.id)
      .map(u => Separation.Neighbor(u.id, u.pixel, unit.pixelDistanceEdge(u) * Maff.inv32)).toSeq
    Separation.partner(unit.id, partners).foreach(older => {
      if (Separation.shouldSpread(unit.id, older.id, older.distTiles, spreadMinTiles)) {
        return claimMove(unit, Separation.awayFrom(unit.pixel, older.pixel, spreadMinTiles).clamp(32))
      }
    })

    // Mobile-detector standoff: hold outside what can see the eye
    // (sight-relative latch); static detectors stay with the gun leg.
    val nearestDetector = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.visible && e.unitClass.isDetector && ! e.unitClass.isBuilding))(e => unit.pixelDistanceEdge(e))
    val detDistTiles = nearestDetector.map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val detSightTiles = nearestDetector.map(_.sightPixels * Maff.inv32).getOrElse(0.0)
    val detVisible = nearestDetector.isDefined
    val standOff = detectorLatch(unit.id,
      fires = detVisible && shouldYieldToDetector(detDistTiles, detSightTiles),
      releases = ! detVisible || detDistTiles > standOffReleaseTiles(detSightTiles))
    if (standOff && nearestDetector.isDefined) {
      val foe = nearestDetector.get

      return claimMove(unit, foe.pixel.project(unit.pixel, (detSightTiles + detectorSightMarginTiles) * 32.0).clamp(32))
    }

    // Forward scout: safe eye, known foes - hold ten past the front.
    // Centroid over combat-capable foes and buildings only (workers
    // would drag the post to the enemy economy centroid).
    val foes = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere
        && (e.unitClass.attacksOrCastsOrDetectsOrTransports || e.unitClass.isBuilding)).map(_.pixel).toSeq
    if (pack.nonEmpty && foes.nonEmpty) {
      val foeCentroid = Maff.centroid(foes)
      val foremost = Maff.minBy(pack)(_.pixelDistanceEdge(foeCentroid)).get
      val post = scoutPost(foremost.pixel, foeCentroid, Maff.centroid(pack.view.map(_.pixel)), With.enemies.exists(_.isZerg))

      return claimPost(unit, post)
    }

    // Duties the Fight chain used to cover, owned here at the tail
    // like the old driver: Spot positions the eye, Recharge walks
    // wounded eyes to a battery. A duty that issued an order owns
    // the frame (Action.apply returns true once the hull slept on
    // the order) - the standard chain below never runs for eyes.
    if (Spot(unit)) return true

    if (Recharge(unit)) return true

    // Own movement tail: squad scout tiles first (an expansion
    // check reveals the mine or burrowed defender squatting on the
    // site before a probe walks in), else the intent destination
    // stack; nowhere to go is a hold. Always claimed: no frame of
    // an able Observer falls through to Idle/Fight.
    // destinationNext always resolves (resetDestinations seeds the
    // terminus at the hull's own pixel), so the tail always has a
    // post - claimPost holds there inside the hold band.
    claimPost(unit, scoutTileDest(unit)
      .orElse(unit.agent.destinationNext.pixel)
      .getOrElse(unit.pixel))
  }

  /** Squad scout-tile destination (seam): nearest unexplored
    * written scout tile center, if the owning squad wrote any. */
  private def scoutTileDest(unit: FriendlyUnitInfo): Option[Pixel] =
    nearestScoutPixel(unit.pixel, unit.intent.toScoutTiles.map(t => (t.center, t.explored)))

  /** Latched overmind destination, if the trigger holds this frame. */
  private def overmindSpot(unit: FriendlyUnitInfo): Option[Pixel] = {
    val active = oversees(
      isObserver = true,
      hasKnownEnemies = With.units.enemy.exists(e => e.unitClass.isWarrior && e.likelyStillThere),
      supplyUsed200 = With.self.supplyUsed200,
      hasBuildingPosition = With.units.enemy.exists(e => e.alive && e.unitClass.isBuilding))
    if ( ! active) {
      overmindSpots.remove(unit.id)

      None
    } else {
      overmindSpots.get(unit.id).foreach(spot => {
        if (arrived(unit.pixelDistanceCenter(spot) * Maff.inv32)) overmindSpots.remove(unit.id)
      })
      Some(overmindSpots.getOrElseUpdate(unit.id, {
        val trails = With.units.everEnemy.view.filter(_.lastSeen > 0).map(e => (e.tile.x, e.tile.y, e.lastSeen)).toSeq
        lastSeenSpot(trails).map { case (tx, ty) => Tile(tx, ty).center }
          .getOrElse(roamTile(roamRng.nextDouble(), roamRng.nextDouble(), With.mapTileWidth, With.mapTileHeight).center)
      }))
    }
  }

  private def friendlyWarriors(unit: FriendlyUnitInfo): Seq[FriendlyUnitInfo] =
    unit.squad
      .map(_.units.view.filter(u => u.alive && u.unitClass.isWarrior).toSeq)
      .getOrElse(With.units.ours.view.filter(u => u.alive && u.unitClass.isWarrior).toSeq)

  private def friendlyEyes(unit: FriendlyUnitInfo): Seq[FriendlyUnitInfo] =
    With.units.ours.view.filter(u => u.alive && Protoss.Observer(u) && u.canMove).toSeq

  /** Senior eye: lowest-id living observer (templar watch follows it). */
  private def isSeniorEye(unit: FriendlyUnitInfo): Boolean =
    friendlyEyes(unit).view.map(_.id)
      .reduceOption((a: Int, b: Int) => Math.min(a, b)).contains(unit.id)

  /** Escort pick: the eye nearest the pack centroid (MonitorEscort). */
  private def isEscortPick(unit: FriendlyUnitInfo, pack: Seq[FriendlyUnitInfo]): Boolean = {
    if (pack.isEmpty) false
    else {
      val anchor = Maff.centroid(pack.view.map(_.pixel))
      Maff.minBy(friendlyEyes(unit))(_.pixelDistanceSquared(anchor)).exists(_.id == unit.id)
    }
  }

  private def claimMove(unit: FriendlyUnitInfo, dest: Pixel): Boolean = {
    unit.agent.act("BeDetector")
    unit.agent.decision.set(dest)
    Commander.move(unit)

    true
  }

  private def claimPost(unit: FriendlyUnitInfo, post: Pixel): Boolean = {
    unit.agent.act("BeDetector")
    if (holdsPost(unit.pixelDistanceCenter(post) * Maff.inv32)) {
      Commander.hold(unit)
    } else {
      unit.agent.decision.set(post)
      Commander.move(unit)
    }

    true
  }
}
