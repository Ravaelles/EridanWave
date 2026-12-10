package Micro.Targeting

import Debugging.Probe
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
   * Designation scope (owner order): the squad always attacks the most
   * wounded victim inside this radius of its centroid - distance from
   * any single hull never matters, hulls walk 20 tiles or 200 to get
   * there. Only wounded units contend first; the unwounded wait for
   * the second phase.
   */
  val designationTiles: Double = 15.0

  /** Reach past the gun for the PvP mirror, in tiles (owner order):
    * converge on the wounded inside +3 instead of dueling alone. */
  val pvpBonusTiles: Double = 3.0

  /** Matchup of the game (thin game read over the enemy roster). */
  private def vsZerg: Boolean = Lifecycle.Enemy.zerg()

  private def vsProtossMirror: Boolean =
    Lifecycle.Enemy.protoss() && ! Lifecycle.Enemy.terran() && ! Lifecycle.Enemy.zerg()

  /**
   * Reach past the gun, in tiles (pure matchup flags for the suite):
   * PvP converges on the wounded inside +3, PvZ plants on the hittable
   * with zero walk-out, everything else keeps the eight-tile walk-down.
   */
  def reachBonusTiles(vsZerg: Boolean, vsProtossMirror: Boolean): Double =
    if (vsZerg) 0.0
    else if (vsProtossMirror) pvpBonusTiles
    else MostWoundedBonusEight.bonusTiles

  /**
   * Shared-pick take, per hull (pure flags for the suite): the pack pick
   * binds only inside the gun - an out-of-range head belongs to the
   * most-wounded hittable below, never to a walk across the map into
   * the guns. Range-gated, never absolute (owner order, 2Drag_v_3Zeal).
   */
  def takesShared(inRange: Boolean): Boolean =
    inRange

  /**
   * PvZ grind order (pure ids for the suite): with nothing wounded the
   * pack walks the nearest down instead of holding an old head - no
   * wound means no focus, so the nearest duels instead of the pack
   * posing around a stale pick.
   */
  def orderForPick(ordered: Vector[Int], nearestId: Option[Int], anyWounded: Boolean): Vector[Int] =
    if ( ! anyWounded) nearestId.toVector ++ ordered.filterNot(nearestId.contains)
    else ordered

  /**
   * One designator (pure ids for the suite): wounded victims contend
   * first, the unwounded wait for the second phase - a fully healthy
   * head yields the moment anything bleeds. A wounded head holds while
   * it stands inside scope, doomed or not: finishing owns the frame,
   * and re-voting between two bleeding victims is how the line splits.
   * Same inputs, same victim for every hull - the split has nowhere
   * to hide.
   */
  def designate(
    ordered: Vector[Int],
    inScope: Set[Int],
    woundOf: Int => Int,
    doomed: Int => Boolean): Option[Int] = {
    val head = ordered.headOption.filter(inScope.contains)
    val wounded = inScope.filter(id => woundOf(id) > 0)
    if (head.exists(h => woundOf(h) > 0 || wounded.isEmpty)) head
    else {
      val fresh = inScope.filterNot(doomed)
      val pool = if (fresh.nonEmpty) fresh else inScope
      val ranked = pool.filter(id => woundOf(id) > 0)
      MostWoundedBonusEight.pick(pool.toVector.sorted, if (ranked.nonEmpty) ranked else pool, woundOf)
    }
  }

  /**
   * Join-mates pick (pure ids for the suite, owner order): out of the
   * head's reach the hull shoots whoever its packmates already shoot -
   * the most wounded of those - instead of wound-ranking the whole
   * field alone. Two bleeding victims split the finish when every hull
   * ranks alone (2Drag_v_3Zeal); joining keeps one sequence. Nobody
   * joined yet means no pick here; the caller falls back to the most
   * wounded in range, then to any enemy.
   */
  def joinMates(hittableWounds: Map[Int, Int], mateTargets: Set[Int]): Option[Int] = {
    val joined = mateTargets.filter(hittableWounds.contains)
    if (joined.isEmpty) None
    else MostWoundedBonusEight.pick(joined.toVector, joined, hittableWounds.getOrElse(_, 0))
  }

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

  /** Lone-survivor focus (pure flags for the suite, owner order,
    * 1Drag_v_4Zeal): a lone shooter designates on UMS - the doctrine
    * calls the lone survivor the purest focus case, but the pair
    * quorum gates it out and the duel ladder flip-flops instead of
    * finishing. Ladder keeps the pair.
    */
  def loneSurvivorDesignates(shooterCount: Int, umsMode: Boolean): Boolean =
    shooterCount == 1 && umsMode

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
    // Gate log (owner order): every early exit names itself - a silent
    // None hands the frame to the per-hull ladder, so the seam must
    // say why it declined. Change-only by Probe construction.
    val squad = attacker.squad.getOrElse({ Probe.note("FocusGate", attacker.id, "no-squad"); return None })
    if ( ! attacker.unitClass.canAttack) { Probe.note("FocusGate", attacker.id, "class-cant-attack"); return None }

    if (attacker.unitClass.melee) { Probe.note("FocusGate", attacker.id, "melee"); return None }

    if (attacker.pixelRangeMax < minRangePixels) { Probe.note("FocusGate", attacker.id, "short-range"); return None }

    val engaged = squad.engagedUpon || squad.engagingOn
    val nearest = Maff.minBy(squad.battleEnemies.view.filter(t => t.alive && ! t.unitClass.isBuilding))(
      _.pixelDistanceEdge(squad.centroidKey)).map(t => t.pixelDistanceEdge(squad.centroidKey) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    FocusMemory.notePackFighting(squad, engaged, nearest)
    if ( ! FocusMemory.packFighting(squad)) { Probe.note("FocusGate", attacker.id, "no-pack-fight"); return None }

    val shooters = squad.attackers.filter(s => s.unitClass.canAttack && ! s.unitClass.melee)
    if ( ! enoughShooters(shooters.size) && ! loneSurvivorDesignates(shooters.size, Lifecycle.With.umsMode)) { Probe.note("FocusGate", attacker.id, "few-shooters"); return None }

    // Scope gate (owner order): the squad designates inside 15 tiles
    // of its centroid, never by any single hull's reach - a victim out
    // of every gun still gets designated and walked down, so range
    // flicker can never dissolve the designation to the per-hull
    // ladder. The feet close through closeIn instead. One victim in
    // scope still designates: a lone survivor is the purest focus
    // case, not a reason to hand the frame to the ladder.
    val inScope = squad.battleEnemies
      .filter(t => t.alive && ! t.unitClass.isBuilding)
      .filter(t => t.pixelDistanceCenter(squad.centroidKey) <= FocusFire.designationTiles * 32.0)
    if (inScope.isEmpty) { Probe.note("FocusGate", attacker.id, "no-targets"); return None }

    val candidates = inScope.map(t => (t, candidate(squad.centroidKey, t, shooters))).toSeq
    val wounds = candidates.map { case (t, c) => (c.id,
      t.unitClass.maxHitPoints + t.unitClass.maxShields - t.totalHealth) }.toMap
    val bids = candidates.map { case (t, c) => SharedFocus.Bid(c.id, c.reach, c.shotsToKill, wounds.getOrElse(c.id, 0)) }
    // Own pick from the shared queue: the designated head while anyone
    // can walk it down, a fresh wound-ranked designation only with no
    // head in reach. Nothing designated and nothing to walk down holds
    // no pick at all; the ladder moves on.
    val ordered = FocusMemory.packOrder(squad, attacker.id, attacker.unitClass.toString, bids)
    val byId = candidates.map { case (t, c) => (c.id, t) }.toMap
    val committed = candidates.map { case (t, _) => (t.id, shooters
      .filter(s => s.friendly.exists(_.agent.toAttack.exists(_.id == t.id)))
      .map(_.damageOnNextHitAgainst(t)).sum) }.toMap
    val packReach = ordered.filter(id => byId.get(id).exists(t =>
      shooters.exists(_.canAttack(t, reachBonusTiles(vsZerg, vsProtossMirror))))).toSet
    // The designated head holds while anyone can walk it down inside
    // the matchup band, doomed or not - finishing owns the frame. Only
    // with no head in reach does the wound rank designate fresh,
    // skipping whatever dies without us unless everything does.
    // PvZ grind: with nothing wounded the pack walks the nearest down
    // instead of holding an old head.
    val anyWounded = wounds.values.exists(_ > 0)
    val nearestId = Maff.minBy(inScope)(t => t.pixelDistanceCenter(squad.centroidKey)).map(_.id)
    val inQueue = (if (vsZerg && ! anyWounded) orderForPick(ordered, nearestId, anyWounded) else ordered)
      .filter(byId.contains)
    val pick = FocusFire.designate(
      if (vsZerg && ! anyWounded) orderForPick(ordered, nearestId, anyWounded) else ordered,
      inQueue.toSet,
      id => wounds.getOrElse(id, 0),
      id => byId.get(id).exists(t => FocusFire.isDoomed(committed.getOrElse(id, 0), t.totalHealth)))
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
