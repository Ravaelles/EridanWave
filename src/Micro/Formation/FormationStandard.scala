package Micro.Formation

import Debugging.Visualizations.Colors
import Debugging.Visualizations.Rendering.DrawMap
import Debugging.Visualizations.Views.Micro.ShowFormations
import Information.Battles.ArmyStrength
import Information.Geography.Pathfinding.Types.{TilePath, ZonePathNode}
import Information.Geography.Pathfinding.{PathfindProfile, PathfindRepulsor}
import Information.Geography.Types.{Edge, Zone}
import Lifecycle.With
import Mathematics.Points.{Pixel, Point, Points, Tile}
import Mathematics.{Maff, Shapes}
import Micro.Coordination.Pushing.TrafficPriorities
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitClasses.UnitClass
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Squads.FriendlyUnitGroup
import Utilities.Time.Minutes
import Utilities.{?, LightYear}

//noinspection ComparingUnrelatedTypes
//Disabling spurious IntelliJ warnings
final class FormationStandard(val group: FriendlyUnitGroup, var style: FormationStyle, val goal: Pixel, var argZone: Option[Zone] = None) extends Formation {
  private case class ClassSlots(unitClass: UnitClass, var slots: Int, formationRangePixels: Double)
  private def units       = group.unintended
  private def airUnits    = units.filter(_.flying)
  private def groundUnits = units.filterNot(_.flying)
  private def keyUnits    = Maff.orElse(groundUnits, airUnits)

  // + Glossary +
  // goal:             Where the group is trying to move. Travel formations (March/Disengage) want to pull the group towards this.
  // target:           Enemies we are likely to fight en route to our goal
  // apex:             The starting point from which we build the formation
  // face:             The point the formation should be facing
  val knownRangeTiles     : Int                   = Maff.div32(Maff.max(With.units.enemy.filter(u => u.unitClass.attacksGround && ! u.unitClass.isBuilding).view.map(_.formationRangePixels)).getOrElse(0.0).toInt)
  val raceRangeTiles      : Int                   = if (With.frame > Minutes(4)() && With.enemies.exists(_.isProtoss)) 6 else if (With.enemies.exists(_.isTerran)) 4 else 1
  val expectRangeTiles    : Int                   = Math.max(knownRangeTiles, raceRangeTiles)
  val targetsNear         : Seq[UnitInfo]         = group.groupUnits.flatMap(_.battle).distinct.flatMap(_.enemy.units).filter(e => group.groupUnits.exists(u => u.canAttack(e) && u.pixelsToGetInRange(e) < 32 * 5))
  val targetsTowards      : Seq[UnitInfo]         = targetsNear.filter(_.pixelDistanceTravelling(goal) < group.centroidGround.groundPixels(goal))
  val targetNear          : Option[UnitInfo]      = Maff.minBy(targetsNear)(_.pixelDistanceTravelling(group.centroidGround))
  val targetTowards       : Option[UnitInfo]      = Maff.minBy(targetsTowards)(_.pixelDistanceTravelling(group.centroidGround))
  val target              : Pixel                 = targetTowards.orElse(targetNear).map(_.pixel).getOrElse(goal)
  val threatOrigin        : Pixel                 = Maff.minBy(group.consensusPrimaryFoes.attackers.map(_.pixel))(_.pixelDistanceSquared(group.centroidKey)).getOrElse(With.scouting.enemyMuscleOrigin.center)
  val vanguardOrigin      : Pixel                 = if (style == FormationStyleEngage || style == FormationStyleDisengage) threatOrigin else goal
  val vanguardUnits       : Seq[FriendlyUnitInfo] = Maff.takePercentile(0.5, keyUnits)(Ordering.by(_.pixelDistanceTravelling(vanguardOrigin)))
  val vanguardCentroid    : Pixel                 = Maff.weightedExemplar(vanguardUnits.view.map(u => (u.pixel, u.subjectiveValue))).walkablePixel
  private val goalRoute = findGoalRoute
  override val flanking: Boolean = goalRoute.flanking
  val goalPath            : TilePath              = findGoalPath
  val targetPath          : TilePath              = findTargetPath
  val goalPathTiles       : Seq[Tile]             = goalPath.tiles.getOrElse(Seq.empty).view
  val targetPathTiles     : Seq[Tile]             = targetPath.tiles.getOrElse(Seq.empty).view
  val goalPath5           : Tile                  = goalPathTiles.zipWithIndex.reverseIterator.find(p => p._2 <= 5).map(_._1).getOrElse(goal.walkableTile)
  val targetPath5         : Tile                  = targetPathTiles.zipWithIndex.reverseIterator.find(p => p._2 <= 5).map(_._1).getOrElse(threatOrigin.walkableTile)
  val goalTowardsTarget   : Boolean               = targetPath.pathExists && goalPath.pathExists && goalPath5.tileDistanceFast(targetPath5) < 6
  if (style == FormationStyleMarch && ! flanking && goalTowardsTarget && targetTowards.exists(t => units.exists(u => u.pixelsToGetInRange(t) < 32 * 6 && u.targetsAssigned.forall(_.contains(t))))) {
    style = FormationStyleEngage
  }
  val groupWidthPixels    : Int                   = groundUnits.map(_.unitClass.dimensionMax).sum
  val groupWidthTiles     : Int                   = Math.max(1, (16 + groupWidthPixels) / 32)
  val firstEdgeIndex      : Option[Int]           = goalPathTiles.indices.find(i => goalPathTiles(i).zone.edges.exists(_.contains(goalPathTiles(i))))
  val firstEdge           : Option[Edge]          = firstEdgeIndex.flatMap(i => goalPathTiles(i).zone.edges.find(_.contains(goalPathTiles(i))))
  val zone                : Zone                  = argZone.getOrElse(vanguardCentroid.zone)
  val edge                : Option[Edge]          = Maff.minBy(zone.edges)(_.pixelCenter.groundPixels(goal))
  val altitudeInside      : Int                   = zone.centroid.altitude
  val altitudeOutside     : Int                   = edge.map(_.otherSideof(zone).centroid.altitude).getOrElse(altitudeInside)
  val altitudeRequired    : Int                   = if (style == FormationStyleGuard && expectRangeTiles > 1 && altitudeInside > altitudeOutside) altitudeInside else -1
  val maxThreat           : Int                   = if (style == FormationStyleEngage) With.grids.enemyRangeGround.margin - 1 else With.grids.enemyRangeGround.defaultValue
  var face                : Pixel                 = if (style == FormationStyleEngage) threatOrigin else goal // This will usually be overridden
  var apex                : Pixel                 = goal // This will usually be overridden
  var stepTilesPace       : Int                   = 0
  var stepTilesEngage     : Int                   = 0
  var stepTilesAssemble   : Int                   = 0
  var stepTilesEvade      : Int                   = 0
  var stepTilesCross      : Int                   = 0
  var stepTiles           : Int                   = 0
  var minAltitude         : Int                   = -1

