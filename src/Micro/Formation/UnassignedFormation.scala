package Micro.Formation

import Mathematics.Points.Pixel
import ProxyBwapi.UnitClasses.UnitClass
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.FriendlyUnitGroup
import Utilities.UnitFilters.IsTank
import Utilities.?

case class UnassignedFormation(slots: Map[UnitClass, Iterable[Pixel]], group: FriendlyUnitGroup) {

  private def assignOutwardFromCentroid(unitClass: UnitClass): Map[FriendlyUnitInfo, Pixel] = {
    val classUnits = group.groupFriendlyOrderable.view.filter(?(unitClass.isTank, IsTank, unitClass)).toSeq

    if (classUnits.isEmpty) return Map.empty

    // Classes the arc produced no slots for assign nobody here;
    // their station reads None at read time (slotError flag).
    // Loyalty reads the squad's previous-tick engage snapshot
    // (Squad.prepareToRun).
    val previous = group match {
      case squad: Tactic.Squads.Squad => squad.previousEngagePlacements
      case _ => Map.empty[FriendlyUnitInfo, Pixel]
    }
    val produced = slots.getOrElse(unitClass, Seq.empty).toSeq
    // Slot-loyalty hold (owner order 2027-01-02): hulls whose
    // previous slot still exists in the produced set keep it
    // (hysteresis kernel above) - the remaining hulls/slots run
    // the normal assign, so rebuild jitter cannot teleport
    // stations hull-to-hull every frame.
    val heldIdx = classUnits.indices.filter(i =>
      UnassignedFormation.slotLoyaltyHolds(previous.get(classUnits(i)), produced, classUnits(i).pixel))
    val heldSlots = heldIdx.map(i => previous(classUnits(i))).toSet
    val freeUnits = classUnits.indices.filterNot(heldIdx.contains)
    val freeSlots = produced.filterNot(heldSlots.contains)
    val freeAssign = UnassignedFormation.assign(
      freeUnits.map(classUnits(_).pixel),
      freeSlots,
      freeUnits.map(i => previous.get(classUnits(i))),
      UnassignedFormation.tangentEnabled)
      .map { case (j, pixel) => freeUnits(j) -> pixel }
    val heldAssign = heldIdx.map(i => i -> previous(classUnits(i))).toMap
    (freeAssign ++ heldAssign).map { case (i, pixel) => classUnits(i) -> pixel }
  }

  def outwardFromCentroid: Map[FriendlyUnitInfo, Pixel] = {
    if (slots.isEmpty) return Map.empty

    // No build-time guarantee pass (owner order 2026-12-22
    // evening): units the arc could not seat stay unplaced HERE
    // and are flagged at read time instead (FriendlyUnitInfo
    // .slotError; stationEngage then reads None and travel falls
    // to the intent destination - EriWave2 semantics restored
    // 2026-12-24).
    slots.keys.map(unitClass => assignOutwardFromCentroid(unitClass)).reduce(_ ++ _)
  }
}

object UnassignedFormation {

  /**
   * Pure slot assignment kernel (suite-pinned): greedy
   * outermost-slot-first nearest-unit assignment (the ancestor
   * algorithm). Units left over when slots run out stay
   * unassigned here; FriendlyUnitInfo flags them (slotError)
   * and their station reads None, so travel falls to the intent
   * destination (EriWave2 semantics - no mate pursuit). Empty
   * slots assign nobody.
   */
  /** Nearest produced placement to a pixel (pure kernel for the
    * suite): the guarantee-anchor picker shared by the assignment
    * kernel and FriendlyUnitInfo.stationDisengage fallback. */
  def nearestPlacement(pixel: Pixel, placements: Iterable[Pixel]): Option[Pixel] =
    if (placements.isEmpty) None else Some(placements.minBy(_.pixelDistanceSquared(pixel)))

  /** Dark Templar station read (pure pixels for the suite): blades
    * raid on intent termini and are exempt from formations/slots -
    * the slot read is not consulted for them. The fallback (own
    * placement only, EriWave2 semantics) is by-name: it never runs
    * for DTs. The old mate-glue chain that lived here was removed
    * 2026-12-24: two slotless hulls stationing on each other's
    * pixels walk into each other for thousands of frames
    * (DaQin DTs f8183-9011; Stardust dragoons f8715+). */
  def stationFor(formationExempt: Boolean, intentTerminus: => Option[Pixel], fallback: => Option[Pixel]): Option[Pixel] =
    if (formationExempt) intentTerminus else fallback

