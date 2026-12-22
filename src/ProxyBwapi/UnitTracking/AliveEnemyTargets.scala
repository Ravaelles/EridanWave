package ProxyBwapi.UnitTracking

import Lifecycle.With
import ProxyBwapi.Races.Zerg
import ProxyBwapi.UnitClasses.UnitClass
import ProxyBwapi.UnitInfo.UnitInfo

/**
 * One cached registry of attackable enemies, recomputed at most
 * once per frame (ported from f/step-a, owner order 2026-12-22):
 * every enemy we may attack lives here and only these are
 * attacked - hatch chaff (Larvae, Eggs) never enters, invisible
 * or undetected enemies never enter, and neither do corpses
 * lingering a frame in the tracker buffers (including units
 * whose predicted doom frame has already passed). Targeting
 * scans and the Commander.attack funnel both read this list,
 * so an undetected cloaked hull (the BetaStar DT-vs-DT case:
 * attack order issued on an invisible Dark Templar) cannot be
 * attack-commanded by any brain.
 */
object AliveEnemyTargets {

  private var frame: Int = -1
  private var cache: Vector[UnitInfo] = Vector.empty

  /** Hatch chaff: cannot fight, never a worth-knowing enemy. */
  def isChaff(unitClass: UnitClass): Boolean =
    unitClass == Zerg.Larva || unitClass == Zerg.Egg

  /** Pure validity kernel (suite-pinned): alive, visible, not
    * chaff, and not already past its predicted doom frame. */
  def isValidTargetFlags(alive: Boolean, visible: Boolean, chaff: Boolean, doomFramePassed: Boolean): Boolean =
    alive && visible && ! chaff && ! doomFramePassed

  def isValidTarget(unit: UnitInfo): Boolean =
    isValidTargetFlags(
      alive = unit.alive,
      visible = unit.visible,
      chaff = isChaff(unit.unitClass),
      doomFramePassed = unit.doomFrameAbsolute <= With.frame)

  def get(): Vector[UnitInfo] = {
    if (frame != With.frame) {
      frame = With.frame
      cache = With.units.enemy.filter(isValidTarget).toVector
    }
    cache
  }
}