  private val guardGeometry: Option[GuardGeometry] = if (style == FormationStyleGuard) edge.map(e => new GuardGeometry(e.pixelCenter, e.pixelTowards(zone), e.radiusPixels, With.units.ours)) else None

  val slots       : Map[UnitClass, Seq[Pixel]]    = slotsByClass()
  val unassigned  : UnassignedFormation           = UnassignedFormation(slots, group)
  val placements  : Map[FriendlyUnitInfo, Pixel]  = unassigned.outwardFromCentroid
  if (With.configuration.auditFormationPaths) {
    Debugging.FormationPathAudit.logPlacements(group, style.name, vanguardCentroid, apex, face, placements.size, group.groupFriendlyUnits.size)
  }

  private def findGoalRoute: FormationFlanking.Route = {
    val zonePathStart   = vanguardCentroid.zone
    val zonePathEnd     = goal.zone
    val zonePathToGoal  = With.paths.zonePath(zonePathStart, zonePathEnd)

    // Only penalize the approach to the enemy, and only if they can fire on the crossing.
    // Harmless narrow passages elsewhere in the route are just travel distance.
    def approachCost(step: ZonePathNode): Double = {
      if (step.to == threatOrigin.zone && step.edge.tiles.exists(_.enemyRangeGround >= With.grids.enemyRangeGround.margin)) {
        step.edge.badness2(group, step.from)
      } else 1.0
    }
    val route = FormationFlanking.choose(
      zonePathToGoal,
      zonePathEnd.edges.flatMap(e => With.paths.zonePath(zonePathStart, zonePathEnd, Seq(e))),
      approachCost)
    if (With.configuration.auditFormationPaths && style == FormationStyleMarch) {
      Debugging.FormationPathAudit.log(group, vanguardCentroid, goal, threatOrigin, zonePathToGoal, route)
    }
    route
  }

  private def findGoalPath: TilePath = {
    val zonePathToMarch = goalRoute.path

    //val waypoint = zonePathToMarch.flatMap(_.steps.headOption.map(_.to.centroid)).getOrElse(goal.walkableTile)
    // TODO: Extract this new waypointing logic
    var waypoint = goal.walkableTile
    val waypointDistance = 32 * 5
    def beyondEdge(zpn: ZonePathNode): Pixel = zpn.edge.pixelCenter.project(zpn.to.centroid.center, Math.min(32 * 12, zpn.edge.radiusPixels) + waypointDistance).walkablePixel
    if (zonePathToMarch.isDefined) {
      val zp = zonePathToMarch.get
      zp.steps.view.map(beyondEdge).find(_.groundPixels(vanguardCentroid) > waypointDistance).map(_.tile).foreach(waypoint = _)
    }

    new PathfindProfile(
      vanguardCentroid.walkableTile,
      Some(waypoint),
      lengthMaximum = Some(20),
      employGroundDist = true,
      costImmobility = 1.5,
      repulsors = Vector(PathfindRepulsor(Points.middle, -0.1, With.mapPixelHeight)),
      debug = ShowFormations.inUse && units.exists(_.selected)
    ).find
  }
  private def findTargetPath: TilePath = {
    if (goal == threatOrigin) return goalPath
    new PathfindProfile(
      vanguardCentroid.walkableTile,
      Some(threatOrigin.walkableTile),
      lengthMaximum = Some(0),
      employGroundDist = true,
      costImmobility = 1.5,
      repulsors = Vector(PathfindRepulsor(Points.middle, -0.1, With.mapPixelHeight))).find
  }

