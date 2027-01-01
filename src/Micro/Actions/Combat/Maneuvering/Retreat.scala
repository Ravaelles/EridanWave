package Micro.Actions.Combat.Maneuvering

import Debugging.Visualizations.Forces
import Information.Battles.Army
import Information.Geography.Chokes
import Lifecycle.With
import Mathematics.Points.Pixel
import Mathematics.{Maff, Shapes}
import Micro.Actions.Action
import Micro.Actions.Protoss.Shuttle.Shuttling
import Micro.Agency.{Commander, UnitBehavior}
import Micro.Coordination.Pathing.MicroPathing
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.?
import Utilities.Time.Minutes
import Utilities.UnitFilters.{IsTank, IsWorker}

object Retreat extends Action with UnitBehavior {

  /** Retreat rally radius around the main choke center, in tiles
    * (owner order 2026-12-23): retreats rally at the choke line
    * instead of running past it toward corners where the army
    * wedges and dies piecemeal. */
  val retreatChokeRadiusTiles: Double = 15.0

  /** Choke clamp (pure pixels for the suite): destinations inside
    * the radius stand; farther ones pull onto the ring toward
    * the destination. */
  def clampToChoke(dest: Pixel, chokeCenter: Pixel): Pixel =
    if (dest.pixelDistance(chokeCenter) <= retreatChokeRadiusTiles * 32.0) dest
    else chokeCenter.project(dest, retreatChokeRadiusTiles * 32.0)

  /** Mineral keep-out for retreat destinations, in edge
    * tiles (owner order 2027-01-01): never rally inside this
    * of a mineral field center - dragoons retreating at the
    * natural picked destinations on the mineral line and
    * died there (BetaStar trace f11346). */
  val retreatMineralKeepOutTiles: Double = 1.1

  /** Mineral clamp (pure pixels for the suite): a destination
    * inside the ring projects radially out to the ring
    * through itself; on the mineral center it projects
    * toward the hull's side. */
  def retreatMineralClamp(dest: Pixel, unitPixel: Pixel, nearestMineral: Pixel): Pixel = {
    val ringPx = retreatMineralKeepOutTiles * 32.0
    if (dest.pixelDistance(nearestMineral) >= ringPx) dest
    else if (dest == nearestMineral) nearestMineral.project(unitPixel, ringPx)
    else nearestMineral.project(dest, ringPx)
  }

  /** Retreat label (pure numbers for the suite, owner order
    * 2027-01-01): AS is display Army Strength (the board
    * vintage), CE is this hull's Combat Eval to two decimals
    * (US locale - the dot separator is load-bearing). Every
    * retreat frame names both driving values, never bare
    * Retreat. */
  def retreatLabel(armyStrength: Int, combatEval: Double): String =
    java.lang.String.format(java.util.Locale.US, "Retreat/AS:%d/CE:%.2f",
      Array[AnyRef](Integer.valueOf(armyStrength), java.lang.Double.valueOf(combatEval)): _*)

  /** Retreat act (seam): label with the live AS/CE vintage. */
  private def retreatAct(unit: FriendlyUnitInfo): Unit =
    unit.agent.act(retreatLabel(Army.strength.toInt, unit.combatEval()))

  override def allowed(unit: FriendlyUnitInfo): Boolean = unit.canMove && unit.matchups.threats.nonEmpty

  case class RetreatPlan(unit: FriendlyUnitInfo, to: Pixel, name: String) {
    def apply(unit: FriendlyUnitInfo): Boolean = {
      if (unit.ready) {
        unit.agent.toAttack = None // Affects traffic prioritization
        unit.agent.decision.set(to)
        retreatAct(unit)
        if (With.configuration.debugging) {
          unit.agent.act(f"Retreat$name")
        }
        Commander.move(unit)
      }
      unit.unready
    }
  }

  override def perform(unit: FriendlyUnitInfo): Unit = {
    getRetreat(unit)(unit)
  }

