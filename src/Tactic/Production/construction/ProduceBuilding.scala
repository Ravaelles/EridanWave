package Tactic.Production.construction

import Information.Counting.MacroCounter
import Debugging.ErrorLedger
import Lifecycle.With
import Macro.Requests.RequestBuildable
import Macro.Scheduling.Simulation.BuildLatency
import Mathematics.Maff
import Mathematics.Points.{Tile, TileRectangle}
import Micro.Agency.BuildIntent
import Performance.Cache
import Placement.Access.{Foundation, PlacementQuery}
import Placement.Architecture.ArchitecturalAssessment
import Planning.ResourceLocks.{LockCurrencyFor, LockTiles, LockUnits}
import ProxyBwapi.Races.{Neutral, Protoss, Zerg}
import ProxyBwapi.UnitClasses.UnitClass
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.?
import Utilities.Time.Forever
import Utilities.UnitCounters.CountOne
import Utilities.UnitPreferences.{PreferAll, PreferClose, PreferIf}
import Tactic.Production.core.Production

class ProduceBuilding(requestArg: RequestBuildable, expectedFramesArg: Int) extends Production {
  setRequest(requestArg, expectedFramesArg)
  val buildingClass   : UnitClass           = request.unit.get
  val builderMatcher  : UnitClass           = buildingClass.whatBuilds._1
  val placementQuery  : PlacementQuery      = requestArg.placement.getOrElse(new PlacementQuery(buildingClass))
  val tileLock        : LockTiles           = new LockTiles(this)
  val currencyLock    : LockCurrencyFor     = new LockCurrencyFor(this, buildingClass)
  val builderLock     : LockUnits           = new LockUnits(this, builderMatcher, CountOne, interruptable = false)
  var orderedTile     : Option[Tile]        = None
  var foundation      : Option[Foundation]  = None
  var intendAfter     : Option[Int]         = None
  var stallFrames     : Int                 = 0
  /** Sites where a trainee died incomplete (owner order vs
    * BetaStar DT): re-picking a camped foundation warps the next
    * attempt into the same guns - spent tiles leave the pool. */
  private val spentTiles = scala.collection.mutable.HashSet.empty[Tile]
  private var traineeTile: Option[Tile] = None
  private var stagedFrames: Int = 0
  /** En-route watchdog, in frames: a dispatched builder that never
    * produces a trainee. Past a full map cross the walk is stuck, not
    * traveling - counted below instead of idling silently. */
  var enRouteFrames   : Int                 = 0
  /** En-route timeout, in frames: a cross-map walk finishes inside
    * this; past it the builder is recalled-looping, blocked, or lost. */
  val enRouteTimeoutFrames: Int = 600
  /** Build-latency stamps (owner order): the want frame is this
    * producer's creation frame (commissioning also closes the
    * class's sim-denial episode); foundation, dispatch and warp
    * frames split the wait when the warp finally starts
    * (-1 = not yet). */
  val wantedFrame: Int = BuildLatency.commissioned(buildingClass, With.frame)
  private var foundationFrame: Int = -1
  private var dispatchedFrame: Int = -1
  private var latencyStamped: Boolean = false

  private var _trainee: Option[FriendlyUnitInfo] = None
  private val recycledBuilder = new Cache(() => ?(
    builderMatcher == Protoss.Probe && ! foundation.flatMap(_.tile.metro).exists(_.bases.exists(b => b.isOurs && b.workerCount >= 6)),
    Maff.minBy(With.units.ours.filter(u =>
      Protoss.Probe(u)
        && (  u.squadIntent.toScoutTiles .exists(t =>  foundation.exists(_.tile.groundTiles(t)       < 40))
          ||  u.squadIntent.toBuild      .exists(b =>  foundation.exists(_.tile.groundTiles(b.tile)  < 40)))))(u => foundation.map(f => u.pixelDistanceTravelling(f.tile)).getOrElse(0.0)),
    None))
  private val proposedBuilder = new Cache(() => recycledBuilder().orElse(builderLock.inquire().flatMap(_.headOption)))

  def builder             : Option[FriendlyUnitInfo]  = recycledBuilder().orElse(builderLock.units.headOption)
  def desiredTile         : Option[Tile]              = trainee.map(_.tileTopLeft).orElse(foundation.map(_.tile))

