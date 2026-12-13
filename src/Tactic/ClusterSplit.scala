package Tactic

/**
 * Pure main-cluster split (no game access): most of the army always stays
 * with the main cluster, or contains collapse the moment home needs bodies.
 * At most forty-five percent of warriors staff everything else (base
 * defense, expo raids); detachments against real attacks never go below
 * five warriors, so nothing trickles in to die free. Lone-harasser guards
 * are exempt: one body answers one pest.
 */
object ClusterSplit {

  /** Below this many warriors the army never splits: no raze detail, no
    * backstab, no standing-guard split - and a threatened base pulls the
    * whole army home instead of a detachment. Small clusters fight and
    * flee as one, or they feed piecemeal. */
  val minSplitArmy: Int = 20

  def keepTogether(totalWarriors: Int): Boolean = totalWarriors < minSplitArmy

  /**
   * Small deathball holds every hull (owner order, PvP/PvZ): below
   * twenty warriors no base-assigned squad exists - no defense
   * divisions, no standing guards - every warrior marches with Alpha,
   * and a threatened main pulls the whole squad home. Terran keeps
   * today's split at every size (mines and siege need answers even
   * small); ladder only, baseless maps never staff home squads anyway.
   */
  def holdDeathball(vsProtoss: Boolean, vsZerg: Boolean, totalWarriors: Int): Boolean =
    (vsProtoss || vsZerg) && keepTogether(totalWarriors)

  /** Percent of warriors that must stay with the main cluster. */
  val mainPercent: Int = 55

  /** PvP deathball ceiling, in warriors: below this every base squad
    * holds at most one hull - detachments split a small ball into free
    * kills, so everything past the first guard marches with Alpha. */
  val pvpDeathballWarriors: Int = 25

  /** Small PvP ball stays whole (owner order): no multi-hull base
    * squads while the whole army is smaller than the ceiling - one
    * guard answers a quiet base, the deathball answers everything
    * else. Other matchups keep today's split. */
  def keepSingles(vsProtoss: Boolean, totalWarriors: Int): Boolean =
    vsProtoss && totalWarriors < pvpDeathballWarriors

  /** Smallest detachment worth sending at a real attack, in warriors. */
  val minDetachment: Int = 5

  /**
   * Warriors allowed outside the main cluster, rounded down. Integer math
   * on purpose: 1.0 - 0.55 is 0.44999 in doubles and would steal one body
   * per hundred from the delegation.
   */
  def maxDelegated(totalWarriors: Int): Int =
    totalWarriors - (totalWarriors * mainPercent) / 100

  def overDelegated(totalWarriors: Int, delegated: Int): Boolean =
    delegated > maxDelegated(totalWarriors)
}
