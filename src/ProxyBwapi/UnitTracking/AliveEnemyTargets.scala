package ProxyBwapi.UnitTracking

import Lifecycle.With
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitClasses.UnitClass
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

import scala.collection.mutable

/**
 * Attackable-enemy registry (ported from f/step-a, owner order
 * 2026-12-22): an enemy enters when it is alive, currently
 * visible, not hatch chaff (Larvae, Eggs - except against our own
 * Reavers, whose scarabs historically farm them), and not past
 * its predicted doom frame. Targeting pools and the
 * Commander.attack funnel read this predicate, so corpses and
 * doom-passed hulls are never re-attacked. Cloaked-but-visible
 * hulls pass this registry and are refused downstream by
 * canAttack (Target filters and the funnel's attacker term).
 * get() returns the per-frame cached list for callers that need
 * the whole registry at once.
 */
object AliveEnemyTargets {

  private var frame: Int = -1
  private var cache: Vector[UnitInfo] = Vector.empty

  // Doom verdicts memoized per frame: doomFrameAbsolute rescans
  // the damage queue per call, and targeting asks per candidate.
  private var doomFrame: Int = -1
  private val doomPassedById = mutable.HashMap[Int, Boolean]()

  /** Hatch chaff: cannot fight, never a worth-knowing enemy. */
  def isChaff(unitClass: UnitClass): Boolean =
    unitClass == Zerg.Larva || unitClass == Zerg.Egg

  /** Pure validity kernel (suite-pinned): alive, visible, not
    * chaff, and not already past its predicted doom frame. */
  def isValidTargetFlags(alive: Boolean, visible: Boolean, chaff: Boolean, doomFramePassed: Boolean): Boolean =
    alive && visible && ! chaff && ! doomFramePassed

  private def doomPassed(unit: UnitInfo): Boolean = {
    if (doomFrame != With.frame) {
      doomFrame = With.frame
      doomPassedById.clear()
    }
    doomPassedById.getOrElseUpdate(unit.id, unit.doomFrameAbsolute <= With.frame)
  }

  private def validWithChaff(unit: UnitInfo, chaff: Boolean): Boolean =
    isValidTargetFlags(
      alive = unit.alive,
      visible = unit.visible,
      chaff = chaff,
      doomFramePassed = if (unit.alive && unit.visible && ! chaff) doomPassed(unit) else false)

  def isValidTarget(unit: UnitInfo): Boolean =
    validWithChaff(unit, isChaff(unit.unitClass))

  /** Attacker-aware validity: our Reavers may still farm hatch
    * chaff (the TargetFilterType exception), everyone else may not. */
  def isValidTargetFor(attacker: FriendlyUnitInfo, unit: UnitInfo): Boolean =
    validWithChaff(unit, isChaff(unit.unitClass) && ! Protoss.Reaver(attacker))

  def get(): Vector[UnitInfo] = {
    if (frame != With.frame) {
      frame = With.frame
      cache = With.units.enemy.filter(isValidTarget).toVector
    }
    cache
  }
}