  /** Nearest buildable town-hall footprint inside four tiles of the base spot. */
  private def shiftedFoundation(): Option[Foundation] =
    foundation.flatMap(f => {
      val home = f.tile
      val spots = Mathematics.Shapes.Spiral(ExpoBuildShift.maxShiftTiles)
        .map(p => home.add(p.x, p.y))
        .filter(t => t.tileDistanceChebyshev(home) <= ExpoBuildShift.maxShiftTiles)
        .filter(t => With.groundskeeper.isFree(t, buildingClass.tileWidthPlusAddon, buildingClass.tileHeight))
      if (spots.isEmpty) None
      else Some(f.copy(tile = spots.minBy(_.tileDistanceChebyshev(home))))
    })
  override def trainee    : Option[FriendlyUnitInfo]  = _trainee
  override def hasSpent   : Boolean                   = trainee.exists(b => MacroCounter.countExtant(b)(buildingClass) > 0)
  override def isComplete : Boolean                   = trainee.exists(b => MacroCounter.countComplete(b)(buildingClass) > 0)
  override def expectTrainee(candidate: FriendlyUnitInfo): Boolean = {
    var output = orderedTile.contains(candidate.tileTopLeft) && buildingClass(candidate)
    output ||= candidate.buildUnit.exists(builder.contains)
    if (output) { _trainee = Some(candidate) }
    output
  }

