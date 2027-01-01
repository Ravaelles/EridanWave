package Micro.Actions.Protoss.Detector

import Lifecycle.With
import Macro.Facts.MacroFacts
import Mathematics.{Maff, Separation, WoundMargin}
import Mathematics.Points.{Pixel, Tile}
import Micro.Actions.Combat.Maneuvering.{AirFlee, AirStaticStandoff, CornerAntiStuckGuard}
import Micro.Actions.Combat.Tactics.{Recharge, Spot}
import Micro.Actions.Protoss.BeFlier
import Micro.Agency.Commander
import Micro.Targeting.Target
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Tactics.Scouting.Monitor.MonitorEscort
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
 * Zerg leash 7 off the pack centroid; expansion destinations -
 * scout post, spread, scout-tile tail - never claim inside 5
 * tiles of a gun that can hit the eye, owner order 2026-12-27),
 * then the Spot/Recharge
 * duties and an own movement tail (squad scout tiles, else the
 * intent destination stack, else hold). The standard
 * Idle/Fight chain never executes for an Observer: unready or
 * immobile frames return false, and every standard Action gates
 * on readiness, so nothing standard runs in those frames either
 * (a loaded eye rides its shuttle). UMS endgame roam here is
 * overmind; UmsSearch covers warriors only.
 */
object BeDetector {

  /** Fast-hunter early-warning: a detector inside this many tiles
    * (center distance) means the eye is seen. */
  val hunterFleeDetectorTiles: Double = 11.0

  /** Fast hunter closing within this many tiles (center distance)
    * of a seen eye triggers the flee. */
  val hunterFleeThreatTiles: Double = 20.0

  /** Forward scout post distance past the foremost hull, in tiles. */
  val scoutForwardTiles: Double = 10.0

  /** Zerg leash: scout post never leaves this many tiles of the pack
    * centroid against Zerg (scourge/mutalisk answers). */
  val scoutLeashTiles: Double = 7.0

  /** Hold-in-place radius around a post, in tiles. */
  val postHoldTiles: Double = 2.0

  def shouldFleeHunters(detectorTiles: Double, hunterTiles: Double, detectorVisible: Boolean = true): Boolean =
    detectorVisible && detectorTiles <= hunterFleeDetectorTiles && hunterTiles <= hunterFleeThreatTiles

  def holdsPost(distTiles: Double): Boolean = distTiles <= postHoldTiles

  /** Mobile-gun flee margin band (old-branch eye values): a fresh
    * eye skates at six tiles, a dying one turns at twelve. */
  val marginLowTiles: Double = 6.0
  val marginHighTiles: Double = 12.0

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

  /** Overmind trail eligibility (pure flags/numbers for the
    * suite, owner order 2027-01-01): a trail re-picks only
    * while its unit is believed alive and was seen again
    * after this eye last checked that ground (checkedFrame
    * Int.MinValue when never checked). */
  def overmindTrailEligible(believedAlive: Boolean, trailLastSeen: Int, checkedFrame: Int): Boolean =
    believedAlive && trailLastSeen > checkedFrame

  /** Roam pick (pure tiles for the suite): any map tile, fliers welcome. */
  def roamTile(randX: Double, randY: Double, mapTilesW: Int, mapTilesH: Int): Tile =
    Tile(
      Math.min(mapTilesW - 1, Math.max(0, (randX * mapTilesW).toInt)),
      Math.min(mapTilesH - 1, Math.max(0, (randY * mapTilesH).toInt)))

  /** Same-type eye spacing, in CENTER tiles (Separation metric).
    * Owner order 2026-12-30: +3 tiles over the previous 15.0. */
  val spreadMinTiles: Double = 18.0

  /** Templar-watch entry, in ground tiles from the nearest base. */
  val templarFollowTiles: Double = 20.0

  /** Templar-watch release, in ground tiles. */
  val templarReleaseTiles: Double = 26.0

  def templarInRange(distTiles: Double): Boolean = distTiles <= templarFollowTiles

  def templarReleased(distTiles: Double): Boolean = distTiles > templarReleaseTiles

  /** Scout standoff from the nearest enemy, in tiles (owner
    * order 2027-01-01): the escort eye stations this far from
    * the enemy nearest its assigned point - the detection
    * edge on the army side of that enemy, safer than sitting
    * on it. */
  val scoutEnemyStandoffTiles: Double = 6.0

