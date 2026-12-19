package Micro.Targeting

import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Micro.Actions.BehaviorContract
import Tactic.Squads.Decisions.RetreatVerdict

/**
 * Zealot dragoon support (pre-`Target` doctrine, not a second ladder,
 * rule 19): a Zealot glued to any friendly Dragoon - inside a tile and
 * a half - attacks the ground enemy nearest that Dragoon instead of
 * dueling its own nearest pick - but only with no hittable target in
 * range. Blades hold the gun line instead of chasing solo duels across
 * it - support first, exposure never. In contact blades chew their own
 * fight through the shared melee chew instead. Ground enemies only:
 * blades cannot punish air, so air never steals the support pick.
 */
object ZealotDragoonSupport extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Zealot(unit)

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = Protoss.Zealot(unit)

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Support radius, in tiles: a blade glued to a gun fights with it -
    * past a tile and a half the blade rejoins instead of supporting
    * from afar, same bar as the leash cap. */
  var supportRadiusTiles: Double = 1.5

  /** One candidate: how far from the dragoon, and whether blades hit it. */
  final case class Mark(id: Int, distTiles: Double, isGround: Boolean)

  /** Support gate (pure tiles): a blade inside a tile and a half fights supported. */
  def supportsDragoon(zealotToDragoonTiles: Double): Boolean =
    zealotToDragoonTiles < supportRadiusTiles

  /** Support pick (pure rows): the ground enemy nearest the dragoon. */
  def pickEnemy(marks: Seq[Mark]): Option[Int] =
    Maff.minBy(marks.view.filter(_.isGround))(_.distTiles).map(_.id)

  /** Contact yield (pure flag): a blade with hittable in range chews contact. */
  def defersToContact(hasHittableInRange: Boolean): Boolean =
    hasHittableInRange

  /** Retreat yield (pure flag, owner order, BetaStar f14137): while
    * the line retreats, no support pick executes - a blade chasing
    * the dragoon's fight instead of running gets the fleeing hulls
    * killed around it. */
  def maySupport(retreating: Boolean): Boolean =
    ! retreating

  /**
   * Doctrine override (game-coupled seam, pure pick inside): a supported
   * blade with nothing hittable takes the dragoon's fight, otherwise
   * leaves the duel alone. Reads the nearest friendly gun, then the
   * blade's own targets nearest that gun - a target the blade cannot see
   * or hit never steals the ladder's pick.
   */
  def check(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Zealot(unit)) return false

    // Retreat yield (owner order, BetaStar f14137): the support
    // pick never executes under a held retreat - army bus or the
    // hull's own verdict - ZealotSupport/Retreat alternation was
    // the blade fighting instead of running.
    if ( ! maySupport(
      RetreatVerdict.heldArmy(With.frame) || RetreatVerdict.held(unit.id, With.frame) ||
        unit.agent.combat.techniqueFleeing)) return false

    if (defersToContact(unit.matchups.targetsInRange.nonEmpty)) return false

    val dragoon = Maff.minBy(With.units.ours.view.filter(o =>
      o.alive && o.id != unit.id && Protoss.Dragoon(o)))(
      unit.pixelDistanceEdge(_))
    if (dragoon.isEmpty) return false

    val zealotToDragoonTiles = unit.pixelDistanceEdge(dragoon.get) * Maff.inv32
    if ( ! supportsDragoon(zealotToDragoonTiles)) return false

    val foes = unit.matchups.targets.view.filter(t =>
      t.alive && t.visible && ! t.unitClass.isBuilding && ! t.flying && unit.canAttack(t)).toSeq
    if (foes.isEmpty) return false

    val pick = pickEnemy(foes.map(e =>
      Mark(e.id, dragoon.get.pixelDistanceEdge(e) * Maff.inv32, isGround = ! e.flying)))
      .flatMap(id => foes.find(_.id == id))
    if (pick.isEmpty) return false

    unit.agent.toAttack = pick
    unit.agent.toAttackSource = "zealot-support"
    unit.agent.act("ZealotSupport")

    true
  }
}
