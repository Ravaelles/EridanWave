package Micro.Actions.Combat.Decisioning.Combat.Engage

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat}
import Micro.Actions.Combat.Decisioning.Combat.Close.{IdleEngageBehavior, SuicideEngageBehavior}
import Micro.Actions.UnitControl
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Tactic.Squads.MarchOrders
import Utilities.{DispatchBand}

/**
 * Terminal: claim value moot, nothing follows. Any hull the duel
 * leaves behind cools down through it. The old HoldLine advancer is
 * gone, merged into the Formation governor: one line, one stepper.
 */
private[Decisioning] object CoolingSlideDuelStage extends BehaviorStage("CoolingSlide", DispatchBand.Low, UnitIntentionReason.Duel) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  // Any hull the duel leaves behind cools down through here: the
  // terminal claims for everyone, the maneuver handles the rest.
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    // CoolingSlide stands down vs Zerg (owner order): the slide is
    // kill-switched anyway, and the empty terminal claim only signs
    // the name over an abstaining duel - in PvZ that label hid the
    // real Abuse-Retreat dither for hundreds of frames. Decline
    // outright so the chain shows who owns the frame instead.
    if (With.enemies.exists(_.isZerg)) return UnitControl.Declined
    // ... and vs Terran (owner order): same empty claim, same story -
    // the forward/back march of dragoons under shells belongs to the
    // advance-vs-rally flap and the abstaining duel, never to a slide
    // that issues nothing. The chain names the owners instead.
    if (With.enemies.exists(_.isTerran)) return UnitControl.Declined
    // Outlier rally (owner order): the march sent this hull home to
    // the pack - far ahead fighting alone while the pack's heart is
    // still clean. Brawl and Charge stood down above, so the terminal
    // walks home to the pack centroid instead of sliding at the
    // target: sliding fights alone and splits the army in half,
    // rallying reforms the line. Arrival hands back (owner order,
    // DragZeal statue): an arrived hull falls through to the legs
    // below instead of holding - the hold posed it under fire while
    // the duel above had already stood down for it. Templars never
    // rally: the escort owns their feet (march side), so the duel
    // stands down instead of yo-yoing home against it.
    if ( ! Protoss.HighTemplar(unit) && Tactic.Squads.MarchOrders.outlierNeedsRally(unit)) {
      val home = unit.squad.map(_.centroidGround).getOrElse(unit.pixel)
      // Owner order: the rally label carries the whole-tile
      // distance to the goal, same reading as the march label.
      unit.agent.act(f"RallyingToPack(${(unit.pixelDistanceCenter(home) * Maff.inv32).toInt})")
      // The outer arrival guard owns the handover: a leg that runs
      // always walks - the hold below only stood arrived hulls down.
      unit.agent.forceTo(home)
      combat.maneuvers.move()

      return UnitControl.Claimed
    }

    if (SuicideEngageBehavior.run(unit) || IdleEngageBehavior.run(unit)) UnitControl.Claimed
    else UnitControl.Declined
  }
}
