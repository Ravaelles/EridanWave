package ProxyBwapi.UnitClasses

import Lifecycle.With
import bwapi.UnitType

object UnitClasses {
  // Game-free fallback (ported from EridanWave with the StarEngine
  // harness): UnitTypes are enum data and UnitClass is a case class
  // with value equality, so tests can build classes with no game
  // behind With.proxy. In-game reads keep the proxy's own copies.
  private lazy val staticAll: Vector[UnitClass] = UnitTypes.all.map(UnitClass)
  private lazy val staticById: Vector[UnitClass] = {
    val maxId = staticAll.map(_.id).max
    (0 to maxId).map(i => staticAll.find(_.id == i)
      .getOrElse(staticAll.find(_.bwapiType == UnitType.None).get)).toVector
  }
  def all: Vector[UnitClass] = if (With.proxy != null) With.proxy.unitClasses else staticAll
  def get(unitType: UnitType): UnitClass =
    if (With.proxy != null) With.proxy.unitClassesById(unitType.id) else staticById(unitType.id)
  lazy val None: UnitClass = all.find(_.bwapiType == UnitType.None).get
  lazy val Unknown: UnitClass = all.find(_.bwapiType == UnitType.Unknown).get
}
