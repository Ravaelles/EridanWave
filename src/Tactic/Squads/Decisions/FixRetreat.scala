package Tactic.Squads.Decisions

/**
 * FixRetreat (owner order): a hull walking a retreat farther
 * than three tiles from its nearest land friend is misrouted -
 * its road leads through the enemy it fled (a High Templar
 * walked straight into the army that found it and died). The
 * fix turns the hull back to that friend and holds until it
 * stands within one tile. Entry and release are a latched
 * pair (rule 10): entry past three, release inside one, never
 * on the entry edge. Fliers never read it - their roads pass
 * over armies by right.
 */
object FixRetreat {

  /** Isolation entry, in tiles: past this from the nearest
    * land friend the retreat walk is declared misrouted. */
  val isolateTiles: Double = 3.0

  /** Arrival release, in tiles: inside this of the nearest
    * land friend the fix lets go. */
  val arriveTiles: Double = 1.0

  /** Needs the fix (pure tiles for the suite). */
  def needsReturn(distToNearestFriendTiles: Double): Boolean =
    distToNearestFriendTiles > isolateTiles

  /** Arrived (pure tiles for the suite). */
  def arrived(distToNearestFriendTiles: Double): Boolean =
    distToNearestFriendTiles < arriveTiles
}