  def getRetreat(unit: FriendlyUnitInfo): RetreatPlan = {
    // Decide our goals in retreating
    def timeOriginOfThreat(threat: UnitInfo): Double = threat.framesToGetInRange(unit, unit.agent.safety)
    lazy val distanceOriginUs     = unit.pixelDistanceTravelling(unit.agent.safety)
    lazy val distanceOriginEnemy  = Maff.min(unit.matchups.threats.view.map(t => t.pixelDistanceTravelling(unit.agent.safety) - t.pixelRangeAgainst(unit))).getOrElse(2.0 * With.mapPixelWidth)
    lazy val enemyCloser          = distanceOriginUs + 160 >= distanceOriginEnemy
    lazy val timeOriginUs         = unit.framesToTravelTo(unit.agent.safety)
    lazy val timeOriginEnemy      = Maff.takePercentile(0.1, unit.matchups.threats)(Ordering.by(timeOriginOfThreat)).map(timeOriginOfThreat).headOption.getOrElse(Double.PositiveInfinity)
    lazy val enemySooner          = timeOriginUs + 96 >= timeOriginEnemy
    lazy val enemySieging         = unit.matchups.enemies.exists(_.isAny(IsTank, Zerg.Lurker)) && ! unit.base.exists(_.owner.isEnemy)
    lazy val goalSidestep         = Protoss.DarkTemplar(unit) || (enemySieging && ! enemyCloser && ! enemySooner)
    lazy val safetyIsSafe         = unit.agent.safety.tile.enemyRangeAgainst(unit) < Math.max(1, unit.tile.enemyRangeAgainst(unit))
    lazy val goalCircle           = unit.matchups.threats.forall(unit.effectiveRangePixels > _.effectiveRangePixels + 32) && unit.zone == unit.agent.defaultHome.zone
    lazy val goalReturn           = ! unit.agent.isScout && ! goalSidestep && (unit.zone == unit.agent.safety.zone && unit.pixelDistanceCenter(unit.agent.safety) >= 32 * unit.agent.safety.tile.enemyRangeAgainst(unit) && Shapes.Ray(unit.pixel, unit.agent.safety).forall(_.tile.enemyRangeAgainst(unit) <= unit.tile.enemyRangeAgainst(unit)))
    lazy val goalHome             = ! unit.agent.isScout && ! goalSidestep && (unit.zone != unit.agent.safety.zone && (enemyCloser || enemySooner))
    lazy val goalOrigin           = goalReturn || goalHome
    lazy val goalSafety           = ! unit.matchups.withinSafetyMargin
    lazy val forceVector = {
      if (unit.agent.forces.isEmpty) {
        MicroPathing.setDefaultForces(unit, goalOrigin = goalOrigin, goalSafety = goalSafety)
      }
      if (unit.base.exists(_.isOurMain) && unit.isAny(Terran.Marine, Terran.Vulture, Protoss.Dragoon) && unit.matchups.threats.forall(_.isAny(IsWorker, Protoss.Zealot, Protoss.DarkTemplar, Zerg.Zergling))) {
        unit.agent.forces(Forces.travel) *= 0.1
      }
      unit.agent.forces.sum
    }
    lazy val force = forceVector.radians

    if ( ! unit.agent.shouldFight && unit.agent.ride.exists(_.pixelDistanceEdge(unit) <= Shuttling.pickupRadiusEdge + 32) && unit.matchups.targetsInRange.isEmpty) {
      retreatAct(unit)
      Commander.rightClick(unit, unit.agent.ride.get)
      return RetreatPlan(unit, unit.agent.ride.map(_.pixel).getOrElse(unit.pixel), "Hail")
    }

    // Against melee rush: Retreat directly to heart so workers can help.
    // Baseless maps (UMS duels) have no heart and no workers: ourMetro
    // has no answer there, so the branch stays shut instead of crashing.
    if (With.frame < Minutes(6)() && With.geography.ourBases.nonEmpty && unit.isAny(Terran.Marine, Protoss.Zealot) && unit.squad.forall(_.units.size < 5) && unit.metro.contains(With.geography.ourMetro) && unit.matchups.threats.forall(_.pixelRangeAgainst(unit) < 64)) {
      val baseToRunTo = Maff.orElse(With.geography.ourBases, Seq(With.geography.ourMain)).minBy(_.heart.groundTiles(With.scouting.enemyThreatOrigin))
      return RetreatPlan(unit, baseToRunTo.heart.center, "Run")
    }

    // Enshuttled VIPs: If not primary passenger, retreat towards primary passenger
    val leadPassenger = unit.agent.ride.flatMap(_.agent.passengersPrioritized.headOption)
    if (leadPassenger.isDefined && ! leadPassenger.contains(unit)) {
      return RetreatPlan(unit, leadPassenger.get.pixel.add(forceVector.normalize(32).toPoint.asPixel.walkablePixel), "Shotgun")
    }

    lazy val waypointSimple   = MicroPathing.getWaypointInDirection(unit, force, ?(goalOrigin, Some(unit.agent.safety), None), requireSafety = goalSafety && safetyIsSafe).map((_, "Simple"))
    lazy val waypointPath     = MicroPathing.getWaypointAlongTilePath(unit, tilePath).map(_.add(unit.pixel.offsetFromTileCenter)).map((_, "Path"))
    lazy val waypointForces   = Seq(true, false).view.map(safety => MicroPathing.getWaypointInDirection(unit, force, requireSafety = safety)).find(_.nonEmpty).flatten.map((_, "Force"))
    lazy val waypointOrigin   = (unit.agent.safety, "Origin")
    lazy val tilePath         = MicroPathing.getThreatAwarePath(unit, preferHome = goalOrigin)
    val waypoint              = waypointSimple.orElse(waypointPath).orElse(waypointForces).getOrElse(waypointOrigin)
    val clamped               = Chokes.mainChoke.map(c => clampToChoke(waypoint._1, c.pixelCenter)).getOrElse(waypoint._1)
    // Mineral keep-out (owner order 2027-01-01): the rally
    // point never lands on the mineral line.
    val nearestMineralPixel   = Maff.minBy(With.units.neutral.view.filter(_.unitClass.isMineralField))(
      m => clamped.pixelDistance(m.pixel)).map(_.pixel)
    val mineralSafe           = nearestMineralPixel
      .map(mp => retreatMineralClamp(clamped, unit.pixel, mp)).getOrElse(clamped)
    RetreatPlan(unit, mineralSafe, waypoint._2)
  }
}