  override def onUpdate(): Unit = {
    // Populate the trainee manually.
    // This step may rarely be necessary because the expectTrainee() process can theoretically fail when:
    // 1. We command a builder to build at X
    // 2. We command a builder to build at Y
    // 3. While the second command hasn't been executed due to latency, the builder constructs a building at X
    lazy val underConstructionByBuilder = builder
      .flatMap(_.buildUnit)
      .flatMap(_.friendly)
      .filter(buildingClass)
      .filter(_.producer.contains(this))
    lazy val candidates = builder.map(knownBuilder => With.units.ours
      .filter(buildingClass)
      .filterNot(_.complete)
      .filter(_.producer.forall(==))
      .filter(_.pixelDistanceEdge(knownBuilder) < 32 * 4)
      .filter(u => placementQuery.acceptExisting(u.tileTopLeft))
      .filter(MacroCounter.countComplete(_)(buildingClass) == 0)).getOrElse(Seq.empty)
    _trainee = _trainee
      .filter(_.alive)
      .filterNot(Neutral.Geyser)
      .filter(t => MacroCounter.countExtant(t)(buildingClass) > 0)
      .orElse(underConstructionByBuilder)
      .orElse(candidates.find(candidate => orderedTile.contains(candidate.tileTopLeft)))
      .orElse(candidates.find(candidate => desiredTile.contains(candidate.tileTopLeft)))
      .orElse(Maff.minBy(candidates)(_.frameDiscovered))
    trainee.foreach(_.friendly.foreach(_.setProducer(this)))
    // Build latency (owner order): the first trainee is the
    // commissioned moment - stamp the want/foundation/warp split.
    if (trainee.isDefined && foundationFrame < 0) foundationFrame = With.frame
    if (trainee.isDefined && ! latencyStamped) {
      latencyStamped = true
      BuildLatency.noteCommissioned(buildingClass, wantedFrame, foundationFrame, dispatchedFrame, With.frame, request.urgent)
    }
    orderedTile = trainee.map(_.tileTopLeft).orElse(orderedTile)

    // Foundation invalidation (owner order vs BetaStar DT): a
    // trainee destroyed incomplete at the chosen site spends the
    // tile - the next attempt picks another foundation instead
    // of warping into the same guns (verification series: ten
    // cannon warps destroyed on two camped tiles).
    trainee match {
      case Some(t) => traineeTile = Some(t.tileTopLeft)
      case None =>
        traineeTile.foreach { tile =>
          val completedThere = With.units.ours.exists(u =>
            u.tileTopLeft == tile && buildingClass(u) && u.complete)
          if ( ! completedThere) {
            spentTiles += tile
            if (foundation.exists(_.tile == tile)) {
              foundation = None
              orderedTile = None
              intendAfter = None
            }
          }
        }
        traineeTile = None
    }

    if (trainee.isEmpty) {
      // Prerequisite gate (owner order, BetaStar f5488): paced
      // producers never scan or dispatch before their required
      // buildings complete - the sim used to mask this purely by
      // scheduling, and starved insertions at frame zero exposed
      // it (a probe looping issueBuild on a Citadel with no Core
      // for a hundred seconds while the economy starved). Urgent
      // producers keep staging (the builder walks while the Forge
      // warps - DT emergency shape).
      val prerequisitesComplete = buildingClass.requiredUnits.forall(req =>
        With.units.ours.exists(u => u.alive && u.complete && u.unitClass == req))
      if ( ! ProduceBuilding.prerequisitesMet(request.urgent, prerequisitesComplete)) return

      // Urgent productions choose their site now (owner order vs
      // BetaStar DT): the builder walks while prerequisites warp -
      // the paced deferral below is for far-future queue entries.
      if ( ! ProduceBuilding.foundationNow(request.urgent, expectedFrames, With.blackboard.maxBuilderTravelFrames())) return

      if (request.placement.isEmpty) {
        placementQuery.resetDefaults(buildingClass) // Reset placement preferences, in case eg. we no longer control some base
      }
      lazy val candidateFoundations = placementQuery.foundations
      // Rejection telemetry (owner order, BetaStar no-site
      // series): when the scan exhausts, the no-site note below
      // names which filter killed every candidate instead of
      // the whole pool reading as one silent empty.
      var assessReject  = 0
      val assessKinds   = scala.collection.mutable.Map.empty[String, Int]
      var freeReject    = 0
      var acceptReject  = 0
      var spentReject   = 0

      // Foundation scan (stability: a chosen site STICKS until the
      // filters invalidate it - BetaStar zero-cannon). Tiered for
      // urgent psi producers (owner order): powered-now tiles
      // first, then finite-assumed-power tiles (warp starts when
      // the covering pylon lands), then any acceptable tile
      // (builder stages, warp waits for real power). Telemetry:
      // tier-0-only scans read 323/323 Unpowered because future
      // power lands past the assess window, while a first-
      // acceptable pick staged a builder on a Forever tile for
      // 11000 frames. Paced producers run the last tier only.
      def scan(tier: Int): Unit = {
        assessReject = 0
        assessKinds.clear()
        freeReject = 0
        acceptReject = 0
        spentReject = 0
        // Complete own power sources' combined fields plus the
        // in-flight pylon producers' chosen foundations (tier-1
        // geometry criterion; Nexus approximated by the pylon
        // field - a preference tier only, the game still gates
        // the warp itself). Verification telemetry: complete-
        // field geometry alone left the emergency cannon staged
        // on piles no pylon ever covered, while the choke
        // pylon's own foundation field sat unused down-list.
        val poweredTiles: Set[Tile] =
          if (tier == 1 || (tier == 2 && request.urgent && buildingClass.requiresPsi)) {
            val completeFields = With.units.ours.view
              .filter(u => u.complete && u.transport.isEmpty &&
                (ProxyBwapi.Races.Protoss.Pylon(u) || ProxyBwapi.Races.Protoss.Nexus(u)))
              .flatMap(p => Mathematics.Shapes.Pylons.tiles2(p.tileTopLeft))
            val assumedFields = With.tactics.produce.queue.view
              .collect { case p: ProduceBuilding if p.buildingClass == ProxyBwapi.Races.Protoss.Pylon => p }
              .flatMap(_.foundation).flatMap(f => Mathematics.Shapes.Pylons.tiles2(f.tile))
            (completeFields ++ assumedFields).toSet
          } else Set.empty
        // Powered-first order (owner order vs BetaStar cannon
        // stall): same fields as the tier-1 criterion, now also
        // ordering the tier-2 fallback - a powered tile deeper
        // in the list beats the anchor-nearest unpowered one.
        // Fallback expansion: powered placement slots the query
        // list missed (label/source filtering) join between the
        // powered listed prefix and the unpowered rest, so a
        // powered slot anywhere in a field beats staging on an
        // unpowered anchor tile forever. Synthetic slots skip
        // only the query accept() check below - assess, tile
        // lock and spent tiles still gate them.
        val urgentPsi = tier >= 1 && request.urgent && buildingClass.requiresPsi
        val syntheticFoundations =
          if (urgentPsi) {
            val universe = With.placement.foundations
            val byTile = universe.map(f => f.tile -> f).toMap
            val anchorTile = candidateFoundations.headOption.map(_.tile).getOrElse(With.geography.ourMain.heart.center.tile)
            ProduceBuilding.poweredFallbackTiles(
              universe.map(_.tile), poweredTiles, anchorTile,
              candidateFoundations.map(_.tile).toSet, spentTiles.toSet)
              .flatMap(t => byTile.get(t))
          } else Seq.empty
        val syntheticTiles = syntheticFoundations.map(_.tile).toSet
        val orderedCandidates =
          if (urgentPsi) {
            val orderedListed = ProduceBuilding.poweredFirst[Foundation](candidateFoundations, (f: Foundation) => poweredTiles.contains(f.tile))
            val prefix = orderedListed.takeWhile(f => poweredTiles.contains(f.tile))
            prefix ++ syntheticFoundations ++ orderedListed.drop(prefix.size)
          } else candidateFoundations
        var candidateIndex = 0
        do {
          if (foundation.isEmpty && candidateIndex < orderedCandidates.length) {
            foundation = Some(orderedCandidates(candidateIndex))
            candidateIndex += 1
          }

          foundation.foreach { f =>
            val assessment = With.architecture.assess(f.tile, buildingClass, expectedFrames)
            val powerFrame = ?(buildingClass.tileHeight == 3,
              With.architecture.powerFrame3Height.get(f.tile),
              With.architecture.powerFrame2Height.get(f.tile))
            // Geometry tier (owner order): assess reads Forever
            // even inside completed fields at scan time (telemetry
            // series) - the tier-1 criterion therefore also trusts
            // live geometry: complete own pylons/Nexuses whose
            // tiles2 field covers this tile power it right now,
            // grid freshness irrelevant.
            val geometryPowered = poweredTiles.contains(f.tile)
            // Urgent reservation override (owner order vs BetaStar
            // SE strand): assess reports IsntBuildable for tiles
            // another producer has merely assumed, and isFree
            // rejects the same tiles - for urgent producers both
            // yield (tileLock below arbitrates the actual claim,
            // and a lost claim spends the tile for a rescan);
            // raw terrain buildability still gates, cliffs stay
            // illegal.
            val acceptable =
              ProduceBuilding.scanAcceptable(tier, request.urgent, assessment, powerFrame, Forever(), geometryPowered) ||
                (request.urgent && assessment == ArchitecturalAssessment.IsntBuildable && With.grids.buildable.get(f.tile))
            if ( ! acceptable) {
              assessReject += 1
              val kind = assessment.toString
              assessKinds(kind) = assessKinds.getOrElse(kind, 0) + 1
              foundation = None
            } else if ( ! request.urgent && ! With.groundskeeper.isFree(f.tile, buildingClass.tileWidthPlusAddon, buildingClass.tileHeight)) {
              freeReject += 1
              foundation = None
            } else if ( ! placementQuery.accept(f) && ! syntheticTiles.contains(f.tile)) {
              acceptReject += 1
              foundation = None
            } else if (spentTiles.contains(f.tile)) {
              spentReject += 1
              foundation = None
            }
          }
        } while (foundation.isEmpty && candidateIndex < orderedCandidates.length)
      }
      if (request.urgent && buildingClass.requiresPsi) {
        scan(tier = 0)
        if (foundation.isEmpty) {
          // Tier-0 telemetry (owner order, BetaStar series): a
          // powered-now scan that found nothing names its
          // assess-kinds histogram here, so the next series
          // reads whether power grids or tile occupancy starved
          // it - the no-site note only sees the binding pass.
          ErrorLedger.note(
            "buildPass1Empty.at." + buildingClass.toString,
            ErrorLedger.Priority.Low,
            f"frame ${With.frame} pass1 empty for $request kinds=${assessKinds.toSeq.sortBy(-_._2).take(3).map{ case (k, n) => s"$k:$n" }.mkString(",")}")
        }
        if (foundation.isEmpty) scan(tier = 1)
      }
      if (foundation.isEmpty) scan(tier = 2)
      // Paced geometry fallback (owner order, BetaStar cannon
      // floor): tier 2 reads the power grid alone - slots inside
      // real fields the grid still calls Forever starved paced
      // producers for whole games. Tier 1 consults live geometry
      // before the no-site note, terrain verdicts still gating.
      if (foundation.isEmpty && ! request.urgent && buildingClass.requiresPsi) scan(tier = 1)
      // Exhausted candidates fall through to the no-site note
      // below (the old in-loop return made it unreachable).
      if (foundation.isEmpty) {
        // No-site tripwire (owner order, Steamhammer zero-build): a live
        // request with no placement at all used to die silently here -
        // the request stayed live, no builder ever moved, nothing logged.
        ErrorLedger.note(
          "buildNoSite.at." + buildingClass.toString,
          ErrorLedger.Priority.Low,
          f"frame ${With.frame} no foundation for $request assess=$assessReject free=$freeReject accept=$acceptReject spent=$spentReject of ${candidateFoundations.length} kinds=${assessKinds.toSeq.sortBy(-_._2).take(3).map{ case (k, n) => s"$k:$n" }.mkString(",")}")

        return
      }

      if (foundationFrame < 0) foundationFrame = With.frame
      With.architecture.assumePlacement(foundation.get.tile, buildingClass, expectedFrames) // Mainly needed so we know what will be powered in the future
      if ( ! tileLock.acquireTiles(new TileRectangle(foundation.get.tile, buildingClass.tileWidthPlusAddon, buildingClass.tileHeight).tiles)) {
        With.logger.warn(f"Failed to acquire tiles for $this at ${foundation.get.tile}")
        // Urgent tile spend (owner order): a tile another producer
        // holds is a dead foundation for an emergency - spend it
        // and rescan next frame instead of retrying the claim
        // forever against the holder.
        if (request.urgent) {
          spentTiles += foundation.get.tile
          foundation = None
          orderedTile = None
          intendAfter = None
        }

        return
      }
    }

    // Unpowered staging expiry (owner order vs BetaStar SE
    // games): an urgent psi producer staged on a tile no
    // completed or in-flight pylon field covers waits forever
    // (the game refuses the unpowered warp) - expire the
    // foundation after ten seconds staged so the rescan can
    // take a tile power has since reached. Paced producers
    // never stage unpowered (assess Accepted requires power),
    // so this only ever fires urgent.
    def poweredNow(tile: Tile): Boolean = {
      val completeSources = With.units.ours.view.filter(u =>
        u.complete && u.transport.isEmpty &&
          (ProxyBwapi.Races.Protoss.Pylon(u) || ProxyBwapi.Races.Protoss.Nexus(u))).map(_.tileTopLeft)
      val assumedSources = With.tactics.produce.queue.view
        .collect { case p: ProduceBuilding if p.buildingClass == ProxyBwapi.Races.Protoss.Pylon && p != this => p }
        .flatMap(_.foundation).map(_.tile)
      (completeSources ++ assumedSources)
        .exists(src => Mathematics.Shapes.Pylons.tiles2(src).contains(tile))
    }
    if (request.urgent && buildingClass.requiresPsi && trainee.isEmpty && foundation.isDefined && builder.isDefined) {
      if (poweredNow(foundation.get.tile)) stagedFrames = 0
      else {
        stagedFrames += 1
        if (ProduceBuilding.stageExpired(stagedFrames)) {
          spentTiles += foundation.get.tile
          foundation = None
          orderedTile = None
          intendAfter = None
          stagedFrames = 0
        }
      }
    }

    // Expo deadlock: an invisible burrowed blocker passes every placement
    // filter, so the builder camps a dead tile forever. A stalled town hall
    // shifts to the nearest buildable footprint inside four tiles while we
    // hold no Observer, and latches eyes demand for the gameplan.
    if (buildingClass.isTownHall && trainee.isEmpty && foundation.isDefined) {
      val arrived = builder.exists(b =>
        b.tileDistanceCenter(foundation.get.tile.center) <= ExpoBuildShift.arriveDistTiles)
      stallFrames = ?(arrived && currencyLock.satisfied, stallFrames + 1, 0)
      if (ExpoBuildShift.stalled(stallFrames) && With.self.isProtoss &&
        ! With.units.existsOurs(Protoss.Observer)) {
        shiftedFoundation().foreach(f => {
          foundation = Some(f)
          stallFrames = 0
        })
        With.blackboard.expoBuildStalled.set(true)
      }
    } else {
      stallFrames = 0
    }

    if (desiredTile.isEmpty) return
    if (request.minStartFrame > 0 && request.minStartFrame > With.frame + Math.max(builderTravelFrames, incomeFrames)) return

    // Urgent buildings jump the lock queue (owner order,
    // BetaStar zero-cannon): an emergency Forge/cannon stamps
    // the urgent floor, so the bank serves it ahead of every
    // pump producer instead of starving behind their locks.
    if ( ! hasSpent) { if (request.urgent) currencyLock.acquireUrgent() else currencyLock.acquire() }
    if ( ! needBuilder) {
      builderLock.release()
      // Wait-reason tripwire (owner order, Steamhammer zero-build): a
      // live request parking here names why - trainee done, no site, no
      // currency, no builder, or the advance math vetoing the dispatch -
      // instead of idling with minerals banked and supply blocked.
      val waitReason =
        if (trainee.isDefined) "trainee-done"
        else if (desiredTile.isEmpty) "no-site"
        else if (currencyLock.expectedFrames > builderTravelFramesMax && ! request.urgent) "no-currency"
        else if (proposedBuilder().isEmpty) "no-builder"
        else "advance-veto"
      val probes = With.units.ours.count(u => u.alive && u.unitClass.isWorker)
      ErrorLedger.note(
        "buildWaits.at." + buildingClass.toString,
        ErrorLedger.Priority.Low,
        f"frame ${With.frame} waits: $waitReason probes=$probes builderLocked=${builderLock.satisfied} proposed=${proposedBuilder().isDefined} request $request")

      return
    }

    // Find an appropriate builder (or make sure we use the current builder) (or use a recycled builder)
    if (recycledBuilder().isEmpty) {
      val desiredZone = desiredTile.map(_.zone)
      if (trainee.exists(_.buildUnit.isDefined)) {
        builderLock.matcher = trainee.get.buildUnit.contains
      } else if ( ! builderLock.satisfied && desiredZone.exists(_.bases.exists(_.workerCount > 5))) {
        // Performance optimization: Only consider workers in the same zone when we have a lot available
        builderLock.matcher = unit => desiredZone.contains(unit.zone) && builderMatcher(unit)
      } else {
        builderLock.matcher = unit => builderMatcher(unit)
      }

      // When building placement changes we want a builder closer to the new placement
      if (orderedTile.isDefined && orderedTile != desiredTile) {
        builderLock.release()
      }
      builderLock.setPreference(PreferAll(PreferIf(builder.contains), PreferClose(desiredTile.get.center))).acquire()

      // Urgent builder override (owner order vs BetaStar DT): the
      // recruiter pool starves under a bleeding mineral line -
      // every probe gather-locked or fleeing - so acquire fails
      // silently for thousands of frames (verification series:
      // cannon builder dispatched 8000 frames late). An urgent
      // producer takes the nearest matcher probe not already
      // building for another urgent producer; lockTo strips the
      // gather lock and mining resumes without it.
      if (request.urgent && ! builderLock.satisfied) {
        val heldByUrgent = With.recruiter.locks.view
          .filter(l => l.owner.isInstanceOf[ProduceBuilding] && l.owner.asInstanceOf[ProduceBuilding].request.urgent)
          .flatMap(_.units).toSet
        val pick = Maff.minBy(With.units.ours.view.filter(u =>
          u.alive && builderLock.matcher(u) && ! heldByUrgent.contains(u)))(
          u => u.pixelDistanceCenter(desiredTile.get.center))
        pick.foreach(p => With.recruiter.lockTo(builderLock, p))
      }
    }

    if (intendAfter.isDefined) {
      if (With.frame < intendAfter.get) return

      orderedTile = None
      intendAfter = None
    }
    
    if (recycledBuilder().isDefined || builderLock.satisfied || builderLock.units.nonEmpty) {
      if (trainee.isEmpty && dispatchedFrame < 0) dispatchedFrame = With.frame
      val squadIntent = recycledBuilder().map(_.squadIntent).filter(_.frameCreated >= With.frame).getOrElse(builder.get.squadIntend(this))
      if (trainee.isEmpty) {
        if (orderedTile.exists( ! desiredTile.contains(_))) {
          // Retarget tripwire (owner order, Steamhammer zero-build): the
          // placement moved under a dispatched builder - recall, wait out
          // latency, re-dispatch. Each retarget restarts the walk; a
          // flapping placement recalls forever and the building never
          // starts (8 dispatches, 0 issues). Counted here, never hidden.
          ErrorLedger.note(
            "buildRetarget.at." + buildingClass.toString,
            ErrorLedger.Priority.Low,
            f"unit frame ${With.frame} ${orderedTile.map(_.toString).getOrElse("-")} -> ${desiredTile.map(_.toString).getOrElse("-")}")
          // The building placement has changed. This puts us at risk of building the same building twice.
          // We've already sent the builder out. We need to recall them if they haven't already started.
          // If we just issue another build order, latency may mean that they just started the building in the old location
          // Then, we wait to see if they have in fact started.
          //
          // Steps:
          // 1. Recall the builder
          // 2. Wait for the order to take effect
          intendAfter = Some(With.frame + 24)
          squadIntent
            .setCanFight(false)
            .addBuild(BuildIntent(buildingClass, desiredTile.get, startNow = false))
            .setTerminus(desiredTile.map(_.center))
        } else {
          orderedTile = desiredTile
          squadIntent
            .setCanFight(false)
            .addBuild(BuildIntent(buildingClass, desiredTile.get, startNow = hasSpent || currencyLock.satisfied))
            .setTerminus(orderedTile.map(_.center))
          builder.filter(Zerg.Drone).foreach(drone => _trainee = Some(drone))
        }
      } else if (buildingClass.isTerran) {
        squadIntent
          .setCanFight(false)
          .setFinish(trainee)
      }
    }

    // En-route watchdog (owner order, Steamhammer zero-build): a builder
    // dispatched frames ago with no trainee to show for it. Normal walks
    // finish inside the timeout; past it the builder loops recalls,
    // camps a dead tile, or never arrives - counted with the gaps so
    // the next occurrence names its own layer instead of idling.
    val enRoute = builder.isDefined && trainee.isEmpty && desiredTile.isDefined
    enRouteFrames = ?(enRoute, enRouteFrames + 1, 0)
    if (enRoute && enRouteFrames % enRouteTimeoutFrames == 0) {
      val site = desiredTile.get
      ErrorLedger.note(
        "buildEnRoute.at." + buildingClass.toString,
        ErrorLedger.Priority.Low,
        f"unit frame ${With.frame} builder ${builder.map(_.id).getOrElse(-1)} ${enRouteFrames}f to $site")
    }
  }

