package Micro.Agency

import Information.Geography.Pathfinding.Types.TilePath
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.{Pixel, Tile}
import Micro.Agency.Destinations.DestinationLevel
import Performance.Cache
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.?

trait DestinationStack {
  val unit: FriendlyUnitInfo

  val destinations: Vector[Destination] = Destinations.All.map(new Destination(unit, _))
  var path: Option[TilePath] = None

  private def at  (destinationLevel: DestinationLevel)                    : Destination = destinations(destinationLevel.level - destinations.head.level)
  private def set (destinationLevel: DestinationLevel, p: Pixel)          : Destination = at  (destinationLevel).set(p)
  private def set (destinationLevel: DestinationLevel, t: Tile)           : Destination = set (destinationLevel, t.center)
  private def set (destinationLevel: DestinationLevel, p: Option[Pixel])  : Destination = at  (destinationLevel).set(p)
  private def sett(destinationLevel: DestinationLevel, t: Option[Tile])   : Destination = set (destinationLevel, t.map(_.center))

  val home      : Destination = at(Destinations.Home).set(unit.pixel)
  val redoubt   : Destination = at(Destinations.Redoubt)
  val terminus  : Destination = at(Destinations.Terminus).set(unit.pixel)
  val perch     : Destination = at(Destinations.Perch)
  val station   : Destination = at(Destinations.Station)
  val forced    : Destination = at(Destinations.Forced)
  val decision  : Destination = at(Destinations.Decision)

  def destinationsDefined : Seq[Destination]  = destinations.view.filter(_.pixel.isDefined)
  def origin              : Destination       = destinationsDefined.reverseIterator.find(_.level < 0).getOrElse(home)
  def destinationFinal    : Destination       = Maff.minBy(destinationsDefined)(d => ?(d.level < 0, 100, 0) + d.level).getOrElse(terminus)
  def destinationNext     : Destination       = Maff.minBy(destinationsDefined)(d => ?(d.level < 0, 100, 0) - d.level).getOrElse(terminus)

  // Engage slots are LIVE placements (owner order 2026-12-22): the
  // station always reads the current formation, so the formation
  // visibly creeps with the pack the way the ancestor design moves
  // it. A frozen-slot experiment (2026-12-21/22) pinned the first
  // assignment until contact - measured mutant: the formation stood
  // still while live slots rebuilt elsewhere, then jumped wholesale
  // at release (temp-log station constant f26->f1770 on 8Drag).
  // Removed; the latch below is the only added state.
  private var engagedStreakFrames: Double = 0.0
  private var lastEngagedEvalFrame: Int = -1
  private var engagedStreakSquad: Option[AnyRef] = None

  /** Latched pack contact: the squad has been engaged upon for at
    * least formationBreakStreakFrames consecutive frames. Updated
    * in resetDestinations (once per frame per unit, frame-delta
    * weighted like Combat.restrainedFrames). The any-hull trigger
    * flickered at first formation on 8Drag (Approach f26-29, then
    * settle re-engaged at f31 through the visibility edge); the
    * latch requires sustained contact, so the break is pack-wide
    * and happens once. */
  def packEngagedLatched: Boolean = engagedStreakFrames >= DestinationStack.formationBreakStreakFrames

  private def updateEngagedStreak(): Unit = {
    val squadNow: Option[AnyRef] = unit.squad
    if (!engagedStreakSquad.contains(squadNow.orNull) && engagedStreakSquad.isDefined) {
      engagedStreakFrames = 0.0
      lastEngagedEvalFrame = -1
    }
    engagedStreakSquad = squadNow
    val (streakNext, lastNext) = DestinationStack.nextEngagedStreak(
      engagedStreakFrames, lastEngagedEvalFrame, With.frame, unit.squad.exists(_.engagedUpon))
    engagedStreakFrames = streakNext
    lastEngagedEvalFrame = lastNext
  }
  def resetDestinations(): Unit = {
    destinations.foreach(_.clear())
    path = None
    home.set(defaultHome)
    terminus.set(unit.pixel)
    unit.intent.redoubt                                 .foreach(redoubt.set)
    unit.stationDisengage                               .foreach(redoubt.set) // Formation supersedes intent; intent is used to provide a default value
    unit.intent.toNuke                                  .foreach(terminus.set)
    unit.intent.toAttack      .map(_.pixel)             .foreach(terminus.set)
    unit.intent.toGather      .map(_.pixel)             .foreach(terminus.set)
    unit.intent.toHeal        .map(_.pixel)             .foreach(terminus.set)
    unit.intent.toFinish      .map(_.pixel)             .foreach(terminus.set)
    unit.intent.toBoard       .map(_.pixel)             .foreach(terminus.set)
    unit.intent.toBuildActive .map(_.tile.topLeftPixel) .foreach(terminus.set)
    unit.intent.toScoutTiles.headOption                 .foreach(terminus.set)
    unit.intent.terminus                                .foreach(terminus.set) // Explicit intent supersedes implicit intent
    unit.intent.station                                 .foreach(station.set)
    unit.stationEngage                                  .foreach(station.set) // Formation supersedes intent; intent is used to provide a default value
    updateEngagedStreak()
  }

  def safety: Pixel = unit.agent
    .ride.filterNot(unit.transport.contains).map(_.pixel)
    .getOrElse(origin())

  def defaultHome: Pixel = _defaultHome()
  private val _defaultHome = new Cache[Pixel](() =>
    Maff.minBy(
      With.geography.ourBases.filter(base =>
        base.scoutedByEnemy
          || base.naturalOf.exists(_.scoutedByEnemy)
          || base.metro == With.geography.ourMetro))(base =>
      unit.pixelDistanceTravelling(base.heart)
        // Retreat into main
        + ?(base.naturalOf.filter(_.isOurs).exists(_.heart.altitude >= base.heart.altitude) && unit.battle.exists(_.enemy.attackCentroidGround.base.contains(base)), 32 * 40, 0))
      .map(_.heart.center)
      .getOrElse(With.geography.home.center))

  override def toString: String = destinations.filter(_.pixel.isDefined).reverseIterator.mkString("; ")
}

object DestinationStack {

  /** Consecutive engaged frames before the pack may break
    * formation (owner order 2026-12-22, measured on 8Drag): the old
    * any-hull trigger released the whole hold at first formation
    * because one front hull sat in enemy range after the mutual
    * opening charge (temp-log Approach at f26-29, then settle
    * re-engaged at f31 as contact flickered through the visibility
    * edge) - the visible "some units lunge forward" report. Twelve
    * frames (0.5s) of sustained contact is a pack-level fact
    * Combat's hold reads. A quarter-pack
    * fraction threshold was measured first and rejected: it held
    * formation under fire too long on 15Drag (batch 1W-4L vs 5W-0L
    * baseline) while helping on 8Drag. One home: Combat's hold
    * gate uses the same constant via Agent.packEngagedLatched. */
  val formationBreakStreakFrames: Double = 12.0

  /** Pure engaged-streak transition (suite-pinned): returns
    * (streak, lastEvalFrame). Contact loss resets both; sustained
    * contact accumulates frame deltas (same-frame re-evaluation
    * never double-counts). */
  def nextEngagedStreak(streak: Double, lastEvalFrame: Int, frame: Int, engagedNow: Boolean): (Double, Int) =
    if (!engagedNow) (0.0, -1)
    else if (lastEvalFrame >= 0 && frame > lastEvalFrame) (streak + (frame - lastEvalFrame).toDouble, frame)
    else (streak, frame)

}
