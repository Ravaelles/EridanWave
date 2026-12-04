package Debugging.Visualizations.Views.Micro

import Mathematics.Maff

/**
 * Full-log focus (owner order): only two hulls earn the full readout
 * (order plus action history) - the oldest dragoon by unit id and the
 * combat unit nearest the foe. Everyone else shows its newest behavior
 * in gray. IDs in, focused ids out; the view feeds live units, so the
 * kernel stays game-free and the suite pins rows.
 */
object HudFocus {

  /** One hull's focus inputs: identity, kind, and reach to the enemy. */
  final case class Hull(id: Int, isDragoon: Boolean, isCombat: Boolean, nearestFoePx: Double)

  def pickFocus(units: Seq[Hull]): Set[Int] = {
    val oldestDragoon = Maff.minBy(units.view.filter(_.isDragoon))(_.id).map(_.id)
    val nearestFighter = Maff.minBy(units.view.filter(_.isCombat))(_.nearestFoePx).map(_.id)

    (oldestDragoon.toSeq ++ nearestFighter.toSeq).toSet
  }
}
