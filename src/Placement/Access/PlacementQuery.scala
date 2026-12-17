package Placement.Access

import Information.Geography.Chokes
import Information.Geography.Types.{Base, Zone}
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Tile
import Placement.Access.PlaceLabels.PlaceLabel
import Placement.Access.PlaceLabels.Wall
import Placement.FoundationSources
import Placement.FoundationSources.FoundationSource
import Placement.Gateways.GatewayPlacement
import Placement.Pylons.PylonPlacement
import Placement.Templating.PointGas
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitClasses.UnitClass
import Utilities.?
import Utilities.Time.Forever

class PlacementQuery {
  var requirements      : PlacementQueryParameters  = new PlacementQueryParameters
  var preferences       : PlacementQueryParameters  = new PlacementQueryParameters
  var foundationSource  : FoundationSource          = FoundationSources.Default

  // Required for Produce to match requests against existing production
  override def equals(other: Any): Boolean = {
    if ( ! other.isInstanceOf[PlacementQuery]) return false

    val otherQuery = other.asInstanceOf[PlacementQuery]
    requirements == otherQuery.requirements && preferences == otherQuery.preferences
  }

  /**
    * Recommended default arguments for a building type
    */
  def this(building: UnitClass) {
    this()
    resetDefaults(building)
  }

  def resetDefaults(building: UnitClass): Unit = {
    requirements.width    = Some(building.tileWidth) //Some(building.tileWidthPlusAddon)
    requirements.height   = Some(building.tileHeight)
    requirements.building = Some(building).filter(_.isGas)
    requirements.labelYes = ?(building.isTownHall, Seq(PlaceLabels.TownHall), Seq.empty)
    requirements.labelNo  = ?(building.isTownHall, Seq.empty,                 Seq(PlaceLabels.TownHall))
    requirements.zone     = Seq.empty
    requirements.base     = Seq.empty
    requirements.tile     = Seq.empty
    requirements.nearTile = None
    requirements.farTiles = Seq.empty
    requirements.nearAdjacent = Seq.empty
    preferences.width     = requirements.width
    preferences.height    = requirements.height
    preferences.building  = Some(building)
    preferences.labelYes  = Seq.empty
    preferences.labelNo   = Seq.empty
    preferences.zone      = Seq.empty
    preferences.base      = With.geography.ourBases
    preferences.tile      = Seq.empty

    if (building == Protoss.Gateway) {
      GatewayPlacement.applyDefaults(this)
    } else if (PlacementQuery.groundProductionBuildings.contains(building)) {
      preferences.labelYes = preferences.labelYes :+ PlaceLabels.GroundProduction
    }
    if (PlacementQuery.techBuildings.contains(building)) {
      preferences.labelYes = preferences.labelYes :+ PlaceLabels.Tech
    }
    if (PlacementQuery.defensiveBuildings.contains(building)) {
      preferences.labelYes = preferences.labelYes :+ PlaceLabels.Defensive
    }
    if (building == Protoss.Pylon) {
      PylonPlacement.applyCase(this)
    } else if (building == Terran.SupplyDepot) {
      preferences.labelYes = preferences.labelYes :+ PlaceLabels.Supply
    }
    keepOffMainChoke(this)
    if (building.isGas) {
      foundationSource = FoundationSources.Gas
      lazy val basesOpening       = preferences.base.filter(_.townHall.exists(th => th.openForBusiness || th.remainingCompletionFrames < building.buildFrames))
      lazy val basesPopulated     = basesOpening.filter(_.workerCount >= 4)
      lazy val basesHalfSaturated = basesOpening.filter(_.workerCount >= 11)
      lazy val basesFullSaturated = basesOpening.filter(_.workerCount >= 19)
      preferBase(
        Maff.orElse(
          basesFullSaturated,
          basesHalfSaturated,
          basesPopulated,
          basesOpening,
          preferences.base).toSeq: _*)
    }
    if (building.isTownHall) {
      foundationSource = FoundationSources.TownHall
    }
  }

