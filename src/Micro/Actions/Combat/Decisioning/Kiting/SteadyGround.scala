package Micro.Actions.Combat.Decisioning.Kiting

/**
 * Steady ground (owner order): one verdict for every backward move.
 * A hull with fresh shields never yields - hide-away, contact flight
 * and the kite leg all stand down. A dragoon healthier than its pack's
 * dragoon average stands with the line instead of kiting on its own
 * wound while its mates chew together. Anything else keeps the old
 * ladder untouched. Single method by construction: every caller asks
 * the same question and must get the same answer.
 */
object SteadyGround {

  /**
   * No backward moves (pure numbers for the suite): fresh shields hold,
   * or (dragoons only) a hull above its squad's dragoon average holds.
   * Mate average needs mates to compare against - lone hulls never
   * qualify on the average, only on fresh shields.
   */
  def standsFirm(
    profile: KiteProfile,
    isDragoon: Boolean,
    shieldWound: Int,
    myHp: Int,
    mateHpTotal: Int,
    mateCount: Int): Boolean =
    shieldWound <= profile.freshShieldWound ||
      (isDragoon && KiteRetreat.standsWithWeakerPack(mateHpTotal, mateCount, myHp))
}