  /** Scout post kernel (pure pixels for the suite): the point
    * on the foe-to-assigned axis exactly the standoff from the
    * foe (overshoots past the assigned point when the foe
    * already stands inside the ring). */
  def scoutEnemyPost(assigned: Pixel, foePixel: Pixel): Pixel =
    foePixel.project(assigned, scoutEnemyStandoffTiles * 32.0)

  /** Scout post (pure pixels for the suite): ten past the foremost
    * hull toward the foe centroid, leashed vs Zerg. */
  def scoutPost(foremost: Pixel, foeCentroid: Pixel, packCentroid: Pixel, vsZerg: Boolean): Pixel = {
    val anchor = foremost.project(foeCentroid, scoutForwardTiles * 32.0)
    if (vsZerg && anchor.pixelDistance(packCentroid) > scoutLeashTiles * 32.0)
      packCentroid.project(anchor, scoutLeashTiles * 32.0)
    else anchor
  }

  /** Overwatch band, in tiles (owner order 2026-12-30): extra
    * eyes post over cliff/unwalkable ground within this center
    * distance of the enemy natural/main choke. */
  val overwatchBandTiles: Double = 8.0

  /** Overwatch threat floor base, in tiles (owner order
    * 2026-12-30): the post never sits closer than this plus the
    * eye's wound bonus (0..7 tiles via woundPercentBonus(0,7))
    * to an enemy that can hit it. */
  val overwatchThreatBaseTiles: Double = 5.5

  def overwatchThreatFloor(woundBonusTiles: Double): Double =
    overwatchThreatBaseTiles + woundBonusTiles

  /** Eye role by seniority rank (pure ints for the suite, owner
    * order 2026-12-30): 0 = main army (senior eye, existing
    * duties), 1 = enemy-natural overwatch, 2 = enemy-main
    * overwatch; rank 3+ returns to the main army - only the
    * second and third eyes overwatch, every further eye
    * reinforces the main-army duties. */
  def overwatchRole(rank: Int): Int =
    if (rank == 1) 1
    else if (rank == 2) 2
    else 0

  /** Overwatch post pick (pure tuples for the suite):
    * candidates are (pixel, unwalkableTerrain, chokeDistTiles,
    * nearestThreatTiles). Inside the band and at/past the threat
    * floor only; unwalkable ground first, then safest (largest
    * threat distance), then nearest the choke. */
  def overwatchPost(candidates: Seq[(Pixel, Boolean, Double, Double)], minThreatTiles: Double): Option[Pixel] =
    candidates.filter(c => c._3 <= overwatchBandTiles && c._4 >= minThreatTiles)
      .sortBy(c => (! c._2, -c._4, c._3))
      .headOption.map(_._1)

  /** Expansion destination floor (owner order 2026-12-27, Crona
    * trace f21839-22000: ObserverScout <-> DetectorSpread walked
    * the eye to its death - ObserverFlee claimed 8 frames before
    * the kill): expansion legs (scout post, spread, scout-tile
    * tail) never claim a destination inside this many CENTER
    * tiles of an enemy that can hit the eye. Closer than the
    * floor, the behavior simply does not run that frame; the
    * flee legs above own threatened frames. */
  val expansionEnemyFloorTiles: Double = 5.0

  /** Expansion destination gate (pure tiles for the suite). */
  def expansionAllowed(nearestThreatTilesToDest: Double): Boolean =
    nearestThreatTilesToDest >= expansionEnemyFloorTiles

  private val templarLatch = new Latch

  // Latched overmind spots by unit (reset per game from
  // CherryVis.initialize, the diagnostics reset seam).
  private val overmindSpots = scala.collection.mutable.HashMap[Int, Pixel]()
  // Last-checked overmind ground per eye: (unitId, tile) ->
  // frame the eye arrived there and found its trail empty -
  // the re-pick loop-break (owner order 2027-01-01): a killed
  // hidden unit's trail must not win every re-pick forever.
  private val overmindChecked = scala.collection.mutable.HashMap[(Int, (Int, Int)), Int]()
  private val roamRng = new scala.util.Random()

  def reset(): Unit = {
    overmindSpots.clear()
    overmindChecked.clear()
    overwatchMemo.clear()
    templarLatch.reset()
    DetectorSpread.reset()
  }