  def requireWidth        (value: Int)          : PlacementQuery = { requirements.width     = Some(value);  this }
  def requireHeight       (value: Int)          : PlacementQuery = { requirements.height    = Some(value);  this }
  def requireBuilding     (value: UnitClass)    : PlacementQuery = { requirements.building  = Some(value);  this }
  def requireLabelYes     (value: PlaceLabel*)  : PlacementQuery = { requirements.labelYes  = value;        this }
  def requireLabelNo      (value: PlaceLabel*)  : PlacementQuery = { requirements.labelNo   = value;        this }
  def requireZone         (value: Zone*)        : PlacementQuery = { requirements.zone      = value;        this }
  def requireBase         (value: Base*)        : PlacementQuery = { requirements.base      = value;        this }
  def requireTile         (value: Tile*)        : PlacementQuery = { requirements.tile      = value;        this }
  def requireNear         (value: Tile, tiles: Int): PlacementQuery = { requirements.nearTile = Some((value, tiles)); this }
  def requireFar          (value: Tile, tiles: Int): PlacementQuery = { requirements.farTiles = requirements.farTiles :+ (value, tiles); this }
  def requireNearAdjacent (anchor: Tile, width: Int, height: Int, tiles: Int): PlacementQuery = {
    requirements.nearAdjacent = requirements.nearAdjacent :+ NearAdjacent(anchor, width, height, tiles)
    this
  }

  /**
   * Main choke clearance: nothing builds within six tiles of our main
   * choke center. Walls go on the natural; a lone building halfway down
   * the main ramp only gives the enemy something to shoot at while our
   * Zealots babysit supply. PylonPlacement keeps its own four-tile ring
   * around every choke; this is the stricter main-choke ban for all
   * buildings, applied once per query next to the defaults. Wall-ins are
   * exempt: by definition they live on the choke.
   */
  private def keepOffMainChoke(query: PlacementQuery): PlacementQuery = {
    if (query.preferences.labelYes.contains(Wall)) return query

    Chokes.mainChoke.foreach(choke =>
      query.requireFar(choke.pixelCenter.walkableTile, PlacementQuery.mainChokeClearTiles))
    query
  }
  def preferWidth         (value: Int)          : PlacementQuery = { preferences.width      = Some(value);  this }
  /**
   * Main-choke exemption (owner order, anti-DT choke cannon): lift the
   * six-tile main-choke ban so a cannon can sit five tiles off the choke
   * toward the main. Targeted - the ban stays for every other query.
   * Matches the ban anchor and radius exactly, so unrelated keep-off
   * rules (Pylon rings, natural hugs) survive untouched.
   */
  def allowMainChoke(): PlacementQuery = {
    Chokes.mainChoke.foreach(choke => {
      requirements.dropFarAnchor(choke.pixelCenter.walkableTile, PlacementQuery.mainChokeClearTiles)
    })
    this
  }

  /**
   * Choke-pylon exemption (owner order vs BetaStar SE spawns):
   * drop PylonPlacement's four-tile choke ban at the MAIN choke
   * only - the anti-DT choke pylon must sit at the cannon
   * anchor two tiles inside, or its power field never covers
   * the cannon slots and the emergency pair deadlocks on
   * Forever power frames (telemetry series: assess rejecting
   * 323/323 candidates Unpowered). Every other choke keeps
   * its ban; the six-tile main ban stays dropped by
   * allowMainChoke above.
   */
  def allowMainChokePylon(): PlacementQuery = {
    Chokes.mainChoke.foreach(choke =>
      requirements.dropFarAnchor(choke.pixelCenter.walkableTile, PylonPlacement.minimumChokeTiles))
    this
  }

