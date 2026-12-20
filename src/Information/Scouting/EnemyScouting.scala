package Information.Scouting

import Lifecycle.With
import Performance.Cache
import Utilities.UnitFilters.IsWorker
import ProxyBwapi.Races.Zerg

trait EnemyScouting {
  def enemyHasScoutedUsWithWorker: Boolean = _enemyHasScoutedUsWithWorker
  // Baseless maps have no main/metro to scout from: ourMetro would throw
  // (ourMainCache minBy on empty bases) every frame and freeze the bot.
  // Situation guard, not a map-kind flag: no our bases -> no zones to watch.
  val zonesToLookForEnemyScouts = new Cache(() => if (With.geography.ourBases.isEmpty) Vector.empty else With.geography.ourMetro.zones)
  val enemyScouts = new Cache(() => With.units.enemy.filter(u => u.isAny(Zerg.Overlord, IsWorker) && u.likelyStillThere && zonesToLookForEnemyScouts().contains(u.zone)))

  private var _enemyHasScoutedUsWithWorker = false

  protected def updateEnemyScouting(): Unit = {
    _enemyHasScoutedUsWithWorker ||= With.geography.ourBases.exists(_.enemies.exists(IsWorker))
  }
}
