package Micro.Actions.Combat.Decisioning.Kiting

import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Lifecycle.{Enemy, With}
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Combat.Shared.{VolleyHold}

/**
 * Kite verdict (owner order, rule 11): one place that answers whether
 * THIS hull kites THIS frame, and as what. The legs only execute.
 *
 * - Kite(packMelee): fighting withdrawal; true when the press sits on
 *   the pack, false when this hull alone is chased.
 * - HoldVolley: plant the loaded (or dying) volley instead of yielding.
 * - HoldGround: hold the firing position at the rim.
 * - HoldShot: a committed chaser met with a nearly-ready gun is a free
 *   shot, never a reason to yield.
 * - StandDown: no kite leg owns the frame; the next stage decides.
 */
sealed trait KiteVerdict

final case class Kite(packMeleeNearby: Boolean) extends KiteVerdict

case object HoldVolley extends KiteVerdict

case object HoldGround extends KiteVerdict

case object HoldShot extends KiteVerdict

case object StandDown extends KiteVerdict

object KiteDecision {

  /** Cooling formation hold, in frames (owner order): past twelve frames
    * on the gun the hull holds its formation slot instead of kiting
    * away - ten frames per volley in line beat ten frames running
    * from it, while the gun reloads anyway. */
  val formationHoldCooldown: Int = 12

  /** Cooling formation hold, in total HP (owner order): below sixty the
    * hull repositions out of range instead - hit points never come
    * back, so a holed hull spends nothing standing. */
  val formationHoldHp: Int = 60

  /** Cooling formation hold, in tiles (owner order): no melee inside
    * this means standing costs nothing - a blade in the band owns the
    * frame instead, and the duel keeps contact anyway. */
  val formationHoldMeleeTiles: Double = 2.3

  /**
   * Cooling formation hold (pure numbers for the suite, owner order):
   * a healthy cooling gun with no melee on top stands its slot down
   * instead of kiting - KiteAway routes to Formation here, to
   * Reposition everywhere the wound bars own. Longer guns keep their
   * plant and closing hydras keep their press: both predate the hold.
   */
  def holdsCoolingFormation(
    pvzDuel: Boolean,
    pvpRules: Boolean,
    hasVictim: Boolean,
    cooldownLeft: Int,
    totalHp: Int,
    nearestMeleeTiles: Double,
    outrangedVictim: Boolean,
    hydraClosing: Boolean): Boolean =
    (pvzDuel || pvpRules) && hasVictim && cooldownLeft > formationHoldCooldown &&
      totalHp >= formationHoldHp && nearestMeleeTiles > formationHoldMeleeTiles &&
      ! outrangedVictim && ! hydraClosing

  /** Stripped-shield kite floor, in frames (owner order, 15Drag_v_16Drag):
    * a gun this empty never stands its slot - the next trade kills. */
  val strippedKiteCooldownFrames: Int = 8

  /**
   * Stripped-shield yield (pure flags for the suite, owner order,
   * 15Drag_v_16Drag): a dragoon in a pure dragoon mirror down to
   * near-dead shields with an emptying gun and a designated victim
   * yields instead of standing - whatever held the frame above owned
   * healthy guns, never a hull one trade from death.
   */
  def kitesStrippedShields(
    isDragoon: Boolean,
    mirrorDuel: Boolean,
    shieldPoints: Int,
    maxShields: Int,
    nearDeadShields: Int,
    cooldownLeft: Int,
    hasVictim: Boolean): Boolean =
    isDragoon && mirrorDuel && maxShields > 0 && shieldPoints <= nearDeadShields &&
      cooldownLeft >= strippedKiteCooldownFrames && hasVictim

