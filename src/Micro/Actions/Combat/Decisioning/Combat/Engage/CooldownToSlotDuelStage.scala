package Micro.Actions.Combat.Decisioning.Combat.Engage

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.Combat.Decisioning.Combat.Dress.ApproachEnemyFormation
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.DispatchBand
import Utilities.Latch

/**
 * Cooldown rejoin (owner order): a cooling dragoon ahead of its
 * formation slot walks home instead of dueling alone - an empty gun
 * has no business starting a duel ahead of the line. Kite owns every
 * frame it claims (Kite phase runs first); the duel owns every frame
 * this declines. Dragoons only: blades brawl, casters escort, retreats
 * march home. Committed duelists keep their duel on ladder; on UMS
 * every warrior is blanket-committed, so the flag carries no per-hull
 * meaning there.
 */
private[Decisioning] object CooldownToSlotDuelStage extends BehaviorStage("CooldownToSlot", DispatchBand.Medium, UnitIntentionReason.Formation) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Dragoon(unit) && unit.canMove
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Rejoin floor, in cooldown frames (owner order): only guns this
    * empty walk home - a nearly loaded gun spends instead of yielding.
    * Ten frames keeps the walk frequent: cooling vanguards belong home,
    * dueling empties donate the grind (A/B: fifteen lost it). */
  val rejoinCooldownFrames: Int = 10

  /** Rejoin gap, in tiles (owner order): only hulls this far from their
    * slot walk home - breathing inside the band is the line, not a
    * donation. Measured center to center, like the rally band. */
  val rejoinSlotTiles: Double = 1.5

  /**
   * Live-duel gate (pure flags for the suite, owner order): only a
   * designated live victim that is no masonry bills the walk home - a
   * hull chewing a building keeps chewing instead of donating the
   * chew for a walk, and a victimless hull belongs to the march.
   */
  def duelsLiveTarget(targetAlive: Boolean, targetIsBuilding: Boolean): Boolean =
    targetAlive && ! targetIsBuilding

  /**
   * Rejoin gate (pure numbers for the suite): cooling past the floor
   * and ahead of the slot past the gap - behind hulls advance through
   * the formation instead, loaded hulls spend where they stand.
   */
  def shouldRejoin(ownFoeTiles: Double, slotFoeTiles: Double, slotDistTiles: Double, cooldownLeft: Int): Boolean =
    cooldownLeft >= rejoinCooldownFrames && slotDistTiles >= rejoinSlotTiles && ownFoeTiles < slotFoeTiles

  /** Release gap, in tiles: arrived hulls hold their slot instead of
    * milling around it - the walk ends inside half a tile. */
  val rejoinReleaseTiles: Double = 0.5

  /** Release floor, in cooldown frames: a nearly loaded gun belongs to
    * the duel again, not to the walk home. */
  val rejoinReleaseCooldown: Int = 6

  private val rejoining = new Latch

  /**
   * Latched rejoin (per-unit state): once the walk home starts it holds
   * until the slot is reached, the gun nearly loads, or the hull stops
   * being ahead - a hull breathing on the entry band must not trade
   * frames with a fresh designation every other tick. The pure gate
   * above stays for callers that decide; this holds the walk.
   */
  def shouldHoldRejoin(unitId: Int, ownFoeTiles: Double, slotFoeTiles: Double, slotDistTiles: Double, cooldownLeft: Int): Boolean =
    rejoining(
      unitId,
      fires = shouldRejoin(ownFoeTiles, slotFoeTiles, slotDistTiles, cooldownLeft),
      releases = slotDistTiles < rejoinReleaseTiles || cooldownLeft < rejoinReleaseCooldown || ownFoeTiles >= slotFoeTiles,
      initial = false)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    if (unit.agent.isScout || (unit.agent.commit && ! With.umsMode) || combat.shouldRetreat) return UnitControl.Declined

    // Live-duel gate (owner order): DesignatedAttack and Attack must
    // never overrule the walk home - so the walk only yields to frames
    // with no live non-masonry duel of their own. The stage already
    // claims first in the Close phase and latches the walk; this keeps
    // the gate from ever opening one for them.
    if ( ! duelsLiveTarget(combat.target.exists(_.alive), combat.target.exists(_.unitClass.isBuilding))) return UnitControl.Declined

    ApproachEnemyFormation.crescentSlotFor(unit).foreach(slot => {
      val anchor = Maff.minBy(unit.matchups.threats.view.filter(t =>
        t.likelyStillThere && t.unitClass.isWarrior))(
        unit.pixelDistanceEdge(_)).getOrElse(return UnitControl.Declined)
      val ownFoeTiles = unit.pixelDistanceEdge(anchor) * Maff.inv32
      val slotFoeTiles = slot.pixelDistance(anchor.pixel) * Maff.inv32
      val slotDistTiles = unit.tileDistanceCenter(slot)
      if ( ! shouldHoldRejoin(unit.id, ownFoeTiles, slotFoeTiles, slotDistTiles, unit.cooldownLeft)) return UnitControl.Declined

      unit.agent.decision.set(slot)
      combat.maneuvers.move()
      unit.agent.act("CooldownToSlot")

      return UnitControl.Claimed
    })

    UnitControl.Declined
  }
}
