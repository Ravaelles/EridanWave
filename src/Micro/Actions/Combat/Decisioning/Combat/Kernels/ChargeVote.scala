package Micro.Actions.Combat.Decisioning.Combat.Kernels

import Micro.Actions.Combat.Decisioning.Combat.Shared.VolleyHold
import Micro.Actions.Combat.Decisioning.Kiting.{DragoonDuel}

/**
 * Charge branch (owner order, pure flags for the suite): the order the
 * closing hull walks - plant the loaded volley, hold the edge at
 * range, swing at masonry, slide in formation, dogfight the air,
 * break to the attack, push at the enemy, or walk to the slot.
 * First match wins; CombatManeuvers walks the answer.
 * The volley plant reads the shared VolleyHold vintage plus the
 * dragoon shot bars, so the charge never donates a loaded gun for
 * positioning. No game reads - the seam feeds live rows (DIP).
 */
object ChargeVote {

  sealed trait ChargeStep

  case object Plant extends ChargeStep

  case object HoldEdge extends ChargeStep

  case object MeleeContact extends ChargeStep

  case object Slide extends ChargeStep

  case object Dogfight extends ChargeStep

  case object Break extends ChargeStep

  case object Push extends ChargeStep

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
    dragoon: DragoonDuel,
    isDragoon: Boolean,
    hasLiveDuel: Boolean): ChargeStep =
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
    // Cooling gun, live duel (owner order): a dragoon that cannot
    // volley yet holds the edge it stands on - slots dress packs
    // before contact, never guns inside a duel - so the volley
    // spends from the same ground when the gun cycles back.
    // Blown margins and crowds keep the slot fallthrough: the
    // kite owns those frames, never a stand in front of blades.
    else if (isDragoon && hasLiveDuel && targetsInRange && ! marginHold && ! crowdedHold) HoldEdge
    // A blade with masonry hittable swings instead of repositioning.
    else if (melee && masonryHittable) MeleeContact
    else if (sliding) Slide
    else if (dogfightingAir) Dogfight
    else if (breakFormation) Break
    // Nothing hittable (owner order): the hull closes on the enemy
    // at full walk instead of walking a formation slot - the
    // pack anchor is the destination, the slot stays fallthrough.
    else if ( ! targetsInRange) Push
    else Slot
}
