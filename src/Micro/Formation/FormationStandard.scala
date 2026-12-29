package Micro.Formation

import Debugging.Visualizations.Colors
import Debugging.Visualizations.Rendering.DrawMap
import Debugging.Visualizations.Views.Micro.ShowFormations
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
  var slotAnchored        : Boolean               = false
  var minAltitude         : Int                   = -1

  private val guardGeometry: Option[GuardGeometry] = if (style == FormationStyleGuard) edge.map(e => new GuardGeometry(e.pixelCenter, e.pixelTowards(zone), e.radiusPixels, With.units.ours)) else None

  val slots       : Map[UnitClass, Seq[Pixel]]    = slotsByClass()
  val unassigned  : UnassignedFormation           = UnassignedFormation(slots, group)
  val placements  : Map[FriendlyUnitInfo, Pixel]  = FormationStandard.freezePlacements(group, unassigned.outwardFromCentroid, apex, slotAnchored, With.frame)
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
    // Slot-anchor condition (owner order 2026-12-29): evaluated
    // for EVERY style except Disengage, before the style
    // branches - spawn squads commonly sit in Guard/Disengage
    // before consensus forms, and the anchor (hence frozen
    // placements) must engage from the first rebuild, not only
    // once an Engage formation exists (4Drag temp-log: stations
    // drifted hundreds of pixels pre-consensus because the
    // Guard branch never set the flag).
    if (style != FormationStyleDisengage) {
      val livingNow = keyUnits.view.filter(_.alive)
      val medoidEvalNow = Maff.minBy(livingNow)(_.pixelDistanceCenter(group.centroidGround)).map(_.combatEval()).getOrElse(1.0)
      slotAnchored = FormationStandard.slotAnchorApplies(medoidEvalNow, livingNow.size)
    }
    if (style == FormationStyleGuard) {
      guardGeometry.foreach(geometry => {
        apex = geometry.apex(32 * expectRangeTiles)
        face = geometry.face
      })
      if (slotAnchored) {
        val nearestEnemy = Maff.minBy(With.units.enemy.view.filter(e => e.alive && e.likelyStillThere && e.unitClass.isWarrior))(_.pixelDistanceSquared(apex))
        apex = FormationStandard.anchoredApexFor(group, apex, nearestEnemy.map(_.pixel), group.centroidGround, With.frame)
      }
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
          val ourMedian = FormationStandard.medianPixel(keyUnits.view.filter(_.alive).map(_.pixel).toSeq, group.centroidGround)
          val gapPx = ourMedian.pixelDistance(anchorPx)
          FormationStandard.apexPointAtRadius(anchorPx, ourMedian, math.max(gapPx - 32.0, 96.0)).walkablePixel
        case _ => apexI.map(goalPathTiles(_).center).getOrElse(goal)
      }
      // Slot anchor (owner order 2026-12-29): while the medoid's
      // local fight reads even-or-worse and the squad is a real
      // pack, the formation ANCHORS at its first apex - slots
      // never advance toward the enemy (the face still rotates
      // to the enemy anchor every rebuild), and an enemy anchor
      // closing inside the standoff pushes the anchored apex
      // back out to the ring (constant standoff). Supersedes
      // the same-day velocity cap + dressed gate, both of which
      // still let the carpet jump forward in practice.
      // Disengage never anchors (retreat slots keep up with a
      // fleeing pack); a crushing medoid eval marches free.
      if (slotAnchored) {
        // Standoff reference is the NEAREST enemy hull, not
        // the tiered median (review fix): the median pixel
        // jumps when its five-hull composition flickers, and
        // every jump translated the whole frozen slot set by
        // hundreds of pixels. The nearest hull moves smoothly
        // with the enemy advance. Face still reads the median.
        val nearestEnemy = Maff.minBy(With.units.enemy.view.filter(e => e.alive && e.likelyStillThere && e.unitClass.isWarrior))(_.pixelDistanceSquared(apex))
        apex = FormationStandard.anchoredApexFor(group, apex, nearestEnemy.map(_.pixel), group.centroidGround, With.frame)
      }
      face      = enemyAnchor.orElse(targetNear.map(_.pixel)).getOrElse(?(
        style == FormationStyleDisengage,
        vanguardCentroid,
        apexI
          .map(_ + 1 + Maff.div32(group.meanAttackerRange.toInt))
          .flatMap(goalPathTiles.drop(_).lastOption).map(_.center)
          .getOrElse(?(style == FormationStyleDisengage, vanguardCentroid, goal))))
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
    val classCount = groundUnits
      .groupBy(_.unitClass.baseClass)
      .map(g => (ClassSlots(g._1, g._2.size, g._2.head.formationRangePixels * Maff.inv32)))
      .toVector
      .sortBy(_.formationRangePixels)

    val classSlotsOverlook: Map[UnitClass, Seq[Pixel]] = Map.empty /*
      if      (style == FormationStyleGuard)  overlookSlots(classCount, requireTarget = false)
      else if (style == FormationStyleEngage) overlookSlots(classCount, requireTarget = true)
      else                                    Map.empty */
    var classSlotsArc         = arcSlots(face, classCount, 32 + apex.pixelDistance(face))
    lazy val arcSlotsDesired  = 0.8 * classCount.view.map(_.slots).sum
    lazy val arcSlotsProduced = classSlotsArc.view.map(_._2.length).sum
    if (style == FormationStyleGuard && face.tile.enemiesAttackingGround.nonEmpty && arcSlotsProduced < arcSlotsDesired) {
      // We have failed to produce an acceptable guard formatio , likely because the choke has been breached.
      // Let's back up one choke and try again
      val alternateFaces = goalPathTiles.takeWhile(_.zone != face.zone).lastOption
      alternateFaces.map(_.center).filter(p => guardGeometry.forall(_.facesOutward(p))).foreach(alternateFace => {
        val alternateClassSlotsArc    = arcSlots(alternateFace, classCount, 32 + apex.pixelDistance(alternateFace))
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
  private def arcSlots(toFace: Pixel, classSlots: Vector[ClassSlots], radiusInitial: Double): Map[UnitClass, Seq[Pixel]] = {
    var unitClass       = Terran.Marine
    var angleIncrement  = 0d
    val angleCenter     = toFace.radiansToSlow(apex)
    val radiusIncrement = 4d
    var radius          = radiusInitial - radiusIncrement
    var rowSlot         = -1
    var slotsEvaluated  = 0
    var haltNegative    = false
    var haltPositive    = false
    var arcZone: Zone   = null
    def nextRow(): Boolean = {
      radius          += radiusIncrement
      angleIncrement  = radiusIncrement / radius
      rowSlot         = -1
      haltNegative    = false
      haltPositive    = false
      true
    }
    nextRow()

    // Why can't Scala just have break statements like a normal language
    var i = 0
    while (i < classSlots.length) {
      unitClass = classSlots(i).unitClass.baseClass
      var j = 0
      while (j < classSlots(i).slots) {
        var proceed = true
        while (proceed) {
          slotsEvaluated += 1
          if (slotsEvaluated > 10000) {
            proceed = false
          } else {
            rowSlot += 1
            val s = if (Maff.mod2(rowSlot) == 0) 1 else -1
            val m = s * Maff.div2(rowSlot)
            val angleDelta = angleIncrement * m
            proceed =
              if (angleDelta > Maff.halfPi) {
                nextRow()
              } else if (s < 0 && haltNegative) {
                true
              } else if (s > 0 && haltPositive) {
                true
              } else {
                val p = toFace.radiateRadians(angleCenter + angleDelta, radius)
                if (rowSlot == 0) { arcZone = p.zone }
                if (p.walkable) {
                  p.altitude < minAltitude || p.tile.enemyRangeGround > maxThreat || guardGeometry.exists(g => ! g.covered(p)) || slotBlockedByBuilding(p, unitClass) || ! With.grids.formationSlots.tryPlace(unitClass, p)
                } else if ( ! p.walkableTerrain && p.zone != arcZone) {
                  haltNegative ||= s < 0
                  haltPositive ||= s > 0
                  ! haltNegative || ! haltPositive || nextRow()
                } else {
                  true
                }
            }
          }
        }
        j += 1
      }
      i += 1
    }

    With.grids.formationSlots.placed.groupBy(_._1).map(p => (p._1, p._2.map(_._2)))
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
  /** Slot-anchor lines (owner order 2026-12-29): medoid
    * combatEval ceiling, squad-size floor, and the enemy
    * standoff distance in tiles. (Supersedes the same-day
    * velocity cap + dressed gate: both still let the carpet
    * jump forward in practice - the pack now anchors.) */
  val slotAnchorCapEval: Double = 1.5
  val slotAnchorMinSquadSize: Int = 3
  /** Standoff from the nearest enemy hull, in tiles: one tile
    * inside our own mean weapon reach, so hulls standing on
    * their slots can actually fire on the enemy front (a fixed
    * 13 tiles from the enemy anchor sat outside dragoon range
    * entirely - measured slot gap 250px ~= standoff - range). */
  def slotAnchorStandoffTiles(meanAttackerRangePx: Double): Double =
    math.max(1.0, meanAttackerRangePx / 32.0 - 1.0)

  /** Slot-anchor kernel (pure flags for the suite). */
  def slotAnchorApplies(medoidCombatEval: Double, squadSize: Int): Boolean =
    medoidCombatEval <= slotAnchorCapEval && squadSize >= slotAnchorMinSquadSize

  /** Anchored apex (pure pixels for the suite): the FIRST
    * computed apex anchors the group; later computed apexes
    * never move it. The one allowed motion is outward: an
    * enemy anchor closer than minDistTiles pushes the anchored
    * apex back out to the ring (constant standoff). */
  def anchoredApexAdvance(previous: Option[Pixel], computed: Pixel, enemyAnchor: Option[Pixel],
                          centroid: Pixel, minDistTiles: Double): Pixel = {
    val base = previous.getOrElse(computed)
    val minPx = minDistTiles * 32.0
    enemyAnchor match {
      case Some(anchor) if base.pixelDistance(anchor) < minPx =>
        val d = base.pixelDistance(anchor)
        if (d < 1.0) {
          val ax = (centroid.x - anchor.x).toDouble
          val ay = (centroid.y - anchor.y).toDouble
          val len = math.max(1.0, math.hypot(ax, ay))
          Pixel(anchor.x + (ax / len * minPx).round.toInt, anchor.y + (ay / len * minPx).round.toInt)
        } else anchor.project(base, minPx)
      case _ => base
    }
  }

  // Anchored apex per group (identity-keyed): cleared when
  // frames restart (new game in a reused JVM) - invalidation
  // names the frame clock.
  private var anchoredGlobalFrame: Int = Int.MinValue
  private val anchoredApexByGroup = scala.collection.mutable.HashMap.empty[Int, Pixel]

  /** Frozen-placement merge (pure pixels for the suite, owner
    * order 2026-12-29): surviving hulls keep their previous
    * placement translated rigidly by (deltaX, deltaY) - the
    * standoff pushback - whatever this rebuild computed; dead
    * hulls drop out; fresh hulls claim the nearest unused
    * computed pixel (their own when free). */
  def mergeFrozenPlacements(previous: Map[Int, Pixel], computed: Map[Int, Pixel], deltaX: Int, deltaY: Int): Map[Int, Pixel] = {
    val kept = previous.collect {
      case (id, p) if computed.contains(id) => id -> Pixel(p.x + deltaX, p.y + deltaY)
    }
    val used = scala.collection.mutable.Set(kept.values.toSeq: _*)
    computed.toSeq.sortBy(_._1).foldLeft(kept) { case (acc, (id, own)) =>
      if (acc.contains(id)) acc
      else {
        val pick =
          if (!used.contains(own)) own
          else Maff.minBy(computed.values.filterNot(used.contains))(p => (p.pixelDistanceSquared(own), p.x, p.y))
            .getOrElse(own)
        used += pick
        acc + (id -> pick)
      }
    }
  }

  // Frozen placements per group (identity-keyed): the apex the
  // set was frozen at travels with it so standoff pushback
  // translates rigidly. Cleared on frame restart / anchor release.
  private var frozenGlobalFrame: Int = Int.MinValue
  private val frozenByGroup = scala.collection.mutable.HashMap.empty[Int, (Pixel, Map[Int, Pixel])]

  def freezePlacements(group: FriendlyUnitGroup, computed: Map[FriendlyUnitInfo, Pixel],
                       apexNow: Pixel, anchored: Boolean, frame: Int): Map[FriendlyUnitInfo, Pixel] = {
    if (frame < frozenGlobalFrame) frozenByGroup.clear()
    frozenGlobalFrame = frame
    val gid = System.identityHashCode(group)
    if (! anchored) {
      frozenByGroup.remove(gid)
      return computed
    }
    val byId = computed.map { case (u, p) => u.id -> p }
    val merged = frozenByGroup.get(gid) match {
      case None =>
        frozenByGroup(gid) = (apexNow, byId)
        byId
      case Some((apexAtFreeze, frozen)) =>
        val m = mergeFrozenPlacements(frozen, byId, apexNow.x - apexAtFreeze.x, apexNow.y - apexAtFreeze.y)
        frozenByGroup(gid) = (apexNow, m)
        m
    }
    computed.map { case (u, _) => u -> merged(u.id) }
  }

  def anchoredApexFor(group: FriendlyUnitGroup, computed: Pixel, enemyAnchor: Option[Pixel], centroid: Pixel, frame: Int): Pixel = {
    if (frame < anchoredGlobalFrame) anchoredApexByGroup.clear()
    anchoredGlobalFrame = frame
    val anchored = anchoredApexAdvance(
      anchoredApexByGroup.get(System.identityHashCode(group)), computed, enemyAnchor, centroid, slotAnchorStandoffTiles(group.meanAttackerRange))
    anchoredApexByGroup(System.identityHashCode(group)) = anchored
    anchored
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

