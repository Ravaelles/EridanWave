package Micro.Targeting

/**
 * Targeting strategy (owner order): how a hull aims, passed to the
 * unit instead of hard-wired into the seam. The pack still votes one
 * shared queue; the strategy only answers the own pick from it - who
 * shoots whom when the queue disagrees with the feet. Wounds and ids
 * read the same for every hull, so the line converges on one victim
 * instead of each dueling whatever stands nearest to it. Pure numbers
 * for the suite; the FocusFire seam builds the reach set off
 * bonusTiles and reads the pick.
 */
abstract class TargetingStrategy {

  /** Reach past the gun, in tiles: hittable now, or a short walk away. */
  def bonusTiles: Double

  /**
   * Own pick from the shared queue: at most the reach set, never past
   * it. Nothing in reach means no pick here; the caller strives at the
   * shared victim instead of dueling alone.
   */
  def pick(queue: Vector[Int], hittable: Set[Int], woundOf: Int => Int): Option[Int]

  /** Most wounded first, id order breaks ties so the line agrees. */
  protected def mostWounded(hittable: Seq[Int], woundOf: Int => Int): Option[Int] =
    hittable.reduceLeftOption((a, b) =>
      if (woundOf(a) > woundOf(b) || (woundOf(a) == woundOf(b) && a < b)) a else b)
}

/**
 * Most wounded in range now: raw missing HP, no matter how wounded the
 * shooter is. No cost math, no chase, no head, no health gate.
 */
object MostWounded extends TargetingStrategy {
  val bonusTiles: Double = 0.0
  def pick(queue: Vector[Int], hittable: Set[Int], woundOf: Int => Int): Option[Int] =
    mostWounded(queue.filter(hittable.contains), woundOf)
}

/**
 * Most wounded in range or a short walk: raw missing HP inside gun
 * reach plus the bonus, no matter how wounded the shooter is. Eight
 * is the total reach in tiles: weapon range 4 plus bonus 4. The
 * walk-down replaces the old head chase and the health gate.
 */
object MostWoundedBonusEight extends TargetingStrategy {
  val bonusTiles: Double = 4.0
  def pick(queue: Vector[Int], hittable: Set[Int], woundOf: Int => Int): Option[Int] =
    mostWounded(queue.filter(hittable.contains), woundOf)
}

/**
 * Nearest in the shared order: the queue's first hittable, never a
 * more wounded one behind it. Convergence over thrift.
 */
object Nearest extends TargetingStrategy {
  val bonusTiles: Double = 0.0
  def pick(queue: Vector[Int], hittable: Set[Int], woundOf: Int => Int): Option[Int] =
    queue.find(hittable.contains)
}
