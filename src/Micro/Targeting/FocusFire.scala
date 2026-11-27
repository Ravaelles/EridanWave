package Micro.Targeting

import Lifecycle.Enemy
import Mathematics.Maff
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

/**
 * Focus fire for massed ranged armies: every shooter in the squad aims at one
 * shared target instead of each unit picking the enemy nearest to itself.
 * Individually sensible picks spread damage over the whole enemy line; a
 * concentrated volley deletes one unit at a time and is how the stock AI
 * beats an evenly matched pack.
 *
 * The shared target is the enemy the most shooters can already hit (that is
 * what makes the fire actually shared), tie-broken by the fewest squad
 * volleys to kill, then by distance to the squad centroid, then by id. Every
 * key is built from squad-wide numbers rather than the caller's own damage,
 * so all shooters compute the same answer by construction. Only a
 * real mass fight qualifies: enough ranged shooters, several targets in
 * reach, contact already on, and at least a handful able to hit the same
 * enemy. Buildings stay out of it - razing keeps its own targeting.
 *
 * Pure decisions on numbers, game-aware seam at the bottom.
 */
object FocusFire {

  /** Fewer shooters than this can't delete a unit in one volley. */
  val minShooters: Int = 2

  /** Enough guns to make a shared target worth it: a pair deletes while a loner mills. */
  def enoughShooters(shooterCount: Int): Boolean =
    shooterCount >= minShooters

  /** Fewer reachable targets than this and the line spreads: two enemies
    * left still share one pick (weakest first), a single enemy is every
    * hull's pick by construction. */
  def enoughTargets(targetCount: Int): Boolean =
    targetCount >= minTargets

  /** Fewer reachable targets than this and there is no line to spread over. */
  val minTargets: Int = 2

  /** Melee cannot reach a shared target from its own slot; 3 tiles of range. */
  val minRangePixels: Int = 96

  /** One candidate target, reduced to the numbers the choice reads. */
  final case class Candidate(shotsToKill: Int, reach: Int, packDistanceTiles: Double, id: Int)

  /**
   * Release band, in tiles: the pack fight latches on contact and lets
   * go only once every foe stands past this - contact flicker at the
   * edge used to flap the whole pack between the shared pick and solo
   * duels every few frames, and every re-pick redirected the feet.
   */
  val releaseTiles: Double = 6.0

  /**
   * Pack-fight latch (pure booleans for the suite): engage on any
   * contact, hold while anyone stands inside the release band, let go
   * past it. The state lives beside the committed queue in FocusMemory;
   * this only draws the line.
   */
  def packFights(holding: Boolean, engaged: Boolean, nearestFoeTiles: Double): Boolean =
    engaged || (holding && nearestFoeTiles <= releaseTiles)

  /**
   * Health above which a hull hunts the weakest instead of holding the
   * pack pick: healthy guns can afford to walk a wounded victim down
   * and risk the incoming fire, bleeding ones cannot. PvP reads the
   * whole hull, PvZ the shields alone, everything else falls back to
   * shields.
   */
  val focusWeakestTotalHpPvp: Int = 65
  val focusWeakestShieldsPvZ: Int = 10
  val focusWeakestShields: Int = 10

  /**
   * Weakest-hunt gate (pure numbers for the suite): dragoons on full
   * enough hulls chase the weakest hittable victim instead of holding
   * the pack's order; bleeding ones hold the line instead of donating
   * the chase.
   */
  def huntsWeakest(totalHp: Int, shields: Int, vsProtossOnly: Boolean, vsZergOnly: Boolean): Boolean =
    (vsProtossOnly && totalHp >= focusWeakestTotalHpPvp) ||
      (vsZergOnly && shields >= focusWeakestShieldsPvZ) ||
      (! vsProtossOnly && ! vsZergOnly && shields > focusWeakestShields)

  /**
   * Chase band, in tiles: a committed head this far past our reach is
   * still walked down instead of dueling whatever is nearest - walking
   * at the pack victim converges the line, dueling alone splits it.
   */
  val headChaseTiles: Double = 7.0

  /**
   * Pack pick for one hull (pure ids for the suite): the committed head
   * while hittable, the head walked down while healthy and in chase
   * reach, the weakest hittable victim for healthy guns otherwise, the
   * queue's first hittable for bleeding ones instead of chasing.
   * Unanimous where it matters: costs and ids read the same for every
   * hull, so the line converges instead of splitting. Nothing hittable
   * and nothing to walk down means no pick here; the caller strives
   * at the queue head instead.
   */
  def pickFor(healthy: Boolean, ordered: Vector[Int], hittable: Set[Int], chasable: Set[Int], costToKill: Int => Int): Option[Int] =
    ordered.headOption.flatMap { head =>
      if (hittable.contains(head)) Some(head)
      else if (healthy && chasable.contains(head)) Some(head)
      else {
        val hs = ordered.filter(hittable.contains)
        if (hs.isEmpty) None
        else if (healthy) Some(hs.reduceLeft((a, b) =>
          if (costToKill(a) < costToKill(b) || (costToKill(a) == costToKill(b) && a < b)) a else b))
        else Some(hs.head)
      }
    }

  /** Damage the whole firing line puts into one target per volley. */
  def volleyDamage(damages: Seq[Int]): Int = damages.sum

