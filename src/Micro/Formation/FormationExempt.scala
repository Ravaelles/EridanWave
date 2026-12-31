package Micro.Formation

import Lifecycle.With
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.{CombatUnit, FriendlyUnitInfo}
import Utilities.Latch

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
 *   always; the whole army while the mineral bank holds past
 *   fifteen hundred (owner order 2026-12-31); any ground
 *   warrior staring down only Vultures inside thirteen tiles
 *   at eval 0.4+, CombatUnit kernel, latched to the 0.3
 *   release line so station reads never flap; Reavers
 *   excluded from the vulture ban - their backline formation
 *   stands; static defense counts as an "other" land
 *   combatant). Slot dressing, WalkToSlot naming and station
 *   fallbacks stand down for these hulls.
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
 *   intent chain today and are not formation hulls).
 */
object FormationExempt {

  /** Formation-exemption kernel (pure flags for the suite). */
  def formationExemptApplies(isDarkTemplar: Boolean, onlyVulturesNearby: Boolean): Boolean =
    isDarkTemplar || onlyVulturesNearby

  /** Brain-owned kernel (pure flag for the suite). */
  def brainOwnedApplies(isDarkTemplar: Boolean): Boolean =
    isDarkTemplar

  /** Rich-mineral formation ban line, in banked minerals
    * (owner order 2026-12-31): strictly past this bank nobody
    * dresses - formations, WalkToSlot and the pack rally all
    * stand down army-wide until the bank spends under it. */
  val formationBanMinMinerals: Int = 1500

  /** Rich-mineral ban kernel (pure numbers for the suite). */
  def richMineralBanApplies(minerals: Int): Boolean =
    minerals > formationBanMinMinerals

  /** Slot verdict (seam): Dark Templars always (short-circuit,
    * no scan); the whole army while the mineral bank holds
    * past the ban line (owner order 2026-12-31); ground
    * warriors under the vulture-only ban while it reads.
    * Callers on hot paths read the per-frame cached
    * FriendlyUnitInfo.isFormationExempt instead. */
  def formationExempt(unit: FriendlyUnitInfo): Boolean =
    if (Protoss.DarkTemplar(unit)) true
    else if (richMineralBanApplies(With.self.minerals)) true
    else onlyVulturesNearby(unit)

  /** Driver-owned verdict (seam): Dark Templars today. */
  def brainOwned(unit: FriendlyUnitInfo): Boolean =
    brainOwnedApplies(Protoss.DarkTemplar(unit))

  // Vulture-ban latch (per hull): enters at the CombatUnit
  // enter floor, holds to the release line - one state per
  // hull, reset per game via CherryVis.initialize.
  private val vultureLatch = new Latch

  /** Vulture-only ban seam (owner order 2026-12-30, latched
    * review fix): a ground warrior (Reavers excluded - their
    * backline formation stands) whose land combat enemies
    * inside thirteen edge tiles are only Vultures (Spider
    * Mines excluded from the count entirely; static defense
    * that shoots ground counts as an other) at local eval
    * 0.4+ never reads a formation placement - latched until
    * the eval falls under the 0.3 release line. Kernel in
    * CombatUnit. */
  private def onlyVulturesNearby(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.unitClass.isWarrior || unit.flying || Protoss.Reaver(unit)) false
    else {
      val evaluation = unit.combatEval()
      if (evaluation < CombatUnit.vultureFormationBanReleaseEval)
        vultureLatch(unit.id, fires = false, releases = true, initial = false)
      else {
        val radiusPx = CombatUnit.vultureFormationBanRadiusTiles * 32.0
        var vultures = 0
        var others   = 0
        val enemies  = unit.matchups.enemies.iterator
        while (others == 0 && enemies.hasNext) {
          val enemy = enemies.next()
          if (enemy.alive && ! enemy.flying && ! Terran.SpiderMine(enemy) &&
            unit.pixelDistanceEdge(enemy) <= radiusPx) {
            if (Terran.Vulture(enemy)) vultures += 1
            else if (enemy.unitClass.isWarrior ||
              (enemy.unitClass.isStaticDefense && enemy.unitClass.attacksGround)) others += 1
          }
        }
        val enter = CombatUnit.onlyVulturesNearbyApplies(evaluation, vultures, others, latched = false)
        val hold  = CombatUnit.onlyVulturesNearbyApplies(evaluation, vultures, others, latched = true)
        vultureLatch(unit.id, fires = enter, releases = ! hold, initial = false)
      }
    }
  }
}