  private def parameterize(): Unit = {
    if (style == FormationStyleGuard) {
      guardGeometry.foreach(geometry => {
        apex = geometry.apex(32 * expectRangeTiles)
        face = geometry.face
      })
    } else if (goalPath.pathExists) {
      // Engage:    Walk far enough to be in range
      // March:     Walk far enough to advance our army
      // Disengage: Walk far enough to be comfortable outside enemy range
      // Move all the way past any narrow choke except one that's in our goal
      stepTilesPace   = Maff.clamp(group.meanTopSpeed * 24 / 32 + 6 * Math.max(0.0, 1 - 2.0 * group.pace01), 1, 8).toInt
      stepTilesCross  = ?(firstEdge.exists(_.diameterPixels < groupWidthPixels * 2.5), firstEdgeIndex.flatMap(i => goalPathTiles.indices.drop(i).find(j => ! firstEdge.exists(_.contains(goalPathTiles(j))))).getOrElse(0), 0)
      stepTilesEngage = Maff.min(goalPathTiles.indices.filter(goalPathTiles(_).enemyVulnerabilityGround >= With.grids.enemyVulnerabilityGround.margin)).getOrElse(LightYear())
      stepTilesEvade  = 1 + groupWidthTiles + vanguardCentroid.tile.enemyRangeGround
      stepTiles       = Math.max(stepTilesPace, stepTilesCross)
      if (style == FormationStyleDisengage) {
        stepTiles = Math.max(stepTiles, stepTilesEvade) // Make sure we go far enough to evade
      } else if (goalTowardsTarget) {
        stepTiles = Math.min(stepTiles, Math.max(1, stepTilesEngage)) // Don't try to move past the enemy
      }
      def scoreApex(i: Int, tile: Tile): Double = {
        var output = stepTiles - i
        if (output < 0) output *= 1000
        output = Math.abs(output)
        if (tile.zone.edges.exists(e => e.radiusPixels < groupWidthPixels / 4 && e.contains(tile.center))) output *= 100
        output
      }
      // Tiered median anchor (owner order 2026-12-29, successor to
      // the 2026-12-21 twenty-tile mean): the five nearest enemy
      // warriors inside the first tier (8, then 12, then 15 tiles)
      // that contains any of them, median-positioned - one enemy
      // hull parked at an odd bearing no longer drags the apex
      // (and with it the whole arc) sideways, which measured as a
      // ~90-degree spawn formation on 15Drag_v_16Drag. The apex
      // bearing runs enemy-median -> OUR median (component-wise
      // pack median, not the mean centroid): robust to the same
      // outlier skew on our side, and built at the current gap
      // (minus one tile) so the arc dresses where the pack is.
      val enemyAnchor = FormationStandard.tieredAnchorPixel(group.centroidGround,
        With.units.enemy.view.filter(e => e.likelyStillThere && e.unitClass.isWarrior).map(_.pixel).toSeq)
      val apexI = Maff.minBy(goalPathTiles.indices)(i => scoreApex(i, goalPathTiles(i)))
      apex      = enemyAnchor match {
        case Some(anchorPx) if style != FormationStyleDisengage =>
          // Our median only inside the anchored branch (review fix:
          // frame-0 groups can be empty - eager medianPixel crashed
          // parameterize before the squad existed).
          val livingPixels = keyUnits.view.filter(_.alive).map(_.pixel).toSeq
          val ourMedian = FormationStandard.medianPixel(livingPixels, group.centroidGround)
          // Dress radius (owner order 2027-01-02): slots lay
          // where the army stands - the 67th-percentile hull
          // distance from our median - not off the enemy gap
          // (gap-32 planted the front row ~1 tile ahead of the
          // apex, inside a closing foe's reach before hulls
          // dressed; 15Drag dress-check FAIL diagnosis).
          val dressRadiusPx = FormationStandard.slotDressRadiusPx(
            livingPixels.map(p => ourMedian.pixelDistance(p)))
          FormationStandard.apexPointAtRadius(anchorPx, ourMedian, dressRadiusPx).walkablePixel
        case _ => apexI.map(goalPathTiles(_).center).getOrElse(goal)
      }
      // Apex velocity cap (owner order 2027-01-02): the computed
      // apex is a TARGET the stored apex point walks toward at at
      // most 0.05 tiles/frame (1.6px/f), in any direction - no
      // 20-tile teleports between samples when the mirror walk,
      // the goal or an enemy hull shuffles (slot arc rebuilt a
      // screen away, hulls storming stations that never stand).
      // Supersedes the gated slot-advance cap (2026-12-29 wk):
      // that one creeped forward-only under ASU<=130 + eval<7 +
      // squad>=10 and never armed on 15v16 (ASU ~390) or 8v8
      // (squad 8) - the jumps it was built to stop went uncapped.
      // First computation per group stands uncapped (no previous
      // point to walk from); rememberApex runs on the CAPPED
      // point so the next vintage measures from the walked
      // position, and the opening freeze below still snapshots
      // its first pair for baseless duels.
      if (style != FormationStyleDisengage) {
        // Frozen apex (owner order 2027-01-02): the apex does
        // not move at all once computed - every moving variant
        // (velocity caps, march apex) still let the carpet
        // gallop on 15Drag (station jumps p90 19-36px/f, dress
        // flips run to run). One standing carpet: hulls dress
        // on it at full speed, the foe closes onto it.
        apex = FormationStandard.frozenApexFor(group, apex, With.frame)
      }
      // Disengage never remembers (review fix 2027-01-02): the
      // March/Disengage pair shares one group cache, and form()
      // builds March first, Disengage second - a remembered
      // Disengage apex poisoned next frame's March frozen read
      // (homeward goal-path point instead of March's own first
      // computation), so the frozen carpet only stood at home.
      if (style != FormationStyleDisengage) FormationStandard.rememberApex(group, apex)
      face      = enemyAnchor.orElse(targetNear.map(_.pixel)).getOrElse(?(
        style == FormationStyleDisengage,
        vanguardCentroid,
        apexI
          .map(_ + 1 + Maff.div32(group.meanAttackerRange.toInt))
          .flatMap(goalPathTiles.drop(_).lastOption).map(_.center)
          .getOrElse(?(style == FormationStyleDisengage, vanguardCentroid, goal))))
    }

    // Opening freeze (baseless duels, owner order 2027-01-01):
    // live apex/face recompute per frame - stations slide with
    // both anchors and hulls chase the carpet through first
    // contact without dressing (15Drag dress-check FAIL: 85px
    // median at f200, 0% inside 16px). The first computed pair
    // stands for the opening window: stations hold still,
    // hulls converge at full speed, the closing enemy owns
    // contact. Ladder untouched (a held base disarms it).
    if (style == FormationStyleEngage && With.geography.ourBases.isEmpty) {
      FormationStandard.openingFreezeFor(group, With.frame, keyUnits.count(_.alive)) match {
        case Some((frozenApex, frozenFace)) =>
          apex = frozenApex
          face = frozenFace
        case None =>
          FormationStandard.rememberOpeningFreeze(group, With.frame, apex, face)
      }
    }
  }

