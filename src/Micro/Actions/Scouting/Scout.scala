package Micro.Actions.Scouting

import Micro.Actions.UnitControl
import Micro.Actions.Action
import Micro.Actions.Scouting.Defense._
import Micro.Actions.Scouting.Harass._
import Micro.Agency.Commander
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object Scout extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canMove
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.agent.isScout
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true
  
  override def allowed(unit: FriendlyUnitInfo): Boolean = unit.agent.isScout
  
  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    // Static guns supreme, mission scouts included (owner order, BetaStar
    // #171): a scout mission owns its eye exclusively - BeDetector and
    // its flee legs never run for it - so a stale scout destination
    // flies straight through gun coverage with no leg to interrupt it
    // (f9201 Move, then 960 silent frames into Cannons). The keep-off
    // latch (eight in, twelve out) owns the frame first here too;
    // deliberate engagements stay free inside the leg. Ground scouts
    // and transports keep their own disciplines.
    if (unit.flying && ! unit.isTransport && Micro.Actions.Combat.Maneuvering.AirStaticStandoff.act(unit))
      return UnitControl.claimedIf(! unit.ready)

    CannonRush(unit)
    PylonTrap(unit)
    FightWithZealot(unit)
    DroneWarfare(unit)
    Harass4PoolWorkers(unit)
    SabotageProxy(unit)
    KnockKnock(unit)
    PreserveScout(unit)
    AttackBuilder(unit)
    BlockConstruction(unit)
    Search(unit)
    SearchWhenBored(unit)
    Commander.move(unit)
    UnitControl.claimedIf(! unit.ready)
  }
}
