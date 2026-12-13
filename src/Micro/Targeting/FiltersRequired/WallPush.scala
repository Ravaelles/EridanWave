package Micro.Targeting.FiltersRequired

/**
 * Wall-push permission (pure numbers, owner order, PvP wall-in): a
 * healthy Dragoon attacks its nearest target instead of posing at the
 * wall - fresh shields (wound at most fourteen) and hull (eighty HP)
 * or a clear local advantage, and no Photon Cannon inside seven plus
 * epsilon unless advantaged. Singularity Charge needs no special case:
 * the ranges below read live tiles, and inside Cannon reach only the
 * advantage clause spends the volley.
 */
object WallPush {

  /** Photon Cannon reach plus epsilon, in tiles: inside this a Cannon answers. */
  val cannonKeepOutTiles: Double = 7.15

  /** Fresh shields, in wound points: a hull missing this much at most may push. */
  val freshShieldsWound: Int = 14

  /** Hull floor, in total HP: below this only advantage pushes. */
  val hullFloorHp: Int = 80

  /** Significant advantage, in local skim ratio: this far ahead the pack
    * focuses guns down instead of waiting them out. */
  val advantageRatio: Double = 2.0

  def advantaged(usSkim: Double, foeSkim: Double): Boolean =
    foeSkim <= 0 || usSkim / foeSkim >= advantageRatio

  def mayPush(shieldWound: Int, totalHp: Int, nearestCannonTiles: Double, advantaged: Boolean): Boolean =
    shieldWound <= freshShieldsWound &&
      (nearestCannonTiles > cannonKeepOutTiles || advantaged) &&
      (totalHp >= hullFloorHp || advantaged)
}
