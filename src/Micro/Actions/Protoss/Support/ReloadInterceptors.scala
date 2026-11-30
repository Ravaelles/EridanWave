package Micro.Actions.Protoss.Support

import Micro.Actions.UnitControl
import Lifecycle.With
import Micro.Actions.Action
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object ReloadInterceptors extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.is(Protoss.Carrier)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.is(Protoss.Carrier) &&
      With.self.minerals > Protoss.Interceptor.mineralPrice &&
      unit.interceptors.size < (if (With.self.hasUpgrade(Protoss.CarrierCapacity)) 8 else 4) &&
      unit.trainingQueue.size < 2 &&
      unit.trainee.forall(_.remainingCompletionFrames < With.reaction.agencyMax) &&
      unit.matchups.framesToLive > Protoss.Interceptor.buildFrames + 48.0
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true
  
  override def allowed(unit: FriendlyUnitInfo): Boolean =(
    unit.is(Protoss.Carrier)
    && With.self.minerals > Protoss.Interceptor.mineralPrice
    && unit.interceptors.size < (if (With.self.hasUpgrade(Protoss.CarrierCapacity)) 8 else 4)
    && unit.trainingQueue.size < 2
    && unit.trainee.forall(_.remainingCompletionFrames < With.reaction.agencyMax)
    && unit.matchups.framesToLive > Protoss.Interceptor.buildFrames + 48.0
  )
  
  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    Commander.buildInterceptor(unit)
    UnitControl.claimedIf(! unit.ready)
  }
}
