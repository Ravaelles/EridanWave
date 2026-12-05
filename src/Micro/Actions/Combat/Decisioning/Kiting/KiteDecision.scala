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
      .orElse(KiteEarlyHold.hold(f))
      .orElse(KiteEntryGates.gate(dragoon, scope.zergRules, scope.pvpRules, scope.terranPure, f))
      .orElse(KiteAbsolutes.flee(dragoon, f))
      .orElse(KitePosture.hold(dragoon, scope.zergRules, scope.pvpRules, scope.terranPure, f))
      .orElse(KiteDuelClose.duel(dragoon, zealot, scope.zergRules, scope.pvpRules, scope.terranPure, f))
      .map {
        case k @ Kite(_) if ! KiteEngine.confirmsPress(f.nearestEnemyTiles, f.enemyCanAttackWithBonus, f.hydraClosing, f.cooldownLeft, f.shieldWound) => StandDown
        case other => other
      }
      .map {
        // Loaded plant (owner order, 1Drag_v_1Zeal): a hot loaded gun
        // with something hittable plants instead of kiting - but only
        // what it can hit, never into an approach (the duel below owns
        // that), and never past a blown slowlot margin (the kite owns
        // those frames until the blade is past the release) or a
        // slowlot crowd (the pack owns those frames until it thins) -
        // unless the volley kills (owner order, Drag_v_Zeal grind): a
        // dead foe answers nothing, so the finisher spends through
        // both vetoes instead of kiting the kill away. Cooling contact
        // never reaches this map: the bar above already holds the kite
        // through it.
        case Kite(_) if f.isDragoon && (f.finisherReady || ( ! f.marginHold && ! f.crowdedHold)) && KiteEngine.plantsLoadedVolley(f.cooldownLeft, f.totalHealth, f.hasVictim, f.hasHittable) => HoldVolley
        case other => other
      }
      .getOrElse(StandDown)
  }
}