  /**
   * Clear the supply-case filters (owner order vs BetaStar SE
   * spawns): PylonPlacement's cases hard-scope every default
   * Pylon query (main zone, near-hall radius, natural hug) -
   * the anti-DT choke pylon serves the cannon anchor, so those
   * filters priced the anchor tile out of its own candidate
   * pool and the field never covered the cannon slots
   * (telemetry: assess Unpowered 323/323 whole games). Defense
   * queries scope themselves, per PylonPlacement's own note.
   * The caller aims with preferTile(anchor).
   */
  /**
   * Clear the base preference (owner order vs BetaStar SE
   * spawns): resetDefaults aims every query at our bases with
   * weight 9 against the anchor tile's weight 1 - base-core
   * tiles outscore the choke anchor every time, so defense
   * placements land inside the base instead of at the choke
   * they exist to cover. Clearing it makes scoreBase neutral
   * (1.0 for all) and lets the anchor preference decide.
   */
  def clearBasePreference(): PlacementQuery = {
    preferences.base = Seq.empty
    this
  }

  def clearPylonCaseFilters(): PlacementQuery = {
    requirements.zone = Seq.empty
    requirements.nearAdjacent = Seq.empty
    requirements.nearTile = None
    preferences.labelYes = Seq.empty
    clearBasePreference()
    Option(With.geography).filter(_.ourBases.nonEmpty).foreach { geography =>
      val naturalHall = geography.ourNatural.townHallTile
      requirements.farTiles = requirements.farTiles.filterNot(_._1 == naturalHall)
    }
    this
  }
  def preferHeight        (value: Int)          : PlacementQuery = { preferences.height     = Some(value);  this }
  def preferBuilding      (value: UnitClass)    : PlacementQuery = { preferences.building   = Some(value);  this }
  def preferLabelYes      (value: PlaceLabel*)  : PlacementQuery = { preferences.labelYes   = value;        this }
  def preferLabelNo       (value: PlaceLabel*)  : PlacementQuery = { preferences.labelNo    = value;        this }
  def preferZone          (value: Zone*)        : PlacementQuery = { preferences.zone       = value;        this }
  def preferBase          (value: Base*)        : PlacementQuery = { preferences.base       = value;        this }
  def preferTile          (value: Tile*)        : PlacementQuery = { preferences.tile       = value;        this }
  def foundationSource(value: FoundationSource) : PlacementQuery = { foundationSource       = value;        this }

  def acceptExisting(tile: Tile): Boolean = {
    if ( ! tile.valid) return false
    if (requirements.zone.nonEmpty    && ! requirements.zone.contains(tile.zone)) return false
    if (requirements.base.nonEmpty    && ! requirements.base.exists(tile.base.contains)) return false
    if (requirements.tile.nonEmpty    && ! requirements.tile.contains(tile)) return false
    if (requirements.nearTile.exists { case (anchor, tiles) => tile.tileDistanceChebyshev(anchor) > tiles }) return false
    if (requirements.farTiles.exists { case (anchor, tiles) => tile.tileDistanceChebyshev(anchor) < tiles }) return false
    if ( ! requirements.labelYes.forall(With.placement.at(tile).requirement.labels.contains)) return false
    if (    requirements.labelNo.exists(With.placement.at(tile).requirement.labels.contains)) return false

    true
  }

  def accept(foundation: Foundation): Boolean = {
    requirements.accept(foundation) && ! foundation.tile.units.exists(u => u.unitClass.isBuilding && u.isFriendly)
  }

  def score(foundation: Foundation): Double = {
    preferences.score(foundation)
  }

  def foundations: Seq[Foundation] = {
    ?(foundationSource == FoundationSources.Gas,
      gasFoundations,
    ?(foundationSource == FoundationSources.TownHall,
      townHallFoundations,
      defaultFoundations))
  }

  def townHallFoundations: Seq[Foundation] = {
    With.geography.preferredExpansionsOurs
      .map(_.townHallTile)
      .map(With.placement.get)
      .flatten
  }

