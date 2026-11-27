package Micro.Targeting

/**
 * Targeting strategy (owner order): how a hull aims, passed to the
 * unit instead of hard-wired into the seam. The pack still votes one
 * shared queue; the strategy only answers the own pick from it - who
 * shoots whom when the queue disagrees with the feet. Costs and ids
 * read the same for every hull, so the line converges instead of
 * splitting. Pure numbers for the suite; the FocusFire seam builds
 * the reach set off bonusTiles and reads the pick.
 */
abstract class TargetingStrategy {

  /** Reach past the gun, in tiles: hittable now, or a short walk away. */
  def bonusTiles: Double

  /**
   * Own pick from the shared queue: at most the reach set, never past
   * it. Nothing in reach means no pick here; the caller strives at the
   * queue head instead.
   */
  def pick(queue: Vector[Int], hittable: Set[Int], costToKill: Int => Int): Option[Int]

  /** Cheapest victim first, id order breaks ties so the line agrees. */
  protected def cheapest(hittable: Seq[Int], costToKill: Int => Int): Option[Int] =
    hittable.reduceLeftOption((a, b) =>
      if (costToKill(a) < costToKill(b) || (costToKill(a) == costToKill(b) && a < b)) a else b)
}

/**
 * Most wounded in range now: the weakest hittable victim, no matter
 * how wounded the shooter is. No chase, no head, no health gate.
 */
object MostWounded extends TargetingStrategy {
  val bonusTiles: Double = 0.0
  def pick(queue: Vector[Int], hittable: Set[Int], costToKill: Int => Int): Option[Int] =
    cheapest(queue.filter(hittable.contains), costToKill)
}

/**
 * Most wounded in range or a short walk: the weakest victim inside
 * gun reach plus the bonus, no matter how wounded the shooter is.
 * Eight is the total reach in tiles: weapon range 4 plus bonus 4.
 * The walk-down replaces the old head chase and the health gate.
 */
object MostWoundedBonusEight extends TargetingStrategy {
  val bonusTiles: Double = 4.0
  def pick(queue: Vector[Int], hittable: Set[Int], costToKill: Int => Int): Option[Int] =
    cheapest(queue.filter(hittable.contains), costToKill)
}

/**
 * Nearest in the shared order: the queue's first hittable, never a
 * cheaper one behind it. Convergence over thrift.
 */
object Nearest extends TargetingStrategy {
  val bonusTiles: Double = 0.0
  def pick(queue: Vector[Int], hittable: Set[Int], costToKill: Int => Int): Option[Int] =
    queue.find(hittable.contains)
}
