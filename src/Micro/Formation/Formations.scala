package Micro.Formation

import Mathematics.Points.Pixel
import Tactic.Squads.FriendlyUnitGroup

object Formations {
  def march(group: FriendlyUnitGroup, destination: Pixel) : Formation = {
    new FormationStandard(group, FormationStyleMarch, destination)
  }

  def guard(group: FriendlyUnitGroup, toGuard: Option[Pixel]): Formation = {
    val guardPixel = toGuard.getOrElse(group.homeConsensus)
    val guardZone = guardPixel.zone
    guardZone.exitOriginal
      .map(exit => FormationZone(group, guardZone, exit))
      // No-exit fallback guards the pixel the caller named, not
      // homeConsensus (review fix): forward guard requests keep
      // their ground when the zone has no original exit read.
      .getOrElse(new FormationStandard(group, FormationStyleGuard, guardPixel))
  }

  def disengage(group: FriendlyUnitGroup, towards: Option[Pixel] = None): Formation = {
    new FormationStandard(group, FormationStyleDisengage, towards.getOrElse(group.homeConsensus))
  }
}
