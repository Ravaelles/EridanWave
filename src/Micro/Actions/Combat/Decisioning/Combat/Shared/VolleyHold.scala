package Micro.Actions.Combat.Decisioning.Combat.Shared

/**
 * Loaded-volley hold (owner order: never yield ground for free): one
 * verdict for loaded guns, shared by every mover that could walk past
 * a volley. Not to be confused with the DPS algebra in
 * Micro.Matchups.VolleyDiscipline, which answers whether a volley is
 * worth firing at all - this answers only the last mile: hold or walk. A warrior whose gun is loaded with something hittable in
 * reach holds the volley instead of walking - attack if the shot is
 * ready, hold if it is still aiming. Retreating hulls keep their way
 * out: the fallback owns their shots, never this gate. Pure flags
 * for the suite; each caller keeps its own movement math and its own
 * attack-vs-hold split, but the question "shoot or walk" has exactly
 * one answer now - the dance rung, the charge, the terminal, the
 * scavenge leg, the dress step and the dying hold all ask here, so
 * no two classes can disagree about a loaded volley again.
 */
object VolleyHold {

  /**
   * Loaded volley owns the frame (pure flags for the suite): not
   * retreating, gun loaded, something hittable in reach. Cooldown and
   * contact still gate the callers; this answers only the last mile.
   */
  def shouldVolley(retreating: Boolean, cooldownLeft: Int, hasHittable: Boolean): Boolean =
    ! retreating && cooldownLeft <= 0 && hasHittable

  /**
   * Geometric epsilon, in tiles: a target exactly at max range reads
   * hittable to the matchup grids while the gun cannot truly speak -
   * holding that volley parks the hull in silence. Inside the epsilon
   * the shot is real; on the line the hull closes instead of holding.
   */
  var rangeEpsilonTiles: Double = 0.05

  /**
   * Truly in range (pure pixels for the suite): edge distance inside
   * the gun minus the epsilon. Callers plant volleys only past this -
   * anything farther out is closed, never held.
   */
  def geometricallyInRange(distPixels: Double, rangePixels: Double): Boolean =
    distPixels <= rangePixels - rangeEpsilonTiles * 32.0
}
