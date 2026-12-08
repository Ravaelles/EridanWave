package Micro.Targeting

import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

/**
 * Melee shared chew (rule 19: squad assignment as a Target pick, not a
 * second scoring ladder): pack blades chew one target instead of each
 * dueling its own. Ranged focus needs volleys to line up; blades need
 * contact to line up - the weakest enemy two pack mates can both reach
 * dies first, then the pack re-picks together. Reavers keep their own
 * doctrine (scarabs, not blades); workers keep theirs.
 */
object MeleeFocus {

  /** A mate this far out still counts as reaching the shared pick, in tiles. */
  val packReachTiles: Double = 3.0

  final case class Candidate(swingsToKill: Int, distTiles: Double, id: Int)

  /** Swings the pack needs for the target: pack damage, never one hull's. */
  def swingsToKill(healthTotal: Double, packDamage: Double): Int =
    if (packDamage <= 0) Int.MaxValue else Math.max(1, Math.ceil(healthTotal / packDamage).toInt)

  /** Sticky finisher (pure hp for the suite): a hittable victim this
   * close to death keeps its blade - re-pointing a one-swing kill at
   * a fresh target donates a volley that was already earned. */
  def keepsFinisher(targetHp: Int, damageOnNextHit: Double): Boolean =
    targetHp > 0 && targetHp <= damageOnNextHit

  /**
   * The pack's shared chew for this blade, if the pack is on: weakest
   * enemy the pack can hit now that a pack mate can also reach.
   * None means "chew normally". Candidates come from the squad's
   * battle, not the hull's own targets - per-hull sets flap as sight
   * lines cross, while one squad-wide set gives every blade the same
   * answer by construction, so the pack converges instead of
   * fanning out. The committed chew rides FocusMemory through the
   * same churn the guns hold through (SharedFocus.orderPack).
   */
  def sharedTarget(attacker: FriendlyUnitInfo): Option[UnitInfo] = {
    val squad = attacker.squad.getOrElse(return None)
    if ( ! attacker.unitClass.canAttack || ! attacker.unitClass.melee) return None
    // Sticky finisher (owner order, 10Zeal_v_Lings): a blade already
    // aimed at a live, visible, hittable one-swing kill keeps it -
    // re-pointing an earned volley at a fresh target donates the kill
    // someone else must re-earn (four abandoned finishers per grind).
    // Focused picks above already spoke; the pack chew below keeps
    // everything else. UMS only; ladder keeps today's chew.
    if (With.umsMode) {
      val finisher = attacker.agent.toAttack.filter(t =>
        t.alive && t.visible && attacker.canAttack(t) && attacker.inRangeToAttack(t) &&
          keepsFinisher(t.totalHealth, attacker.damageOnNextHitAgainst(t)))
      if (finisher.isDefined) return finisher
    }

    val pack = squad.attackers.view.filter(u =>
      u.alive && u.unitClass.melee && u.unitClass.canAttack && u.friendly.exists(_ != attacker)).toSeq
    if (pack.isEmpty) return None

    val candidates = squad.battleEnemies.filter(t =>
      t.alive && t.visible && ! t.unitClass.isBuilding && pack.exists(m => m.canAttack(t))).map(t => {
      val hitters = pack.filter(m => m.inRangeToAttack(t) || m.pixelDistanceEdge(t) <= packReachTiles * 32.0)
      val damage = (attacker +: hitters).map(_.damageOnNextHitAgainst(t)).sum.toDouble
      (t, hitters.size, Candidate(swingsToKill(t.totalHealth, damage), t.pixelDistanceCenter(squad.centroidGround) * Maff.inv32, t.id))
    }).filter(_._2 >= 1).toSeq
    val bids = candidates.map { case (t, hitters, c) => SharedFocus.Bid(c.id, hitters, c.swingsToKill) }
    val byId = candidates.map { case (t, _, c) => (c.id, t) }.toMap
    val ordered = FocusMemory.packOrder(squad, attacker.id, attacker.unitClass.toString, bids)
    ordered.flatMap(byId.get).find(t => attacker.inRangeToAttack(t))
      .orElse(ordered.headOption.flatMap(byId.get).filter(t => attacker.canAttack(t)))
  }
}
