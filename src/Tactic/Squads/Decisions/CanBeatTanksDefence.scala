package Tactic.Squads.Decisions

import Lifecycle.With
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Can-beat-tanks defence (owner order): one place deciding whether the
 * army may attack a Terran holding sieged guns - a global supply bar
 * plus an explicit battle order, read by every push and every charge
 * instead of each leg re-deriving it. Below 160 supply the guns
 * out-trade everything we can field, so the line holds outside their
 * reach instead of donating into it; only an explicit forced fight
 * (committed attack verdict, mission commit, yolo) overrules the wait.
 * Odds stay with the battle verdict and the duel - this gate only
 * answers whether the army is even allowed to try.
 */
object CanBeatTanksDefence {

  /** Attack the tank line at this supply (200-scale): a maxed army trades, a smaller one donates. */
  val attackSupply200: Int = 160

  def supplyReady(supplyUsed200: Int): Boolean =
    supplyUsed200 >= attackSupply200

  /** Shells cover the wall approach this far out, in tiles: siege reach
    * plus the push window - a gun inside this owns the push, not the odds. */
  val tankBlockTiles: Double = 24.0

  def tanksNear(artilleryTiles: Double): Boolean =
    artilleryTiles <= tankBlockTiles

  /** Forced fight (pure flags for the suite): only an explicit battle
    * order overrules the wait - a committed attack verdict, a latched
    * suicide mission, or yolo. UMS blanket commits are formation glue,
    * never battle orders, so they do not count (verified on TanksVult:
    * blanket commits held the keep-off off for whole games). */
  def forcedToFight(tankVerdictFight: Boolean, missionCommitted: Boolean, yolo: Boolean): Boolean =
    tankVerdictFight || missionCommitted || yolo

  /** Forced fight, game-coupled seam (no suite - reads the latched mission
    * like every other gate): the verdict, the mission and yolo for this hull. */
  def forcedToFightUnit(unit: FriendlyUnitInfo): Boolean =
    forcedToFight(
      TankVerdict.held(unit.id).contains(TankVerdict.Fight),
      SuicideMission.held(unit),
      With.yolo.active)

  /** The one decider (pure numbers for the suite): forced fights go,
    * gunless ground proceeds as before, a tank-covered push waits for
    * the maxed army - unless a dragoon ball survives the approach with
    * 1.25-to-1 still standing (CanBreakThroughTanks), or the pack
    * assaults locally inside seven tiles on 1.5-to-1 heads or a 90%
    * sim read (CanBreakThroughTanks.assaultsLocally, precomputed by
    * the caller beside the global heads). */
  def check(supplyUsed200: Int, forcedFight: Boolean, artilleryTiles: Double, dragoons: Int, tanks: Int, localAssault: Boolean): Boolean =
    forcedFight || ! tanksNear(artilleryTiles) || supplyReady(supplyUsed200) ||
      CanBreakThroughTanks.canBreakThrough(dragoons, tanks) || localAssault
}
