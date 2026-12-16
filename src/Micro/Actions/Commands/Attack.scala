package Micro.Actions.Commands

import Lifecycle.With
import Mathematics.Maff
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
  /**
   * Unsupported solo chase (pure flags for the suite, owner order): past
   * eight tiles from the squad centroid AND past three from its own slot
   * with no friendly warrior inside one tile, the hull never chases a
   * designation out - an unsupported solo duel donates the hull while
   * the line fights elsewhere. Slotted hulls spend where they stand,
   * hulls with company are not alone, squadless hulls keep today's
   * duel (no pack to measure against).
   */
  val alonePackTiles: Double = 8.0
  val aloneSlotTiles: Double = 3.0
  val aloneMateTiles: Double = 1.0
  def holdsAloneFarFromPack(hasSquad: Boolean, distCentroidTiles: Double, distSlotTiles: Double, mateTiles: Double): Boolean =
    hasSquad && distCentroidTiles > alonePackTiles && distSlotTiles > aloneSlotTiles && mateTiles > aloneMateTiles
  /**
   * No-consensus hold (pure flags for the suite, owner order): a squad
   * that voted not to fight rallies instead of dueling - a straggler
   * chasing a designation out while the pack rallies home donates
   * itself alone. Squadless hulls have no consensus to read.
   */
  def holdsWithoutConsensus(hasSquad: Boolean, consensus: Boolean): Boolean =
    hasSquad && ! consensus
  /**
   * Disowned fight holds the attack (pure flags for the suite, owner order):
   * a hull whose own intent disowns fighting never attack-moves - scouts,
   * builders and repairers walk their own feet instead of charging a
   * designation the duel will not honor.
   */
  def holdsWithoutFight(canFight: Boolean): Boolean =
    ! canFight
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.squadIntent.canFight && unit.canAttack && unit.agent.toAttack.isDefined && survivesContact(unit) && ! KiteAwayBehavior.wantsKite(unit) && ! formingHoldsAttack(unit) && ! farFromPackHoldsAttack(unit) && ! consensusHoldsAttack(unit) && ! intentHoldsAttack(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def allowed(unit: FriendlyUnitInfo): Boolean =
    unit.squadIntent.canFight && unit.canAttack && unit.agent.toAttack.isDefined && survivesContact(unit) && ! KiteAwayBehavior.wantsKite(unit) && ! formingHoldsAttack(unit) && ! farFromPackHoldsAttack(unit) && ! consensusHoldsAttack(unit) && ! intentHoldsAttack(unit)
  private def formingHoldsAttack(unit: FriendlyUnitInfo): Boolean =
    holdsForForming(
      isForming = unit.squad.exists(squad => {
        val state = SquadState.update(squad, With.frame)
        state == SquadState.FormationPending || state == SquadState.FormationReady
      }),
      isLone = DressSnapshot.isLone(unit),
      hasHittable = unit.matchups.targetsInRange.nonEmpty)
  /**
   * Unsupported-solo hold (thin game seam over the pure kernel): past
   * eight tiles from the centroid and past three from its own slot with
   * no friendly warrior inside one tile, the chase stands down whatever
   * the duel says - the march owns lone feet through the rally, slotted
   * feet through the dress. Squadless hulls keep today's duel.
   */
  private def farFromPackHoldsAttack(unit: FriendlyUnitInfo): Boolean = {
    val home = unit.squad.map(squad => if (unit.flying) squad.centroidAir else squad.centroidGround)
    holdsAloneFarFromPack(
      hasSquad = unit.squad.isDefined,
      distCentroidTiles = home.map(h => unit.pixelDistanceCenter(h) * Maff.inv32).getOrElse(Double.PositiveInfinity),
      distSlotTiles = unit.stationEngage.map(station => unit.pixelDistanceCenter(station) * Maff.inv32).getOrElse(Double.PositiveInfinity),
      mateTiles = unit.squad.flatMap(squad =>
        Maff.minBy(squad.units.view.filter(o => o != unit && o.alive && o.unitClass.isWarrior))(
          o => unit.tileDistanceCenter(o.pixel)).map(mate => unit.tileDistanceCenter(mate.pixel))).getOrElse(Double.PositiveInfinity))
  }
  /**
   * No-consensus hold (thin game seam over the pure kernel): the squad
   * voted not to fight, so no hull chases a designation out from it -
   * the rally owns every foot until consensus returns. Squadless hulls
   * keep today's duel.
   */
  private def consensusHoldsAttack(unit: FriendlyUnitInfo): Boolean =
    holdsWithoutConsensus(
      hasSquad = unit.squad.isDefined,
      consensus = unit.squad.forall(_.fightConsensus))

  /**
   * Disowned-fight hold (thin game seam over the pure kernel): a hull
   * whose own intent disowns fighting never attack-moves - the scout
   * walks its mission instead of charging a designation the duel
   * will not honor.
   */
  private def intentHoldsAttack(unit: FriendlyUnitInfo): Boolean =
    holdsWithoutFight(unit.squadIntent.canFight)

  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    // A/B decided (16Drag_v_16Drag): holding a loaded gun past its duel
    // lost 0-3 against chasing 2-1 on the same box - the hold breaks
    // focus and the pack while the chase keeps both, so Attack chases
    // and the volley legs own the plants.
    Commander.attack(unit)

    UnitControl.claimedIf(! unit.ready)
  }
}