  def builderTravelFramesMax            : Double = With.blackboard.maxBuilderTravelFrames() * (1 + Maff.fromBoolean(desiredTile.get.base.exists( ! _.owner.isUs)))
  def builderTravelFrames               : Double = proposedBuilder().map(_.framesToTravelTo(desiredTile.get.center)).getOrElse(Forever()).toDouble
  def builderTravelHysteresisFrames     : Double = ?(builder.isDefined, 48, 24)     + ?(builder.exists(b => desiredTile.exists(t => ! b.zone.bases.exists(_.townHall.exists(h => h.isOurs && h.complete)))), 480, 0)
  def builderTravelHysteresisMultiplier : Double = ?(builder.isDefined, 1.35, 1.2)
  def builderAdvanceFrames              : Double = builderTravelHysteresisFrames + builderTravelHysteresisMultiplier * builderTravelFrames
  def incomeFrames                      : Double = Math.max(
    Maff.nanToN(if (buildingClass.mineralPrice  == 0) 0 else buildingClass.mineralPrice / With.accounting.ourIncomePerFrameMinerals, Forever()),
    Maff.nanToN(if (buildingClass.gasPrice      == 0) 0 else buildingClass.gasPrice     / With.accounting.ourIncomePerFrameGas, Forever()))

  def needBuilder: Boolean = {
    if (trainee.isDefined)                                    return buildingClass.isTerran
    if (desiredTile.isEmpty)                                  return false
    if (proposedBuilder().isEmpty)                            return false

    // Urgent dispatches now (owner order): travel overlaps both
    // the prerequisite warp (the Forge) and the wait for
    // currency - the builder stages at the site while the
    // currency lock still gates the spend via startNow.
    // Paced psi waits for live power (owner order, Steamhammer
    // natural cannons): three probes stood staging at unpowered
    // tiles with no pylon anywhere - dispatch needs the tile
    // inside a COMPLETE field, grid optimism never dispatches.
    val livePowered = With.units.ours.view
      .filter(u => u.complete && u.transport.isEmpty &&
        (ProxyBwapi.Races.Protoss.Pylon(u) || ProxyBwapi.Races.Protoss.Nexus(u)))
      .exists(p => Mathematics.Shapes.Pylons.tiles2(p.tileTopLeft).contains(desiredTile.get))
    val powerOk = ! buildingClass.requiresPsi ||
      ProduceBuilding.dispatchPowered(request.urgent, livePowered)
    powerOk && ProduceBuilding.builderNow(request.urgent, builderAdvanceFrames, currencyLock.expectedFrames, builderTravelFramesMax)
  }
}

