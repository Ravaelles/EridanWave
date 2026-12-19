package Micro.Targeting

import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitClasses.UnitClass

/**
 * Pure Dark Templar target priority (no game access) - a pre-`Target`
 * doctrine pick, not a second scoring ladder (conventions rule 15):
 * `BeDarkTemplar` applies it before `Target.choose` because a Templar's
 * kill is a melee swing, not a volley the squad can share. If it ever needs
 * the squad's assignment, it becomes a `TargetFilter` instead.
 *
 * A Templar with no
 * cooldown kills what it can reach, weakest first - wounded Marauders die
 * to one swipe instead of trading with the healthy pack. Then tanks, then
 * warriors, then workers, then anything else hittable. Nearest inside
 * each tier; only real units inside closeTiles count, fogged contacts
 * keep the old nearest-hittable hunt. An unfinished static (morphing
 * cannon, raising turret) outranks every tier at any distance: it cannot
 * shoot back, so the blade takes it before chewing the base past it.
 *
 * Buildings outrank units in reach (owner order, BetaStar): a building
 * inside the blade's reach dies before the units around it, and the
 * detection buildings - Robotics Facility, then Observatory - outrank
 * every other building, because while both stand the enemy can still
 * see the Templar; pylons rank next, since a dead pylon may power the
 * guns down entirely. Targets standing inside a completed enemy
 * cannon's reach are struck from the hunt list altogether (the
 * caller feeds remembered cannons, fog included): walking to them
 * re-arms the standoff/evade loop on arrival and donates the raid.
 * Distances in tiles.
 */
object DarkTemplarTargets {

  /** Weak enough to die to one swipe, in total hit points. */
  val weakHp: Int = 40

  /** Only real units this close, in tiles, enter the tiered pick. */
  val closeTiles: Double = 0.9

  /** Detection buildings (UnitClass-level): the pair that lets the
    * enemy see the Templar at all - Robotics Facility makes the
    * Observer, the Observatory makes it matter. While both stand,
    * nothing else on the list matters as much (owner order). */
  def isDetectionBuilding(unitClass: UnitClass): Boolean =
    unitClass == Protoss.RoboticsFacility || unitClass == Protoss.Observatory

  /** Pylon (UnitClass-level): killing the power source may switch the
    * guns off entirely - the best building kill after the detection pair. */
  def isPylon(unitClass: UnitClass): Boolean =
    unitClass == Protoss.Pylon

  /**
   * Prey only (UnitClass-level, no game access): combat buildings,
   * combat units, bases - and, since the building-priority order,
   * the detection buildings and pylons above. Still never plain
   * masonry (a depot next to a tank wastes the cloak where the tank
   * answers for free) or workers (the raid worker leg owns those).
   * Bunkers count even though the concrete itself has no gun: the
   * marines inside are the fight.
   */
  def isPrey(unitClass: UnitClass): Boolean =
    unitClass.isCombatBuilding ||
      unitClass.isTownHall ||
      unitClass.isWarrior ||
      unitClass == Terran.Bunker ||
      isDetectionBuilding(unitClass) ||
      isPylon(unitClass)

  /**
   * Living target (pure hp for the suite, owner order, BetaStar
   * f19129): a Dark Templar pick names ONLY units holding at
   * least one hit point. Zero-health husks (dying this frame) and
   * stale memories of the dead are ghosts the blade cannot swing
   * at - naming one walked the raid into empty ground while the
   * hunt label claimed a victim. Every DT pick site reads this.
   */
  def isLiving(totalHealth: Int): Boolean =
    totalHealth >= 1

  final case class Mark(
      distTiles: Double,
      totalHealth: Int,
      isTank: Boolean,
      isWarrior: Boolean,
      isUnfinishedStatic: Boolean = false,
      isBuilding: Boolean = false,
      isDetectionBuilding: Boolean = false,
      isPylon: Boolean = false)

  def tier(mark: Mark): Int =
    if (mark.isUnfinishedStatic) -1
    else if (mark.isDetectionBuilding) 0
    else if (mark.isPylon) 1
    else if (mark.isBuilding) 2
    else if (mark.totalHealth <= weakHp) 3
    else if (mark.isTank) 4
    else if (mark.isWarrior) 5
    else 6

  /** Cannon-protected target list radius, in tiles (owner order):
    * inside this of the hull, a target covered by a completed enemy
    * cannon is struck from the list instead of walked to. */
  val protectedListTiles: Double = 15.0

  /**
   * Protected target (pure tiles for the suite): the target stands
   * inside the completed gun's own reach, so the blade would have
   * to enter that reach to swing at it - the standoff then owns the
   * arrival frame and the hunt re-picks, the oscillation the owner
   * ordered struck from the list. Distances caller-fed, fogged guns
   * included by the caller.
   */
  def isProtected(distToTargetTiles: Double, targetToGunTiles: Double, gunRangeTiles: Double): Boolean =
    distToTargetTiles <= protectedListTiles && targetToGunTiles <= gunRangeTiles

  /** Building flags for a mark (UnitClass-level, shared by every pick
    * site so the tiers can never disagree between hunt and hold). */
  def buildingMark(distTiles: Double, totalHealth: Int, isTank: Boolean, isWarrior: Boolean, unitClass: UnitClass): Mark =
    Mark(
      distTiles, totalHealth, isTank, isWarrior,
      isBuilding = unitClass.isBuilding,
      isDetectionBuilding = isDetectionBuilding(unitClass),
      isPylon = isPylon(unitClass))

  /** Nearest inside the best non-empty tier; nothing when nobody qualifies. */
  def pick(marks: Seq[Mark]): Option[Int] =
    if (marks.isEmpty) None
    else Some(marks.indices.minBy(i => (tier(marks(i)), marks(i).distTiles)))

  /**
   * Unfinished static defense (pure flags): a morphing cannon or raising
   * turret never shoots back, so it outranks every tier at any distance.
   */
  def isUnfinishedStatic(isStaticDefense: Boolean, complete: Boolean): Boolean =
    isStaticDefense && ! complete

  /**
   * Unfinished static defense first (owner order: a morphing cannon or
   * turret never shoots back, so the blade takes it before anything
   * else instead of chewing the base past it). Nearest unfinished wins;
   * nothing when there is none. The caller still gates coverage and
   * raid range - this only orders the pick, never the suicide.
   */
  def pickUnfinished(marks: Seq[Mark]): Option[Int] = {
    val todo = marks.indices.filter(i => marks(i).isUnfinishedStatic)
    if (todo.isEmpty) None
    else Some(todo.minBy(i => marks(i).distTiles))
  }
}