  /** Volleys the line needs for a target: the same number for every shooter,
    * because it prices the squad's combined damage, not one hull's. */
  def volleysToKill(healthWithShields: Double, damages: Seq[Int]): Int =
    shotsToKill(healthWithShields, volleyDamage(damages).toDouble)

  /** Volley count: hits needed to remove the target's remaining health. */
  def shotsToKill(healthWithShields: Double, damagePerShot: Double): Int = {
    if (damagePerShot <= 0) return Int.MaxValue

    Math.max(1, Math.ceil(healthWithShields / damagePerShot).toInt)
  }

  /**
   * Kill-ease volleys (pure numbers): time to delete the target given the
   * damage already pointed at it plus one average volley (mine, if I
   * join). A nearly-dead hull with one gun on it dies sooner than a
   * fresh hull with two - so the pack joins the finishing shot instead
   * of spreading over the line. Unanimous by construction: committed
   * damage and the squad average are the same numbers for every shooter.
   */
  def effectiveVolleys(healthWithShields: Double, committedDamage: Double, avgDamage: Double): Int =
    shotsToKill(healthWithShields, committedDamage + avgDamage)

  /**
   * The squad's shared target for this attacker, if a mass fight is on and
   * the attacker could join in. None means "target normally". The committed
   * queue rides FocusMemory through reach churn (SharedFocus.orderPack):
   * the pack finishes instead of re-voting every frame. Entry keeps its
   * quorum gates untouched; only the hold is latched.
   */
  def sharedTarget(attacker: FriendlyUnitInfo): Option[UnitInfo] = {
    val squad = attacker.squad.getOrElse(return None)
    if ( ! attacker.unitClass.canAttack) return None
    if (attacker.unitClass.melee) return None
    if (attacker.pixelRangeMax < minRangePixels) return None

    val engaged = squad.engagedUpon || squad.engagingOn
    val nearest = Maff.minBy(squad.battleEnemies.view.filter(t => t.alive && ! t.unitClass.isBuilding))(
      _.pixelDistanceEdge(squad.centroidKey)).map(t => t.pixelDistanceEdge(squad.centroidKey) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    FocusMemory.notePackFighting(squad, engaged, nearest)
    if ( ! FocusMemory.packFighting(squad)) return None

    val shooters = squad.attackers.filter(s => s.unitClass.canAttack && ! s.unitClass.melee)
    if ( ! enoughShooters(shooters.size)) return None

    val targets = squad.battleEnemies
      .filter(t => t.alive && ! t.unitClass.isBuilding)
      .filter(t => shooters.exists(s => s.canAttack(t) && s.inRangeToAttack(t)))
    if ( ! enoughTargets(targets.size)) return None

    val candidates = targets.map(t => (t, candidate(squad.centroidKey, t, shooters))).toSeq
    val bids = candidates.map { case (t, c) => SharedFocus.Bid(c.id, c.reach, c.shotsToKill) }
    // Own pick from the shared queue: the committed head while hittable,
    // the head walked down while healthy and in chase reach, the weakest
    // hittable victim for healthy guns otherwise, the queue's first
    // hittable for bleeding ones instead of chasing. Nothing hittable
    // and nothing to walk down holds no pick at all; the head even when
    // out of reach (strive toward it through closeIn instead of dueling
    // alone - a hull that can hit nothing holds no pick at all).
    val ordered = FocusMemory.packOrder(squad, attacker.id, attacker.unitClass.toString, bids)
    val byId = candidates.map { case (t, c) => (c.id, t) }.toMap
    val costs = candidates.map { case (t, c) => (c.id, c.shotsToKill) }.toMap
    val hittable = ordered.filter(id => byId.get(id).exists(attacker.inRangeToAttack)).toSet
    val chasable = ordered.filter(id => byId.get(id).exists(t =>
      attacker.canAttack(t) &&
        attacker.pixelDistanceCenter(t.pixel) <= attacker.pixelRangeMax + headChaseTiles * Maff.inv32)).toSet
    val vsProtossOnly = Enemy.protoss() && ! Enemy.terran() && ! Enemy.zerg()
    val vsZergOnly = Enemy.zerg() && ! Enemy.protoss() && ! Enemy.terran()
    val healthy = huntsWeakest(attacker.totalHealth, attacker.shieldPoints, vsProtossOnly, vsZergOnly)
    pickFor(healthy, ordered, hittable, chasable, id => costs.getOrElse(id, Int.MaxValue)).flatMap(byId.get)
      .orElse(ordered.headOption.flatMap(byId.get).filter(t => attacker.canAttack(t)))
  }

  private def candidate(
    pack     : Mathematics.Points.Pixel,
    target   : UnitInfo,
    shooters : Seq[UnitInfo]): Candidate = {
    val damages   = shooters.map(_.damageOnNextHitAgainst(target))
    val committed = shooters
      .filter(s => s.friendly.exists(_.agent.toAttack.exists(_.id == target.id)))
      .map(_.damageOnNextHitAgainst(target)).sum
    val avgDamage = if (shooters.nonEmpty) damages.sum / shooters.size else 0.0
    Candidate(
      shotsToKill      = effectiveVolleys(target.totalHealth, committed, avgDamage),
      reach            = shooters.count(s => s.canAttack(target) && s.inRangeToAttack(target)),
      packDistanceTiles = target.pixelDistanceCenter(pack) / 32.0,
      id               = target.id)
  }
}
