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
  val primaryAttackerPixels: Seq[Pixel]           = group.consensusPrimaryFoes.attackers.map(_.pixel)
  val threatOrigin        : Pixel                 = FormationStandard.threatCentroid(group.centroidKey, primaryAttackerPixels)
    .getOrElse(Maff.minBy(primaryAttackerPixels)(_.pixelDistanceSquared(group.centroidKey)).getOrElse(With.scouting.enemyMuscleOrigin.center))
  val vanguardOrigin      : Pixel                 = if (style == FormationStyleEngage || style == FormationStyleDisengage) threatOrigin else goal
  // Def, not val: only the legacy empty-group fallback reads it.
  private def vanguardUnits: Seq[FriendlyUnitInfo] = Maff.takePercentile(0.5, keyUnits)(Ordering.by(_.pixelDistanceTravelling(vanguardOrigin)))

  /**
   * Original PurpleWave anchoring - NO LONGER USED to build formations
   * (owner order 2026-12-21): the front-half weighted exemplar. It
   * rooted the goal path, apex and slot arc at the leading edge, so
   * the formation was always built already inside enemy reach while
   * the rear was still walking - no time to dress before contact.
   * Kept as the documented reference (and empty-group fallback);
   * the anchor below replaces it.
   */
  private def legacyPurpleWaveVanguardCentroid: Pixel =
    Maff.weightedExemplar(vanguardUnits.view.map(u => (u.pixel, u.subjectiveValue))).walkablePixel

  /**
   * Formation anchor (owner order 2026-12-21): the medoid of the WHOLE
   * group - the actual unit nearest the pack's median position.
   * Robust where a mean is not (one straggler or one hero drags a
   * mean; a medoid sits in the body of the pack), and it puts the
   * formation where the pack already is instead of ahead of it, so
   * the line dresses at its own depth and walks down formed.
   */
  // Warriors only for the anchor: medoid over ALL ground units sits
  // on a worker at a mineral line in ladder games (the majority
  // members), skewing the formation bearing sideways toward home.
  private def warriorUnits: Seq[FriendlyUnitInfo] = keyUnits.filter(_.unitClass.isWarrior).toSeq

  val anchorCentroid      : Pixel                 =
    (if (warriorUnits.nonEmpty) FormationStandard.medoid(warriorUnits.map(_.pixel)) else None)
      .orElse(FormationStandard.medoid(keyUnits.map(_.pixel)))
      .map(_.walkablePixel).getOrElse(legacyPurpleWaveVanguardCentroid)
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
  val zone                : Zone                  = argZone.getOrElse(anchorCentroid.zone)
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
  val unassigned  : UnassignedFormation           = UnassignedFormation(style, slots, group)
  val placements  : Map[FriendlyUnitInfo, Pixel]  = unassigned.outwardFromCentroid
  if (With.configuration.auditFormationPaths) {
    Debugging.FormationPathAudit.logPlacements(group, style.name, anchorCentroid, apex, face, placements.size, group.groupFriendlyUnits.size)
  }

  private def findGoalRoute: FormationFlanking.Route = {
    val zonePathStart   = anchorCentroid.zone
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
      Debugging.FormationPathAudit.log(group, anchorCentroid, goal, threatOrigin, zonePathToGoal, route)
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
      zp.steps.view.map(beyondEdge).find(_.groundPixels(anchorCentroid) > waypointDistance).map(_.tile).foreach(waypoint = _)
    }

    new PathfindProfile(
      anchorCentroid.walkableTile,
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
      anchorCentroid.walkableTile,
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
      stepTilesEvade  = 1 + groupWidthTiles + anchorCentroid.tile.enemyRangeGround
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
      val faceCandidate = FormationStandard.threatCentroid(group.centroidGround, targetsNear.map(_.pixel))
        .orElse(targetNear.map(_.pixel))
      // Siege standoff is local: only sieged tanks near this pack move
      // its radius - a siege line across the map must not re-root here.
      val terranSieged = With.enemies.exists(_.isTerran) && With.units.enemy.exists(e =>
        e.alive && Terran.SiegeTankSieged(e) && e.pixel.pixelDistance(group.centroidGround) <= 20.0 * 32)
      // Pack anchor: medoid of the four nearest tracked enemy warriors
      // to the pack centroid (owner order 2026-12-21): a single flank
      // warrior as anchor rotated the whole arc sideways; the enemy
      // medoid is the mass the formation actually faces. Scoped to
      // formation range (the closing apex dresses from the moment the
      // nearest enemy mass stands inside it - long before targetsNear).
      val packAnchorPx = FormationStandard.enemyMedoid(group.centroidGround,
        With.units.enemy.view.filter(e => e.likelyStillThere && e.unitClass.isWarrior).map(_.pixel).toSeq)
      val packAnchorInRange = packAnchorPx.filter(p =>
        group.centroidGround.pixelDistance(p) <= CrescentLine.formationRangeTiles(terranSieged) * 32)
      // One floor for both apex deciders: ranged groups dress at their
      // kernel floor, melee groups at CrescentLine.meleeFloorTiles (10).
      val floorTiles = if (keyUnits.exists(u => ! u.unitClass.melee)) CrescentLine.rangedFloorTiles else CrescentLine.meleeFloorTiles
      val packPixels = (if (warriorUnits.nonEmpty) warriorUnits else keyUnits).map(u => (u.pixel.x.toDouble, u.pixel.y.toDouble)).toSeq
      val closingApex: Option[Pixel] =
        if (style == FormationStyleDisengage) None
        else packAnchorInRange.map { anchorPx =>
          // Closing-rank apex (owner order 2026-12-21): the arc dresses
          // at the pack's CURRENT average gap to the enemy anchor
          // (minus the closing margin), floored at ten tiles from that
          // anchor - never closer - so the line has time to dress
          // before contact instead of chasing a pace-step apex into
          // the enemy's reach. Built directly at the radius, not taken
          // from the goal path: when the pack is already inside the
          // floor, the path has no tile at the radius to pick.
          val avgGap = CrescentLine.packGapToAnchor(packPixels, (anchorPx.x.toDouble, anchorPx.y.toDouble))
          val targetRadiusPx = CrescentLine.closingRadius(avgGap, CrescentLine.rankRadius(terranSieged), floorTiles = floorTiles) * 32
          FormationStandard.apexPointAtRadius(anchorPx, anchorCentroid, targetRadiusPx)
        }
      val apexI = closingApex match {
        case Some(_) => None
        case None => faceCandidate match {
          // Disengage keeps the ancestor pace/evade apex: the radius
          // branch is a dressing geometry, not an evade geometry.
          case Some(facePx) if style != FormationStyleDisengage =>
            val avgGap = CrescentLine.packGapToAnchor(packPixels, (facePx.x.toDouble, facePx.y.toDouble))
            val targetRadiusPx = CrescentLine.closingRadius(avgGap, CrescentLine.rankRadius(terranSieged), floorTiles = floorTiles) * 32
            FormationStandard.apexIndexForRadius(goalPathTiles.map(_.center.pixelDistance(facePx)), targetRadiusPx)
          case _ =>
            Maff.minBy(goalPathTiles.indices)(i => scoreApex(i, goalPathTiles(i)))
        }
      }
      apex      = closingApex.map(_.walkablePixel).orElse(apexI.map(goalPathTiles(_).center)).getOrElse(goal)
      // Face is the point the arc is built around: when the closing
      // apex exists it is measured from the anchor, so the arc center
      // is the anchor itself (radius holds by construction); otherwise
      // the threat-centroid candidate, then path fallbacks.
      face      = if (closingApex.isDefined) packAnchorInRange.get
        else faceCandidate.getOrElse(?(
          style == FormationStyleDisengage,
          anchorCentroid,
          apexI
            .map(_ + 1 + Maff.div32(group.meanAttackerRange.toInt))
            .flatMap(goalPathTiles.drop(_).lastOption).map(_.center)
            .getOrElse(?(style == FormationStyleDisengage, anchorCentroid, goal))))
    }
  }

  private def slotsByClass(): Map[UnitClass, Seq[Pixel]] = {
    parameterize()
    With.grids.formationSlots.reset()
    With.geography.ourBases.foreach(_.resourcePathTiles.foreach(With.grids.formationSlots.block))
    With.groundskeeper.reserved.foreach(With.grids.formationSlots.block)
    With.coordinator.pushes.all.view.filter(_.priority >= TrafficPriorities.Shove).foreach(_.tiles.foreach(With.grids.formationSlots.block))
    if (style == FormationStyleGuard && groundUnits.exists(Protoss.Reaver)) {
      Shapes.Ray(face, anchorCentroid).map(_.tile).foreach(With.grids.formationSlots.block) // Clear path for Scarabs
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
                  p.altitude < minAltitude || p.tile.enemyRangeGround > maxThreat || guardGeometry.exists(g => ! g.covered(p)) || ! With.grids.formationSlots.tryPlace(unitClass, p)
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
    Seq(("Goal", goal), ("Target", threatOrigin), ("Face", face), ("Apex", apex), ("Centroid", anchorCentroid))
      .groupBy(_._2)
      .foreach(p => DrawMap.label(p._2.map(_._1).mkString(" & "), p._1, drawBackground = true, style.color))
    if (placements.nonEmpty) {
      DrawMap.label(style.name, Maff.centroid(placements.values), drawBackground = true, style.color)
    }
  }

  override def toString: String = f"$group $style from $anchorCentroid to $goal"
}

