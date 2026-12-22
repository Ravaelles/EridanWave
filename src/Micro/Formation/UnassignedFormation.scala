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
    // the read-time mate glue (FriendlyUnitInfo.stationEngage)
    // still anchors such hulls. Previous assignments loyalty:
    // squad's current engage formation placements, read before
    // SquadAutomation replaces the formations list.
    val previous = group match {
      case squad: Tactic.Squads.Squad => squad.formationEngage.map(_.placements).getOrElse(Map.empty)
      case _ => Map.empty[FriendlyUnitInfo, Pixel]
    }
    UnassignedFormation.assign(
      classUnits.map(_.pixel),
      slots.getOrElse(unitClass, Seq.empty).toSeq,
      classUnits.map(u => previous.get(u)))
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

  /** Loyalty radius: a candidate slot within this distance of a
    * unit's previous slot counts as the same slot for assignment
    * (cost zero), so rebuild churn cannot swap assignments when
    * the geometry itself barely moved. */
  val loyaltyRadiusPx: Int = 32

  def assign(unitPixels: Seq[Pixel], slotPixels: Seq[Pixel], previousSlots: Seq[Option[Pixel]] = Seq.empty): Map[Int, Pixel] = {
    if (unitPixels.isEmpty || slotPixels.isEmpty) return Map.empty

    val centroid = unitPixels.foldLeft(Pixel(0, 0))(_ + _) / unitPixels.size
    val orderedSlots = slotPixels.sortBy(p => -p.pixelDistanceSquared(centroid))
    val remaining = scala.collection.mutable.ArrayBuffer(unitPixels.indices: _*)
    val assigned = scala.collection.mutable.Map.empty[Int, Pixel]
    def cost(i: Int, slot: Pixel): Int = {
      val prev = if (i < previousSlots.length) previousSlots(i) else None
      if (prev.exists(p => p.pixelDistanceSquared(slot) <= loyaltyRadiusPx * loyaltyRadiusPx)) 0
      else unitPixels(i).pixelDistanceSquared(slot)
    }
    orderedSlots.foreach { slot =>
      if (remaining.nonEmpty) {
        val pick = remaining.minBy(i => cost(i, slot))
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
