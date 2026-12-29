package Micro.Targeting

/**
 * Sunken discipline (owner order, PvZ grind): a weak line never stands
 * inside twelve tiles of a live Sunken Colony - the gun outranges every
 * ground duel, so walking onto it at most +50% globally without a +100%
 * local edge donates the push before the duel even starts. Advantaged
 * lines grind instead, so the keep-off never vetoes a won push. Cloaked
 * blades bypass it - their brain owns Sunkens through coverage and the
 * expansion snipe, never through the line vote. Pure numbers for the
 * suite; callers feed live reads.
 */
object SunkenDiscipline {

  /** Sunken keep-off, in tiles: never stand inside this of a live colony. */
  val keepOffTiles: Double = 12.0

  /** Weak army bar, in combat-eval score: at or below +50% the ban owns weak lines. */
  val weakArmyScore: Double = 150.0

  /** Local edge that lifts the ban, in combat-eval score: +100% grinds instead. */
  val attackAdvantageScore: Double = 200.0

  /** Sunken proximity radius, in tiles (owner order): inside this
    * of a live colony the fight bar rises - one number for the
    * keep-off lift and the static latch alike. */
  val nearTiles: Double = 15.0

  /** Sunken proximity bonus, in score points (owner order): the
    * fifty points every near-Sunken fight bar reads. */
  val nearBonusScore: Double = 50.0

  /**
   * Keep off the Sunken (pure flags for the suite): an uncloaked hull
   * inside the band with a weak army and no crushing local edge walks
   * out instead of planting volleys into an outranging gun. Inside
   * the proximity radius the lift bar carries the near bonus - the
   * band itself sits inside it, so weak lines need +150% local.
   */
  def shouldKeepOff(cloaked: Boolean, sunkenTiles: Double, globalScore: Double, localScore: Double): Boolean =
    ! cloaked && sunkenTiles < keepOffTiles && globalScore <= weakArmyScore &&
      localScore < attackAdvantageScore + (if (sunkenTiles <= nearTiles) nearBonusScore else 0.0)
}
