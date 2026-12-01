package Micro.Actions.Combat.Decisioning.Combat

import Micro.Actions.Combat.Decisioning.Kiting.KiteEngine
import Tactic.Squads.Decisions.MotionVerdict

/**
 * Engage advance for postureless squads (pure modes, no game access):
 * the duel reads the latched feet-owner instead of the raw consensus,
 * so a held duel rides through the sim seesaw instead of flapping the
 * march and the duel every other frame (StandAndFire/March till death).
 * Withdraw never duels on the way out; Dress and the open march keep
 * the old consensus gate untouched.
 */
object EngageAdvance {

  def posturelessAdvance(held: MotionVerdict.Mode, fightConsensus: Boolean, marchHome: Boolean): Boolean =
    held match {
      case MotionVerdict.Duel     => ! marchHome
      case MotionVerdict.Withdraw => false
      case _                      => fightConsensus && ! marchHome
    }

  /**
   * Outlier rally yields on a held withdraw (pure mode, no game access):
   * the bus latched the feet to the retreat, so the march home owns the
   * frame - rallying to the live centroid behind its back re-aims every
   * switch and stands the hull under fire (Zeal_v_Zeal--2 f249-275:
   * Retreat/AdvanceGate flap at 50/50, 2 kills vs 10 when the same map
   * fought instead of withdrawing). Drill, duel and open-march holds
   * keep the rally untouched.
   */
  def outlierRallyStandsDown(held: MotionVerdict.Mode): Boolean =
    held == MotionVerdict.Withdraw

  /**
   * Arrived holds break on live contact (pure mode, no game access):
   * a hull that reached its drill terminus or its rally home holds
   * only pre-contact - standing on HoldPosition while lings chew it
   * donates the hull (Drag_v_LingsUpg DEATHWATCH: holds at f12/f29 with
   * AttackUnit orders from f15). Under live fire the feet keep moving
   * (march at the terminus, walk through home); the duel takes over
   * once the squad releases the drill. A hull that has not moved for
   * two frames never holds either (owner order): parking it on Hold
   * freezes stale termini and pockets into timeouts instead.
   * Immobile hulls keep today's hold (callers fold canMove in).
   */
  def shouldHoldOnArrival(hasLiveContact: Boolean, movedRecently: Boolean, outgunsBadly: Boolean, armedNear: Boolean): Boolean =
    ! hasLiveContact && movedRecently && ! outgunsBadly && armedNear

  /**
   * Outgun release (pure numbers for the suite): at half as much again
   * our skim the line walks instead of posing - holding a won fight
   * donates nothing, and an empty belt needs no brace. No battle read
   * counts as no odds either way.
   */
  val outgunRatio: Double = 1.5
  def outgunsBadly(usSkim: Double, foeSkim: Double): Boolean =
    usSkim > 0 && (foeSkim <= 0 || usSkim / foeSkim >= outgunRatio)

  /**
   * Visible chase (pure modes for the suite): on UMS a targetless
   * warrior with a visible enemy walks the nearest one down instead of
   * marching at the squad goal or roaming ghosts - the duel declined,
   * the dress does not own the frame. Ladder columns ride the march;
   * retreating hulls keep theirs.
   */
  def shouldChaseVisible(
    umsMode: Boolean,
    isWarrior: Boolean,
    hasTarget: Boolean,
    hasVisibleEnemy: Boolean,
    dressEligible: Boolean,
    retreating: Boolean): Boolean =
    umsMode && isWarrior && ! hasTarget && hasVisibleEnemy && ! dressEligible && ! retreating

  /**
   * Local chase (owner order, ZDZD grind): a dragoon whose designated
   * victim sits out of range walks the nearest visible foe down
   * instead of standing its volley down or marching home to mill -
   * focus is already broken for a hull that cannot reach it (measured
   * 16/17 loaded frames withheld). UMS-only like the targetless chase;
   * one-touch hulls keep the kite (no suicide chases into contact);
   * the chase band keeps it local, never a march across the map.
   */
  def shouldChaseLocal(
    umsMode: Boolean,
    isDragoon: Boolean,
    designatedInRange: Boolean,
    nearestFoeTiles: Double,
    chaseTiles: Double,
    totalHp: Int,
    nearestMeleeTiles: Double,
    dressEligible: Boolean,
    retreating: Boolean): Boolean =
    umsMode && isDragoon && ! designatedInRange && nearestFoeTiles <= chaseTiles &&
      ! dressEligible && ! retreating &&
      ! (totalHp < KiteEngine.oneTouchHp && nearestMeleeTiles <= KiteEngine.oneTouchTiles)
}
