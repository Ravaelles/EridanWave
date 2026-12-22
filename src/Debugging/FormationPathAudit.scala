package Debugging

import Information.Geography.Pathfinding.Types.ZonePath
import Lifecycle.With
import Mathematics.Points.Pixel
import Micro.Formation.FormationFlanking
import Tactic.Squads.FriendlyUnitGroup

import scala.collection.mutable

object FormationPathAudit {
  private val lastFrame = new mutable.WeakHashMap[FriendlyUnitGroup, Int]

  def log(group: FriendlyUnitGroup, origin: Pixel, goal: Pixel, threat: Pixel, direct: Option[ZonePath], route: FormationFlanking.Route): Unit = {
    if (With.frame - lastFrame.getOrElse(group, -240) < 240) return
    lastFrame(group) = With.frame
    def describe(path: Option[ZonePath]): String = path.map(p =>
      f"${p.length.toInt}:" + p.steps.map(s => f"${s.edge.pixelCenter.x},${s.edge.pixelCenter.y},${s.edge.diameterPixels.toInt}").mkString(";")).getOrElse("none")
    With.logger.debug(s"FormationPath group=$group origin=$origin goal=$goal threat=$threat flanking=${route.flanking} direct=${describe(direct)} chosen=${describe(route.path)} units=${group.groupFriendlyUnits.map(_.id).mkString(",")}")
  }

  private val lastPlacementsFrame = new mutable.WeakHashMap[FriendlyUnitGroup, Int]

  /** Slot production per formation build (throttled like log()): how
    * many of the group's units actually received a placement - the
    * numerator that decides whether march terminus is a slot or the
    * raw vicinity point. */
  def logPlacements(group: FriendlyUnitGroup, style: String, anchor: Pixel, apex: Pixel, face: Pixel, placed: Int, total: Int): Unit = {
    // No throttle in audit mode (2026-12-21): the 240-frame throttle
    // hid the whole approach phase (frames 26-87), which is exactly
    // where the dress geometry is decided. Audit runs are opt-in.
    lastPlacementsFrame(group) = With.frame
    // Enemy-mass reference points (audit only, 2026-12-21): the mean of
    // ALL enemy warriors and of those inside twenty tiles of our
    // centroid, so face/apex deviation from the real enemy mass can be
    // measured from logs instead of eyeballed.
    val enemyPixels = With.units.enemy.view.filter(e => e.likelyStillThere && e.unitClass.isWarrior).map(_.pixel).toSeq
    def meanOf(ps: Seq[Pixel]): Pixel = if (ps.isEmpty) face else ps.foldLeft(Pixel(0, 0))(_ + _) / ps.size
    val enemyAll = meanOf(enemyPixels)
    val within20 = enemyPixels.filter(_.pixelDistance(group.centroidGround) <= 20.0 * 32)
    val enemy20  = meanOf(within20)
    With.logger.debug(s"FormationPlacements group=$group style=$style anchor=$anchor apex=$apex face=$face enemy20=$enemy20 enemy20N=${within20.size} enemyAll=$enemyAll engaged01=${group.engagedUpon01} placed=$placed/$total")
  }

  /** Per-game reset (called from CherryVis.initialize): throttle
    * state must not leak across games in one JVM. */
  def reset(): Unit = {
    lastFrame.clear()
    lastPlacementsFrame.clear()
  }
}
