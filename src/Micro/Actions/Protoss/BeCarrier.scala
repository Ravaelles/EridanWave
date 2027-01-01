package Micro.Actions.Protoss

import Mathematics.Maff
import Micro.Actions.Action
import Micro.Actions.Combat.Maneuvering.Retreat
import Micro.Actions.Protoss.Carrier._
import Micro.Agency.Commander
import Micro.Targeting.FiltersSituational.{TargetFilterCombatants, TargetFilterVisibleInRange}
import Micro.Targeting.Target
import ProxyBwapi.Orders
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.LightYear


object BeCarrier extends Action {
  
  // Carriers are really finicky and demand their own micro.

  // TODO: Implement Stop-Hold (SH) micro:
  // https://tl.net/forum/brood-war/572188-new-carrier-micro-sh-micro
  // https://tl.net/forum/brood-war/572186-the-age-of-pusagi-new-carrier-micro-trick
  // https://www.youtube.com/watch?v=6W0B0jZEQrc
  // In short: Carrier DPS can be *doubled* if you're not picky about who they're targeting
  // Plan for implementation:
  // 1. Carrier micro test map
  // 2. Extensive visualizations on Carriers
  // Issue grouped commands using Game.issueCommand()
  //
  // Unfortunately BWAPI 4.4 does not support grouped commands for client bots.
  // So this may not be achievable without an API change.
  //
  // On the other hand, similar performance against small units could potentially be achieved by
  // having carriers target different enemies, which would reduce the frequency of carriers having to switch targets.
  
  /** Vuln trigger base margin, in pixels past the threat's
    * weapon-range entry (owner order 2026-12-31): a ground
    * gun this close to entering range already displaces the
    * carrier - widened by the wound bonus at the seam. */
  val vulnTriggerPx: Double = 32.0

  /** Carrier-vuln kernel (pure numbers for the suite): carrier
    * hull with a ground threat whose pixels-to-range sit
    * inside the trigger plus the wound-scaled bonus tiles
    * (carrier.woundPercentBonus(0, 11) at the seam - a whole
    * carrier keeps the old one-tile line, a battered one
    * starts moving guns'-worth of tiles earlier). */
  def carrierVulnApplies(isCarrier: Boolean, pixelsToGetInRange: Double, woundBonusTiles: Double): Boolean =
    isCarrier && pixelsToGetInRange < vulnTriggerPx + woundBonusTiles * 32.0

  override def allowed(unit: FriendlyUnitInfo): Boolean = Protoss.Carrier(unit) && unit.matchups.enemies.nonEmpty

  protected final def isInterceptorActive(interceptor: UnitInfo): Boolean = Seq(Orders.InterceptorAttack, Orders.InterceptorReturn).contains(interceptor.order)

  override protected def perform(unit: FriendlyUnitInfo): Unit = {
    // Avoid changing targets (causes interceptors to not attack)
    // Avoid targeting something leaving leash range
    def target = unit.agent.toAttack
    unit.agent.toAttack = unit
      .orderTarget
      .filter(t => t.alive && t.visible && t.isEnemy && t.pixelDistanceEdge(unit) <= 32.0 * 10.0)
      .orElse(Target.choose(unit, TargetFilterCombatants, TargetFilterVisibleInRange))
      .orElse(Target.choose(unit))

    val interceptorsActive      = unit.interceptors.count(isInterceptorActive) >= 1 + unit.interceptors.count(_.complete) / 2
    val interceptorSafetyMargin = Maff.min(unit.matchups.threats.filterNot(Protoss.Carrier).map(threat => threat.pixelsToGetInRange(unit) - 8 * 32)).getOrElse(LightYear().toDouble)
    val carrierSafetyMargin     = unit.matchups.pixelsEntangled

    // Attack-while-retreating (owner order 2026-12-31): with
    // interceptors already out and a target inside weapon
    // range, the carrier attacks even when the fight verdict
    // says withdraw (CarrierVuln) - interceptors shoot while
    // the hull works away; a naked carrier still retreats.
    val attackSide = unit.agent.shouldFight ||
      (interceptorsActive && target.exists(unit.inRangeToAttack(_)))

    if (attackSide) {
      if (target.isDefined) {
        if (interceptorsActive) {
          val chasePixel = unit.agent.toAttack.get.projectFrames(48)
          val chasingAlready = unit.speedApproaching(chasePixel) > unit.topSpeed / 2
          unit.agent.decision.set(chasePixel)

          // Chase with impunity, or if target is leaving leash range
          if ( ! chasingAlready && (interceptorSafetyMargin > 32 || unit.pixelDistanceEdge(target.get) > 32 * 9)) {
            unit.agent.act("CarrierChase")
            Commander.move(unit)

          // Attack with impunity - buildings in weapon range
          // are attacked even at a negative margin (owner
          // order 2026-12-31: close Missile Turrets were
          // circled forever instead of shelled), but only when
          // the margin-driving threat IS the building itself
          // (review fix): guns behind the turret still open
          // the leash below.
          } else if (interceptorSafetyMargin > 0 ||
            (target.get.unitClass.isBuilding && unit.inRangeToAttack(target.get) &&
              Maff.min(unit.matchups.threats.filter(threat =>
                ! Protoss.Carrier(threat) && threat.id != target.get.id)
                .map(threat => threat.pixelsToGetInRange(unit) - 8 * 32))
                .getOrElse(LightYear().toDouble) > 0)) {
            unit.agent.act("CarrierAttack")
            Commander.attack(unit)

          // Open leash
          } else if (target.get.pixelDistanceEdge(unit) < 32 * 8) {
            Retreat.delegate(unit)
            unit.agent.act("OpenLeash")

          // Hold leash
          } else {
            unit.agent.decision.set(unit.agent.toAttack.map(_.pixel.project(unit.agent.defaultHome, 7.5 * 32)))
            Commander.move(unit)
          }
        } else {
          unit.agent.act("Launch")
          Commander.attack(unit)
        }
      } else {
        WarmUpInterceptors(unit)
        Commander.attackMove(unit)
      }
    } else {
      Retreat(unit)
    }
  }
}
