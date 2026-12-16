package Micro.Targeting

import Micro.Actions.{BehaviorContract, UnitControl}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Wall-in wrapper (owner order): one entry for breaking a
 * walled natural, delegating per race. Protoss walls chew via
 * ProtossWallIn - a claimed frame there is a hard claim, run
 * from TopPriority above every retreat. Terran walls keep
 * their designation-layer breach (BreakTerranWallIn issues
 * its own orders and claims nothing here yet), so the
 * delegation runs it without claiming the frame.
 */
object WallIn extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  def act(unit: FriendlyUnitInfo): UnitControl = {
    if (ProtossWallIn.check(unit)) return UnitControl.Claimed

    BreakTerranWallIn.run(unit)

    UnitControl.Declined
  }
}
