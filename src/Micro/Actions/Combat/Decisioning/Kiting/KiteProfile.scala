package Micro.Actions.Combat.Decisioning.Kiting

import Lifecycle.With
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Kite profile (owner order: one duel, one tuning surface): every number
 * the kite verdicts read, in one place. This base trait holds only what
 * crosses duels - wound and shield reading, economy and shared geometry.
 * Dragoon-only knobs live in DragoonDuel, blade-only knobs in ZealotDuel;
 * per-matchup singletons override values per duel, never with new branches.
 */
trait KiteProfile {

  // Wound reading, in total HP (shields + hull): how hurt the hull is,
  // whatever duel it fights. Duel ladders keep their own bars below.
  var seriousWoundHp: Int = 65
  var criticalWoundHp: Int = 25

  // Shield reading, in shield points: cross-unit, read by dragoons and
  // by the steady-ground hold alike.
  var freshShieldWound: Int = 14
  var zergShieldWound: Int = 8

  // Economy bar, in minerals.
  var richBankMinerals: Int = 1000

  // Shared geometry, in tiles: contact bands, chase and pack shape.
  var enemyMarginTiles: Double = 1.8
  var chaseTiles: Double = 7.0
  var packBandTiles: Double = 6.0
  var maxOffsetTiles: Double = 1.4
  var kiteEdgeTiles: Double = 0.7
  var steadyHoldFrames: Int = 8

  def isSeriouslyWounded(totalHealth: Int): Boolean = KiteEngine.isSeriouslyWounded(this, totalHealth)
  def isCriticallyWounded(totalHealth: Int): Boolean = KiteEngine.isCriticallyWounded(this, totalHealth)
  def woundOffsetTiles(injury01: Double): Double = KiteEngine.woundOffsetTiles(this, injury01)
  def skipKiting(minerals: Int): Boolean = KiteEngine.skipKiting(this, minerals)
  def holdsTheEdge(distTiles: Double, rangeTiles: Double): Boolean = KiteEngine.holdsTheEdge(this, distTiles, rangeTiles)
  def holdsForPack(isMelee: Boolean, hasPack: Boolean, nearestMateTiles: Double, nearestFoeTiles: Double): Boolean =
    KiteEngine.holdsForPack(this, isMelee, hasPack, nearestMateTiles, nearestFoeTiles)
  def shouldRefreshHeading(lastFrame: Int, frame: Int): Boolean = KiteEngine.shouldRefreshHeading(this, lastFrame, frame)
  def exemptFromVolley(totalHealth: Int): Boolean = KiteEngine.exemptFromVolley(this, totalHealth)
}
