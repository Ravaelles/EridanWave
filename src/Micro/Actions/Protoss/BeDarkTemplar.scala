package Micro.Actions.Protoss

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Agency.{Commander, UnitBehavior}
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

object BeDarkTemplar extends Action with UnitBehavior {

  /**
   * Safe engagement floor vs completed statics, in edge tiles (owner
   * order): a Dark Templar engages clear targets while standing at
   * least this far from every completed Photon Cannon / Sunken
   * Colony. Cannon range is 7 and sunken 6, so 7.5 keeps the hull
   * outside every shot while still reaching workers that generic
   * Combat would flee from (it sees the static as a threat and
   * walks away long before the DT is actually in danger).
   */
  val cannonSafeTiles: Double = 7.5

  def mayEngagePastStatic(nearestStaticTiles: Double): Boolean =
    nearestStaticTiles >= cannonSafeTiles

  override def allowed(unit: FriendlyUnitInfo): Boolean = Protoss.DarkTemplar(unit)

  override protected def perform(unit: FriendlyUnitInfo): Unit = {
    if (unit.readyForAttackOrder && With.enemies.exists(_.isTerran)) {
      val mines = unit.matchups.threats.filter(Terran.SpiderMine)
      if (mines.nonEmpty) {
        val mine      = mines.minBy(_.pixelDistanceEdge(unit))
        val radius    = 96
        var snipe     = mine.orderTarget.contains(unit)
        snipe       ||= mine.pixelDistanceEdge(unit) < radius && mines.count(_.pixelDistanceEdge(mine) < radius) == 1
        snipe       &&= mine.visible
        snipe       &&= ! mine.effectivelyCloaked
        if (snipe) {
          unit.agent.toAttack = Some(mine)
          unit.agent.act(this)
          Commander.attack(unit)
        }
      }
    }

    // Cannon-safe engagement (see cannonSafeTiles): take the clear
    // shot while every completed cannon/sunken is at least the safe
    // floor away; inside the ring, generic Combat keeps the hull
    // out through its own flee verdict, unchanged.
    if (unit.readyForAttackOrder) {
      val statics = unit.matchups.enemies.view.filter(e =>
        e.alive && e.complete && e.isAny(Protoss.PhotonCannon, Zerg.SunkenColony))
      val nearestStaticTiles = Maff.minBy(statics)(unit.pixelDistanceEdge(_))
        .map(unit.pixelDistanceEdge(_).toDouble / 32.0).getOrElse(Double.PositiveInfinity)
      if (mayEngagePastStatic(nearestStaticTiles)) {
        Maff.minBy(unit.matchups.targetsInRange.view.filter(t => ! t.unitClass.isBuilding))(_.totalHealth)
          .foreach(target => {
            unit.agent.toAttack = Some(target)
            unit.agent.act(this)
            Commander.attack(unit)
          })
      }
    }
  }
}