  private def slotsByClass(): Map[UnitClass, Seq[Pixel]] = {
    parameterize()
    With.grids.formationSlots.reset()
    With.geography.ourBases.foreach(_.resourcePathTiles.foreach(With.grids.formationSlots.block))
    With.groundskeeper.reserved.foreach(With.grids.formationSlots.block)
    With.coordinator.pushes.all.view.filter(_.priority >= TrafficPriorities.Shove).foreach(_.tiles.foreach(With.grids.formationSlots.block))
    if (style == FormationStyleGuard && groundUnits.exists(Protoss.Reaver)) {
      Shapes.Ray(face, vanguardCentroid).map(_.tile).foreach(With.grids.formationSlots.block) // Clear path for Scarabs
    }
    // Arc class order (owner order 2027-01-01): guard arcs
    // place longest-range classes first (front rows at the
    // choke mouth - dragoons hold the line, zealots behind);
    // engage/march keeps the ancestor ascending order (melee
    // front crescent). Stable sort: range ties keep group order.
    val classCount = groundUnits
      .groupBy(_.unitClass.baseClass)
      .map(g => (ClassSlots(g._1, g._2.size, g._2.head.formationRangePixels * Maff.inv32)))
      .toVector
      .sortBy(cs => if (style == FormationStyleGuard) -cs.formationRangePixels else cs.formationRangePixels)

    val classSlotsOverlook: Map[UnitClass, Seq[Pixel]] = Map.empty /*
      if      (style == FormationStyleGuard)  overlookSlots(classCount, requireTarget = false)
      else if (style == FormationStyleEngage) overlookSlots(classCount, requireTarget = true)
      else                                    Map.empty */
    val mineralPixels         = With.geography.ourBases.flatMap(_.minerals).map(_.pixel).toSeq
    var classSlotsArc         = arcSlots(face, classCount, 32 + apex.pixelDistance(face), mineralPixels)
    lazy val arcSlotsDesired  = 0.8 * classCount.view.map(_.slots).sum
    lazy val arcSlotsProduced = classSlotsArc.view.map(_._2.length).sum
    if (style == FormationStyleGuard && face.tile.enemiesAttackingGround.nonEmpty && arcSlotsProduced < arcSlotsDesired) {
      // We have failed to produce an acceptable guard formatio , likely because the choke has been breached.
      // Let's back up one choke and try again
      val alternateFaces = goalPathTiles.takeWhile(_.zone != face.zone).lastOption
      alternateFaces.map(_.center).filter(p => guardGeometry.forall(_.facesOutward(p))).foreach(alternateFace => {
        val alternateClassSlotsArc    = arcSlots(alternateFace, classCount, 32 + apex.pixelDistance(alternateFace), mineralPixels)
        val alternateArcSlotsProduced = alternateClassSlotsArc.view.map(_._2.length).sum
        if (alternateArcSlotsProduced > arcSlotsProduced) {
          With.logger.debug(f"Substituting Guard arc from $face to $alternateFace because that results in $alternateArcSlotsProduced/$arcSlotsDesired > $arcSlotsDesired/$arcSlotsDesired slots")
          face = alternateFace
          classSlotsArc = alternateClassSlotsArc
        }
      })
    }
    val groundExemplar      = Maff.exemplarOpt(classSlotsArc.values.view.flatten).getOrElse(apex)
    val classSlotsAir       = airUnits.groupBy(_.unitClass.baseClass).map(u => (u._1, u._2.map(x => groundExemplar).filter(p => guardGeometry.forall(_.covered(p)))))
    val output              = classSlotsOverlook ++ classSlotsArc ++ classSlotsAir
    output
  }

