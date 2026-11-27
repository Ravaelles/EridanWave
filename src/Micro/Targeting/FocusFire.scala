package Micro.Targeting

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

  /**
   * Active targeting strategy (owner order): how hulls aim from the
   * shared queue. Swap to experiment - the seam, the tests and the
   * batches stay the same, only the pick changes.
   */
  var strategy: TargetingStrategy = MostWoundedBonusEight

  /**
   * Overkill cut (pure numbers for the suite): damage already committed
   * to the victim covers its remaining health, so it dies without us -
   * piling on wastes the volley. The exclusion is live every frame, so
   * a victim nobody finishes stops qualifying as doomed and gets
   * finished one frame later instead of surviving forever.
   */
  def isDoomed(committedDamage: Int, totalHealth: Int): Boolean =
    committedDamage >= totalHealth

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
    // Reach gate (owner order: finish what you started): the seam must
    // survive range flicker - a kiting dance moves victims in and out
    // of gun range every few frames, and gating on in-range-only
    // dissolves the squad victim to the per-hull ladder exactly when
    // focus matters most. Bonus reach (a short walk) keeps the
    // designation alive; the feet close through closeIn instead.
    val strategy = FocusFire.strategy
    val reachTargets = squad.battleEnemies
      .filter(t => t.alive && ! t.unitClass.isBuilding)
      .filter(t => shooters.exists(_.canAttack(t, strategy.bonusTiles)))
    if ( ! enoughTargets(reachTargets.size)) return None

    val candidates = reachTargets.map(t => (t, candidate(squad.centroidKey, t, shooters))).toSeq
    val wounds = candidates.map { case (t, c) => (c.id,
      t.unitClass.maxHitPoints + t.unitClass.maxShields - t.totalHealth) }.toMap
    val bids = candidates.map { case (t, c) => SharedFocus.Bid(c.id, c.reach, c.shotsToKill, wounds.getOrElse(c.id, 0)) }
    // Own pick from the shared queue: the designated head while anyone
    // can walk it down, a fresh wound-ranked designation only with no
    // head in reach. Nothing designated and nothing to walk down holds
    // no pick at all; the ladder moves on.
    val ordered = FocusMemory.packOrder(squad, attacker.id, attacker.unitClass.toString, bids)
    val byId = candidates.map { case (t, c) => (c.id, t) }.toMap
    // Squad consensus first (owner order): a ranged hull fires at
    // whoever its squad already shoots - last frame's votes outrank any
    // fresh ranking, so the line piles onto one victim instead of
    // re-voting every volley. Melee never reaches this seam; the gun
    // check keeps victims the hull could never hit out of the force.
    val votes = shooters.flatMap(s => s.friendly.flatMap(_.agent.toAttack.map(_.id)))
    val consensus = SquadConsensus.follow(votes).flatMap(byId.get)
      .filter(t => t.alive && attacker.canAttack(t))
    if (consensus.isDefined) return consensus

    val committed = candidates.map { case (t, _) => (t.id, shooters
      .filter(s => s.friendly.exists(_.agent.toAttack.exists(_.id == t.id)))
      .map(_.damageOnNextHitAgainst(t)).sum) }.toMap
    val packReach = ordered.filter(id => byId.get(id).exists(t =>
      shooters.exists(_.canAttack(t, strategy.bonusTiles)))).toSet
    // The designated head holds while anyone can walk it down, doomed
    // or not - finishing owns the frame. Only with no head in reach
    // does the wound rank designate fresh, skipping whatever dies
    // without us unless everything does.
    val designated = ordered.headOption.filter(packReach.contains)
    val fresh = packReach.filter(id => byId.get(id).exists(t =>
      ! FocusFire.isDoomed(committed.getOrElse(id, 0), t.totalHealth)))
    val pool = if (fresh.nonEmpty) fresh else packReach
    val pick = designated.orElse(strategy.pick(ordered, pool, id => wounds.getOrElse(id, 0)))
    pick.flatMap(byId.get).filter(t => attacker.canAttack(t))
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
