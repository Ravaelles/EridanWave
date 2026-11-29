package Tactic.Squads.Decisions

import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Group.FriendlyUnitGroup
import Utilities.Latch

/**
 * Single suicide-mission detector (renamed from SuicideChargeSeam): a ground
 * warrior inside the enemy base never retreats, holds formation or dresses
 * the line - it only attacks, workers first. Thin on purpose: the distances
 * stay in the pure tested kernel (SuicideAssault). assign commits the unit,
 * isActive reads live with no stored state to go stale - and held latches
 * the verdict for every gate, so a hull jittering on the 15-tile line stays
 * committed instead of flapping the march and the duel every other frame
 * (and splitting the army in half). A locally outmatched pack (seven-tenths
 * weaker in the twelve-tile window) abandons the mission outright: the
 * commit would donate the hull, so the retreat owns the frame instead.
 */
object SuicideMission {

  private def mainHeart = With.scouting.enemyMain.map(_.heart.center)

  private def enemyIsZerg: Boolean =
    With.enemies.exists(_.isZerg)

  /**
   * Commit the unit to the mission while it holds; true while it holds.
   */
  def assign(unit: FriendlyUnitInfo): Boolean = {
    val active = isActive(unit)

    if (active) unit.agent.commit = true

    active
  }

  /** Live read, no stored state: true while the unit sits in the enemy base. */
  def isActive(unit: FriendlyUnitInfo): Boolean =
    (inZone(unit) || inMainAssault(unit)) && strongEnough(unit)

  /**
   * Local odds in the push window (the pack that would answer):
   * warriors only, subjective value like the behind-goons hold. No foe
   * reads as even - ghosts never rout a committed pack. Frame-memoized:
   * every gate reads the same vintage instead of re-scanning per call.
   */
  private var skimFrame: Int = Int.MinValue
  private val skimCache = new scala.collection.mutable.HashMap[Int, (Double, Double)]()

  private def localSkims(unit: FriendlyUnitInfo): (Double, Double) = {
    if (With.frame != skimFrame) { skimFrame = With.frame; skimCache.clear() }
    skimCache.getOrElseUpdate(unit.id, {
      val us = With.units.ours.view.filter(o =>
        o.alive && o.unitClass.isWarrior &&
          unit.pixelDistanceEdge(o) <= SuicideAssault.localRadiusTiles * 32.0).map(_.subjectiveValue).sum
      val foe = With.units.enemy.view.filter(e =>
        e.alive && e.unitClass.isWarrior &&
          unit.pixelDistanceEdge(e) <= SuicideAssault.localRadiusTiles * 32.0).map(_.subjectiveValue).sum
      (us, foe)
    })
  }

  /** Strong enough to commit (entry bar): the mission owns the frame. */
  private def strongEnough(unit: FriendlyUnitInfo): Boolean = {
    val (us, foe) = localSkims(unit)
    SuicideAssault.strongEnough(us, foe)
  }

  /** Outmatched past the abandon bar (release bar): the retreat owns it. */
  private def overmatched(unit: FriendlyUnitInfo): Boolean = {
    val (us, foe) = localSkims(unit)
    SuicideAssault.overmatched(us, foe)
  }

  /**
   * Latched mission (one verdict for every gate): entry is the sharp
   * detector above, release only past both bands. Every movement-owning
   * gate reads this, never the raw edge - the release absorbs the
   * mill jitter the detector cannot see.
   */
  private val mission = new Latch

  def held(unit: FriendlyUnitInfo): Boolean =
    mission(unit.id, fires = isActive(unit), releases = released(unit) || overmatched(unit))

  private def released(unit: FriendlyUnitInfo): Boolean =
    unit.flying || ! unit.unitClass.isWarrior || mainHeart.forall(heart =>
      SuicideAssault.released(
        unit.tileDistanceCenter(heart),
        unit.pixel.groundPixels(heart) * Maff.inv32))

  def squadInZone(squad: FriendlyUnitGroup): Boolean =
    enemyIsZerg && mainHeart.exists(heart =>
      SuicideAssault.charging(squad.centroidGround.groundPixels(heart) * Maff.inv32))

  private def inZone(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.unitClass.isWarrior && enemyIsZerg && mainHeart.exists(heart =>
      SuicideAssault.charging(unit.pixel.groundPixels(heart) * Maff.inv32))

  /**
   * Any race, straight tile distance: a ground warrior inside the enemy
   * main commits to the assault instead of posing or retreating. Euclidean
   * on purpose - ground-path distance goes blind where UMS ground does not
   * connect, which is exactly where packs mill around in formation.
   */
  private def inMainAssault(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.unitClass.isWarrior && mainHeart.exists(heart =>
      SuicideAssault.assaulting(unit.tileDistanceCenter(heart)))
}
