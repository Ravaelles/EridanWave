package Micro.Actions.Combat.Decisioning.Combat.Kernels

import Micro.Actions.Combat.Decisioning.Combat.Shared.VolleyHold
import Micro.Actions.Combat.Decisioning.Kiting.{DragoonDuel, KiteEngine}

/**
 * Charge branch (owner order, pure flags for the suite): the order the
 * closing hull walks - plant the loaded volley, swing at masonry,
 * slide in formation, dogfight the air, break to the attack, or walk
 * to the slot. First match wins; CombatManeuvers walks the answer.
 * The volley plant reads the shared VolleyHold vintage plus the
 * dragoon shot bars, so the charge never donates a loaded gun for
 * positioning. No game reads - the seam feeds live rows (DIP).
 */
object ChargeVote {

  sealed trait ChargeStep
  case object Plant extends ChargeStep
  case object MeleeContact extends ChargeStep
  case object Slide extends ChargeStep
  case object Dogfight extends ChargeStep
  case object Break extends ChargeStep
  case object Slot extends ChargeStep

  def decide(
    cooldownLeft: Int,
    targetsInRange: Boolean,
    marginHold: Boolean,
    crowdedHold: Boolean,
    totalHp: Int,
    nearestMeleeTiles: Double,
    atEdge: Boolean,
    dogfightingAir: Boolean,
    melee: Boolean,
    masonryHittable: Boolean,
    sliding: Boolean,
    breakFormation: Boolean,
    dragoon: DragoonDuel): ChargeStep =
    // Loaded volley owns the frame: hold and spend it instead of
    // walking past a hittable shot. Air dancers keep their dance;
    // bleeding hulls kite first and shoot from safety instead.
    if (VolleyHold.isAllowedToVolley(
      retreating = false,
      cooldownLeft = cooldownLeft,
      designatedInRange = targetsInRange,
      oneTouchVeto = false,
      marginHold = marginHold,
      crowdedHold = crowdedHold) && dragoon.holdsShot(totalHp, nearestMeleeTiles) && dragoon.plantsFromEdge(totalHp, nearestMeleeTiles, atEdge) && ! dogfightingAir) Plant
    // A blade with masonry hittable swings instead of repositioning.
    else if (melee && masonryHittable) MeleeContact
    else if (sliding) Slide
    else if (dogfightingAir) Dogfight
    else if (breakFormation) Break
    else Slot
}
