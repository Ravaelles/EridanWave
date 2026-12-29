package Macro.Actions

import Information.Geography.Bases
import Lifecycle.With
import Mathematics.Maff
import Placement.Access.{PlaceLabels, PlacementQuery}
import ProxyBwapi.Races.{Protoss, Zerg}

/**
 * Lurker cannon defense (owner orders 2026-12-29, Steamhammer
 * PvZ loss: lurkers detected at the base but the bank held too
 * few minerals for even one photon cannon, and the line died
 * unanswered). Sibling of EmergencyCannonExtender (the DT-camp
 * ring). Demand lives in the single cannon decider now -
 * MacroCounting.cannonTargetForBase takes the per-base lurker
 * count as a max term (review fix: a second demand decider
 * beside the floor double-ordered same-tick) - and ORDERING
 * rides ensureBaseDefenseMinimums/buildDefensesAtBase as
 * before. This seam's unique contribution is the mineral
 * release (review Major 8): while a cannon is still owed at
 * the threatened base and the bank cannot yet afford the
 * cannon package (cannons, plus Forge+Pylon when still
 * missing), current Probe/Gateway/Zealot production is
 * cancelled through the ordinary cancel channel (sim requests
 * dropped, in-flight work refunded by the Cancel action) so
 * the cannon becomes affordable THIS cycle. The release only
 * fires when a cannon placement actually exists at that base
 * (order-before-cancel: never cancel production for a gun
 * nobody can build).
 *
 * Defense base (owner order 2026-12-29 + review fix): a held
 * natural with a COMPLETE pylon that lurkers actually threaten
 * owns the line - cannons never go to main around a powered
 * natural at war, and never to the natural for lurkers
 * camping main. Otherwise the base nearest the lurker
 * centroid (the main, when it is the only base).
 *
 * Pure kernels beside the caller; the seam reads live game
 * state (rule 43) and issues through MacroSim.
 */
object LurkerCannonDefense extends MacroActions {

  /** Threat radius around a base, in ground tiles (mirrors the
    * DT extender's gate): lurkers beyond it are a sighting,
    * not a siege of this base. */
  val lurkerThreatTiles: Double = 15.0

  /** Defense-base selection kernel (pure flags for the suite):
    * powered natural AND lurkers threatening it. */
  def defenseBaseIsNatural(hasNaturalBase: Boolean, naturalHasCompletePylon: Boolean, lurkersThreatenNatural: Boolean): Boolean =
    hasNaturalBase && naturalHasCompletePylon && lurkersThreatenNatural

  /** Release pricing: what the owed cannons actually cost,
    * including the Forge+Pylon package when the Forge is not
    * complete yet (pure numbers for the suite - class prices
    * single-homed, review fix: the old flat 150 ceiling could
    * not deliver a first cannon at 400 total). */
  def lurkerReleaseNeededMinerals(toOrder: Int, forgeComplete: Boolean): Int =
    toOrder * Protoss.PhotonCannon.mineralPrice +
      (if (forgeComplete) 0 else Protoss.Forge.mineralPrice + Protoss.Pylon.mineralPrice)

  /** Resource-release kernel (pure numbers for the suite):
    * cannons still owed at the base and the bank below the
    * package price - production gives the minerals back. */
  def lurkerReleaseApplies(minerals: Int, detectedLurkers: Int, cannonsAtThreatenedBase: Int, forgeComplete: Boolean): Boolean = {
    val toOrder = lurkerCannonsWanted(detectedLurkers) - cannonsAtThreatenedBase
    toOrder > 0 && minerals < lurkerReleaseNeededMinerals(toOrder, forgeComplete)
  }

  def run(): Unit = {
    if ( ! With.self.isProtoss || With.umsMode) return

    val bases = With.geography.ourBases
    if (bases.isEmpty) return

    val lurkers = With.units.enemy.view
      .filter(e => e.alive && e.likelyStillThere && Zerg.Lurker(e)).toSeq
    if (lurkers.isEmpty) return

    def threateningAt(base: Information.Geography.Types.Base): Int =
      lurkers.count(l => l.tile.groundTiles(base.heart.center) <= lurkerThreatTiles)
    if ( ! bases.exists(b => threateningAt(b) > 0)) return

    // Defense base: powered natural under actual threat wins;
    // otherwise the base nearest the lurker centroid.
    val naturalBase = Bases.natural
    val naturalCompletePylon = naturalBase.exists(b =>
      b.ourUnits.exists(u => u.alive && u.complete && Protoss.Pylon(u)))
    val lurkersThreatenNatural = naturalBase.exists(b => threateningAt(b) > 0)
    val useNatural = defenseBaseIsNatural(
      hasNaturalBase = naturalBase.isDefined,
      naturalHasCompletePylon = naturalCompletePylon,
      lurkersThreatenNatural = lurkersThreatenNatural)
    val centroid = Maff.centroid(lurkers.map(_.pixel))
    val threatenedBase =
      if (useNatural) naturalBase.get
      else bases.minBy(b => centroid.tile.groundTiles(b.heart.center))

    val detectedAtBase = threateningAt(threatenedBase)
    if (detectedAtBase <= 0) return

    val cannonsAtBase = threatenedBase.ourUnits.count(Protoss.PhotonCannon(_))
    if ( ! lurkerReleaseApplies(With.self.minerals, detectedAtBase, cannonsAtBase, haveComplete(Protoss.Forge))) return

    // Orderable check BEFORE cancelling (review fix): the floor
    // seam already ran this tick - only free minerals when a
    // cannon placement actually exists at this base for it to
    // build on (the buildDefensesAtBase query shape).
    val probe = new PlacementQuery(Protoss.PhotonCannon)
      .requireBase(threatenedBase).requireLabelYes(PlaceLabels.Defensive)
    if ( ! With.placement.get(Protoss.PhotonCannon).exists(f => probe.accept(f))) return

    cancel(Protoss.Probe, Protoss.Gateway, Protoss.Zealot)
  }
}