  /**
    * Positions formation slots by using overlooks from a nearby base
    */
  private def overlookSlots(classSlots: Vector[ClassSlots], requireTarget: Boolean = false): Map[UnitClass, Seq[Pixel]] = {
    val overlooks = goal.base.filter(base => argZone.forall(_.bases.contains(base))).map(_.overlooks).getOrElse(Vector.empty)
    var i = 0
    val output = classSlots
      .filter(slots => slots.unitClass.isTank && Terran.SiegeMode())
      //.filter(slots => ! slots.unitClass.isFlyer && slots.unitClass != Protoss.Reaver && slots.unitClass != Terran.Medic && slots.unitClass.effectiveRangePixels >= 128)
      .map(slots => (slots.unitClass.baseClass, (0 until slots.slots)
        .map(unused => {
          var output: Pixel = null
          while (output == null && i < overlooks.length) {
            val overlook = overlooks(i)
            lazy val rangeAppropriate = overlook._2 <= slots.formationRangePixels + 96
            lazy val enemyInRange     = overlook._1.enemyVulnerabilityGround <= With.grids.enemyVulnerabilityGround.margin
            if (enemyInRange || ( ! requireTarget && rangeAppropriate)) {
              output = overlook._1.center
            }
            i += 1
          }
          output
        }).filter(_ != null)))
      .toMap
    output.foreach(o => o._2.foreach(p => With.grids.formationSlots.tryPlace(o._1, p)))
    output
  }

  /**
    * Slot occupiability vs building footprints (owner order
    * 2026-12-27, HaoPan f21284 Settle<->Unstick loop at a base
    * edge): a candidate whose unit rect overlaps a building tile
    * (unwalkableUnits) can never be occupied - the hull wedges
    * against the wall forever, Unstick fires, the slot pull
    * drags it back. Reject at generation like tryPlace does for
    * slot-slot overlap.
    */
  private def slotBlockedByBuilding(p: Pixel, unitClass: UnitClass): Boolean =
    FormationStandard.rectBlocked(
      p.x - unitClass.dimensionLeft, p.x + unitClass.dimensionRightExclusive,
      p.y - unitClass.dimensionUp, p.y + unitClass.dimensionDownExclusive,
      (tx, ty) => tx >= 0 && ty >= 0 && tx < With.mapTileWidth && ty < With.mapTileHeight &&
        With.grids.unwalkableUnits.isSetUnchecked(tx + With.mapTileWidth * ty))

  /**
    * Positions formation slots by tracing an arc around the goal, centered at the apex.
    */
  private def arcSlots(toFace: Pixel, classSlots: Vector[ClassSlots], radiusInitial: Double, mineralPixels: Seq[Pixel] = Seq.empty): Map[UnitClass, Seq[Pixel]] = {
    // Deterministic candidate grid (owner order 2027-01-02):
    // candidates come from the fixed grid off the (frozen)
    // anchors; the per-frame occupancy grid only FILTERS them
    // (a flipped candidate removes exactly its own slot) -
    // the old first-fit walk re-dealt every slot pixel per
    // rebuild when one candidate flipped, teleporting stations
    // hull-to-hull at p90 22px/f even with a standing apex.
    val candidates = FormationStandard.arcCandidateGrid(toFace, apex, radiusInitial)
    var placedByClass = Map.empty[UnitClass, scala.collection.mutable.ArrayBuffer[Pixel]]
    def tryTake(unitClass: UnitClass, p: Pixel): Boolean = {
      val blocked =
        p.altitude < minAltitude || p.tile.enemyRangeGround > maxThreat ||
          guardGeometry.exists(g => ! g.covered(p)) ||
          slotBlockedByBuilding(p, unitClass) ||
          mineralPixels.exists(m => p.pixelDistance(m) < FormationStandard.retreatMineralKeepOutTiles * 32.0) ||
          ! p.walkable ||
          ! With.grids.formationSlots.tryPlace(unitClass, p)
      if (blocked) false
      else {
        val all = placedByClass.getOrElse(unitClass, scala.collection.mutable.ArrayBuffer.empty[Pixel])
        all += p
        placedByClass += unitClass -> all
        true
      }
    }
    var cursor = 0
    classSlots.foreach { cs =>
      val unitClass = cs.unitClass.baseClass
      var taken = 0
      while (taken < cs.slots && cursor < candidates.size) {
        val (p, _, _) = candidates(cursor)
        cursor += 1
        if (tryTake(unitClass, p)) taken += 1
      }
    }
    placedByClass.map { case (cls, pixels) => cls -> pixels.toSeq }
  }

  override def renderMap(): Unit = {
    super.renderMap()
    goalPath.renderMap(Colors.brighten(style.color), customOffset = Point(-3, -3))
    targetPath.renderMap(Colors.darken(style.color), customOffset = Point(3, 3))
    DrawMap.polygon(Maff.convexHull(keyUnits.flatMap(_.cornersInclusive).toSeq), Colors.DarkGray)
    Seq(("Goal", goal), ("Target", threatOrigin), ("Face", face), ("Apex", apex), ("Centroid", vanguardCentroid))
      .groupBy(_._2)
      .foreach(p => DrawMap.label(p._2.map(_._1).mkString(" & "), p._1, drawBackground = true, style.color))
    if (placements.nonEmpty) {
      DrawMap.label(style.name, Maff.centroid(placements.values), drawBackground = true, style.color)
    }
  }

  override def toString: String = f"$group $style from $vanguardCentroid to $goal"
}

object FormationStandard {

