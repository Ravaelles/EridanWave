package Debugging

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.{Pixel, Points, Tile, TileRectangle}
import Performance.Tasks.TimedTask
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.UnitInfo
import Utilities.Time.Seconds
import bwapi.MouseButton

object Camera {

  /** Anchor pick (pure for the suite): the lowest-ID alive warrior, never
    * ammo or workers - IDs only grow, so the frame follows one veteran
    * until it dies instead of jumping between living hulls. A death hands
    * the camera to the next veteran, exactly once. */
  def anchorWarrior(units: Seq[UnitInfo]): Option[UnitInfo] =
    Maff.minBy(units.view.filter(u =>
      u.alive && u.unitClass.isWarrior &&
        u.isNone(Protoss.Interceptor, Protoss.Scarab, Terran.SpiderMine)))(_.id)
}

class Camera extends TimedTask {
  withSkipsMax(0)
  withCosmetic(true)
  
  private var tweenFrom   : Pixel     = Points.middle
  private var focus       : Pixel     = With.self.startTile.center
  private var focusUnit   : UnitInfo  = _
  
  private val refocusLimit      = 96
  private var focusFrame        = -240
  private val tweenFrames       = 24
  private var impatienceFrames  = 24 * 10
  
  var obscurityByUnit   : Map[UnitInfo, Double] = Map.empty
  var visibleArea       : TileRectangle         = TileRectangle(Tile(0, 0), Tile(0, 0))
  var visibleUnits      : Set[UnitInfo]         = Set.empty

  private def totalInterest(unit: UnitInfo): Double = {
    val interestBattle    = if (unit.battle.exists(_.enemy.units.exists(u => u.canAttack && ! u.unitClass.isWorker))) 100.0 else 1.0
    val obscurityUnit     = 15 * 24 + obscurityByUnit(unit)
    val interestActivity  = if (unit.training || unit.upgrading || unit.teching || unit.moving || unit.presumptiveTarget.exists(_.isEnemyOf(unit))) 3.0 else 1.0
    val interestNovelty   = if (With.framesSince(unit.frameDiscovered) < Seconds(15)() && With.units.countOurs(unit.unitClass) == 1) 5.0 else 1.0
    interestBattle * obscurityUnit * interestActivity * interestNovelty
  }

  override def onRun(budgetMs: Long): Unit = {
    // Enable autocamera until we interact with the screen
    val mousePosition = new Pixel(With.game.getMousePosition)
    if (mousePosition.x > 10 && mousePosition.x < 630 && mousePosition.y > 10 && mousePosition.y < 470) {
      With.configuration = With.configuration.copy(camera = With.configuration.camera && ! With.game.getMouseState(MouseButton.M_LEFT))
      With.configuration = With.configuration.copy(camera = With.configuration.camera && ! With.game.getMouseState(MouseButton.M_MIDDLE))
      With.configuration = With.configuration.copy(camera = With.configuration.camera && ! With.game.getMouseState(MouseButton.M_RIGHT))
    }

    if ( ! With.configuration.camera) { return }

    val interestGain  = 1.0 / impatienceFrames
    val interestDecay = 2 * interestGain

    obscurityByUnit = With.units.ours
      .map(unit => {
        var interest = obscurityByUnit.getOrElse(unit, 1.0)
        if (visibleUnits.contains(unit)) interest -= 5 else interest += 1
        interest = Math.max(1.0, interest)
        (unit, interest)
      }).toMap
    
    val eligibleUnits       = With.units.ours.filter(_.isNone(Protoss.Interceptor, Protoss.Scarab, Terran.SpiderMine))
    val unitInterests       = eligibleUnits.map(unit => (unit, totalInterest(unit)))
    val mostInterestingUnit = Maff.maxBy(unitInterests)(_._2)

    // Hard anchor (owner order): the frame always follows the lowest-ID
    // alive warrior instead of chasing centroids and novelties - the
    // pick cannot flap (IDs only grow), so the only jump left is the
    // handover on death, carried by the tween below. No warriors left:
    // fall back to the novelty pick instead of freezing.
    Camera.anchorWarrior(With.units.ours.toSeq) match {
      case Some(anchor) => followAnchor(anchor)
      case None if mostInterestingUnit.isDefined =>
        focusOn(mostInterestingUnit.get._1)
        if (focusUnit != null && focusUnit.battle.isDefined) {
          setCameraSpeed(With.configuration.cameraDynamicSpeedSlowest)
        }
        else {
          setCameraSpeed(With.configuration.cameraDynamicSpeedFastest)
        }
      case None =>
    }
    
    tween()
  
    visibleArea   = TileRectangle(With.viewport.start.tile, With.viewport.start.asPixel.add(Pixel(640, 400)).tile)
    visibleUnits  = With.units.inTileRectangle(visibleArea).filter(_.visible).toSet
  }
  
  def focusOn(unit: UnitInfo): Unit = {
    if (With.framesSince(focusFrame) < refocusLimit) return

    focusUnit = unit
    focusFrame = With.frame
    tweenFrom = focus
  }

  /** Hard follow (owner order): take the anchor now when there is none
    * or it died - never through the refocus cooldown, so a death hands
    * the frame over instead of staring at a corpse. A living anchor
    * never re-takes, so the tween glides instead of jumping. */
  private def followAnchor(anchor: UnitInfo): Unit = {
    if (focusUnit == null || ! focusUnit.alive || focusUnit.id != anchor.id) {
      focusUnit = anchor
      focusFrame = With.frame
      tweenFrom = focus
    }
    if (focusUnit.battle.isDefined) {
      setCameraSpeed(With.configuration.cameraDynamicSpeedSlowest)
    }
    else {
      setCameraSpeed(With.configuration.cameraDynamicSpeedFastest)
    }
  }
  
  def setCameraSpeed(speed: Int): Unit = {
    if (With.configuration.cameraDynamicSpeed) {
      With.game.setLocalSpeed(speed)
    }
  }
  
  def tween(): Unit = {
    if (focusUnit != null && focusUnit.alive) {
      focus = focusUnit.pixel
      focusUnit.battle.map(_.focus).foreach(battleFocus => focus = battleFocus.project(focusUnit.pixel, Math.max(0, focusUnit.pixelDistanceCenter(battleFocus) - 220)))
      val tweenFraction = Math.max(0.0, Math.min(1.0, (With.framesSince(focusFrame) + 1).toDouble / tweenFrames))
      val tweenPoint    = tweenFrom.project(focus, tweenFrom.pixelDistance(focus) * tweenFraction)
      With.viewport.centerOn(tweenPoint)
    }
  }
}

