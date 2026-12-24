package Tactic.Squads

import Lifecycle.With
import Macro.Facts.MacroFacts
import Mathematics.Maff
import Planning.ResourceLocks.LockUnits
import ProxyBwapi.Races.Protoss
import Utilities.Time.Seconds
import Utilities.UnitCounters.{CountOne, CountUpTo}
import Utilities.UnitFilters.{IsAll, IsBuilding, IsMobileDetector, IsWarrior}
import Utilities.UnitPreferences.PreferClose

class SquadCatchDTs extends Squad {

  private lazy val lockWarriors: LockUnits = new LockUnits(this)
    .setMatcher(IsAll(IsWarrior, _.canAttackGround))
    .setCounter(CountUpTo(2));

  def launch(): Unit = {
    lazy val bases = With.geography.ourBases.filter(_.workerCount > 1)
    if ( ! With.enemies.exists(_.isProtoss))  return
    if ( ! MacroFacts.enemyDarkTemplarLikely) return
    if ( ! With.blackboard.wantToAttack())    return
    if (bases.isEmpty)                        return
    if (With.units.existsOurs(u => u.isAny(Protoss.RoboticsFacility, Protoss.Gateway) && u.proxied)) return

    // Blade already at the main base (owner order): the catch
    // launches now, arrival window and cannon veto notwithstanding,
    // with a main-body detachment instead of two warriors.
    val mainHeart = With.geography.ourMain.heart.center
    // Live blades only (review fix): the enemy pool holds fogged
    // memories, and a remembered tile kept nearMain true - six
    // warriors chasing a ghost, arrival and cannon vetoes bypassed.
    val liveBlades = With.units.enemy.view.filter(dt =>
      Protoss.DarkTemplar(dt) && SquadCatchDTs.catchableBlade(dt.alive, dt.likelyStillThere))
    val nearestDtMainTiles = liveBlades
      .map(dt => dt.tile.groundPixels(mainHeart) * Maff.inv32).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    val nearMain = SquadCatchDTs.dtNearMain(nearestDtMainTiles)

    if ( ! nearMain && With.scouting.earliestArrival(Protoss.DarkTemplar) > With.frame + Seconds(15)()) return
    if ( ! nearMain && MacroFacts.haveComplete(Protoss.PhotonCannon)) return

    setEnemies(liveBlades)
    setTargets(enemies)

    vicinity = bases.map(_.heart.center).minBy(heart =>
      Maff.min(enemies.map(_.pixelDistanceCenter(heart)))
      .getOrElse(heart.pixelDistance(With.scouting.enemyHome.center)))

    val base  = bases.minBy(_.heart.groundTiles(vicinity))
    val tower = base.units.find(u => IsBuilding(u) && u.canAttackGround)

    lock
      .setMatcher(IsMobileDetector)
      .setCounter(CountOne)
      .setPreference(PreferClose(vicinity))
      .acquire()

    if (tower.isEmpty) {
      lockWarriors.setCounter(CountUpTo(if (nearMain) SquadCatchDTs.mainWarriorCount else 2))
      lockWarriors.setPreference(PreferClose(vicinity)).acquire()
    }
  }

  override def run(): Unit = {
    val darkTemplar = enemies.filter(dt => dt.proximity > 0.5 || dt.metro.exists(_.isOurs))
    vicinity = Maff.minBy(darkTemplar.map(_.pixel))(_.groundPixels(vicinity)).getOrElse(vicinity)
    units.foreach(_.intend(this).setTerminus(vicinity))
  }
}

object SquadCatchDTs {

  /** Main-base catch radius, in ground tiles (owner order
    * 2026-12-23): a blade inside this of the main hall pulls the
    * catch home at main-body strength. */
  val mainRadiusTiles: Double = 40.0

  /** Ground warriors locked for a near-main catch. */
  val mainWarriorCount: Int = 6

  /** Near-main read (pure tiles for the suite). */
  def dtNearMain(distTiles: Double): Boolean =
    distTiles <= mainRadiusTiles

  /** Catchable blade read (pure flags for the suite): the enemy
    * pool holds fogged memories, so only a blade alive and likely
    * still there may pull the catch (mirrors WorkerAvoidDT). */
  def catchableBlade(alive: Boolean, likelyStillThere: Boolean): Boolean =
    alive && likelyStillThere
}
