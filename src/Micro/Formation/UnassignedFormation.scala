package Micro.Formation

import Mathematics.Points.Pixel
import ProxyBwapi.UnitClasses.UnitClass
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.FriendlyUnitGroup
import Utilities.UnitFilters.IsTank
import Utilities.?

case class UnassignedFormation(style: FormationStyle, slots: Map[UnitClass, Iterable[Pixel]], group: FriendlyUnitGroup) {

  private def assignOutwardFromCentroid(unitClass: UnitClass): Map[FriendlyUnitInfo, Pixel] = {
    val classUnits = group.groupFriendlyOrderable.view.filter(?(unitClass.isTank, IsTank, unitClass)).toSeq

    if (classUnits.isEmpty) return Map.empty

    // A class the arc produced no slots for assigns nobody here;
    // outwardFromCentroid's leftover pass below still anchors them.
    UnassignedFormation.assign(classUnits.map(_.pixel), slots.getOrElse(unitClass, Seq.empty).toSeq)
      .map { case (i, pixel) => classUnits(i) -> pixel }
  }

  def outwardFromCentroid: Map[FriendlyUnitInfo, Pixel] = {
    if (slots.isEmpty) return Map.empty

    val assigned = slots.keys.map(unitClass => assignOutwardFromCentroid(unitClass)).reduce(_ ++ _)
    // Guarantee (owner order 2026-12-22): every orderable unit ends
    // with a placement anchor. A unit the arc could not seat (no
    // walkable slot found, or its class produced none) previously
    // got formationEngage = None and charged straight at the enemy
    // - the visible one-hull-tearing-away report. Leftover units
    // now anchor to the nearest assigned mate's slot: they travel
    // to their mate, stay within half a tile of it, and the line
    // keeps its spread instead of shedding a loner.
    val leftovers = group.groupFriendlyOrderable.filterNot(assigned.contains)
    if (assigned.isEmpty || leftovers.isEmpty) assigned
    else assigned ++ leftovers.map(u => u -> UnassignedFormation.nearestPlacement(u.pixel, assigned.values).getOrElse(u.pixel))
  }
}

object UnassignedFormation {

  /**
   * Pure slot assignment kernel (suite-pinned): greedy
   * outermost-slot-first nearest-unit assignment (the ancestor
   * algorithm), then a guarantee pass - units left over when
   * slots run out receive the produced slot nearest to them,
   * shared with its owner. Empty slots assign nobody (nothing
   * to anchor to at build time; read-time fallback still applies).
   */
  /** Nearest produced placement to a pixel (pure kernel for the
    * suite): the guarantee-anchor picker shared by the assignment
    * kernel and FriendlyUnitInfo.stationEngage fallback. */
  def nearestPlacement(pixel: Pixel, placements: Iterable[Pixel]): Option[Pixel] =
    if (placements.isEmpty) None else Some(placements.minBy(_.pixelDistanceSquared(pixel)))

  def assign(unitPixels: Seq[Pixel], slotPixels: Seq[Pixel]): Map[Int, Pixel] = {
    if (unitPixels.isEmpty || slotPixels.isEmpty) return Map.empty

    val centroid = unitPixels.foldLeft(Pixel(0, 0))(_ + _) / unitPixels.size
    val orderedSlots = slotPixels.sortBy(p => -p.pixelDistanceSquared(centroid))
    val remaining = scala.collection.mutable.ArrayBuffer(unitPixels.indices: _*)
    val assigned = scala.collection.mutable.Map.empty[Int, Pixel]
    orderedSlots.foreach { slot =>
      if (remaining.nonEmpty) {
        val pick = remaining.minBy(i => unitPixels(i).pixelDistanceSquared(slot))
        assigned(pick) = slot
        remaining -= pick
      }
    }
    remaining.foreach { i =>
      // Nearest produced slot to this unit, shared with its owner
      // if need be (owner order 2026-12-22): a duplicate anchor
      // beats no anchor - the hull dresses onto its mate's spot
      // instead of charging.
      assigned(i) = nearestPlacement(unitPixels(i), slotPixels).getOrElse(unitPixels(i))
    }
    assigned.toMap
  }
}