object ProduceBuilding {

  /** Site now (pure frames/flags for the suite): urgent
    * productions pick their foundation immediately; paced ones
    * wait until the expected completion sits inside the builder
    * travel window. */
  def foundationNow(urgent: Boolean, expectedFrames: Int, maxTravelFrames: Int): Boolean =
    urgent || expectedFrames <= maxTravelFrames

  /** Foundation acceptable (pure flags/frames for the suite):
    * paced productions need a clean assessment; urgent ones also
    * accept Unpowered outright (owner order vs BetaStar):
    * telemetry showed assess rejecting 323/323 candidates with
    * powerFrame Forever everywhere - no assumed pylon ever
    * covered the choke slots, so gating urgent placement on
    * assumed power deadlocked whole games. The builder stages
    * at the site and the warp waits for real power (the game
    * itself refuses an unpowered warp, so staging is free);
    * unlocking placement beats projecting power. */
  def foundationAcceptable(urgent: Boolean, assessment: ArchitecturalAssessment.ArchitecturalAssessment, powerFrame: Int, foreverFrames: Int): Boolean =
    assessment == ArchitecturalAssessment.Accepted ||
      (urgent && assessment == ArchitecturalAssessment.Unpowered)

  /**
   * Foundation scan tier (pure flags/frames for the suite,
   * owner order vs BetaStar SE deadlock): tier 0 takes tiles
   * powered NOW (clean assess); tier 1 also takes tiles with
   * finite assumed power (a pylon already en route covers
   * them - the warp starts when it lands, no Forever wait) or
   * inside a completed power source's field by live geometry
   * (assess reads Forever even inside fields at scan time -
   * telemetry series); tier 2 takes anything acceptable
   * (builder stages and waits for real power).
   */
  /** Unpowered staging expiry, in frames (owner order): ten
    * seconds staged with no power field covering the tile and
    * the foundation spends itself for a rescan. */
  val unpoweredStageFrames: Int = 240

