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

    // No build-time guarantee pass (owner order 2026-12-22
    // evening): units the arc could not seat stay unplaced HERE
    // and are flagged at read time instead (FriendlyUnitInfo
    // .slotError + nearest-mate glue in stationEngage) - a
    // duplicated foreign slot made the failure invisible.
    slots.keys.map(unitClass => assignOutwardFromCentroid(unitClass)).reduce(_ ++ _)
  }
}

object UnassignedFormation {

  /**
   * Pure slot assignment kernel (suite-pinned): greedy
   * outermost-slot-first nearest-unit assignment (the ancestor
   * algorithm). Units left over when slots run out stay
   * unassigned here; FriendlyUnitInfo flags them (slotError)
   * and glues them to their nearest mate at read time. Empty
   * slots assign nobody.
   */
  /** Nearest produced placement to a pixel (pure kernel for the
    * suite): the guarantee-anchor picker shared by the assignment
    * kernel and FriendlyUnitInfo.stationEngage fallback. */
  def nearestPlacement(pixel: Pixel, placements: Iterable[Pixel]): Option[Pixel] =
    if (placements.isEmpty) None else Some(placements.minBy(_.pixelDistanceSquared(pixel)))

  /** Station fallback chain (pure kernel for the suite): own
    * placement, else nearest mate, else nearest produced
    * placement of the engage formation, else of the disengage
    * formation. Mate glue outranks a duplicated foreign slot. */
  def stationFallback(own: Option[Pixel], mate: Option[Pixel], engagePlacements: Iterable[Pixel],
                      disengagePlacements: Iterable[Pixel], ownPixel: Pixel): Option[Pixel] =
    own.orElse(mate)
      .orElse(nearestPlacement(ownPixel, engagePlacements))
      .orElse(nearestPlacement(ownPixel, disengagePlacements))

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
    // Leftovers stay unassigned at build time (owner order
    // 2026-12-22 evening): FriendlyUnitInfo.slotError flags them
    // and stationEngage glues them to their nearest mate instead
    // of dressing onto a duplicated foreign slot.
    assigned.toMap
  }
}
