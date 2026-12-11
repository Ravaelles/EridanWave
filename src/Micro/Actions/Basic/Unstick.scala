package Micro.Actions.Basic

import Micro.Actions.UnitControl
import Micro.Actions.Action
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object Unstick extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canMove && ! unit.flying && ! unit.loaded && ! unit.unitClass.floats && ! Protoss.Reaver(unit) && unit.canAttack
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.canMove &&
      ! unit.flying &&
      ! unit.loaded &&
      ! unit.unitClass.floats &&
      ! Protoss.Reaver(unit) &&
      unit.canAttack &&
      unit.seeminglyStuck
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true
  
  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    unit.canMove
    && ! unit.flying
    && ! unit.loaded
    && ! unit.unitClass.floats
    && ! Protoss.Reaver(unit)
    && unit.canAttack
    && unit.seeminglyStuck
  )
  
  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    // A traveling hull is not a stuck order: stopping it zeroes the
    // failing counter and bills a Hold flap, then the same wall eats
    // the next 24 frames too. Re-issue the move instead (the stuck
    // jog below picks a new ray around the clump); only an arrived
    // or attack-stuck hull gets the Stop that clears its order.
    if ( ! shouldStop(unit.agent.tryingToMove, unit.pixelDistanceCenter(unit.agent.destinationFinal()))) {
      Commander.move(unit)

      return UnitControl.Claimed
    }

    Commander.stop(unit)
    UnitControl.Claimed
  }

  /**
   * Stop verdict (pure flags for the suite): only an arrived or
   * attack-stuck hull stops - a traveler with a far goal keeps
   * walking instead of donating a Hold flap and a counter reset.
   */
  val arrivedTiles: Double = 3.0

  def shouldStop(tryingToMove: Boolean, finalDistPx: Double): Boolean =
    ! tryingToMove || finalDistPx <= arrivedTiles * 32.0
}
