package Tactic

import Information.Counting.MacroCounter
import Information.Geography.Types.Base
import Lifecycle.With
import Macro.Facts.MacroFacts
import Mathematics.Maff
import Micro.Targeting.CarrierBrawl
import Performance.Tasks.TimedTask
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Defense.{DefenseDivision, GetDefenseBase}
import Tactic.Missions.core.Mission
import Tactic.Missions.drops.{MissionAssaultFerry, MissionDTDrop, MissionDarkTemplarFerry, MissionSpeedlotDrop, MissionStormDrop}
import Tactic.Missions.ground.MissionKillExpansion
import Tactic.Missions.reaver.MissionReaverDrop
import Tactic.Production.core.Produce
import Tactic.Squads._
import Tactic.Squads.attack.SquadRazeExpansion
import Tactic.Squads.Decisions.OurBaseUnderAttack
import Tactic.Tactics.Cheese._
import Tactic.Tactics.Defense._
import Tactic.Tactics.Economy._
import Tactic.Tactics.Scouting._
import Tactic.Tactics.{Tactic, TacticMeldArchons, TacticMeldDarchons}
import Utilities.?
import Utilities.Time.Minutes
import Utilities.UnitCounters.CountUpTo
import Utilities.UnitFilters._
import Utilities.UnitPreferences.PreferClose
import _root_.Tactic.Squads.Qualities.Qualities

import scala.collection.mutable.{ArrayBuffer, ListBuffer}
import Tactic.Squads.attack.SquadAttack
import Tactic.Squads.attack.SquadBackstabProxy
import Tactic.Squads.attack.DarkTemplarSplit
import Tactic.Squads.attack.SquadDarkTemplar
import Tactic.Squads.attack.SquadMindControl
import Tactic.Squads.defense.BaseGuardPost
import Tactic.Squads.defense.SquadBaseGuards
import Tactic.Squads.defense.SquadDefendBase
import Tactic.Squads.defense.SquadCatchDTs
import Tactic.Squads.defense.SquadClearExpansionBlockers
import Tactic.Squads.support.SquadAcePilots
import Tactic.Squads.support.SquadScoutExpansions

final class Tactician extends TimedTask {
  private val missions          = new ArrayBuffer[Mission]()
  private val priorityTactics   = new ArrayBuffer[Tactic]()
  private val backgroundTactics = new ArrayBuffer[Tactic]()
  private def addMission          [T <: Mission](mission: T): T = { missions          += mission; mission }
  private def addPriorityTactic   [T <: Tactic] (job: T)    : T = { priorityTactics   += job; job }
  private def addBackgroundTactic [T <: Tactic] (job: T)    : T = { backgroundTactics += job; job }

  //////////////
  // Missions //
  //////////////

  private val missionKillExpansion      = addMission(new MissionKillExpansion)
  private val missionDTDrop             = addMission(new MissionDTDrop)
  private val missionDarkTemplarFerry   = addMission(new MissionDarkTemplarFerry)
  private val missionStormDrop          = addMission(new MissionStormDrop)
  // The independent Shuttle-Reaver cluster picks transports first while
  // skies are safe; SpeedlotDrop takes leftovers or a second Shuttle.
  private val missionAssaultFerry       = addMission(new MissionAssaultFerry)
  private val missionReaverDrop         = addMission(new MissionReaverDrop)
  private val missionSpeedlotDrop       = addMission(new MissionSpeedlotDrop)

  //////////////////////
  // Priority tactics //
  /////////////////////

          val workerRush                = addPriorityTactic(new WorkerRush)
          val pylonBlock                = addPriorityTactic(new TacticPylonBlock)
  private val relocateMinedOutMain      = addPriorityTactic(new TacticExpandByLiftoff)
          val produce: Produce          = addPriorityTactic(new Produce)
          val acePilots                 = addPriorityTactic(new SquadAcePilots)
  private val cannonRushMaximum         = addPriorityTactic(new MaximumCannonRush)
  private val clearBurrowedBlockers     = addPriorityTactic(new SquadClearExpansionBlockers)
  private val ejectScout                = addPriorityTactic(new TacticEjectScout)
          val scoutWithOverlord         = addPriorityTactic(new TacticInitialOverlordScout)
  private[Tactic] val backstabProxy             = addPriorityTactic(new SquadBackstabProxy)
  private val defendAgainstProxy        = addPriorityTactic(new DefendAgainstProxy)
  private val defendFightersAgainstRush = addPriorityTactic(new DefendFightersAgainstRush)
  private val defendAgainstWorkerRush   = addPriorityTactic(new DefendAgainstWorkerRush)
  private val defendFFEAgainst4Pool     = addPriorityTactic(new DefendFFEWithProbesEarly)
  private val makeDarkArchons           = addPriorityTactic(new TacticMeldDarchons)
  private val makeHighArchons           = addPriorityTactic(new TacticMeldArchons)
  private val mindControl               = addPriorityTactic(new SquadMindControl)
          val workerScout               = addPriorityTactic(new TacticWorkerScout)
  private val scoutForCannonRush        = addPriorityTactic(new TacticScoutForCannonRush)
          val darkTemplar               = addPriorityTactic(new SquadDarkTemplar)
  private val ralph                     = addPriorityTactic(new TacticRalph)
          val scoutExpansions           = addPriorityTactic(new SquadScoutExpansions)
          val monitor                   = addPriorityTactic(new TacticMonitor)

  //////////////////
  // Core tactics //
  //////////////////

  lazy val defenseSquads: Map[Base, SquadDefendBase] = With.geography.bases.map(base => (base, new SquadDefendBase(base))).toMap
  private[Tactic] val catchDTs = new SquadCatchDTs
  val attackSquad = new SquadAttack
  val baseGuards = new SquadBaseGuards
  val razeSquad = new SquadRazeExpansion

  ////////////////////////
  // Background tactics //
  ////////////////////////

  private val removeMineralBlocks       = addBackgroundTactic(new TacticRemoveMineralBlocks)
  private val gather                    = addBackgroundTactic(new TacticGather)
  private val chillOverlords            = addBackgroundTactic(new TacticOverlords)
  private val doFloatBuildings          = addBackgroundTactic(new TacticFloatBuildings)
  private val scan                      = addBackgroundTactic(new TacticScan)

  private val staffing = new SquadStaffing(this)

  override protected def onRun(budgetMs: Long): Unit = {
    missions.foreach(_.launch())
    priorityTactics.foreach(_.launch())
    staffing.run()
    backgroundTactics.foreach(_.launch())
    With.squads.run(budgetMs)
  }


}
