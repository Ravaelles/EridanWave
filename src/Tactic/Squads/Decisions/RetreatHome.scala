package Tactic.Squads.Decisions

import Information.Battles.ArmyStrength
import Lifecycle.With
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Retreat-continuation reads (owner order, BetaStar flap): the local
 * edge and the road home a held retreat measures before letting go.
 * Pure kernels decide, thin seams read - callers vote and walk.
 */
object RetreatHome {

  /**
   * Local fight window, in tiles: the same twelve every local bar
   * reads, so the continuation never disagrees with the static-combat
   * verdicts about whose fight this is.
   */
  val localTiles: Double = MarchDress.pushLocalTiles

  /**
   * Local advantage (thin game seam over ArmyStrength, owner order):
   * our warriors' skim against their warriors' plus shooting statics'
   * inside twelve tiles - the fight this hull stands in, never the
   * reinforcements' or the other flank's. Reads exactly the contact
   * vintage the FightOrFlee gates score, so the vote and the gates
   * never disagree about the odds.
   */
  def localAdvantage(unit: FriendlyUnitInfo): Double = {
    val localUs = unit.matchups.alliesInclSelf.view.filter(o =>
      o.alive && o.unitClass.isWarrior &&
        unit.pixelDistanceEdge(o) <= localTiles * 32.0).map(_.subjectiveValue).sum
    val localFoe = unit.matchups.enemies.view.filter(e =>
      e.alive && (e.unitClass.isWarrior || e.unitClass.isStaticDefense) &&
        unit.pixelDistanceEdge(e) <= localTiles * 32.0).map(_.subjectiveValue).sum
    ArmyStrength.score(localUs, localFoe) / 100.0
  }

  /**
   * Ground road home, in tiles: the unit's own travel to the main
   * heart. No main to measure reads as infinitely far - a baseless
   * map never releases a retreat on arrival it cannot reach.
   */
  def distMainTiles(unit: FriendlyUnitInfo): Double =
    Information.Geography.Bases.main
      .map(m => unit.tile.groundTiles(m.heart).toDouble)
      .getOrElse(Double.PositiveInfinity)

  /**
   * Retreat continuation (pure flags over the seams above, owner order,
   * BetaStar flap): far from home and locally outgunned the hull keeps
   * walking home instead of turning on a recovered global - the turn
   * re-contacts and re-arms the retreat every few frames. Release owns
   * two doors: a real local edge re-engages, arrival defends.
   */
  def continuationHolds(unit: FriendlyUnitInfo): Boolean =
    RetreatRelease.continuesRetreat(localAdvantage(unit), distMainTiles(unit))
}
