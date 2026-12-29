package Macro.Actions

import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.Races.{Protoss, Zerg}

/**
 * Lurker cannon defense (owner order 2026-12-29, Steamhammer
 * PvZ loss: lurkers detected at the base but the bank held too
 * few minerals for even one photon cannon, and the line died
 * unanswered). Sibling of EmergencyCannonExtender (the DT-camp
 * ring): this seam owns the lurker-field case at the threatened
 * base - demand is one cannon for a lurker presence, two for a
 * field of three-plus - and, critically, it FREES the minerals:
 * while the cannon is still owed and the bank sits below 150,
 * current Probe/Gateway/Zealot production is cancelled through
 * the ordinary cancel channel (sim requests dropped, in-flight
 * builds/units refunded by the Cancel action) so the cannon
 * becomes affordable THIS cycle instead of after the next
 * mining trip the lurkers interrupt. At/above 150 minerals
 * nothing is cancelled - the bank already affords the cannon.
 * Ordering rides the shared buildDefensesAtBase mechanism (Forge
 * prerequisite, pylon-first, per-base ceiling clamp included) -
 * no parallel ordering path.
 *
 * Pure kernels beside the caller; the seam reads live game
 * state (rule 43) and issues through MacroSim.
 */
object LurkerCannonDefense extends MacroActions {

  /** Mineral-release ceiling (owner order 2026-12-29): below
    * this bank, owed cannons trigger production cancels. */
  val mineralReleaseMax: Int = 150

  /** Lurker count at which the second cannon is owed. */
  val lurkerPairThreshold: Int = 3

  /** Cannon demand (pure count for the suite): no lurkers, no
    * demand; any smaller presence wants one cannon at the
    * threatened base; three-plus wants the pair. */
  def lurkerCannonsWanted(detectedLurkers: Int): Int =
    if (detectedLurkers <= 0) 0
    else if (detectedLurkers >= lurkerPairThreshold) 2
    else 1

  /** Resource-release kernel (pure numbers for the suite): the
    * bank cannot afford the owed cannon yet and production must
    * give the minerals back. */
  def lurkerReleaseApplies(minerals: Int, detectedLurkers: Int, cannonsAtThreatenedBase: Int): Boolean =
    minerals < mineralReleaseMax &&
      lurkerCannonsWanted(detectedLurkers) > cannonsAtThreatenedBase

  def run(): Unit = {
    if ( ! With.self.isProtoss || With.umsMode) return

    val lurkers = With.units.enemy.view
      .filter(e => e.alive && e.likelyStillThere && Zerg.Lurker(e)).toSeq
    if (lurkers.isEmpty) return

    val bases = With.geography.ourBases
    if (bases.isEmpty) return

    // Threatened base = ours nearest the lurker centroid.
    val centroid = Maff.centroid(lurkers.map(_.pixel))
    val threatenedBase = bases.minBy(b => centroid.tile.groundTiles(b.heart.center))
    val cannonsAtBase = threatenedBase.ourUnits.count(Protoss.PhotonCannon(_))
    val wanted = lurkerCannonsWanted(lurkers.size)
    if (wanted <= cannonsAtBase) return

    // Free the minerals first (only under the ceiling): cancel
    // today's Probe/Gateway/Zealot production through the shared
    // cancel channel - sim requests drop and in-flight work
    // refunds, so the cannon order below becomes affordable now.
    if (lurkerReleaseApplies(With.self.minerals, lurkers.size, cannonsAtBase))
      cancel(Protoss.Probe, Protoss.Gateway, Protoss.Zealot)

    // Desired TOTAL at the threatened base, clamped by the shared
    // per-base ceiling helper inside buildDefensesAtBase.
    buildDefensesAtBase(wanted, Protoss.PhotonCannon, Seq.empty, threatenedBase)
  }
}