  def stageExpired(stagedFrames: Int): Boolean = stagedFrames > unpoweredStageFrames

  /** Powered-first candidate order (pure for the suite, owner
    * order vs BetaStar cannon stall): among urgent-psi
    * candidates a tile already inside a complete or assumed
    * pylon field beats the anchor-nearest unpowered one - the
    * anchor distance is orientational, real power wins.
    * Stable: relative order inside each side is preserved. */
  def poweredFirst[T](candidates: Seq[T], powered: T => Boolean): Seq[T] =
    candidates.sortBy(c => ! powered(c))

  /** Powered fallback tiles (pure tiles for the suite, owner
    * order vs BetaStar cannon stall): placement-universe tiles
    * inside a complete/assumed pylon field that the query's own
    * candidate list missed (label/source filtering), nearest
    * the anchor first, spent and already-listed excluded. The
    * scan appends these between its powered and unpowered
    * listed candidates so a powered slot always beats staging
    * on an unpowered anchor tile forever. */
  def poweredFallbackTiles(
      universe: Seq[Tile],
      poweredTiles: Set[Tile],
      anchor: Tile,
      listedTiles: Set[Tile],
      spentTiles: Set[Tile]): Seq[Tile] =
    universe.view
      .filter(t => poweredTiles.contains(t) && ! listedTiles.contains(t) && ! spentTiles.contains(t))
      .sortBy(t => t.tileDistanceChebyshev(anchor)).toSeq

