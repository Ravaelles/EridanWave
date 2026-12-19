package Micro.Actions.Combat.Decisioning.Combat.Technique

import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.Combat.Decisioning.Combat.Shared.{AlwaysAttackInRange, StandingSwing}
import Micro.Actions.Combat.Decisioning.Skirmish.DragoonMineDefuseBehavior
import Micro.Actions.Combat.Maneuvering.{AvoidDarkTemplar, DefendBaseFromDT}
import Micro.Targeting.WallIn
import Micro.Actions.Combat.Maneuvering.AvoidLurkers
import Micro.Actions.Combat.Maneuvering.AvoidStorm
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Utilities.DispatchBand

/**
 * Top priority (owner order): survival reflexes and opportunistic shots
 * outrank every duel, dress and march - a hull standing in a storm
 * cell, a warrior stepping onto a remembered burrowed Lurker or a
 * remembered cloaked Templar, a dragoon stepping on a detected mine,
 * or a grounded warrior with a hittable air victim never waits for the
 * phase table. Squad or squadless: the template consults the same
 * gates, so lone hulls get the same protection. Pure legs decide; this
 * only orders them first. Both unseen-killer dodges stood here before
 * the FightFlow split (Nov 14 wiring, lost Dec 6) - this restores them
 * in their old order, storm keeps its seat.
 */
private[Decisioning] object TopPriorityStage extends BehaviorStage("TopPriority", DispatchBand.High, UnitIntentionReason.Dodge) {
  // Never reported as a behavior (owner order, Steamhammer phantom
  // TopPriority): every leg below names its concrete class - the
  // dodges credit their own names, the shots go through
  // NearestShot's label - so this stage's name never stamps a trace.
  override protected def reportStageName: Boolean = false

  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  // Any hull may need saving: the legs gate who and how below.
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    if (AvoidStorm.act(unit)) return UnitControl.Claimed

    // Base defense vs DT (owner order, BetaStar f8219 flap): a
    // visible enemy Templar this close to our buildings is
    // attacked by every cooling warrior outright - above the
    // dodge below, so home buildings never trade frames with
    // formation dress while the blade works the mineral line.
    if (DefendBaseFromDT.act(unit)) return UnitControl.Claimed

    if (AvoidDarkTemplar.act(unit)) return UnitControl.Claimed

    if (AvoidLurkers.act(unit)) return UnitControl.Claimed

    // Wall-in claim restored (owner order, PvP wall stall):
    // breaking a walled natural is its own fight - the cannons
    // poison every evaluation below this leg, and EngageCore is
    // phase-bound (state-exclusive dispatch never consults it in
    // Advancing/Dress states, where wall dragoons posed on slots
    // and stood doing nothing). The verdict owns the frame
    // outright inside its band again; creep steps 0.35 tiles at
    // the nearest ground enemy every ready frame, and the
    // terminal ProtossWallInIdle claims whatever the verdict
    // declined inside the mission zone.
    if (WallIn.act(unit).claimed) return UnitControl.Claimed

    if (DragoonMineDefuseBehavior.run(unit)) return UnitControl.Claimed

    if (AlwaysAttackInRange.run(unit, combat.shouldRetreat, advance)) return UnitControl.Claimed

    // Standing swing (owner order, BetaStar): a hull the cohesion
    // recall would walk home with a hittable enemy already inside
    // its weapon reach attacks that enemy instead of presenting
    // its back to the centroid - in every gait, march included.
    if (StandingSwing.run(unit, combat.shouldRetreat)) return UnitControl.Claimed

    UnitControl.Declined
  }
}
