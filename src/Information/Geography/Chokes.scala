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
   * The nearest lane past our natural that is none of the base chokes
   * above and narrower than ten tiles (owner order): the pack stages
   * on its own side of the middle instead of a geometric middle that
   * belongs to nobody (TauCross picks the wrong pocket by geometry
   * alone) or a wide-open passage no line can hold. No narrow lane
   * past the natural means no middle choke at all.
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
    ours.flatMap(home => Maff.minBy(beyond)(edge => home.groundPixels(edge.pixelCenter)))
  }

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
