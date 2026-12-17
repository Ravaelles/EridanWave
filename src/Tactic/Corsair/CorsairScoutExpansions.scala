package Tactic.Corsair

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.support.SquadAcePilots
import Micro.Actions.BehaviorContract

/**
 * Corsair expansion scout (owner order, Steamhammer hunt flap):
 * with no attackable known Overlord - none known at all, or
 * every known one hugged by a Spore Colony inside four tiles -
 * the idle hull stops hunting ghosts and goes looking: the
 * four enemy bases nearest the enemy main, undefended ones
 * first, stale-scouted ones only. The sweep finds expansions
 * the hunt cannot see and reports the whole network on the
 * way; when an Overlord shows in sight the hunt legs above
 * own the frame again. Mainland defense rings (any static AA
 * within eight tiles of the heart) deprioritize a base, never
 * forbid it: a covered expansion flown past still reports.
 */
object CorsairScoutExpansions extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Corsair(unit)

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Bases considered, nearest the enemy main first. */
  val nearestBases: Int = 4

  /** Staleness bar, in frames: scouted more recently than this
    * counts as checked (matches the enemy-main confirm window). */
  val staleFrames: Int = 20 * 24

  /** Defense ring around a base heart, in tiles: a static gun
    * inside this marks the base defended for ranking. */
  val defenseRingTiles: Double = 8.0

  /** Arrival radius, in tiles (owner order, Steamhammer decision
    * paralysis): the scouted base counts as checked only once the
    * hull stands this close to its heart - a new target is picked
    * only from a base actually reached, never mid-flight. */
  val arrivalTiles: Double = 8.0

  /** Retarget cooldown, in frames (owner order): even arrived, a
    * new scout target waits at least ten seconds after the last
    * pick - decisions change on arrivals, not on frame noise. */
  val retargetFrames: Int = 10 * 24

  // Sticky scout target per hull: (base index, heart pixel, pick
  // frame). Re-picked only when arrived (within arrivalTiles of
  // the heart) with the cooldown elapsed; flee frames above this
  // leg simply pause the walk, they never re-pick mid-flight.
  private val scouting = scala.collection.mutable.HashMap.empty[Int, (Int, Pixel, Int)]

  final case class Candidate(index: Int, distToMainTiles: Double, hasDefense: Boolean, framesSinceScouted: Int)

  /**
   * Pick (pure rows for the suite): among the nearest bases to
   * the enemy main, stale ones only; undefended first, then the
   * longest-unseen. Nothing stale means nothing to scout.
   */
  def pickBase(candidates: Seq[Candidate]): Option[Int] = {
    val nearest = candidates.sortBy(_.distToMainTiles).take(nearestBases)
    val stale = nearest.filter(_.framesSinceScouted > staleFrames)
    stale.sortBy(c => (c.hasDefense, -c.framesSinceScouted)).headOption.map(_.index)
  }

  def act(squad: SquadAcePilots, unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Corsair(unit) || ! With.enemies.exists(_.isZerg)) return false

    // Only with nothing attackable known: a spore-clear known
    // Overlord belongs to the hunt legs above this one.
    if (CorsairHunt.huntTarget(unit).isDefined) return false
    if (CorsairHuntKnownOverlords.overlord(unit).isDefined) return false

    val main = With.scouting.enemyMain.getOrElse(return false)
    val bases = With.geography.enemyBases.toSeq
    val candidates = bases.zipWithIndex.map { case (base, i) =>
      Candidate(
        index              = i,
        distToMainTiles    = base.heart.center.pixelDistance(main.heart.center) * Maff.inv32,
        hasDefense         = With.units.enemy.exists(e =>
          e.alive && e.likelyStillThere && e.unitClass.isStaticDefense &&
            e.tileDistanceCenter(base.heart.center) < defenseRingTiles),
        framesSinceScouted = With.framesSince(base.lastFrameScoutedByUs))
    }
    // Sticky target (owner order): keep the current base until
    // arrived within the arrival radius AND the retarget cooldown
    // has elapsed - mid-flight re-picks paralyzed the hull between
    // bases every few frames (f7703-f7714).
    val current = scouting.get(unit.id)
    val arrived = current.exists { case (_, heart, _) =>
      unit.tileDistanceCenter(heart) <= arrivalTiles }
    val cooled = current.forall { case (_, _, stamp) =>
      With.frame - stamp >= retargetFrames }
    if (current.isDefined && !(arrived && cooled)) {
      val (_, heart, _) = current.get
      unit.squadIntend(squad).setTargets(Iterable.empty).setTerminus(heart)
      unit.agent.act("CorsairScoutExpansions")
      true
    } else pickBase(candidates).exists(index => {
      val heart = bases(index).heart.center
      scouting(unit.id) = (index, heart, With.frame)
      unit.squadIntend(squad).setTargets(Iterable.empty).setTerminus(heart)
      unit.agent.act("CorsairScoutExpansions")
      true
    })
  }
}
