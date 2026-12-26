package Micro.Actions.Combat.Maneuvering

import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Cloaked-Templar dodge (thin child of the shared back): a Dark
 * Templar that cannot be detected kills in two swipes, so the line
 * steps around the memory instead of rallying or engaging through
 * it. Detected Templar are fought (per answersDetected), undetected
 * ones are always fled - sight range is not detection.
 * Wired at the top of Fight.perform, inside its bands only (act
 * returns false outside them): the storm dodge (Combat.tryDodge,
 * push-driven) keeps its higher pre-gate in Agent.execute, exactly
 * as on f/step-a where AvoidStorm sat above this leg.
 */
object AvoidDarkTemplar {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && (unit.unitClass.isWarrior || unit.isWorker)

  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && (unit.unitClass.isWarrior || unit.isWorker) &&
      AvoidUnseenKillers.nearestKillerSeen(unit, Protoss.DarkTemplar(_)).exists(killer =>
        if (fightableBlade(killer.detected))
          answersDetected(unit.isWorker, Protoss.Zealot(unit), unit.totalHealth, unit.cooldownLeft) &&
            // Detected berth = flee berth (avoidTilesFor): the plain
            // avoidTiles here left workers a 3.5-4.0 tile dead band
            // that entered the dodge leg and fell through unfled.
            unit.tileDistanceEdge(killer) < (if (Protoss.Dragoon(unit)) avoidTilesDragoon(killer.showingBackTo(unit), unit.woundPercentBonus(0.0, 1.5)) else avoidTilesFor(unit.isWorker))
        else if (Protoss.Dragoon(unit))
          unit.tileDistanceEdge(killer) < avoidTilesDragoon(killer.showingBackTo(unit), unit.woundPercentBonus(0.0, 1.5)) + unseenBonusTiles
        else
          unit.tileDistanceEdge(killer) < avoidTilesFor(unit.isWorker) + unseenBonusTiles)

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** The blade kills at melee; the dodge starts one step outside that. */
  val avoidTiles: Double = 4.0

  /**
   * Workers dodge at the dedicated leg's berth (owner order
   * 2026-12-23, cut by a third from 5.5): miners scattered at ~6
   * tiles effective, as if before a nuclear strike, while the
   * blade still had to walk in - at 3.5 (+0.5 unseen bonus) the
   * blade actually closes on the line before workers step out.
   */
  val workerAvoidTiles: Double = 3.5

  def avoidTilesFor(isWorker: Boolean): Double =
    if (isWorker) workerAvoidTiles else avoidTiles

  /**
   * Dragoon berth vs unseen blades (owner order, Goon_v_DT): the
   * observer arrives late, so dragoons outlive the wait by fleeing -
   * always, wounded or whole. A blade showing its back walks away, so
   * three tiles suffice; a blade facing the hull owns the band 4.5 plus
   * the wound bonus (whole 4.5, fully bleeding 6.0).
   */
  val backShownTiles: Double = 3.0
  val dragoonBaseTiles: Double = 4.5

  def avoidTilesDragoon(showingBack: Boolean, woundBonusTiles: Double): Double =
    if (showingBack) backShownTiles else dragoonBaseTiles + woundBonusTiles

  /**
   * Detected-blade answer (owner order, Goon_v_DT): the dodge answers a
   * VISIBLE blade too - workers always run, zealots never do (blades
   * trade blades), other hulls run when already marked (100 hp or less)
   * or when the gun is 7+ frames from firing.
   */
  val detectedHp: Int = 100
  val detectedCooldownFrames: Int = 7

  def answersDetected(isWorker: Boolean, isZealot: Boolean, totalHp: Int, cooldownLeft: Int): Boolean =
    if (isWorker) true
    else if (isZealot) false
    else totalHp <= detectedHp || cooldownLeft >= detectedCooldownFrames

  /** Escape stride, in tiles: straight out, no pathing detours. */
  val fleeTiles: Double = 10.0

  /**
   * Fightable blade (pure flag for the suite, owner order,
   * Steamhammer f10619): a Dark Templar is only ever FOUGHT
   * while detected. In sight but undetected is unseen kill
   * ground - the visible/invisible split read BWAPI sight as
   * fightable and zealots traded swings at air while a blade
   * they could not hit carved the line. Undetected always
   * takes the unseen dodge below, zealots included.
   */
  def fightableBlade(detected: Boolean): Boolean =
    detected

  /** Unseen dodge widening, in tiles (owner order): the allowed
    * distance from an undetected blade grows half a tile on
    * every hull class - memories lie about the exact pixel. */
  val unseenBonusTiles: Double = 0.5

  def act(unit: FriendlyUnitInfo): Boolean = {
    // One worker dodge home (review fix M4): WorkerAvoidDT (latched
    // heart-rally) owns workers and already ran at the top of
    // Fight.perform; this leg is the warrior/dragoon dodge only.
    if (unit.isWorker) return false

    AvoidUnseenKillers.nearestKillerSeen(unit, Protoss.DarkTemplar(_)).exists(killer =>
      if (fightableBlade(killer.detected)) fleeSeen(unit, killer)
      else fleeUnseen(unit, killer))
  }

  private def fleeUnseen(unit: FriendlyUnitInfo, killer: ProxyBwapi.UnitInfo.UnitInfo): Boolean =
    if (Protoss.Dragoon(unit)) fleeDragoon(unit, killer, unseenBonusTiles)
    // Same killer instance enterCondition gated on (review fix):
    // the old avoid() re-picked via the invisible-only pool, so the
    // fled blade could differ from the triggering blade.
    else AvoidUnseenKillers.fleeFrom(unit, killer, avoidTilesFor(unit.isWorker) + unseenBonusTiles, fleeTiles, "AvoidDT")

  private def fleeSeen(unit: FriendlyUnitInfo, killer: ProxyBwapi.UnitInfo.UnitInfo): Boolean =
    if ( ! answersDetected(unit.isWorker, Protoss.Zealot(unit), unit.totalHealth, unit.cooldownLeft)) false
    else if (Protoss.Dragoon(unit)) fleeDragoon(unit, killer)
    else AvoidUnseenKillers.fleeFrom(unit, killer, avoidTilesFor(unit.isWorker), fleeTiles, "AvoidDT")

  private def fleeDragoon(unit: FriendlyUnitInfo, killer: ProxyBwapi.UnitInfo.UnitInfo, extraTiles: Double = 0.0): Boolean =
    AvoidUnseenKillers.fleeFrom(
      unit,
      killer,
      avoidTilesDragoon(killer.showingBackTo(unit), unit.woundPercentBonus(0.0, 1.5)) + extraTiles,
      fleeTiles,
      "AvoidDT")
}