  /**
   * Kite verdict (owner order, rule 11): one ordered place that answers
   * whether THIS hull yields THIS frame, and as what. Each question
   * below owns its branches - cooldown bars, entry gates, absolutes,
   * posture holds, the duel close; the first answer wins, in ladder
   * order. The legs only execute.
   */
  def decide(dragoon: DragoonDuel, zealot: ZealotDuel, f: KiteSituation): KiteVerdict = {
    val scope = DuelScope.read(f.raceZerg, f.raceTerran, f.foeZergUnits, f.foeProtossDuelists)
    // Confirmed press (owner order): yielding ground needs an enemy
    // inside three and a half tiles that can attack us with the bonus -
    // yielding to unthreatening proximity donates it for free. Holds
    // plant their volleys regardless; only the yield is gated.
    KiteCooldownBars.bar(dragoon, scope.zergRules, scope.pvpRules, f)
      // Ling absolute (owner order, Drag_v_LingsUpg): a PvZ dragoon
      // pressed by lings kites while the gun needs work - health never
      // stands the trade, only full shields with triple local eval do.
      // Second on purpose: the bar above already yields every press it
      // owns; this catches everything cooling it stands down.
      .orElse(if (f.isDragoon && scope.zergRules && KitePress.kitesLingsAbsolute(
        f.cooldownLeft, f.lingClose33 || f.lingChase, f.shieldWound, f.localSkimRatio))
        Some(Kite(packMeleeNearby = f.hasMeleeNearby)) else None)
      .orElse(KiteEarlyHold.hold(f))
      // Shield kite, below the early hold (owner order, 16Drag_v_16Drag):
      // the committed chaser keeps its pinned hold above; everything
      // else cooling and half-shield yields instead of trading.
      .orElse(KiteCooldownBars.shieldBar(dragoon, scope.zergRules, scope.pvpRules, f))
      .orElse(KiteEntryGates.gate(dragoon, scope.zergRules, scope.pvpRules, scope.terranPure, f))
      .orElse(KiteAbsolutes.flee(dragoon, f))
      .orElse(KitePosture.hold(dragoon, scope.zergRules, scope.pvpRules, scope.terranPure, f))
      // Cooling formation hold (owner order): a healthy cooling gun
      // with no melee on top stands its slot down instead of kiting -
      // KiteAway routes to Formation here, to Reposition everywhere
      // the wound bars own. Sits below every hold on purpose: rims,
      // volleys, flees and committed chasers keep their frames, and
      // below the bars: presses already claimed their Kites above.
      // Only the duel-close escape yields to the slot. Terran keeps
      // today's legs.
      .orElse(if (f.isDragoon && KiteDecision.holdsCoolingFormation(
        scope.zergRules, scope.pvpRules, f.hasVictim, f.cooldownLeft, f.totalHealth,
        f.nearestMeleeTiles, f.outrangedVictim, f.hydraClosing)) Some(StandDown) else None)
      .orElse(KiteDuelClose.duel(dragoon, zealot, scope.zergRules, scope.pvpRules, scope.terranPure, f))
      .map {
        case k @ Kite(_) if ! KitePress.kitesLingsAbsolute(
          f.cooldownLeft, f.lingClose33 || f.lingChase, f.shieldWound, f.localSkimRatio) &&
          ! KitePress.confirmsPress(f.nearestEnemyTiles, f.enemyCanAttackWithBonus, f.hydraClosing, f.cooldownLeft, f.shieldWound) => StandDown
        case other => other
      }
      .map {
        // Loaded plant (owner order, 1Drag_v_1Zeal): a hot loaded gun
        // what it can hit, never into an approach (the duel below owns
        // that), and never past a blown slowlot margin (the kite owns
        // those frames until the blade is past the release) or a
        // slowlot crowd (the pack owns those frames until it thins) -
        // unless the volley kills (owner order, Drag_v_Zeal grind): a
        // dead foe answers nothing, so the finisher spends through
        // both vetoes instead of kiting the kill away - or the pack
        // stands formed behind it (same order): a blown margin with
        // two live dragoon mates plants instead of kiting, the press
        // shared and their volleys finishing what one hull starts.
        // Mateless hulls never read the pack plant, so the 1v1 bar
        // cannot move; the crowd veto stays for every non-killing
        // volley. Cooling contact never reaches this map: the bar
        // above already holds the kite through it. Below the contact
        // survival floor the plant never binds either (owner order,
        // 1DragWounded): a hull that cannot survive contact donates
        // standing - the wounded kite owns those frames from the first
        // tick instead.
        case Kite(_) if f.isDragoon && f.totalHealth >= dragoon.contactHp && KiteVolley.plantsLoadedVolley(f.cooldownLeft, f.totalHealth, f.hasVictim, f.hasHittable) &&
          (f.finisherReady || (! f.crowdedHold && ( ! f.marginHold || KiteVolley.plantsWithPack(f.dragoonMatesCount)))) => HoldVolley
        // Unthreatening duel (owner order, DragZeal): past two tiles a
        // melee duelist that stands still or looks away past seventy
        // degrees is not pressing - the duel below owns the frame
        // (shoot or close) instead of yielding ground for free. Runs
        // after the plant above, so a loaded gun still spends first;
        // cooling hulls stand down instead of kiting air. Inside the
        // band, ranged victims and non-dragoons keep today's legs.
        // Never inside a blown veto or a live press: a still blade
        // inside the margin or the crowd is mid-swing, not disengaged -
        // the veto owns those frames until the press falls past the
        // release. Hydras closing and guns nearby veto the same way: a
        // still zealot beside a real press never stands the kite down.
        case Kite(_) if ! f.marginHold && ! f.crowdedHold && ! f.hydraClosing && ! f.gunsNear && KiteEscape.holdsUnthreatening(f.isDragoon, f.attackingMelee, f.nearestEnemyTiles, f.victimStill, f.victimFacingAway) => StandDown
        // Duo survival plant (owner order, 2Drag_v_3Zeal): a duo's hull
        // with its one live mate plants the loaded volley with the pack
        // instead of kiting alone into sequential 1v2s - one mate is the
        // whole pack here, and shared volleys flip the math where lone
        // kites donate it one hull at a time. The finisher spends through
        // the vetoes like the pack plant above; mateless and crowded
        // hulls keep their frames. Mirror duels only: the ling absolute
        // and the hydra press keep their own frames elsewhere.
        case Kite(_) if scope.pvpRules && f.isDragoon && KiteVolley.plantsLoadedVolley(f.cooldownLeft, f.totalHealth, f.hasVictim, f.hasHittable) &&
          KiteVolley.plantsDuoWithMate(f.dragoonMatesCount) &&
          (f.finisherReady || (! f.crowdedHold && ! f.marginHold)) => HoldVolley
        // Fresh loaded gun (owner order, 2Drag_v_3Zeal): shields at most
        // scratched and the gun loaded means shoot, never kite - a hull
        // that can spend its volley spends it instead of yielding ground
        // it could shoot from, holds and margins notwithstanding. Mirror
        // duels only: hydras and lings keep their own frames.
        case Kite(_) if scope.pvpRules && f.isDragoon && f.shieldWound <= dragoon.loadedPlantShieldWound && KiteVolley.plantsLoadedVolley(f.cooldownLeft, f.totalHealth, f.hasVictim, f.hasHittable) => HoldVolley
        case other => other
      }
      .map {
        // Stripped-shield yield (owner order, 15Drag_v_16Drag): a
        // dragoon in a pure dragoon mirror down to near-dead shields
        // with an emptying gun yields instead of standing - the holds
        // above only stand healthy guns and the press confirmation only
        // sees blades. Loaded plants keep their frames (they need a
        // loaded gun the stripped hull never has), so this sits last.
        case StandDown if KiteDecision.kitesStrippedShields(
          f.isDragoon,
          dragoon == KiteProfiles.DragoonVsDragoons,
          f.shieldPoints,
          f.maxShields,
          dragoon.nearDeadShields,
          f.cooldownLeft,
          f.hasVictim) =>
          Debugging.Probe.note("StrippedKite", f.unitId, f.shieldPoints + "sh cd" + f.cooldownLeft)
          Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear)
        case other => other
      }
      .getOrElse(StandDown)
  }
}
