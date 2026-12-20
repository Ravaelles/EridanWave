package Information.Scouting

import Lifecycle.With
import Performance.Cache
import Utilities.UnitFilters.IsWorker
import ProxyBwapi.Races.Zerg

trait EnemyScouting {
  def enemyHasScoutedUsWithWorker: Boolean = _enemyHasScoutedUsWithWorker
  // No main to scout from (baseless map, or main destroyed mid-game):
  // ourMetro would throw (ourMainCache minBy on empty bases) every
  // frame and freeze the bot. Go through the total accessor instead:
  // any held base's metro zones, else nothing to watch.
  val zonesToLookForEnemyScouts = new Cache(() =>
    With.geography.mainBaseOrBuilding
      .flatMap(base => With.geography.metros.find(_.bases.contains(base)))
      .map(_.zones).getOrElse(Vector.empty))
  val enemyScouts = new Cache(() => With.units.enemy.filter(u => u.isAny(Zerg.Overlord, IsWorker) && u.likelyStillThere && zonesToLookForEnemyScouts().contains(u.zone)))

  private var _enemyHasScoutedUsWithWorker = false

  protected def updateEnemyScouting(): Unit = {
    _enemyHasScoutedUsWithWorker ||= With.geography.ourBases.exists(_.enemies.exists(IsWorker))
  }
}