  /** Whisker gap, in edge tiles (owner order 2026-12-24): a
    * slotless hull follows its nearest mate but stops this far
    * short of his hull - cohesion without the push fight. */
  val whiskerGapTiles: Double = 0.7

  /** Whisker station (pure pixels for the suite): the point on the
    * own-mate ray at edge-gap whiskerGapTiles from the mate -
    * approached from afar, backed off to when already closer.
    * Targeting the mate's exact pixel instead (the old glue) made
    * two slotless hulls chase each other into a mutual wedge,
    * and a slotless follower pushed its seated mate off-station. */
  def whiskerStation(own: Pixel, mate: Pixel, ownDimMax: Int, mateDimMax: Int): Pixel = {
    val gapCenterPx = (ownDimMax + mateDimMax) / 2.0 + whiskerGapTiles * 32.0
    mate.project(own, gapCenterPx)
  }

  /** Loyalty eligibility radius: a candidate slot within this
    * distance of a unit's previous slot counts as the same slot
    * for assignment. Sized to a formation rebuild's anchor drift
    * (live-measured 2026-12-23: the pack advances ~72px between
    * rebuilds on 8Drag, so the old one-tile radius almost never
    * fired during marches - station jumps sat at ~10/100f). */
  val loyaltyRadiusPx: Int = 96

  /** Loyalty bonus (squared px): a bounded discount off a loyal
    * unit's distance cost - enough to keep a marginally-stolen
    * slot, never enough for a distant unit to steal at zero cost
    * or to win ties against a closer loyal rival. Deliberately
    * smaller than the eligibility radius squared: eligibility is
    * about slot identity, the bonus stays one tile's worth. */
  val loyaltyBonusSq: Long = 32L * 32L

  /** Slot-loyalty hysteresis band, in pixels (owner order
    * 2027-01-02): a hull keeps its previous-tick slot while
    * that slot is still produced and the hull stands inside
    * this band of it. The arc rebuilds slightly differently
    * every frame; without the hold the greedy assign re-deals
    * slots per rebuild (station jumps p99 140-206px/frame on
    * 15Drag after the apex cap) and hulls chase teleports. */
  val slotLoyaltyHoldPx: Double = 128.0

  /** Slot-loyalty kernel (pure pixels for the suite): the
    * previous slot holds iff it is still among the produced
    * slots and the hull stands within the band of it. */
  def slotLoyaltyHolds(previousSlotPx: Option[Pixel], producedSlots: Seq[Pixel], hullPx: Pixel): Boolean =
    previousSlotPx.exists(prev =>
      producedSlots.exists(_.pixelDistance(prev) < 1.0) &&
        prev.pixelDistance(hullPx) <= slotLoyaltyHoldPx)

  /** Tangent-order assignment gate: DEFAULT ON (promoted
    * 2026-12-27 after the n=5 A/B batch at proper n - tangent
    * 7W-3L vs greedy 4W-6L over 8Drag+15Drag with fewer losses,
    * on top of the earlier dressing metrics: arrivals <=48px
    * 370 vs 103, median slot distance 58px vs 104px in the
    * single-game ALL-log A/B). ERIDANWAVE_TANGENT_ASSIGN=0
    * restores greedy+loyalty for A/B arms. NOTE: ums-batch --ab
    * no longer discriminates this gate (default ON makes both
    * arms tangent) - run arms via direct env exports instead.
    * @ab ERIDANWAVE_TANGENT_ASSIGN (manual env arms; --ab retired for this gate) */
  lazy val tangentEnabled: Boolean =
    ! scala.sys.env.get("ERIDANWAVE_TANGENT_ASSIGN").exists(_ == "0")