  /** Nearest enemy that can hit this eye (instance canAttack -
    * the same knowledge filter the flee legs read) to a candidate
    * destination, in center tiles. Infinity when no such enemy is
    * tracked: the expansion floor then never binds. */
  private def nearestThreatTilesTo(unit: FriendlyUnitInfo, dest: Pixel): Double =
    With.units.enemy.view
      .filter(e => e.alive && e.likelyStillThere && e.canAttack(unit))
      .map(e => dest.pixelDistance(e.pixel) * Maff.inv32)
      .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)

  private def expansionDestAllowed(unit: FriendlyUnitInfo, dest: Pixel): Boolean =
    expansionAllowed(nearestThreatTilesTo(unit, dest))

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Observer(unit) || ! unit.canMove || ! unit.ready || unit.loaded) return false

    // Latch polls at frame top (review fix A5): standoff and
    // templar-watch latches evaluate on EVERY run() call, whatever
    // claiming leg owns the frame below - claim-gated polling froze
    // holds stale (a seniority flip orphaned the old eye's key;
    // earlier claiming legs starved the standoff release edge).
    val nearestDetectorTop = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.visible && e.unitClass.isDetector && ! e.unitClass.isBuilding))(e => unit.pixelDistanceEdge(e))
    val detDistTop = nearestDetectorTop.map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val detSightTop = nearestDetectorTop.map(_.sightPixels * Maff.inv32).getOrElse(0.0)
    val standOffTop = DetectorSpread.standOffLatched(unit.id, detDistTop, detSightTop, nearestDetectorTop.isDefined)

    val templarHearts = With.geography.ourBases.map(_.heart.center)
    def distToNearestBaseTop(t: UnitInfo): Double =
      templarHearts.view.map(h => t.tile.groundPixels(h) * Maff.inv32)
        .reduceOption((a: Double, b: Double) => Math.min(a, b)).getOrElse(Double.PositiveInfinity)
    val templarBladeTop =
      if (templarHearts.isEmpty) None
      else Maff.minBy(With.units.enemy.view.filter(e =>
        e.alive && e.likelyStillThere && Protoss.DarkTemplar(e)))(distToNearestBaseTop)
    val templarBladeTilesTop = templarBladeTop.map(distToNearestBaseTop).getOrElse(Double.PositiveInfinity)
    val templarFollowTop =
      if (templarHearts.isEmpty) false
      else templarLatch(unit.id, templarInRange(templarBladeTilesTop), templarReleased(templarBladeTilesTop))

    // Static guns supreme (EriWave2 AirStaticStandoff): no eye
    // ever closes inside 8 tiles of a gun building it is not
    // engaging; the latch (8 in / 12 out) owns the edge.
    if (AirStaticStandoff.act(unit)) return true

    // Genuine threats next (EriWave2 fleeAttackers): a flee order
    // sticks while a later one is suppressed, so the widest flee
    // claims before narrower steering below can overwrite it.
    if (fleeAttackers(unit)) return true

    if (fleeFastHunters(unit)) return true

    if (fleeDetected(unit)) return true

    val pack = friendlyWarriors(unit)

    // Templar watch: the senior eye sticks to the DT nearest any of
    // our bases while one works inside twenty ground tiles of it.
    // (Latch polled at frame top for every eye - review fix A5;
    // only the senior eye claims.)
    if (isSeniorEye(unit) && templarFollowTop && templarBladeTop.isDefined) {
      return claimMove(unit, templarBladeTop.get.pixel, "ObserverTemplarFollow")
    }

    // Invisible-enemy follow (owner order 2026-12-24): Spot's
    // detectionTarget names the cloaked/burrowed enemy this eye is
    // responsible for (our squad can fight it once revealed) - fly
    // onto its detection ring instead of sitting mid-pack while it
    // works. Spot's own tail call below starved behind the scout
    // post claim in both trees, and its retreat branch sent the
    // eye back to the centroid whenever any mobile detector
    // existed; here survival legs above already claimed genuine
    // gunners, so the spooky itself is the mission.
    Spot.detectionTarget(unit).foreach(spooky => {
      val dest = Spot.spottingPosition(unit, Some(spooky), Seq(spooky.projectFrames(48), unit.pixel))

      // Expansion floor extended (owner order 2026-12-27, Crona
      // BA926942 audit: 10 of 12 observers died in an
      // ObserverFlee <-> ObserverSpot yo-yo - Spot kept pulling
      // the eye back onto the spooky inside gun range): the
      // spotting destination obeys the same five-tile floor
      // against guns that can hit the eye as the scout/spread
      // legs; inside it, Spot does not claim this frame.
      if (expansionDestAllowed(unit, dest)) return claimMove(unit, dest, "ObserverSpot")
    })

    // Army escort (old-branch duty, restored 2026-12-24): with
    // lurkers known and the attack squad out, the monitor's pick
    // glues to the attack anchor instead of spreading or scouting -
    // one eye overhead while burrowed guns walk under the pack.
    // No lurkers = no escort: the forward scout below owns calm
    // frames. (The f/k port had generalized escort to any warrior
    // within 12 tiles, parking eyes on the pack centroid for whole
    // games - Monster trace f16171-24730, chain leaf BeDetector
    // for 8500+ frames.)
    if (MonitorEscort.applies(
      armyOut = With.tactics.attackSquad.units.nonEmpty,
      lurkersKnown = MacroFacts.enemyHasShown(Zerg.Lurker, Zerg.LurkerEgg))
      && MonitorEscort.pick(friendlyEyes(unit)).exists(_.id == unit.id)) {

      // Medoid anchor + enemy scout (owner order 2027-01-01,
      // Steamhammer trace f19616/f20992): the anchor is the
      // attack medoid (MonitorEscort.anchor), and the eye
      // stations six tiles from the live enemy nearest that
      // assigned point instead of sitting on the pack - its
      // job is revealing that enemy (lurkers first), from the
      // detection edge. No tracked foe, or a scout post inside
      // the expansion floor of a gun, falls back to the medoid.
      val assigned = MonitorEscort.anchor()
      val (escortDest, escortLabel) =
        scoutEnemyDest(assigned).filter(dest => expansionDestAllowed(unit, dest)) match {
          case Some(dest) => (dest, "ObserverScoutEnemy")
          case None       => (assigned, "ObserverEscortMedoid")
        }

      return claimPost(unit, escortDest, escortLabel)
    }

    // Overwatch diversification (owner order 2026-12-30): the
    // senior eye keeps the main-army duties above; the second
    // eye takes the enemy-natural post, the third the enemy-main
    // post; rank 3+ returns to the main army instead of all
    // stacking the scout post / escort. Survival legs above
    // already claimed genuine threats this frame; the post
    // itself obeys the wound-scaled threat floor
    // (5.5 + woundPercentBonus(0,7) tiles).
    if (overwatchClaim(unit)) return true

    // Overmind roam (UMS endgames): no live enemies tracked - go
    // looking at last-seen trails, then roam tiles (latched spot).
    overmindSpot(unit).foreach(dest => {
      unit.agent.act("ObserverOvermind")
      unit.agent.decision.set(dest)
      Commander.move(unit)
    })
    if (overmindSpots.contains(unit.id)) return true

    if (keepOffVessels(unit)) return true

    BeFlier(unit)
    // Survival owns the frame: once anything above moved, later
    // claims must not overwrite its destination. (EriWave2 order.)
    if (unit.unready) return true

    // Spread: only older neighbors count; the newer eye slides out
    // along the ray while the older holds its watch.
    val partners = friendlyEyes(unit).view.filter(_.id != unit.id)
      .map(u => Separation.Neighbor(u.id, u.pixel, unit.pixelDistanceCenter(u.pixel) * Maff.inv32)).toSeq
    Separation.partner(unit.id, partners).foreach(older => {
      if (Separation.shouldSpread(unit.id, older.id, older.distTiles, spreadMinTiles)) {
        val dest = Separation.awayFrom(unit.pixel, older.pixel, spreadMinTiles).clamp(32)
        // Expansion floor (owner order 2026-12-27): spreading into
        // gun range is how eyes die - no claim, fall through.
        // Move-to-self (exactly stacked hulls) never claims either.
        if (dest != unit.pixel && expansionDestAllowed(unit, dest)) return claimMove(unit, dest, "DetectorSpread")
      }
    })

    // Mobile-detector standoff (DetectorSpread, old branch): hold
    // outside what can see the eye (sight-relative latch); static
    // detectors stay with the gun leg. Gated on a real anti-air
    // threat nearby (owner order 2026-12-26): no enemy gun that
    // can hit the eye within ten tiles, no standoff claim at all.
    // Latch polled at frame top (standOffTop); the AA gate decides
    // only the CLAIM. The AA sweep runs only when latched (same
    // verdict, no full-enemy scan otherwise) and uses the INSTANCE
    // canAttack read - a gun class that cannot hit a cloaked
    // observer must not trigger the standoff.
    val nearestDetector = nearestDetectorTop
    val detSightTiles = detSightTop
    val latched = standOffTop
    val nearestAntiAirTiles = if (latched)
      With.units.enemy.view
        .filter(e => e.alive && e.likelyStillThere && e.canAttack(unit))
        .map(e => unit.pixelDistanceCenter(e.pixel) * Maff.inv32)
        .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
      else Double.PositiveInfinity
    if (latched && antiAirNearApplies(nearestAntiAirTiles)) {
      val foe = nearestDetector.get

      return claimMove(unit, DetectorSpread.standOff(unit.pixel, foe.pixel, detSightTiles + DetectorSpread.detectorSightMarginTiles).clamp(32), "ObserverStandOff")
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

      // Expansion floor (owner order 2026-12-27): the centroid
      // post can sit inside a flanking gun's reach where the
      // average hides it - no claim inside five tiles of a threat.
      if (expansionDestAllowed(unit, post)) return claimPost(unit, post, "ObserverScout")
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
    // post - claimPost holds there inside the hold band. Expansion
    // floor (owner order 2026-12-27): a scout-tile/destination
    // inside five tiles of a threat is not flown to - the eye
    // holds its ground instead (flee legs above already declined
    // this frame, so holding beats advancing into the guns).
    val tailDest = scoutTileDest(unit)
      .orElse(unit.agent.destinationNext.pixel)
      .getOrElse(unit.pixel)
    val dest = if (expansionDestAllowed(unit, tailDest)) tailDest else unit.pixel

    claimPost(unit, dest, "ObserverPost")
  }

  /** Overwatch post memo (review fix): unit id -> (choke, post).
    * A still-valid memorized post is reused instead of re-picking
    * the argmax every frame (threat jitter shuffled the eye
    * between posts); cleared by reset() and when the choke or
    * validity changes. */
  private val overwatchMemo = new scala.collection.mutable.HashMap[Int, (Pixel, Pixel)]()

  /** Overwatch candidates around a choke (seam, review fix):
    * every tile center inside the band, tagged
    * unwalkable-terrain (cliff / unbuildable ground the eye
    * hovers over), choke distance and nearest-threat distance
    * for the kernel pick. Threat pixels are prefiltered ONCE
    * per claim call (the per-tile full-enemy scan this replaces
    * cost ~200 scans per frame per extra eye). */
  private def overwatchCandidates(choke: Pixel, threatPixels: Seq[Pixel]): Seq[(Pixel, Boolean, Double, Double)] = {
    val ct = choke.tile
    val band = overwatchBandTiles.toInt
    for {
      dx <- -band to band
      dy <- -band to band
      tile = Tile(ct.x + dx, ct.y + dy)
      if tile.valid
      center = tile.center
      chokeDist = center.pixelDistance(choke) * Maff.inv32
      if chokeDist <= overwatchBandTiles
    } yield (center, ! tile.walkableTerrain, chokeDist,
      threatPixels.view.map(tp => center.pixelDistance(tp) * Maff.inv32).reduceOption(_ min _).getOrElse(Double.PositiveInfinity))
  }

  /** Overwatch claim (seam): rank by seniority among living
    * eyes; rank 0 keeps the main-army duties above, extra eyes
    * hold their role's overwatch post. No qualifying post (all
    * candidates inside the threat floor) falls through to the
    * legs below. */
  private def overwatchClaim(unit: FriendlyUnitInfo): Boolean = {
    val rank = friendlyEyes(unit).sortBy(_.id).indexWhere(_.id == unit.id)
    overwatchRole(rank) match {
      case 0 => false
      case role =>
        val choke = (role match {
          case 1 => Information.Geography.Chokes.enemyNaturalChoke
          case _ => Information.Geography.Chokes.enemyMainChoke
        }).map(_.pixelCenter)
        choke.flatMap(ch => {
          val floor = overwatchThreatFloor(unit.woundPercentBonus(0.0, 7.0))
          val threats = With.units.enemy.view
            .filter(e => e.alive && e.likelyStillThere && e.canAttack(unit))
            .map(_.pixel).toSeq
          def threatTilesTo(p: Pixel): Double =
            threats.view.map(tp => p.pixelDistance(tp) * Maff.inv32).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
          val validMemo = overwatchMemo.get(unit.id).filter { case (memoChoke, post) =>
            memoChoke == ch && post.pixelDistance(ch) * Maff.inv32 <= overwatchBandTiles && threatTilesTo(post) >= floor
          }.map(_._2)
          val post = validMemo.orElse(
            overwatchPost(overwatchCandidates(ch, threats), floor)
              .map(p => { overwatchMemo(unit.id) = (ch, p); p }))
          post
        }).exists(post => claimPost(unit, post, "ObserverOverwatch"))
    }
  }

  /** Scout destination (seam): the six-tile post off the live
    * mobile enemy nearest the assigned point, clamped to the
    * map; None when no mobile enemy is tracked. */
  private def scoutEnemyDest(assigned: Pixel): Option[Pixel] =
    // Warrior pool only (review fix): workers, eggs and chaff
    // nearest the medoid must not hijack the escort eye from
    // the combat threats it exists to reveal.
    Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.isWarrior && e.unitClass.attacksGround))(_.pixelDistanceCenter(assigned))
      .map(foe => scoutEnemyPost(assigned, foe.pixel).clamp(32))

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
        if (arrived(unit.pixelDistanceCenter(spot) * Maff.inv32)) {
          // Stamp checked only when the ground is actually empty
          // now: a unit visible at arrival is live business for
          // the spot/scout legs, not a cleared trail (its
          // lastSeen just advanced to this frame).
          val occupied = With.units.enemy.exists(e =>
            e.visible && spot.pixelDistance(e.pixel) <= unit.sightPixels)
          if ( ! occupied) overmindChecked((unit.id, (spot.tile.x, spot.tile.y))) = With.frame
          overmindSpots.remove(unit.id)
        }
      })
      Some(overmindSpots.getOrElseUpdate(unit.id, {
        // Trails key on the OBSERVED tile (review fix): the
        // imagined tile drifts as prediction walks the ghost,
        // which would key checked-memory off the checked spot.
        val trails = With.units.everEnemy.view
          .filter(e => e.lastSeen > 0 && overmindTrailEligible(
            believedAlive = e.alive,
            trailLastSeen = e.lastSeen,
            checkedFrame = overmindChecked.getOrElse(
              (unit.id, (e.pixelObserved.tile.x, e.pixelObserved.tile.y)), Int.MinValue)))
          .map(e => (e.pixelObserved.tile.x, e.pixelObserved.tile.y, e.lastSeen)).toSeq
        lastSeenSpot(trails).map { case (tx, ty) => Tile(tx, ty).center }
          .getOrElse(roamTile(roamRng.nextDouble(), roamRng.nextDouble(), With.mapTileWidth, With.mapTileHeight).center)
      }))
    }
  }

  /** Flee blend weights (owner order 2026-12-26, DaQin trace:
    * ObserverSpot <-> ObserverFlee yo-yo while enemy DTs killed
    * the squad unseen - the eye fled straight away from the guns,
    * often AWAY from its own army, whenever the enemy stood
    * between eye and squad). The run direction blends away-from-
    * foes 3 : toward squad centroid 3 : toward the natural choke
    * 1, so the eye slides around the enemy flank back behind the
    * army - protected by its own guns, still inside detection
    * sight of the squad's front line. */
  val fleeAwayWeight: Double = 3.0
  val fleeSquadWeight: Double = 3.0
  val fleeNaturalWeight: Double = 1.0

  /** Standoff anti-air radius, in center tiles (owner order
    * 2026-12-26): with no enemy anti-air gun inside ten tiles the
    * mobile-detector standoff never claims the eye - a detector
    * that cannot be punished reveals nothing by holding the eye
    * off the squad's detection work. */
  val standoffAntiAirTiles: Double = 10.0

  /** Standoff gate read (pure tiles for the suite). */
  def antiAirNearApplies(nearestAntiAirTiles: Double): Boolean =
    nearestAntiAirTiles <= standoffAntiAirTiles

  /** Flee guns (EriWave2 fleeAttackers): a defenseless eye outruns
    * any enemy that can hit it, on the reach-aware wound margin -
    * blended squad-ward per the weights above. */
  private def fleeAttackers(unit: FriendlyUnitInfo): Boolean = {
    // Instance canAttack (review fix M16): a gun CLASS that cannot
    // hit this cloaked eye (no detection coverage) must not flee it.
    val foes = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.canAttack(unit)).toSeq
    if (foes.isEmpty) return false

    val worstReachTiles = foes.map(_.pixelRangeAgainst(unit) * Maff.inv32).reduceOption(_ max _).getOrElse(0.0)
    val targetTiles = AirFlee.reachMarginTiles(
      unit.woundPercent(),
      marginLowTiles,
      marginHighTiles,
      worstReachTiles)
    // Clearance trigger + travel (owner order 2026-12-28, PvT
    // traces f18879+: 12-tile trigger with margin-as-travel dest
    // flung the eye a full margin behind its own army, then Spot
    // yo-yoed it back): fire only inside the standoff distance,
    // fly exactly the clearance to it - the eye ends between
    // army and foe at standoff, giving +sight instead of hiding.
    val nearestFoeTiles = foes.map(unit.pixelDistanceCenter(_) * Maff.inv32).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    val travelPx = math.max(0.0, AirFlee.clearancePx(targetTiles, nearestFoeTiles))
    travelPx > 0.0 && AirFlee.fleeScored(
      unit.pixel,
      foes.map(t => (t.pixel, AirFlee.clearancePx(targetTiles, unit.pixelDistanceCenter(t.pixel) * Maff.inv32))),
      _ > 0.0,
      travelPx,
      With.mapPixelWidth,
      With.mapPixelHeight,
      awayWeight = fleeAwayWeight,
      anchors = fleeAnchors(unit)).exists(dest => claimMove(unit, dest, "ObserverFlee"))
  }

  /** Blend anchors for the flee run: squad centroid (warriors of
    * this eye's squad, else all our warriors) and the natural
    * choke (fallback: our natural heart). */
  private def fleeAnchors(unit: FriendlyUnitInfo): Seq[(Pixel, Double)] = {
    val pack = friendlyWarriors(unit)
    val squadAnchor = if (pack.isEmpty) None else Some(Maff.centroid(pack.view.map(_.pixel).toSeq))
    val naturalAnchor =
      Information.Geography.Chokes.naturalChoke.map(_.pixelCenter)
        .orElse(Information.Geography.Bases.natural.map(_.heart.center))
    squadAnchor.map(a => (a, fleeSquadWeight)).toSeq ++
      naturalAnchor.map(a => (a, fleeNaturalWeight)).toSeq
  }

  /** Flee fast hunters on early warning (EriWave2): a detector
    * inside eleven tiles means seen; Scourge/Corsairs/Wraiths/
    * Mutalisks close too fast to outrun once committed. */
  private def fleeFastHunters(unit: FriendlyUnitInfo): Boolean = {
    val detector = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.visible && e.unitClass.isDetector))(_.pixelDistanceCenter(unit.pixel))
    val detectorTiles = detector.map(e => unit.pixelDistanceCenter(e.pixel) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val detectorVisible = detector.exists(_.visible)
    val hunter = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.isAny(Zerg.Scourge, Zerg.Mutalisk, Terran.Wraith, Protoss.Corsair)))(
      _.pixelDistanceCenter(unit.pixel))
    hunter.exists(hunter => {
      val hunterTiles = unit.pixelDistanceCenter(hunter.pixel) * Maff.inv32
      if ( ! shouldFleeHunters(detectorTiles, hunterTiles, detectorVisible)) false
      else {
        // Clearance travel (owner order 2026-12-28): gain only the
        // standoff distance from the hunter, not a full margin of
        // retreat - same destination semantics as fleeAttackers.
        val targetTiles = AirFlee.reachMarginTiles(
          unit.woundPercent(),
          marginLowTiles,
          marginHighTiles,
          hunter.pixelRangeAgainst(unit) * Maff.inv32)
        val travelPx = math.max(0.0, AirFlee.clearancePx(targetTiles, hunterTiles))
        travelPx > 0.0 && claimMove(unit,
          CornerAntiStuckGuard.guard(
            AirFlee.blendDest(unit.pixel, hunter.pixel,
              travelPx,
              fleeAwayWeight, fleeAnchors(unit)),
            With.mapPixelWidth,
            With.mapPixelHeight),
          "ObserverFleeHunters")
      }
    })
  }

  /** Detected eye (EriWave2 fleeDetected): with the watch already
    * blown it holds four tiles off the centroid of everything that
    * can hit it instead of donating the hull. Fallback role (review
    * note): fleeAttackers above claims first whenever its scored
    * pool is non-empty, so this leg answers the cases that pool
    * misses (instance-level attackers outside the class pool) -
    * kept deliberately, in EriWave2 order. */
  private def fleeDetected(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.visibleToOpponents) return false

    val attackers = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.canAttack(unit)).map(_.pixel).toSeq
    if (attackers.isEmpty) return false

    val centroid = Maff.centroid(attackers)
    val distPx = unit.pixelDistanceCenter(centroid)
    // Exactly on the centroid the step-out ray is undefined
    // (project returns the eye's own pixel): never claim a
    // move-to-self.
    if (distPx > 0.0 && DetectorSpread.shouldYieldToCentroid(distPx * Maff.inv32)) {
      claimMove(unit,
        CornerAntiStuckGuard.guard(
          DetectorSpread.stepOutFromCentroid(unit.pixel, centroid),
          With.mapPixelWidth,
          With.mapPixelHeight),
        "ObserverDetectedFlee")
    } else false
  }

  /** Observer keep-off (EriWave2): never close inside eleven tiles
    * of a Science Vessel; back straight out instead. */
  private def keepOffVessels(unit: FriendlyUnitInfo): Boolean = {
    val vessel = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.visible && Terran.ScienceVessel(e)))(unit.pixelDistanceEdge)
    vessel match {
      case Some(v) =>
        val distTiles = unit.tileDistanceEdge(v)
        if (DetectorSpread.standOffVesselLatched(unit.id, distTiles, detectorVisible = v.visible)) {
          claimMove(unit, DetectorSpread.standOffVessel(unit.pixel, v.pixel).clamp(32), "ObserverVesselKeepOff")
        } else false
      case None =>
        // Release poll (review fix A5): with no vessel in sight the
        // latch must still see its release edge, not freeze latched
        // until the next vessel wanders in.
        DetectorSpread.standOffVesselLatched(unit.id, Double.PositiveInfinity, detectorVisible = false)
        false
    }
  }

  private def friendlyWarriors(unit: FriendlyUnitInfo): Seq[FriendlyUnitInfo] =
    unit.squad
      .map(_.units.view.filter(u => u.alive && u.unitClass.isWarrior).toSeq)
      .getOrElse(With.units.ours.view.filter(u => u.alive && u.unitClass.isWarrior).toSeq)

  private def friendlyEyes(unit: FriendlyUnitInfo): Seq[FriendlyUnitInfo] =
    With.units.ours.view.filter(u => u.alive && Protoss.Observer(u) && u.canMove && ! u.loaded).toSeq

  /** Senior eye: lowest-id living observer (templar watch follows it). */
  private def isSeniorEye(unit: FriendlyUnitInfo): Boolean =
    friendlyEyes(unit).view.map(_.id)
      .reduceOption((a: Int, b: Int) => Math.min(a, b)).contains(unit.id)

  // Behavior names ride the act stack (old-branch leg names):
  // chains read BeDetector/ObserverFlee, BeDetector/ObserverScout
  // etc. instead of one flat BeDetector leaf for every duty.
  private def claimMove(unit: FriendlyUnitInfo, dest: Pixel, behavior: String): Boolean = {
    unit.agent.act(behavior)
    unit.agent.decision.set(dest)
    Commander.move(unit)

    true
  }

  private def claimPost(unit: FriendlyUnitInfo, post: Pixel, behavior: String): Boolean = {
    unit.agent.act(behavior)
    if (holdsPost(unit.pixelDistanceCenter(post) * Maff.inv32)) {
      Commander.hold(unit)
    } else {
      unit.agent.decision.set(post)
      Commander.move(unit)
    }

    true
  }
}
