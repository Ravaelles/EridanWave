package Micro.Formation

import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.{CombatUnit, FriendlyUnitInfo}

/**
 * Formation exemptions (owner order 2026-12-30, BetaStar DT vs
 * cannon trace: Fight/Stealth/WalkToSlot <-> Retreat loop at a
 * cannon ring): THE single home for hulls that never read a
 * formation placement. Every consumer - station reads here,
 * slot dressing and walk naming in Combat, the walk-stall
 * yield, the generic Retreat leg, the Stealth delegate -
 * asks this object instead of growing per-leg unit checks, so
 * a new movement class added tomorrow cannot subject an
 * exempt hull to its rules by accident: it must read the
 * verdict here first (or consciously not).
 *
 * Two verdicts, deliberately split:
 * - formationExempt: the hull reads no slot (Dark Templars
 *   always; any ground warrior staring down only Vultures
 *   inside thirteen tiles at eval 0.4+, CombatUnit kernel).
 *   Slot dressing, WalkToSlot naming and station fallbacks
 *   stand down for these hulls.
 * - brainOwned: the hull's own driver owns its survival
 *   movement ahead of Combat (Dark Templars today: evade legs
 *   and the cannon ring in BeDarkTemplar/DTAvoidCannon), so
 *   the generic Retreat/WalkYield/Stealth legs stand down
 *   too and Combat's engage presses the driver-chosen target
 *   instead. The vulture-only dragoon is NOT brain-owned:
 *   it stays a generic Combat hull whose retreats Combat
 *   still prices. Future driver-owned kinds join brainOwned
 *   when their driver pre-empts Combat the same way
 *   (observers and shuttles run their drivers ahead of the
 *   intent chain today and are not formation hulls; Reavers
 *   keep their backline formation and stay unexempt).
 */
object FormationExempt {

  /** Formation-exemption kernel (pure flags for the suite). */
  def formationExemptApplies(isDarkTemplar: Boolean, onlyVulturesNearby: Boolean): Boolean =
    isDarkTemplar || onlyVulturesNearby

  /** Brain-owned kernel (pure flag for the suite). */
  def brainOwnedApplies(isDarkTemplar: Boolean): Boolean =
    isDarkTemplar

  /** Slot verdict (seam): Dark Templars always; ground
    * warriors under the vulture-only ban while it reads. */
  def formationExempt(unit: FriendlyUnitInfo): Boolean =
    formationExemptApplies(Protoss.DarkTemplar(unit), onlyVulturesNearby(unit))

  /** Driver-owned verdict (seam): Dark Templars today. */
  def brainOwned(unit: FriendlyUnitInfo): Boolean =
    brainOwnedApplies(Protoss.DarkTemplar(unit))

  /** Vulture-only ban seam (owner order 2026-12-30): a ground
    * warrior whose land combat enemies inside thirteen edge
    * tiles are only Vultures (Spider Mines excluded from the
    * count entirely) at local eval 0.4+ never reads a
    * formation placement - it fights the pack directly
    * instead of dressing to slots against it. Kernel in
    * CombatUnit. */
  private def onlyVulturesNearby(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.unitClass.isWarrior || unit.flying) false
    else if (unit.combatEval() < CombatUnit.vultureFormationBanMinCombatEval) false
    else {
      val radiusPx = CombatUnit.vultureFormationBanRadiusTiles * 32.0
      var vultures = 0
      var others   = 0
      val enemies  = unit.matchups.enemies.iterator
      while (others == 0 && enemies.hasNext) {
        val enemy = enemies.next()
        if (enemy.alive && ! enemy.flying && enemy.unitClass.isWarrior
          && ! Terran.SpiderMine(enemy) && unit.pixelDistanceEdge(enemy) <= radiusPx) {
          if (Terran.Vulture(enemy)) vultures += 1
          else others += 1
        }
      }
      CombatUnit.onlyVulturesNearbyApplies(unit.combatEval(), vultures, others)
    }
  }
}