object FormationStandard {

  /** Threat-centroid radius, in tiles (owner order 2026-12-21, from the
    * 16Drag_v_16Drag skew observation): attackers this far past our
    * centroid still count toward where the enemy mass is. 8 tiles -
    * wide enough to average a front line, narrow enough to exclude
    * the back line and unrelated fights. */
  val threatCentroidRadiusTiles: Double = 8.0

  /**
   * Where the enemy mass is, relative to our centroid (pure pixels for
   * the suite): the mean of enemy pixels within the radius. Replaces
   * the single-nearest-enemy anchor, which let one skewed enemy
   * rotate the whole arc and flipped identity frame-to-frame - the
   * mean is stable and outlier-diluted. None when nobody is inside
   * the radius, or the mean degenerates onto our own centroid
   * (surrounded): callers fall back to the nearest enemy, then to
   * their previous defaults, preserving old behavior outside combat.
   */
  def threatCentroid(origin: Pixel, enemyPixels: Seq[Pixel]): Option[Pixel] = {
    val radiusPx = threatCentroidRadiusTiles * 32
    val near = enemyPixels.filter(p => p.pixelDistance(origin) <= radiusPx)
    if (near.isEmpty) None
    else {
      val mean = near.foldLeft(Pixel(0, 0))(_ + _) / near.size
      if (mean.pixelDistanceSquared(origin) < 32 * 32) None else Some(mean)
    }
  }

