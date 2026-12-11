package Micro.Actions.Commands

import Lifecycle.With
import Micro.Actions.UnitControl
import Micro.Actions.Action
import Micro.Agency.Commander
import Micro.Actions.Combat.Decisioning.Combat.Dress.DressSnapshot
import Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway.KiteAwayBehavior
import Micro.Actions.Combat.Decisioning.Kiting.KiteProfiles
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.SquadState

object Attack extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canAttack
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  // Dying dragoons never enter Attack (owner order, 1DragWounded):
  // below the contact-survival floor the hull cannot trade contact,
  // so standing to load and shoot donates it - kite or march, never
  // plant. wantsKite below answers the live verdict; this gate owns
  // the hopeless hulls outright.
  private def survivesContact(unit: FriendlyUnitInfo): Boolean =
    ! (Protoss.Dragoon(unit) && unit.totalHealth < KiteProfiles.DragoonVsDragoons.contactHp)
  /**
   * Forming hold (pure flags for the suite, owner order): while the
   * squad sets its formation (drilling or formed-holding) a hull with
   * nothing hittable never walks a far designation out - the feet stay
   * with the line (formation slots when dressed, march feet otherwise)
   * instead of trading the concave for a solo duel. Hulls with
   * something hittable keep their duel outright: designated focus fire
   * never stands down for the pose, and in-range volleys keep flowing
   * through holds. Contact flips the squad to Fighting by itself,
   * retreats never form, and lone hulls keep their duel (nothing to
   * form with).
   */
  def holdsForForming(isForming: Boolean, isLone: Boolean, hasHittable: Boolean): Boolean =
    isForming && ! isLone && ! hasHittable
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.canAttack && unit.agent.toAttack.isDefined && survivesContact(unit) && ! KiteAwayBehavior.wantsKite(unit) && ! formingHoldsAttack(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def allowed(unit: FriendlyUnitInfo): Boolean =
    unit.canAttack && unit.agent.toAttack.isDefined && survivesContact(unit) && ! KiteAwayBehavior.wantsKite(unit) && ! formingHoldsAttack(unit)
  private def formingHoldsAttack(unit: FriendlyUnitInfo): Boolean =
    holdsForForming(
      isForming = unit.squad.exists(squad => {
        val state = SquadState.update(squad, With.frame)
        state == SquadState.FormationPending || state == SquadState.FormationReady
      }),
      isLone = DressSnapshot.isLone(unit),
      hasHittable = unit.matchups.targetsInRange.nonEmpty)

  /** Healthy-volley floor, in total HP (owner order, 16Drag_v_16Drag):
    * a hull healthier than this never donates loaded volleys to a march
    * - it plants and spends instead. Below it the kite and the duel
    * keep their verdicts about yielding ground. */
  val healthyVolleyHp: Int = 80

  /**
   * Plant instead of chasing (pure flags for the suite, owner order,
   * 16Drag_v_16Drag): a healthy loaded dragoon whose designated victim
   * walks far while a warrior stands hittable holds and spends instead
   * of marching past the volley - the designated pick stays (focus is
   * never re-pointed), but the gun answers what it can hit. Chases,
   * retreats and masonry walks keep today's legs.
   */
  def plantsInsteadOfChasing(isDragoon: Boolean, totalHealth: Int, cooldownLeft: Int, shouldFight: Boolean, designatedBeyondTiles: Double, hasHittableWarrior: Boolean): Boolean =
    isDragoon && totalHealth > healthyVolleyHp && cooldownLeft <= 0 && shouldFight &&
      designatedBeyondTiles > Micro.Actions.Combat.Decisioning.Combat.EngageAdvance.forcedAttackTiles && hasHittableWarrior

  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    // Plant instead of chasing past the shot (owner order): a healthy
    // loaded dragoon whose designated victim walks far while a warrior
    // stands hittable holds and spends instead of marching past the
    // volley - Move orders never shoot, so the walk donates every shot
    // until a chase re-points it. Scouts and suicide missions keep
    // their orders; the walk resumes on its own once the gun cools.
    if ( ! unit.agent.isScout && ! Tactic.Squads.Decisions.SuicideMission.assign(unit) && plantsInsteadOfChasing(
      Protoss.Dragoon(unit),
      unit.totalHealth,
      unit.cooldownLeft,
      unit.agent.shouldFight,
      unit.agent.toAttack.map(t => unit.pixelsToGetInRange(t) * Mathematics.Maff.inv32).getOrElse(Double.PositiveInfinity),
      unit.matchups.targetsInRange.exists(_.unitClass.isWarrior))) {
      Commander.hold(unit)
      Debugging.Probe.note("Plant", unit.id, "plantchase")

      return UnitControl.claimedIf( ! unit.ready)
    }

    Commander.attack(unit)

    UnitControl.claimedIf(! unit.ready)
  }
}
