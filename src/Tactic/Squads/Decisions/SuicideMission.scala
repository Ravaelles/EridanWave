package Tactic.Squads.Decisions

import Lifecycle.{PerGame, With}
import Mathematics.Maff
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Group.FriendlyUnitGroup
import Utilities.Latch
import Micro.Actions.BehaviorContract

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
 * Commits are mission-owned and released with the mission: a hull that
 * leaves (or outlives) the mission stops voting Committed, otherwise the
 * stale flag would bypass the abandon odds forever. Other owners assert
 * their own commits every frame they care (rush re-sets, UMS blankets,
 * drops ride), so releasing only mission-owned commits never steals
 * theirs.
 */
object SuicideMission extends PerGame with BehaviorContract {
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)


  private def mainHeart = With.scouting.enemyMain.map(_.heart.center)

  private def enemyIsZerg: Boolean =
    With.enemies.exists(_.isZerg)

  /**
   * Commit the unit to the mission while it holds; true while it holds.
   * Releases the commit when the mission abandons an outmatched hull:
   * a stale flag would keep voting Committed past the abandon odds and
   * donate the retreat the verdict just ordered. Only mission-owned
   * commits release here, and only on the abandon the owner ordered -
   * a strong hull walking home keeps its flag (status quo ante), and
   * every other owner re-asserts its own commits every frame it cares
   * (rush re-sets, UMS blankets, drops ride), so the release never
   * steals theirs. Loaded and immobile hulls keep theirs regardless:
   * they cannot retreat on their own, so the vote is moot for them.
   */
  def assign(unit: FriendlyUnitInfo): Boolean = {
    val active = held(unit)

    if (active) {
      committed += unit.id
      unit.agent.commit = true
    } else if (unit.canMove && ! unit.loaded && overmatched(unit) && committed.remove(unit.id)) {
      unit.agent.commit = false
    }

    active
  }

  /** Mission-owned commits: ids this mission committed and must release. */
  private val committed = new scala.collection.mutable.HashSet[Int]()

  override def reset(): Unit = {
    committed.clear()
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

  // Frame-memoized like the skim reads: targeting filters ask per
  // row, gates per frame - one tick per hull per frame, never a
  // latch re-read per candidate (review fix).
  private var heldFrame: Int = Int.MinValue
  private val heldCache = new scala.collection.mutable.HashMap[Int, Boolean]()

  def held(unit: FriendlyUnitInfo): Boolean = {
    if (With.frame != heldFrame) { heldFrame = With.frame; heldCache.clear() }
    heldCache.getOrElseUpdate(unit.id,
      mission(unit.id, fires = isActive(unit), releases = released(unit) || overmatched(unit)))
  }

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