  /**
   * Medoid of a pack (pure pixels for the suite): the actual point
   * minimizing total distance to all others - the median unit, not a
   * computed mean. Outliers (one straggler, one hero) cannot drag it
   * the way they drag a centroid. Ties keep the first point. O(n^2)
   * distances per formation build; groups are squad-sized.
   */
  def medoid(pixels: Iterable[Pixel]): Option[Pixel] = {
    val points = pixels.toSeq
    Maff.minBy(points)(candidate => points.view.map(candidate.pixelDistance).sum)
  }

  /** Enemy anchor (owner order 2026-12-21): medoid of the four enemy
    * pixels nearest our pack centroid - the mass we actually face,
    * robust to one skewed flank warrior rotating the whole arc. */
  def enemyMedoid(centroid: Pixel, enemyPixels: Seq[Pixel]): Option[Pixel] =
    medoid(enemyPixels.sortBy(_.pixelDistance(centroid)).take(4))

  /**
   * Apex index for a target arc radius (pure pixels for the suite):
   * the path tile whose distance to the face point is closest to the
   * closing radius. None on an empty path.
   */
  def apexIndexForRadius(distancesToFacePx: Seq[Double], targetRadiusPx: Double): Option[Int] =
    Maff.minBy(distancesToFacePx.indices)(i => math.abs(distancesToFacePx(i) - targetRadiusPx))

  /**
   * Apex point at an exact radius from the enemy anchor (pure pixels
   * for the suite): the point on the anchor->pack bearing at
   * `radiusPx` from the anchor. Built directly instead of taken from
   * the goal path, so the closing radius holds even when the whole
   * pack is already inside it (the arc cannot start closer than the
   * floor - the line falls back to its dressing distance first).
   */
  def apexPointAtRadius(anchor: Pixel, from: Pixel, radiusPx: Double): Pixel =
    anchor.radiateRadians(anchor.radiansTo(from), radiusPx)
}
