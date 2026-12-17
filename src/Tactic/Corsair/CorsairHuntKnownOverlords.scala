package Tactic.Corsair

import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Squads.support.SquadAcePilots

/**
 * Visit remembered Overlords near the Corsair (not just the neighbourhood,
 * but never across the map): the nearest to the unit that no anti-air
 * weapon covers. Covered Overlords are left alone - visiting means dying.
 * Per-unit nearest keeps the squad distributed instead of converging every
 * Corsair onto one Overlord by our main (override contract: never widen).
 */
object CorsairHuntKnownOverlords {

  val AaCoverTiles = 7.1

  /** Spore clearance, in tiles (owner order, Steamhammer corsair
    * hunt): an Overlord closer than this to a Spore Colony is
    * covered ground - the hunt stands down and scouting owns
    * the idle hull instead. */
  val sporeClearTiles: Double = 4.0

  /** Spore-clear (pure tiles for the suite): this far or farther
    * from the nearest spore the Overlord is attackable. */
  def sporeClear(distToNearestSporeTiles: Double): Boolean =
    distToNearestSporeTiles >= sporeClearTiles

  /** Spore-clear read (thin game seam): no live remembered Spore
    * Colony inside the clearance of this Overlord. */
  def sporeClear(overlord: UnitInfo): Boolean =
    ! With.units.enemy.exists(e =>
      e.likelyStillThere && Zerg.SporeColony(e) &&
        e.tileDistanceCenter(overlord.pixel) < sporeClearTiles)

  def overlord(unit: FriendlyUnitInfo): Option[UnitInfo] = {
    if ( ! With.enemies.exists(_.isZerg)) return None

    With.units.enemy.filter(o => Zerg.Overlord(o) && o.likelyStillThere).toSeq
      .sortBy(_.pixelDistanceSquared(unit.pixel))
      .find(o => ! (o.hitPoints <= 0 && o.visible) && ! covered(o))
  }

  private def covered(overlord: UnitInfo): Boolean =
    With.units.enemy.exists(e => e.likelyStillThere && e.canAttackAir
      && e.tileDistanceCenter(overlord.pixel) < AaCoverTiles)

  def act(squad: SquadAcePilots, unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Corsair(unit)) return false

    overlord(unit).exists(target => {
      unit.squadIntend(squad).setTargets(Seq(target)).setTerminus(target.pixel)
      unit.agent.act("CorsairHuntKnown")
      true
    })
  }
}
