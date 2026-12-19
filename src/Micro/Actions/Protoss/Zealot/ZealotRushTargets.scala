package Micro.Actions.Protoss.Zealot

import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Squads.Decisions.MarchDress
import Utilities.UnitFilters.IsWorker

/**
 * Which unit a rushing Zealot should hit. Everything here answers "what is
 * the target"; the orders themselves belong to BeRushingZealot.
 */
object ZealotRushTargets {

  /** Lowest-health unit we can already shoot, or nothing. */
  def potshot(zealot: FriendlyUnitInfo): Option[UnitInfo] =
    Maff.minBy(zealot.matchups.targetsInRange)(_.totalHealth)

  /** Ground attackers on the map; empty means there is nothing to walk at. */
  def visibleGroundAttackers: Iterable[UnitInfo] =
    With.units.enemy.filter(t => t.unitClass.attacksGround && t.visible)

  /**
   * Outnumbered by faster melee that hunts us, the potshot is a trap:
   * stopping to shoot a 1v3 against Zerglings kills the Zealot, so it
   * rejoins the pack instead of trading.
   */
  def outnumberedByChasers(zealot: FriendlyUnitInfo): Boolean = {
    val chasers   = zealot.matchups.threatsInRange.filter(t => t.unitClass.melee && t.presumptiveTarget.contains(zealot))
    val helpNear  = zealot.matchups.allies.count(a => a.unitClass.isWarrior && a.pixelDistanceEdge(zealot) < 160)
    chasers.size > helpNear
  }

  /**
   * Fightable target (pure flags for the suite, owner order,
   * Steamhammer f10619): a Dark Templar is a rush target only
   * while detected - in sight but undetected it is unseen kill
   * ground (AvoidDarkTemplar owns it), and the rush walks at
   * the destination instead of swinging at air.
   */
  def isFightableTarget(isDarkTemplar: Boolean, detected: Boolean): Boolean =
    ! isDarkTemplar || detected

  /** The chaser worth killing: cheapest health, adjusted for the walk in. */
  def best(zealot: FriendlyUnitInfo): Option[UnitInfo] = {
    val targets = zealot.matchups.targets
      .filter(_.canAttack(zealot))
      .filter(_.visible)
      .filter(t => isFightableTarget(Protoss.DarkTemplar(t), t.detected))
      .filter(worthWalkingTo(zealot, _))
    val rows = targets.map(t => RushPick(
      id = t.id,
      distTiles = zealot.tileDistanceEdge(t),
      staticDefense = t.isAny(Protoss.PhotonCannon, Zerg.SunkenColony),
      walkCost = t.totalHealth + 1.0 * zealot.pixelsToGetInRange(t),
      isWorker = IsWorker(t),
      isBunker = t.isAny(Terran.Bunker))).toSeq
    rankStaticFirst(rows, vsTerran = With.enemies.exists(_.isTerran)).flatMap(id => targets.find(_.id == id))
  }

  /** Rush pick row (pure numbers for the suite): the pick names the
    * victim, the walk cost keeps the old cheapest-walk rule. */
  final case class RushPick(id: Int, distTiles: Double, staticDefense: Boolean, walkCost: Double, isWorker: Boolean = false, isBunker: Boolean = false)

  /** Bunker brawl radius, in tiles (owner order, Terran special case):
   * inside six a bunker owns the rush like a cannon does - but a
   * bunker eats repairs, so close workers die first and the masonry
   * waits its turn. Far workers keep today's rule (never chase). */
  val bunkerBrawlTiles: Double = 6.0

  /**
   * Static defense first (pure pick for the suite, owner order,
   * Steamhammer): an enemy cannon or sunken inside eight tiles owns the
   * rush - the cheapest-HP rule aims a worker past the guns otherwise.
   * Nearest such static first; Terran bunkers play the same game closer
   * in (workers inside six first, then the bunker); with no static in
   * reach the cheapest walk wins like before.
   */
  def rankStaticFirst(rows: Seq[RushPick], vsTerran: Boolean = false): Option[Int] = {
    if (vsTerran) {
      Maff.minBy(rows.view.filter(r => r.isWorker && r.distTiles <= bunkerBrawlTiles))(_.distTiles).map(_.id)
        .orElse(Maff.minBy(rows.view.filter(r => r.isBunker && r.distTiles <= bunkerBrawlTiles))(_.distTiles).map(_.id))
        .foreach(id => return Some(id))
    }

    Maff.minBy(rows.view.filter(r => r.staticDefense && MarchDress.staticNear(r.distTiles)))(_.distTiles).map(_.id)
      .orElse(Maff.minBy(rows)(_.walkCost).map(_.id))
  }

  /**
   * Workers are only targets once they are in the way: farming them off the
   * path wastes the rush, so a worker counts when it is at the destination
   * and working, or close enough to swing at.
   */
  private def worthWalkingTo(zealot: FriendlyUnitInfo, t: UnitInfo): Boolean = {
    ! IsWorker(t) || (
      t.metro.exists(zealot.agent.destinationFinal.pixel.get.metro.contains)
      && (t.matchups.targetsInRange.nonEmpty || t.constructing || t.gathering)
      || zealot.pixelsToGetInRange(t) < 16
    )
  }
}