  /** Enemy-anchor search radius (owner order 2026-12-21): twenty
    * tiles around our centroid - wide enough that the local enemy
    * centroid exists from the first formation on close-spawn maps.
    * (Widening to 32 tiles and an apex-anchor fallback were both
    * measured 2026-12-28 and reverted: unseen spawns are excluded
    * by likelyStillThere regardless of radius, and spawn slots are
    * identity placements until the mean appears - the early angle
    * is spawn scatter, corrected at the flip by construction.) */
  // (enemyAnchorRadiusPx/meanWithin deleted 2026-12-29, review fix: superseded by the tiered median anchor below.)

  /** Component-wise median pixel (pure pixels for the suite):
    * robust center - one outlier hull cannot drag it. Even counts
    * take the upper median. Callers guarantee non-empty. */
  def medianPixel(pixels: Seq[Pixel], fallback: Pixel): Pixel = {
    if (pixels.isEmpty) fallback
    else {
      val xs = pixels.map(_.x).sorted
      val ys = pixels.map(_.y).sorted
      Pixel(xs(xs.size / 2), ys(ys.size / 2))
    }
  }

  /** Anchor tiers, in tiles (owner order 2026-12-29): the anchor
    * is drawn from the first tier containing any enemy. */
  val anchorTierTiles: Seq[Double] = Seq(8.0, 12.0, 15.0)

  /** Enemy anchor candidates taken into the median, per tier. */
  val anchorNearestCount: Int = 5

  /** Tiered median enemy anchor (pure pixels for the suite, owner
    * order 2026-12-29): the five nearest enemies to the origin,
    * median-positioned within the first tier containing any of
    * them. None when nobody is inside fifteen tiles. */
  /** Slot-advance cap lines (owner order 2026-12-29): squad-size
    * floor and the creep rate in tiles per 24 frames. The
    * tempo gate itself is ArmyStrength.slowApproachApplies
    * (ASU <= 130 and medoid eval below the crush line) - one
    * home for the slow-approach verdict, shared with Combat's
    * per-hull routing. */
  val slotAdvanceMinSquadSize: Int = 10
  val slotAdvanceCapTilesPer24: Double = 0.25

  /** Slot-advance cap kernel (pure flags for the suite): a real
    * pack (floor above) whose army is not clearly ahead closes
    * at slot-creep pace instead of march pace. */
  def slotAdvanceCappedApplies(armyStrengthUnits: Double, medoidCombatEval: Double, squadSize: Int): Boolean =
    ArmyStrength.slowApproachApplies(armyStrengthUnits, medoidCombatEval) && squadSize >= slotAdvanceMinSquadSize

  /** Opening-freeze window, in frames from game start (owner
    * order 2027-01-01): baseless duel packs freeze their first
    * computed (apex, face) anchors inside this window. */
  val openingFreezeFrames: Int = 240

  /** Minimum living squad for the opening freeze (pure kernel
    * for the suite): duels at 8v8 scale and up dress in place;
    * tiny packs keep live anchors. */
  val openingFreezeMinSquad: Int = 8

  /** Opening-freeze kernel (pure numbers for the suite): a
    * cached anchor pair stands while the game is inside the
    * opening window and the squad still fields the minimum. */
  def openingFreezeApplies(frame: Int, cachedFrame: Int, aliveSquad: Int): Boolean =
    cachedFrame >= 0 && frame < openingFreezeFrames && aliveSquad >= openingFreezeMinSquad

  // First (apex, face) per group (identity-keyed, frame-stamped,
  // cleared on frame-clock restart like the apex cache above).
  private var openingFreezeGlobalFrame: Int = Int.MinValue
  private val openingFreezeByGroup = new java.util.IdentityHashMap[FriendlyUnitGroup, (Int, Pixel, Pixel)]()

  def openingFreezeFor(group: FriendlyUnitGroup, frame: Int, aliveSquad: Int): Option[(Pixel, Pixel)] = {
    if (frame < openingFreezeGlobalFrame) openingFreezeByGroup.clear()
    openingFreezeGlobalFrame = frame
    Option(openingFreezeByGroup.get(group)).filter { case (cachedFrame, _, _) =>
      openingFreezeApplies(frame, cachedFrame, aliveSquad)
    }.map { case (_, frozenApex, frozenFace) => (frozenApex, frozenFace) }
  }

  def rememberOpeningFreeze(group: FriendlyUnitGroup, frame: Int, apex: Pixel, face: Pixel): Unit = {
    if (frame < openingFreezeGlobalFrame) openingFreezeByGroup.clear()
    openingFreezeGlobalFrame = frame
    openingFreezeByGroup.put(group, (frame, apex, face))
  }

  /** Slot dress radius percentile (owner order 2027-01-02):
    * the arc radius is the distance that two thirds of the
    * pack already stands inside - slots lay where the army
    * stands, not off the enemy anchor. */
  val slotDressPercentile: Double = 0.67

  /** Minimum slot dress radius, in pixels (owner order
    * 2027-01-02): a tight pack still dresses at least three
    * tiles out from its median. */
  val slotDressMinRadiusPx: Double = 96.0

  /** Slot dress radius kernel (pure numbers for the suite):
    * 67th-percentile hull distance from the pack median,
    * floored. Empty input reads as the floor. */
  def slotDressRadiusPx(distancesPx: Seq[Double]): Double = {
    if (distancesPx.isEmpty) slotDressMinRadiusPx
    else {
      val sorted = distancesPx.sorted
      val idx = math.min(sorted.size - 1, (slotDressPercentile * sorted.size).toInt)
      math.max(sorted(idx), slotDressMinRadiusPx)
    }
  }

