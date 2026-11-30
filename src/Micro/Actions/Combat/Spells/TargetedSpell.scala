package Micro.Actions.Combat.Spells

import Micro.Actions.UnitControl
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Mathematics.Shapes.Ring
import Micro.Actions.Action
import Micro.Agency.Commander
import Micro.Heuristics.{SpellTargetAOE, SpellTargetSingle}
import ProxyBwapi.Techs.Tech
import ProxyBwapi.UnitClasses.UnitClass
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

abstract class TargetedSpell extends Action with Spell {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = casterClass(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    canCast(unit) && unit.matchups.enemies.nonEmpty && additionalConditions(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Base for single-target and AoE spell casts: walk into range, commit the squadIntent, fire when the spot reconfirms. Subclasses supply only value and thresholds. */
  protected def casterClass       : UnitClass
  protected def tech              : Tech

  def isCaster(unit: UnitInfo): Boolean = casterClass(unit)
  protected def aoe               : Boolean
  protected def castRangeTiles    : Int
  protected def thresholdValue    : Double
  protected def lookaheadPixels   : Int = 0
  protected def pixelWidth        : Int = 96
  protected def pixelHeight       : Int = 96
  protected def bonusSearchPixels : Int = 32

  final def castRangePixels: Int = Maff.x32(castRangeTiles)

  /**
   * Search cap, in tiles: targets further than this from the caster are
   * never picked, so a caster never walks out of its spell range to land
   * a cast. Empty keeps the historical totalRange search (cast range plus
   * bonus margin).
   */
  protected def searchTiles: Option[Double] = None

  /** Lead, in tiles: project moving victims this far along their heading when placing the spell; standing victims stay put. */
  protected def leadTiles: Double = 0.0
  
  protected def valueTarget(target: UnitInfo, caster: FriendlyUnitInfo): Double

  // Box-level veto (storms over our own army): individual values stay
  // soft so a great trade still tempts, but a box the veto rejects never
  // casts no matter how red the neighborhood is.
  protected def vetoBox(units: Iterable[UnitInfo], caster: FriendlyUnitInfo): Boolean = false

  /** Confirm radius, in tiles: a fresh pick this close re-affirms the squadIntent. */
  val intentConfirmTiles: Double = 2.0

  /** Intent expiry, in frames: a spot unreachable this long goes stale. */
  val intentExpiryFrames: Int = 10 * 24

  def hasEnoughEnergy(unit: UnitInfo): Boolean = unit.energy >= tech.energyCost
  def canCast(unit: UnitInfo): Boolean = casterClass(unit) && unit.player.hasTech(tech) && hasEnoughEnergy(unit)
  final override def allowed(unit: FriendlyUnitInfo): Boolean = canCast(unit) && unit.matchups.enemies.nonEmpty && additionalConditions(unit)
  
  protected def additionalConditions(unit: FriendlyUnitInfo): Boolean = true
  
  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    val safeDistance  = Math.max(0, -unit.matchups.pixelsEntangled)
    val totalRange    = safeDistance + 32.0 * castRangeTiles + bonusSearchPixels // The margin is just some encouragement
    val searchRange   = searchTiles.map(tiles => Math.min(totalRange, tiles * 32.0)).getOrElse(totalRange)

    if (aoe) {
      // Committed cast point: out of range we hold the squadIntent and walk to
      // it instead of re-picking every frame; in range we recalculate and
      // cast only a spot that still holds, otherwise the squadIntent dies and
      // the next frame picks a new spot or stands down. The leash keeps
      // the walk short: spots past it are never picked.
      def pick(): Option[Pixel] =
        new SpellTargetAOE().chooseTargetPixel(unit, searchRange, thresholdValue, valueTarget, pixelWidth = pixelWidth, pixelHeight = pixelHeight, projectionFrames = leadTiles * 32.0, vetoBox = vetoBox(_, unit))
      def inCastRange(target: Pixel): Boolean =
        unit.pixelDistanceCenter(target) <= castRangePixels
      unit.agent.spellIntent.filter(_._1 == tech).filterNot(squadIntent => TargetedSpell.intentExpired(With.frame - squadIntent._3, intentExpiryFrames)) match {
        case Some((_, spot, _)) if inCastRange(spot) =>
          pick() match {
            case Some(fresh) if TargetedSpell.confirmSpot(fresh.pixelDistance(spot) * Maff.inv32, intentConfirmTiles) =>
              Commander.useTechOnPixel(unit, tech, fresh)
              onCast(unit, fresh)
              unit.agent.spellIntent = None
            case _ =>
              unit.agent.spellIntent = None
          }
        case Some((_, spot, _)) =>
          moveInRange(unit, spot)
        case None =>
          pick() match {
            case Some(target) if inCastRange(target) =>
              Commander.useTechOnPixel(unit, tech, target)
              onCast(unit, target)
            case Some(target) =>
              unit.agent.spellIntent = Some((tech, target, With.frame))
              moveInRange(unit, target)
            case None =>
          }
      }
    } else {
      val targetUnit = SpellTargetSingle.chooseTarget(unit, totalRange, thresholdValue, valueTarget)
      targetUnit.foreach(target => {
        if (unit.pixelDistanceEdge(target) <= castRangePixels) {
          targetUnit.foreach(Commander.useTechOnUnit(unit, tech, _))
        } else {
          moveInRange(unit, target.pixel)
        }
      })
    }
    UnitControl.claimedIf(! unit.ready)
  }
  
  // Event handler for when the unit issues a cast
  protected def onCast(caster: FriendlyUnitInfo, target: Pixel): Unit = {}

  private def moveInRange(caster: FriendlyUnitInfo, target: Pixel): Unit ={
    if (caster.airborne) {
      caster.agent.decision.set(target)
    } else {
      caster.agent.decision.set(groundApproachPoint(caster, target))
    }
    Commander.move(caster)
  }

  // Grounded casters walk to the nearest ring point in range, not the target itself.
  private def groundApproachPoint(caster: FriendlyUnitInfo, target: Pixel) =
    Maff.minBy(Ring(castRangeTiles).map(target.tile.add).map(_.center))(caster.pixelDistanceTravelling)
}

object TargetedSpell {

  def confirmSpot(distTiles: Double, confirmTiles: Double): Boolean =
    distTiles <= confirmTiles

  def intentExpired(framesSinceIntent: Int, expiryFrames: Int): Boolean =
    framesSinceIntent > expiryFrames

  /**
   * Shared single-target reach pricing (no game access): subjective value
   * discounted by how far out of casting range the shot starts, plus
   * entanglement. Yamato and Lockdown price identically; only their
   * target filters differ.
   */
  def reachValue(targetValue: Double, reachPixels: Double, entangledPixels: Double): Double =
    targetValue / Math.max(1.0, reachPixels + entangledPixels)
}
