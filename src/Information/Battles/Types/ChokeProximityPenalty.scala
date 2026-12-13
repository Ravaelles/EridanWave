package Information.Battles.Types

/**
 * Choke-mouth penalty (pure numbers, no game access): a push whose
 * centroid holds inside seven and a half tiles of a choke fights the verdict bar
 * hiked by 0.3 - on the -1..1 scale the fight needs a significant
 * advantage to say yes. Lanes funnel volleys and wall-offs; the sim
 * shows how the push dies inside, this bar decides whether to walk in
 * at all. Verdict-only like the tank-choke bar, so it stays on
 * regardless of the collision sim. Stacks with the badness-based
 * choke modifier when both fire: both describe real costs of the
 * same mouth, the same way tank cover stacks today.
 */
object ChokeProximityPenalty {

  /** Inside this of a choke mouth, in tiles, the lane owns the verdict. */
  val proximityTiles: Double = 7.5

  /** Fight bar hike inside the mouth, on the verdict scale. */
  val penaltyDelta: Double = 0.3

  def shouldPenalize(chokeDistTiles: Double): Boolean =
    chokeDistTiles <= proximityTiles
}
