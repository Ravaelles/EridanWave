package Micro.Targeting

import Mathematics.WoundMargin

/**
 * Cannon discipline (owner order, BetaStar grind): dragoons never stand
 * inside cannon reach and never pick the cannon without a real
 * advantage - chewing a Photon Cannon at parity trades the hull for
 * nothing, since the gun outranges the blade. Chew what can be chewed
 * (pylons, gateways) instead; the cannon waits for +50%. The same +50%
 * owns both halves: an advantaged line grinds the gun instead of
 * leaving it, so a literal always-leave could never kill a cannon at
 * any odds. Pure numbers for the suite; callers feed live reads.
 */
object CannonDiscipline {

  /** Cannon keep-off, in tiles: never stand inside cannon reach. */
  val keepOffBaseTiles: Double = 7.2

  /**
   * Wounded hulls stand further out, in tiles: a whole hull adds
   * nothing, a fully wounded hull a whole tile - the band readers name
   * the tiles, never recompute them.
   */
  def keepOffTiles(wound01: Double): Double =
    keepOffBaseTiles + WoundMargin(0.0, 1.0).tiles(wound01)

  /**
   * Leave the cannon (pure tiles for the suite): a dragoon inside the
   * wound-scaled trigger walks out instead of planting volleys into an
   * outranging gun. Advantaged lines grind instead - the +50% below
   * owns the exception, so the keep-off never vetoes a won push.
   */
  def shouldLeave(cannonTiles: Double, wound01: Double, advantaged: Boolean): Boolean =
    ! advantaged && cannonTiles <= keepOffTiles(wound01)

  /** Cannon pick bar, in combat-eval score: chew it only at +50%. */
  val attackAdvantageScore: Double = 150.0

  /** Advantaged at +50%, in the same skim score as the push bars. */
  def advantaged(score: Double): Boolean =
    score >= attackAdvantageScore

  /**
   * Covered chase (owner order, BetaStar even-fight grind): never walk
   * a warrior down that sits under a live shooting gun without +50% -
   * an even fight under cannon cover is a donation, not a duel, since
   * the gun casts the deciding vote. Pure flags for the suite.
   */
  def coveredChase(isDragoon: Boolean, targetCovered: Boolean, advantaged: Boolean): Boolean =
    isDragoon && targetCovered && ! advantaged

  /**
   * Cannon pick legality (pure flags for the suite): live cannons wait
   * for +50% - the ladder chews what it can already hit instead of
   * trading hulls into an outranging gun. Free shots stay legal through
   * the caller, like the Sunken masonry.
   */
  def mayPickCannon(isCannon: Boolean, advantaged: Boolean, inOurRange: Boolean): Boolean =
    ! isCannon || advantaged || inOurRange
}
