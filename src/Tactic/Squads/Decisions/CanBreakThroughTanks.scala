package Tactic.Squads.Decisions

import Lifecycle.With
import ProxyBwapi.Races.{Protoss, Terran}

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
 * zealots chew out the bill unpaid - and counts globally; ladder-local
 * windows are the follow-up once UMS proves the shape.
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

  /** Headcount seam (thin game read, no suite): mustered dragoons vs
    * sieged guns. The gun predicate mirrors ArtilleryKeepOff.isArtillery
    * (the gun set stays there); this only counts heads. */
  def counts(): (Int, Int) = {
    val dragoons = With.units.ours.count(u => u.alive && Protoss.Dragoon(u))
    val tanks = With.units.enemy.count(e => e.alive && Terran.SiegeTankSieged(e))
    (dragoons, tanks)
  }
}
