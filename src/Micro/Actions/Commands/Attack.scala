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
   * Far-from-pack ceiling, in tiles (owner order): past ten tiles from
   * the squad centroid a hull never chases a designation out - it
   * rallies home through the march instead, shooting only what is
   * already in reach (AlwaysAttack, volleys). Squadless hulls have no
   * centroid to measure; a lone hull's centroid is itself.
   */
  val farPackTiles: Double = 10.0
  def holdsFarFromPack(hasSquad: Boolean, distTiles: Double): Boolean =
    hasSquad && distTiles > farPackTiles
  /**
   * No-consensus hold (pure flags for the suite, owner order): a squad
   * that voted not to fight rallies instead of dueling - a straggler
   * chasing a designation out while the pack rallies home donates
   * itself alone. Squadless hulls have no consensus to read.
   */
  def holdsWithoutConsensus(hasSquad: Boolean, consensus: Boolean): Boolean =
    hasSquad && ! consensus
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.canAttack && unit.agent.toAttack.isDefined && survivesContact(unit) && ! KiteAwayBehavior.wantsKite(unit) && ! formingHoldsAttack(unit) && ! farFromPackHoldsAttack(unit) && ! consensusHoldsAttack(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def allowed(unit: FriendlyUnitInfo): Boolean =
    unit.canAttack && unit.agent.toAttack.isDefined && survivesContact(unit) && ! KiteAwayBehavior.wantsKite(unit) && ! formingHoldsAttack(unit) && ! farFromPackHoldsAttack(unit) && ! consensusHoldsAttack(unit)
  private def formingHoldsAttack(unit: FriendlyUnitInfo): Boolean =
    holdsForForming(
      isForming = unit.squad.exists(squad => {
        val state = SquadState.update(squad, With.frame)
        state == SquadState.FormationPending || state == SquadState.FormationReady
      }),
      isLone = DressSnapshot.isLone(unit),
      hasHittable = unit.matchups.targetsInRange.nonEmpty)
  /**
   * Far-from-pack hold (thin game seam over the pure kernel): past ten
   * tiles from the squad centroid the chase stands down whatever the
   * duel says - the march owns far feet through the rally. Squadless
   * hulls keep today's duel (no centroid to measure against).
   */
  private def farFromPackHoldsAttack(unit: FriendlyUnitInfo): Boolean =
    holdsFarFromPack(
      hasSquad = unit.squad.isDefined,
      distTiles = unit.squad.map(squad => {
        val home = if (unit.flying) squad.centroidAir else squad.centroidGround
        unit.pixelDistanceCenter(home) * Maff.inv32
      }).getOrElse(Double.PositiveInfinity))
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

  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    // A/B decided (16Drag_v_16Drag): holding a loaded gun past its duel
    // lost 0-3 against chasing 2-1 on the same box - the hold breaks
    // focus and the pack while the chase keeps both, so Attack chases
    // and the volley legs own the plants.
    Commander.attack(unit)

    UnitControl.claimedIf(! unit.ready)
  }
}