  /** Apex advance budget (pure pixels for the suite): the
    * computed apex may move at most capTilesPer24 tiles per
    * 24 elapsed frames from the previous apex; inside budget
    * it stands. */
  /** Apex velocity budget (owner order 2027-01-02): the
    * computed apex may move at most this many tiles per frame
    * toward the computed position - the apex is a moving point,
    * never a teleport (15Drag temp-log diagnosis: ~20-tile jumps
    * between samples rebuilt the whole slot arc a screen away,
    * hulls chasing stations through contact). 0.05 t/f = 1.6px/f
    * ~= 1.2 tiles per second - the slot carpet follows at a
    * walking pace the pack can actually dress against. */
  val apexVelocityCapTilesPerFrame: Double = 0.05

  /** Apex velocity-capped step (pure pixels for the suite):
    * move from previous toward computed by at most the velocity
    * budget over elapsedFrames; inside budget stands on the
    * computed point; nonpositive elapsed budgets no movement. */
  def apexCappedStep(previous: Pixel, computed: Pixel, elapsedFrames: Int): Pixel = {
    val budgetPx = apexVelocityCapTilesPerFrame * 32.0 * math.max(0, elapsedFrames)
    if (previous.pixelDistance(computed) <= budgetPx) computed
    else previous.project(computed, budgetPx)
  }

  def cappedApexAdvance(previous: Pixel, computed: Pixel, elapsedFrames: Int, capTilesPer24: Double): Pixel = {
    val maxPx = capTilesPer24 * 32.0 * math.max(0, elapsedFrames) / 24.0
    if (previous.pixelDistance(computed) <= maxPx) computed
    else previous.project(computed, maxPx)
  }

  // Last apex per group (identity-keyed, frame-stamped): the
  // cap's previous-apex vintage. Cleared when frames restart
  // (new game in a reused JVM) - invalidation names the frame
  // clock, the source of rebuild cadence. IdentityHashMap keys
  // on object identity (no identityHashCode collision risk).
  private var lastApexGlobalFrame: Int = Int.MinValue
  private val lastApexByGroup = new java.util.IdentityHashMap[FriendlyUnitGroup, (Int, Pixel)]()

  def rememberApex(group: FriendlyUnitGroup, apex: Pixel): Unit = {
    if (With.frame < lastApexGlobalFrame) lastApexByGroup.clear()
    lastApexGlobalFrame = With.frame
    lastApexByGroup.put(group, (With.frame, apex))
  }

  /** Velocity-capped apex read (owner order 2027-01-02):
    * walk the stored apex point toward the computed target by
    * the per-frame budget since the last computation; no stored
    * point yet (first computation, or frame-clock restart)
    * stands on the computed target uncapped. */
  /** Frozen-apex kernel (pure pixels for the suite, owner
    * order 2027-01-02): with a stored point the apex NEVER
    * moves - the computed target is discarded unread. Not a
    * cap: zero velocity, by measurement request. */
  def frozenApexStep(previous: Option[Pixel], computed: Pixel): Pixel =
    previous.getOrElse(computed)

  def apexVelocityFor(group: FriendlyUnitGroup, computed: Pixel, frame: Int): Pixel = {
    if (frame < lastApexGlobalFrame) lastApexByGroup.clear()
    Option(lastApexByGroup.get(group)) match {
      case Some((lastFrame, previous)) => apexCappedStep(previous, computed, frame - lastFrame)
      case None => computed
    }
  }

  /** Frozen-apex read (owner order 2027-01-02): the stored
    * apex point wins over every fresh computation; the first
    * computation per group (or after a frame-clock restart,
    * which clears the cache) stands and is remembered. */
  def frozenApexFor(group: FriendlyUnitGroup, computed: Pixel, frame: Int): Pixel = {
    if (frame < lastApexGlobalFrame) lastApexByGroup.clear()
    Option(lastApexByGroup.get(group)).map(_._2) match {
      case Some(previous) => frozenApexStep(Some(previous), computed)
      case None => computed
    }
  }

  def cappedApexFor(group: FriendlyUnitGroup, computed: Pixel, frame: Int): Pixel = {
    if (frame < lastApexGlobalFrame) lastApexByGroup.clear()
    Option(lastApexByGroup.get(group)) match {
      case Some((lastFrame, previous)) => cappedApexAdvance(previous, computed, frame - lastFrame, slotAdvanceCapTilesPer24)
      case None => computed
    }
  }

  def tieredAnchorPixel(origin: Pixel, enemyPixels: Seq[Pixel]): Option[Pixel] = {
    val nearest = enemyPixels.sortBy(_.pixelDistanceSquared(origin)).take(anchorNearestCount)
    anchorTierTiles.view.flatMap(tier => {
      val within = nearest.filter(p => p.pixelDistance(origin) <= tier * 32.0)
      if (within.nonEmpty) Some(medianPixel(within, origin)) else None
    }).headOption
  }

  /**
   * Apex point at an exact radius from the enemy anchor (pure pixels
   * for the suite): the point on the anchor->pack bearing at
   * `radiusPx` from the anchor.
   */
  def apexPointAtRadius(anchor: Pixel, from: Pixel, radiusPx: Double): Pixel =
    anchor.radiateRadians(anchor.radiansTo(from), radiusPx)

