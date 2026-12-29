package Micro.Actions

import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import bwapi.Race

/**
 * Behavior contract (owner order, rule 3): the shared parent every unit
 * behavior inherits. Four abstract members, no defaults - forgetting
 * one does not compile:
 *
 *   - appliesToUnit: which unit kinds this behavior ever touches
 *     (class, ground or air, worker or warrior, mobile or held).
 *   - appliesToRaces: whose units - Protoss, Terran, Zerg. Foe matchup
 *     stays in the entry condition (situational, not identity).
 *   - enterCondition: when this behavior starts owning frames.
 *   - exitCondition: when it releases. Starts sharp; widens into a
 *     hysteresis band per behavior only with a game showing the flap.
 *
 * The dispatch template consults all four before execute/perform runs,
 * latching enter/exit per unit through the shared Latch shape. An exit
 * of `! enterCondition` behaves exactly like the old gate, so porting a
 * leg keeps its frames bit-for-bit until its band earns widening.
 * Pure movers (feet only) and pure kernels (suite-pinned deciders) are
 * exempt by design - legs execute, kernels decide.
 */
trait BehaviorContract {

  /** Unit kinds this behavior ever touches (no game beyond the unit itself). */
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean

  /** Whose units this behavior ever touches. */
  def appliesToRaces: Set[Race]

  /** Frame-entry condition (unit reads only): when this behavior starts owning frames. */
  def enterCondition(unit: FriendlyUnitInfo): Boolean

  /** Frame-release condition (unit reads only): when it hands them back. */
  def exitCondition(unit: FriendlyUnitInfo): Boolean
}