  def assign(unitPixels: Seq[Pixel], slotPixels: Seq[Pixel], previousSlots: Seq[Option[Pixel]] = Seq.empty, tangent: Boolean = false): Map[Int, Pixel] = {
    if (unitPixels.isEmpty || slotPixels.isEmpty) return Map.empty

    if (tangent) {
      assignTangent(unitPixels, slotPixels, previousSlots) match {
        case Some(result) => return result
        case None => // pack among its slots: axis undefined, greedy below
      }
    }

    val centroid = unitPixels.foldLeft(Pixel(0, 0))(_ + _) / unitPixels.size
    val orderedSlots = slotPixels.sortBy(p => -p.pixelDistanceSquared(centroid))
    val remaining = scala.collection.mutable.ArrayBuffer(unitPixels.indices: _*)
    val assigned = scala.collection.mutable.Map.empty[Int, Pixel]
    def cost(i: Int, slot: Pixel): Long = {
      val dist = unitPixels(i).pixelDistanceSquared(slot).toLong
      val prev = if (i < previousSlots.length) previousSlots(i) else None
      if (prev.exists(p => p.pixelDistanceSquared(slot) <= loyaltyRadiusPx * loyaltyRadiusPx)) dist - loyaltyBonusSq
      else dist
    }
    orderedSlots.foreach { slot =>
      if (remaining.nonEmpty) {
        val pick = remaining.minBy(i => cost(i, slot))
        assigned(pick) = slot
        remaining -= pick
      }
    }
    // Leftovers stay unassigned at build time (owner order
    // 2026-12-22 evening): FriendlyUnitInfo.slotError flags them;
    // their station reads None (no mate pursuit, no duplicated
    // foreign slot).
    assigned.toMap
  }

  /** Minimum unit-to-slot centroid axis, in px, for tangent order
    * to have a defined tangent at all. */
  val tangentAxisMinPx: Double = 32.0

  /** Tangent-order assignment (the old CrescentLine pairing, plan
    * point 4): hulls and slots sorted by projection on the pack
    * tangent (perpendicular to slot-centroid minus unit-centroid;
    * depth along the axis breaks lateral ties), paired in that
    * order through the cheapest contiguous window. Window cost is
    * placed pairs (with the same bounded loyalty bonus as greedy)
    * plus each unplaced hull's distance to its nearest slot, so
    * windows compete on total travel including unplaced distances.
    * None when the centroids coincide (pack among its slots). */
  private def assignTangent(unitPixels: Seq[Pixel], slotPixels: Seq[Pixel], previousSlots: Seq[Option[Pixel]]): Option[Map[Int, Pixel]] = {
    val unitCentroid = unitPixels.foldLeft(Pixel(0, 0))(_ + _) / unitPixels.size
    val slotCentroid = slotPixels.foldLeft(Pixel(0, 0))(_ + _) / slotPixels.size
    val axisX = (slotCentroid.x - unitCentroid.x).toDouble
    val axisY = (slotCentroid.y - unitCentroid.y).toDouble
    if (axisX * axisX + axisY * axisY < tangentAxisMinPx * tangentAxisMinPx) return None

    val tangentX = -axisY
    val tangentY = axisX
    def tangentProj(p: Pixel): Double = p.x * tangentX + p.y * tangentY
    def axisProj(p: Pixel): Double = p.x * axisX + p.y * axisY
    val unitsOrdered = unitPixels.indices.sortBy(i => (tangentProj(unitPixels(i)), axisProj(unitPixels(i))))
    val slotsOrdered = slotPixels.sortBy(p => (tangentProj(p), axisProj(p)))
    def pairCostOne(i: Int, slot: Pixel): Long = {
      val dist = unitPixels(i).pixelDistanceSquared(slot).toLong
      val prev = if (i < previousSlots.length) previousSlots(i) else None
      if (prev.exists(p => p.pixelDistanceSquared(slot) <= loyaltyRadiusPx * loyaltyRadiusPx)) dist - loyaltyBonusSq
      else dist
    }
    def windowCost(units: Seq[Int], slots: Seq[Pixel]): Long = {
      val placed = units.zip(slots).map { case (i, slot) => pairCostOne(i, slot) }.sum
      val placedIdx = units.toSet
      val unplaced = unitPixels.indices.filterNot(placedIdx.contains)
        .map(i => slotPixels.map(s => pairCostOneRaw(i, s)).min).sum
      placed + unplaced
    }
    def pairCostOneRaw(i: Int, slot: Pixel): Long =
      unitPixels(i).pixelDistanceSquared(slot).toLong

    if (slotsOrdered.size >= unitsOrdered.size) {
      val window = (0 to slotsOrdered.size - unitsOrdered.size)
        .map(offset => slotsOrdered.slice(offset, offset + unitsOrdered.size))
        .minBy(windowCost(unitsOrdered, _))
      Some(unitsOrdered.zip(window).toMap)
    } else {
      val window = (0 to unitsOrdered.size - slotsOrdered.size)
        .map(offset => unitsOrdered.slice(offset, offset + slotsOrdered.size))
        .minBy(windowCost(_, slotsOrdered))
      Some(window.zip(slotsOrdered).toMap)
    }
  }
}
