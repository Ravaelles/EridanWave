package Tactic.Squads.Decisions

import Lifecycle.With
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Tank-line breakthrough (owner order, first version): a Dragoon ball
 * breaks sieged guns by walking them down - every gun kills one blade
 * on the approach, so D dragoons pay exactly T hulls to close. The
 * survivors fight the line at contact and force the costly unsiege
 * shuffle instead of trading volleys at twelve tiles they cannot win.
 * The trade pays when the survivors still outnumber the line 1.25-to-1.
 * Linked to CanBeatTanksDefence.check: the breakthrough is the third
 * way through (beside a forced order and a maxed supply), so the push
 * legs and the Close gate read one verdict. v1 counts dragoons only -
 * zealots chew out the bill unpaid - and counts globally; v2
 * (assaultsLocally) reads a local seven-tile window counting blades
 * and guns, with a 90% sim read overriding the heads. v2 wiring
 * WITHDRAWN after the TanksVult A/B donated (0-3, the released charge
 * never reaches firing position) - kernel and seam stay pinned for the
 * next variant, owner OK required.
 */
object CanBreakThroughTanks {

  /** Break margin: survivors must outnumber the line this hard for the trade to pay. */
  val breakAdvantage: Double = 1.25

  /** Approach bill: every sieged gun kills one blade on the way in - the survivors fight, the bill does not. */
  def remainingAfterApproach(dragoons: Int, tanks: Int): Int =
    dragoons - tanks

  /** Break test (pure numbers for the suite): an empty ball breaks nothing;
    * otherwise the survivors must clear the 1.25 bar. */
  def canBreakThrough(dragoons: Int, tanks: Int): Boolean =
    dragoons > 0 && remainingAfterApproach(dragoons, tanks) >= breakAdvantage * tanks

  /** Local assault window, in tiles: inside this of the guns the pack decides locally. */
  val assaultTiles: Double = 7.0

  /** Count margin: our blades and guns must outnumber the line this hard. */
  val assaultAdvantage: Double = 1.5

  /** Eval override, on confidence01 (0.5 even, 1.0 doomed foe): the sim read attacks regardless of the count. */
  val assaultEval01: Double = 0.9

  /** Local assault (pure numbers for the suite): inside seven tiles the
    * pack assaults on 1.5-to-1 heads or a 90% sim read. An empty ball or
    * a gunless field assaults nothing - the window needs both sides.
    * Wiring WITHDRAWN after the TanksVult A/B (0-3 donating: the
    * released charge never reaches firing position - Volley 73 in
    * 4820f): do not re-wire without an owner OK and a new batch. The
    * kernel stays pinned so the next variant starts from the spec. */
  def canAssaultLocal(dragoons: Int, zealots: Int, tanks: Int, confidence01: Double): Boolean =
    tanks > 0 && (dragoons + zealots > 0) &&
      (dragoons + zealots >= assaultAdvantage * tanks || confidence01 >= assaultEval01)

  /** Headcount seam (thin game read, no suite): mustered dragoons vs
    * sieged guns. The gun predicate mirrors ArtilleryKeepOff.isArtillery
    * (the gun set stays there); this only counts heads. */
  def counts(): (Int, Int) = {
    val dragoons = With.units.ours.count(u => u.alive && Protoss.Dragoon(u))
    val tanks = With.units.enemy.count(e => e.alive && Terran.SiegeTankSieged(e))
    (dragoons, tanks)
  }

  /** Local assault seam (thin game read, no suite): sieged guns inside
    * seven tiles against our nearby blades and guns - heads plus the sim
    * read. The gun predicate mirrors ArtilleryKeepOff.isArtillery. */
  def assaultsLocally(unit: FriendlyUnitInfo): Boolean = {
    val nearPx = assaultTiles * 32.0
    val tanks = With.units.enemy.count(e =>
      e.alive && Terran.SiegeTankSieged(e) && unit.pixelDistanceCenter(e) <= nearPx)
    if (tanks == 0) return false

    val dragoons = With.units.ours.count(u =>
      u.alive && Protoss.Dragoon(u) && unit.pixelDistanceCenter(u) <= nearPx)
    val zealots = With.units.ours.count(u =>
      u.alive && Protoss.Zealot(u) && unit.pixelDistanceCenter(u) <= nearPx)
    canAssaultLocal(dragoons, zealots, tanks, unit.confidence01)
  }
}