  def scanAcceptable(tier: Int, urgent: Boolean, assessment: ArchitecturalAssessment.ArchitecturalAssessment, powerFrame: Int, foreverFrames: Int, geometryPowered: Boolean = false): Boolean =
    if (tier <= 0) assessment == ArchitecturalAssessment.Accepted
    // Live geometry powers paced producers too (owner order,
    // BetaStar cannon floor starved on stale-grid Unpowered
    // reads inside real fields) - terrain verdicts still gate
    // paced tiles; urgent keeps its reservation override.
    else if (tier == 1) (geometryPowered && (urgent || assessment != ArchitecturalAssessment.IsntBuildable)) ||
      (urgent && foundationAcceptable(urgent, assessment, powerFrame, foreverFrames) && powerFrame < foreverFrames)
    else foundationAcceptable(urgent, assessment, powerFrame, foreverFrames)

  /** Prerequisite gate (pure flags for the suite, owner order,
    * BetaStar f5488): paced producers wait for their required
    * buildings to complete before scanning or dispatching -
    * the game itself rejects build orders without them, and a
    * probe looping issueBuild at an unbuildable site starves
    * the economy. Urgent producers keep staging through the
    * prerequisite warp (DT emergency shape). */
  def prerequisitesMet(urgent: Boolean, requiredComplete: Boolean): Boolean =
    urgent || requiredComplete

  /** Builder now (pure frames/flags for the suite): urgent
    * productions dispatch the builder at once - prerequisite
    * warps and currency waits overlap the walk; paced ones
    * dispatch when the wait for currency sits inside the travel
    * window and the advance window covers it. */
  def builderNow(urgent: Boolean, advanceFrames: Double, currencyFrames: Double, maxCurrencyFrames: Double): Boolean =
    urgent || (currencyFrames <= maxCurrencyFrames && advanceFrames >= currencyFrames)

  /** Paced power gate (pure flags for the suite, owner order,
    * Steamhammer natural cannons): a paced psi producer
    * dispatches its builder only onto live power (a complete
    * field covering the tile now) - grid optimism and assumed
    * fields never dispatch a probe to stand at an unpowered
    * site. Urgent producers stage immediately (the builder
    * waits at the site, the warp waits for real power). */
  def dispatchPowered(urgent: Boolean, geometryPoweredNow: Boolean): Boolean =
    urgent || geometryPoweredNow
}


