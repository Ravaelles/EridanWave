package Information.Geography

import Information.Geography.Types.Edge
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.{Pixel, Points}

/**
 * Total (non-throwing) accessors for well-known chokes, same easy approach
 * as Bases: one place, Option out, no bases-or-chokes assumptions.
 *
 * middleChoke is the odd one out on purpose: the most central lane that is
 * none of the base chokes, where the army can set up in formation and wait
 * for the enemy. That is neither a flee (disengage home) nor a fight
 * (engage the enemy) - the middle-focus stance marches here and
 * holds (BaseGuardPost past thirteen warriors), letting
 * DressLine/FormationHold govern the wait.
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
   * The most central lane that is none of the base chokes above.
   * Scored by the shortest lane between the two mains: the choke
   * whose ground legs from our base and the enemy's sum the
   * smallest stages the pack on the enemy's road instead of a
   * geometric middle that belongs to nobody (TauCross picks the
   * wrong pocket by geometry alone). Falls back to the central
   * scoring while either main is unknown.
   */
  def middleChoke: Option[Edge] = {
    val taken = Set(mainChoke, naturalChoke, enemyMainChoke, enemyNaturalChoke).flatten.map(_.pixelCenter)
    val candidates = With.geography.edges.filterNot(edge => taken.contains(edge.pixelCenter))
    val ourHeart = Bases.main.orElse(BaseLocations.main).map(_.heart)
    val enemyHeart = BaseLocations.enemyMain.map(_.heart)
    (ourHeart, enemyHeart) match {
      case (Some(ours), Some(foe)) =>
        Maff.minBy(candidates)(edge => betweenScoreOf(ours.groundPixels(edge.pixelCenter), foe.groundPixels(edge.pixelCenter)))
      case _ =>
        Maff.minBy(candidates)(middleScore)
    }
  }

  /** Through-lane score (owner order): the choke on the shortest lane
    * between the two mains wins - the ground leg from our base plus the
    * ground leg from the enemy's. Lower is better. Pure numbers so the
    * tradeoff stays testable. */
  def betweenScoreOf(ourDistPixels: Double, enemyDistPixels: Double): Double =
    ourDistPixels + enemyDistPixels

  /** Lower is more desirable. Pure numbers so the tradeoff stays testable. */
  def middleScoreOf(distancePixels: Double, radiusPixels: Double): Double =
    distancePixels - radiusPixels

  def middleScore(edge: Edge): Double =
    middleScoreOf(edge.pixelCenter.pixelDistance(Points.middle), edge.radiusPixels)
}
