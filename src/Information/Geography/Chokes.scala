package Information.Geography

import Information.Geography.Types.Edge
import Lifecycle.With
import Mathematics.Maff

/**
 * Total (non-throwing) accessors for well-known chokes, same easy approach
 * as Bases: one place, Option out, no bases-or-chokes assumptions.
 *
 * middleChoke is the odd one out on purpose: the nearest lane past our
 * natural that is none of the base chokes, narrow enough to set up in
 * formation and wait for the enemy. That is neither a flee (disengage
 * home) nor a fight (engage the enemy) - the middle-focus stance
 * marches here and holds (BaseGuardPost past thirteen warriors),
 * letting DressLine/FormationHold govern the wait.
 */
object Chokes {

  /** The choke out of our main base, if we hold one. */
  def mainChoke: Option[Edge] = Bases.main.flatMap(_.zone.exitOriginal)

  /** The choke out of our natural base, if we hold one. */
  def naturalChoke: Option[Edge] = Bases.natural.flatMap(_.zone.exitOriginal)

  /** The choke out of the enemy's inferred main, if we have a read on it. */
  def enemyMainChoke: Option[Edge] = BaseLocations.enemyMain.flatMap(_.zone.exitOriginal)

  /** The choke out of the enemy's inferred natural, if we have a read on it. */
  def enemyNaturalChoke: Option[Edge] = BaseLocations.enemyNatural.flatMap(_.zone.exitOriginal)

  /**
   * Staging lane (owner order): among the narrow non-base lanes the pick
   * minimizes our-natural -> lane -> enemy-main - the lane the pack
   * marches through, on our side of the middle. A geometric nearest
   * past our exit stages the wrong pocket whenever the enemy holds the
   * far side (TauCross), so the sum of the legs owns the pick, never
   * home distance. Wide-open passages stage no line; unknown enemy base
   * falls back to nearest home past our exit.
   */
  def middleChoke: Option[Edge] = {
    val taken = Set(mainChoke, naturalChoke, enemyMainChoke, enemyNaturalChoke).flatten.map(_.pixelCenter)
    val ours = Bases.main.orElse(BaseLocations.main).map(_.heart)
    val narrow = With.geography.edges.view
      .filterNot(edge => taken.contains(edge.pixelCenter))
      .filter(edge => narrowEnough(edge.diameterPixels))
      .toVector
    val beyond = (ours, naturalChoke) match {
      case (Some(home), Some(natural)) =>
        val naturalLeg = home.groundPixels(natural.pixelCenter)
        narrow.filter(edge => home.groundPixels(edge.pixelCenter) > naturalLeg)
      case _ => narrow
    }
    val anchor = Bases.natural.map(_.heart).orElse(ours)
    val foe = BaseLocations.enemyMain.map(_.heart)
    (anchor, foe) match {
      case (Some(a), Some(e)) =>
        Maff.minBy(narrow)(edge => towardEnemy(a.groundPixels(edge.pixelCenter), edge.pixelCenter.groundPixels(e)))
      case _ =>
        ours.flatMap(home => Maff.minBy(beyond)(edge => home.groundPixels(edge.pixelCenter)))
    }
  }

  /**
   * Staging lane toward the enemy (pure numbers for the suite): the
   * troop path our-natural-exit -> lane -> enemy-main, minimized - the
   * lane on the way out, never the nearer pocket off the route.
   */
  def towardEnemy(naturalToLaneTiles: Double, laneToFoeTiles: Double): Double =
    naturalToLaneTiles + laneToFoeTiles

  /** Staging lanes stay narrow, in tiles: a wider pocket is no choke
    * to form up in - the line would hold open ground instead. */
  val maxMiddleDiameterTiles: Double = 10.0

  /** Narrow enough to stage in (pure tiles for the suite). */
  def narrowEnough(diameterPixels: Double): Boolean =
    diameterPixels < maxMiddleDiameterTiles * 32.0

  /** Past our natural (pure tiles for the suite): the staging lane
    * lies further out than our own exit, never inside it. */
  def beyondNatural(ourDistTiles: Double, naturalDistTiles: Double): Boolean =
    ourDistTiles > naturalDistTiles
}
