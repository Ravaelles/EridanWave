package Micro.Actions.Combat.Decisioning.Kiting

import Lifecycle.{PerGame, With}
import Mathematics.Maff
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Squad
import Utilities.UnitFilters.{IsSlowling, IsSpeedling}

import scala.collection.mutable

/**
 * Squad kite clock (owner order, 10Zeal_v_Lings): blades win grind
 * trades shoulder-to-shoulder, never in detail - one hull stepping
 * off alone donates the ball while the pack fights on, and nine
 * trading alone donate one by one. The clock fires the whole pack at
 * once and releases it at once, so the line volleys together and
 * yields together (PurpleWave did the pack this way: one kite order
 * per squad, never per hull). Quorum of one: the first blade that
 * earns the individual early kite pulls the pack with it; the release
 * is unanimous instead, so the pack re-engages loaded as one.
 * UMS zealot packs only (ladder and mirrors keep today's individual
 * kite); per-squad state, reset per game with the rest. The verdict
 * reads the hold through KiteSituation, never re-derives it - one
 * writer per frame, reset per game with the rest.
 */
object SquadKite extends PerGame with Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.canMove && Protoss.Zealot(unit)

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Sync-kite quorum, in mates: this many pack blades meeting the
   * individual early-kite bar fire the whole pack. One - the first
   * blade that earns it pulls everyone; the release below is
   * unanimous, so eagerness to start never strands a straggler. */
  val quorumVotes: Int = 1

  /** Sync-kite hold, in frames: a committed pack holds its step-off
   * this long at most, then re-picks - a hull that never loads (stuck
   * swing, split pack) must not pin the line milling backwards until
   * the clock runs out. Roughly two swing cycles; the unanimous
   * release below normally lands first. */
  val holdFrames: Int = 75

  /** Clean ground, in tiles: no live enemy warrior this near any pack
   * blade means nothing left to kite from - the clock releases instead
   * of stepping the pack away from empty ground. Same band the
   * retreat uses for loneliness; one distance for leaving. */
  val cleanTiles: Double = 12.0

  /**
   * Sync-kite scope (pure flags for the suite): UMS blade packs facing
   * lings, never mirrors - a protoss duelist in the mix keeps today's
   * individual kite instead of yielding the mirror line to chase
   * ghosts with it. Ladder never fires: the clock is a UMS doctrine.
   */
  def inScope(
    umsMode: Boolean,
    allZealots: Boolean,
    foeLings: Boolean,
    noProtossFoes: Boolean): Boolean =
    umsMode && allZealots && foeLings && noProtossFoes

  /**
   * Sync-kite quorum (pure count for the suite): the first blade that
   * earns the individual bar fires the whole pack - simultaneity is
   * the doctrine, so one vote suffices and the unanimous release
   * below keeps it honest.
   */
  def quorumMet(votes: Int): Boolean =
    votes >= quorumVotes

  /**
   * Sync-kite release (pure flags for the suite): the pack re-engages
   * the moment every blade stands loaded - all guns speak as one, so
   * the next grind starts with a volley instead of a trickle. Clean
   * ground and the hold window release the same way: kiting air or
   * kiting forever donates the map either way.
   */
  def shouldRelease(allLoaded: Boolean, groundClean: Boolean, heldFrames: Int): Boolean =
    allLoaded || groundClean || heldFrames > holdFrames

  private final case class Clock(frame: Int, kiting: Boolean, since: Int)

  private val clocks = new mutable.HashMap[Squad, Clock]()

  override def reset(): Unit = clocks.clear()

  /** Live blade mates: the pack this hull kites with. */
  private def blades(squad: Squad): Seq[FriendlyUnitInfo] =
    squad.units.view.filter(o => o.alive && o.unitClass.isWarrior).toSeq

  /** Per-mate early-kite vote (thin seam over the shipped bar): the
   * same cooldown-plus-wound-plus-margin vote the individual kite
   * casts, read for every pack blade - the quorum above counts these,
   * never its own bar. */
  /** Per-mate early-kite vote (thin seam over the shipped bar): the
   * same cooldown-plus-wound-plus-margin vote the individual kite
   * casts, read for every pack blade - the quorum above counts these,
   * never its own bar. */
  private def mateVotes(mates: Seq[FriendlyUnitInfo]): Int =
    mates.count(mate =>
      Protoss.Zealot(mate) && KitePress.kitesEarlyBlade(
        With.umsMode,
        mate.matchups.threatsInPixels(KiteProfiles.forUnit(mate).enemyMarginTiles * 32.0).filter(_.likelyStillThere)
          .exists(t => IsSlowling(t) || IsSpeedling(t)),
        mate.cooldownLeft,
        mate.shieldWound))

  /**
   * Speed press veto (thin seam over the live margin): any speedling
   * pressing any blade vetoes the synchronized step-off - a line
   * cannot outrun what chases it down (8Zeal_v_LingUp wiped 8->1
   * across sync cycles into upgraded lings). Individual blades keep
   * today's gates; only the pack clock stands down.
   */
  private[Kiting] def speedPressed(mates: Seq[FriendlyUnitInfo]): Boolean =
    mates.exists(mate =>
      mate.matchups.threatsInPixels(KiteProfiles.forUnit(mate).enemyMarginTiles * 32.0).filter(_.likelyStillThere)
        .exists(t => IsSpeedling(t)))

  /**
   * Pack clock tick (one computation per squad per frame, read by
   * every mate): fires the whole pack on the first earned vote and
   * holds the step-off until every blade stands loaded, the ground
   * goes clean, or the hold window lapses. Frame-cached with the
   * state itself, like the squad state beside it.
   */
  def ordered(unit: FriendlyUnitInfo): Boolean = {
    val squad = unit.squad.getOrElse(return false)
    clocks.get(squad).filter(_.frame == With.frame).map(_.kiting).foreach(found => return found)

    val mates = blades(squad)
    val foes = With.units.enemy.view.filter(e => e.alive && e.unitClass.isWarrior).toSeq
    val scoped = inScope(
      With.umsMode,
      mates.nonEmpty && mates.forall(Protoss.Zealot(_)),
      foes.exists(e => Zerg.Zergling(e) && (IsSlowling(e) || IsSpeedling(e))),
      ! foes.exists(e => e.unitClass.isProtoss && e.unitClass.isWarrior))
    val previous = clocks.get(squad).exists(_.kiting)
    val since = clocks.get(squad).map(_.since).getOrElse(With.frame)
    val kiting =
      if ( ! scoped) false
      else if ( ! previous) quorumMet(mateVotes(mates)) && ! speedPressed(mates)
      else {
        val allLoaded = mates.forall(_.cooldownLeft <= 0)
        val groundClean = ! foes.exists(foe => mates.exists(mate =>
          mate.pixelDistanceEdge(foe) < cleanTiles * 32.0))
        ! shouldRelease(allLoaded, groundClean, With.frame - since)
      }
    val next = Clock(With.frame, kiting, if (kiting && ! previous) With.frame else since)
    if (next.kiting != previous)
      Debugging.Probe.note("SquadKite", unit.id, (if (kiting) "FIRE " else "release ") + "mates=" + mates.size)
    clocks(squad) = next

    next.kiting
  }
}
