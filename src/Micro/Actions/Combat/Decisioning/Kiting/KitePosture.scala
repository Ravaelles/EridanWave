package Micro.Actions.Combat.Decisioning.Kiting

import Micro.Actions.Combat.Decisioning.Combat.Shared.{VolleyHold}

/**
 * Posture holds (owner order): what a hull that stays put does instead
 * of yielding - non-dragoons sit out Pure-Terran duels, loaded PvP
 * hulls hold their volleys, loaded-enough hulls plant the shot, dying
 * hulls spend it first, and a sturdy PvZ hull holds the rim while its
 * victim sits inside its own reach. Every hold names its own release;
 * nothing here ever yields ground.
 */
object KitePosture {

  def hold(dragoon: DragoonDuel, zergRules: Boolean, pvpRules: Boolean, terranPure: Boolean, f: KiteSituation): Option[KiteVerdict] = {
    val shielded = f.maxShields > 0
    // Vetoed frames belong to the yield (owner order, DragZeal_v_Zeal
    // 2026-12-13, invariant I2): a blown slowlot margin or crowd says
    // no to the plant, and the fallback it names is Away - a StandDown
    // that steals a vetoed frame stands the hull under the blades with
    // a loaded gun instead. The dying spend-first branch below keeps
    // vetoed frames on purpose; the Terran stand-down never meets a
    // slowlot (no zealots in a pure-Terran duel).
    val vetoed = f.marginHold || f.crowdedHold

    // Pure-Terran non-dragoons keep the old stand-down.
    if (terranPure && ! f.isDragoon) return Some(StandDown)

    // Fresh, loaded and clear PvP hulls hold their fire.
    if ( ! vetoed && pvpRules && shielded && dragoon.holdsFire(f.cooldownLeft, f.hitPoints, f.meleeContactHold) && (f.gunsNear || ! f.meleeChase)) return Some(StandDown)

    // Cooling-but-healthy PvP hulls hold their volleys in range.
    if ( ! vetoed && pvpRules && dragoon.holdsVolley(f.cooldownLeft, f.totalHealth) && f.hasHittable) return Some(StandDown)

    // Loaded-enough hulls plant the volley instead of entering the kite -
    // never past a blown slowlot margin (owner order).
    if ( ! f.marginHold && dragoon.shouldPlant(f.cooldownLeft, f.hasHittable, f.shieldPoints, f.maxShields, f.hasMeleeNearby) &&
      dragoon.holdsShot(f.totalHealth, f.nearestMeleeTiles) &&
      dragoon.plantsFromEdge(f.totalHealth, f.nearestMeleeTiles, f.atEdge) &&
      (f.gunsNear || f.atEdge)) return Some(HoldVolley)

    // Dying volley first: spend the loaded shot, then run.
    if (dragoon.isNearDead(f.shieldPoints, f.maxShields) &&
      dragoon.holdsShot(f.totalHealth, f.nearestMeleeTiles) &&
      dragoon.plantsFromEdge(f.totalHealth, f.nearestMeleeTiles, f.atEdge) &&
      VolleyHold.shouldVolley(retreating = false, f.cooldownLeft, f.hasHittable)) return Some(HoldVolley)

    // Rim hold: a PvZ dragoon whose victim sits inside its own reach
    // holds the firing position instead of yielding it. Vetoed frames
    // yield like every other hold above (the rim never meets a slowlot
    // in practice - vetoes need zealots, the rim needs Zerg - but one
    // rule owns all holds).
    if ( ! vetoed && f.isDragoon && KiteVolley.holdsRim(
      dragoon, zergRules, f.meleeWithinRim, f.totalHealth, f.nothingReachesWithBonus, f.victimInRange)) return Some(HoldGround)

    None
  }
}