  /** Arc candidate grid dimensions (owner order 2027-01-02):
    * fixed angular steps across the +-90 degree fan and fixed
    * radius rows out from the initial radius. */
  val arcGridAngleSteps: Int = 24
  val arcGridRadiusRows: Int = 6

  /** Arc candidate grid kernel (pure pixels for the suite):
    * deterministic (row, angle, radius) candidates radiating
    * from face around the apex bearing - identical anchors
    * always produce the identical list, so occupancy filtering
    * can only remove slots, never re-deal the geometry. */
  def arcCandidateGrid(face: Pixel, apex: Pixel, radiusInitialPx: Double): Seq[(Pixel, Double, Double)] = {
    val center = face.radiansToSlow(apex)
    val halfFan = math.Pi / 2.0
    (0 until arcGridRadiusRows).flatMap { row =>
      val radius = radiusInitialPx + row * 32.0
      (0 until arcGridAngleSteps).map { step =>
        val frac = if (arcGridAngleSteps <= 1) 0.0 else step.toDouble / (arcGridAngleSteps - 1)
        val angleDelta = -halfFan + 2.0 * halfFan * frac
        (face.radiateRadians(center + angleDelta, radius), radius, angleDelta)
      }
    }
  }

  /** Mineral keep-out for retreat destinations and slots, in
    * edge tiles (owner order 2027-01-01): destinations and
    * slots never land inside this of a mineral field center -
    * hulls rallied/dressed on the mineral line die there. */
  val retreatMineralKeepOutTiles: Double = 1.1

  /** Mineral clamp (pure pixels for the suite): a destination
    * inside the ring projects radially out to the ring
    * through itself; on the mineral center it projects
    * toward the reference pixel's side. */
  def retreatMineralClamp(dest: Pixel, unitPixel: Pixel, nearestMineral: Pixel): Pixel = {
    val ringPx = retreatMineralKeepOutTiles * 32.0
    if (dest.pixelDistance(nearestMineral) >= ringPx) dest
    else if (dest == nearestMineral) nearestMineral.project(unitPixel, ringPx)
    else nearestMineral.project(dest, ringPx)
  }

  /** Main-choke keep-out radius, in tiles (owner order
    * 2027-01-01, BetaStar trace f8023+: a guard zealot stood
    * at the choke center while dragoons held five tiles out):
    * defenders at the main choke never destination inside
    * this of its center. */
  val mainChokeKeepOutTiles: Double = 4.0

  /** Keep-out clamp for plain moves (pure pixels for the
    * suite): a destination INSIDE the ring projects radially
    * out to the ring on the hull's own side; destinations
    * at/past the ring - either side - pass untouched (transit
    * and scour crossings still cross). */
  def mainChokeClamp(dest: Pixel, unitPixel: Pixel, chokeCenter: Pixel): Pixel = {
    val ringPx = mainChokeKeepOutTiles * 32.0
    if (dest.pixelDistance(chokeCenter) >= ringPx) dest
    else if (unitPixel.pixelDistance(chokeCenter) > 0) chokeCenter.project(unitPixel, ringPx)
    else if (dest.pixelDistance(chokeCenter) > 0) chokeCenter.project(dest, ringPx)
    else dest
  }

  /** Keep-out line clamp for attack conversion (pure pixels
    * for the suite): a destination on the far side of the
    * center from the hull - inside the ring or beyond it -
    * pulls back to the ring point on the hull's own side (a
    * defender chasing a foe outside the disk still crosses
    * the center to reach it); own-side destinations at/past
    * the ring pass through. A hull standing at the center
    * pulls opposite the destination. */
  def mainChokeLineClamp(dest: Pixel, unitPixel: Pixel, chokeCenter: Pixel): Pixel = {
    val ringPx = mainChokeKeepOutTiles * 32.0
    val unitDist = unitPixel.pixelDistance(chokeCenter)
    val destVecX = dest.x - chokeCenter.x
    val destVecY = dest.y - chokeCenter.y
    val unitVecX = unitPixel.x - chokeCenter.x
    val unitVecY = unitPixel.y - chokeCenter.y
    val ownSidePastRing = dest.pixelDistance(chokeCenter) >= ringPx && unitDist > 0 &&
      destVecX * unitVecX + destVecY * unitVecY > 0
    if (ownSidePastRing) dest
    else if (unitDist > 0) chokeCenter.project(unitPixel, ringPx)
    else if (dest.pixelDistance(chokeCenter) > 0) chokeCenter.project(dest, -ringPx)
    else dest
  }

  /** Rect-vs-blocked-tiles (pure numbers for the suite): whether
    * the half-open pixel rect [x0,x1)x[y0,y1) overlaps any tile
    * the predicate marks blocked. Floor division (negative coords
    * round down into their true tile), exclusive far edges (a
    * rect ending exactly on a boundary does not touch the next
    * tile), early exit on first hit. */
  def rectBlocked(x0: Int, x1: Int, y0: Int, y1: Int, blockedTile: (Int, Int) => Boolean): Boolean = {
    var blocked = false
    var ty = Math.floorDiv(y0, 32)
    while (ty * 32 < y1 && ! blocked) {
      var tx = Math.floorDiv(x0, 32)
      while (tx * 32 < x1 && ! blocked) {
        if (blockedTile(tx, ty)) blocked = true
        tx += 1
      }
      ty += 1
    }
    blocked
  }
}

