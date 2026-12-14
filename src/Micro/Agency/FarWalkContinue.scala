package Micro.Agency

/**
 * Far-walk continuation (owner order, Crona march/rush flap): with no
 * land enemy inside fifteen tiles, a hull already walking at a far
 * goal keeps its standing order - neither the march nor the rush brain
 * re-decides the feet. Two move-writers trading destinations reset BW
 * acceleration every frame (stop-start crawl, never full speed); a
 * mutual stand-down lets the standing order cruise instead.
 *
 * A level, not an edge latch: the hold fires exactly while the cruise
 * inputs hold and drops the frame any of them fails, sharp both ways
 * with no band - so there is no shared state to clear per game and the
 * march and the brain compute the same vote off the same standing BW
 * order, never disagreeing about who owns the walk. Pure flags for the
 * suite; both callers feed the same live reads.
 */
object FarWalkContinue {

  /** Cruise horizon, in tiles: a land warrior inside this owns the frame. */
  val foeHorizonTiles: Double = 15.0

  /** Goals past this, in tiles, count as far: arrivals still re-decide. */
  val farGoalTiles: Double = 2.0

  /** A goal past two tiles still owns the walk: arrivals re-decide. */
  def goalIsFar(goalDistTiles: Double): Boolean =
    goalDistTiles > farGoalTiles

  /** A land warrior inside fifteen tiles owns the frame, not the cruise. */
  def foeNear(nearestLandWarriorTiles: Double): Boolean =
    nearestLandWarriorTiles <= foeHorizonTiles

  /**
   * Cruise vote (pure flags for the suite): a moving hull whose standing
   * BW order is a far Move, with no visible land foe near, keeps cruising -
   * a stand, any other order, an arrival, a near foe, a stuck hull or a
   * retreat hands the frame back the same frame, so contact, recovery
   * and withdrawals always preempt the walk. Fresh eyes only at the call
   * sites, like the dress skip: fog ghosts never break a cruise.
   */
  def continues(
    moving: Boolean,
    orderIsMove: Boolean,
    orderGoalFar: Boolean,
    noLandFoeNear: Boolean,
    stuck: Boolean,
    retreating: Boolean): Boolean =
    moving && orderIsMove && orderGoalFar && noLandFoeNear && ! stuck && ! retreating
}