  def gasFoundations: Seq[Foundation] = {
    val bases: Iterable[Base] =
      Maff.orElse(
        requirements.tile.flatMap(_.base),
        requirements.base,
        requirements.zone.flatMap(_.bases),
        With.geography.ourBasesAndSettlements)
    bases
      .flatMap(_.gas)
      .filter(_.isNeutral)
      .toVector
      .sortBy(gas => (
        ?(gas.gasLeft > 500, 0, 1),
        gas.base.flatMap(_.townHall.map(_.frameDiscovered)).getOrElse(Forever()),
        -gas.gasLeft))
      .map(_.tileTopLeft)
      .map(Foundation(_, new PointGas))
      .toSeq
  }

  def defaultFoundations: Seq[Foundation] = {
    // As a performance optimization, start filtering from the smallest matching collection
    val foundationSources = Seq(
      requirements.labelYes.flatMap(With.placement.get),
      requirements.zone.flatMap(With.placement.get),
      requirements.base.flatMap(With.placement.get),
      requirements.building.map(With.placement.get).getOrElse(IndexedSeq.empty),
      requirements.width.flatMap(w => requirements.height.map(h => With.placement.get(w, h))).getOrElse(IndexedSeq.empty),
      With.placement.foundations)

    val foundationSourceSmallest = Maff.minBy(foundationSources.filter(_.nonEmpty))(_.size).getOrElse(Seq.empty)

    foundationSourceSmallest
      .view
      .filter(accept)
      .map(f => (f, score(f))) // Keep the score in the container so we don't need to keep recalculating it as we sort
      .toVector
      .sortBy(-_._2)
      .view // Rather than construct a new container without the scores, return a view which hides them
      .map(_._1)
  }

  def auditTiles: Vector[Tile] = foundations.view.map(_.tile).toVector

  def auditRequirements: Vector[(Foundation, Double, Double, Double, Double, Double, Double, Double, Double, Double, Double)] = {
    With.placement.foundations.map(requirements.audit).toVector.sortBy(-_._2)
  }

  def auditPreferences: Vector[(Foundation, Double, Double, Double, Double, Double, Double, Double, Double, Double, Double)] = {
    foundations.map(preferences.audit).toVector.sortBy(-_._2)
  }

  def auditPreferencesUnfiltered: Vector[(Foundation, Double, Double, Double, Double, Double, Double, Double, Double, Double, Double)] = {
    With.placement.foundations.map(preferences.audit).toVector.sortBy(-_._2)
  }

  override def toString: String = f"PlacementQuery Req$requirements) Pref$preferences)".replace("PQP", "")
}

object PlacementQuery {

  /** Nothing builds this close to our main choke center, in tiles. */
  val mainChokeClearTiles: Int = 6

  /** Production buildings that want ground access like a Gateway. */
  val groundProductionBuildings: Seq[UnitClass] = Seq(Terran.Barracks, Terran.Factory, Protoss.RoboticsFacility)

  /** Tech structures that want the tech yard. */
  val techBuildings: Seq[UnitClass] = Seq(
    Terran.EngineeringBay, Terran.Academy, Terran.Armory, Terran.Starport, Terran.ScienceFacility,
    Protoss.Forge, Protoss.CyberneticsCore, Protoss.Observatory, Protoss.RoboticsSupportBay, Protoss.CitadelOfAdun, Protoss.TemplarArchives, Protoss.FleetBeacon, Protoss.ArbiterTribunal,
    Zerg.SpawningPool, Zerg.EvolutionChamber, Zerg.HydraliskDen, Zerg.Spire, Zerg.QueensNest, Zerg.DefilerMound, Zerg.UltraliskCavern)

  /** Static defense that wants the defensive yard. */
  val defensiveBuildings: Seq[UnitClass] = Seq(Terran.MissileTurret, Terran.Bunker, Protoss.PhotonCannon, Protoss.ShieldBattery, Zerg.CreepColony)
}

