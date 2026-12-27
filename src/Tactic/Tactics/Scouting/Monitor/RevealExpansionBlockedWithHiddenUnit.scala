package Tactic.Tactics.Scouting.Monitor

import Information.Geography.Types.Base
import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.Races.Zerg

/**
 * Expo reveal duty (Atlantis DetectNewBasePotentiallyBlocked): which planned
 * base needs an eye, and whether the first eye may go. Stateless decision;
 * TacticMonitor owns the actual assignment (single lock) and the death
 * memory, so the priority lives in exactly one method.
 */
object RevealExpansionBlockedWithHiddenUnit {

  /** Lurkers this close to our main keep the first eye home. */
  val lurkerNearMainTiles: Double = 50.0

  /** Enemies this close to the site count as blocking presence. */
  val blockerTiles: Double = 4.0

  def lurkerThreatensMain(distTiles: Double): Boolean =
    distTiles < lurkerNearMainTiles

  def siteBlocked(distTiles: Double): Boolean =
    distTiles < blockerTiles

  /** Planned base with enemy presence, if any. Live blockers only
    * (review fix): a fogged memory of a departed unit must not keep
    * summoning an eye to an empty site. */
  def siteToReveal(): Option[Base] =
    With.geography.bases.find(b =>
      b.plannedExpoRecently && With.units.enemy.exists(e =>
        e.alive && e.likelyStillThere && ! e.flying &&
          siteBlocked(e.pixelDistanceCenter(b.heart.center) * Maff.inv32)))

  /** The first eye may go even when it's the only one. */
  def mayUseFirstEye: Boolean =
    ! With.geography.mainBaseOrBuilding.exists(main =>
      With.units.enemy.exists(e => e.alive && e.likelyStillThere && Zerg.Lurker(e) &&
        lurkerThreatensMain(e.pixelDistanceCenter(main.heart.center) * Maff.inv32)))
}
