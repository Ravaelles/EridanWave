package Debugging

import Lifecycle.With
import Mathematics.Points.{Pixel, Points, Tile, TileRectangle}
import Performance.Tasks.TimedTask
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.UnitInfo
import Utilities.Time.Seconds
import bwapi.MouseButton

class Camera extends TimedTask {

  withSkipsMax(0)
  withCosmetic(true)
  
  private var tweenFrom   : Pixel     = Points.middle
  private var focus       : Pixel     = With.self.startTile.center
  private var focusUnit   : UnitInfo  = _
  
  private val refocusLimit      = 96
  private var focusFrame        = -240
  private var centeredAtStart   = false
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
      With.configuration.camera = With.configuration.camera && ! With.game.getMouseState(MouseButton.M_LEFT)
      With.configuration.camera = With.configuration.camera && ! With.game.getMouseState(MouseButton.M_MIDDLE)
      With.configuration.camera = With.configuration.camera && ! With.game.getMouseState(MouseButton.M_RIGHT)
    }

    // One-time absolute centering at UMS match start (owner order
    // 2026-12-22): the viewport jumps straight to the medoid unit,
    // regardless of the autocamera toggle below; a fresh Camera per
    // game (With.onStart) resets the flag.
    val eligibleUnits = With.units.ours.filter(_.isNone(Protoss.Interceptor, Protoss.Scarab, Terran.SpiderMine))
    if (With.umsMode && ! centeredAtStart) {
      Camera.medoidUnit(eligibleUnits).foreach { medoid =>
        if (Camera.shouldCenterAtStart(umsMode = true, alreadyCentered = centeredAtStart, hasMedoid = true)) {
          With.viewport.centerOn(medoid.pixel)
          focus = medoid.pixel
          tweenFrom = medoid.pixel
          focusUnit = medoid
          focusFrame = With.frame
          centeredAtStart = true
        }
      }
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
    
    // Camera focus (owner order 2026-12-22): the medoid dragoon -
    // the hull closest to all dragoons - or, without dragoons, the
    // medoid of all weapon-capable units. Stable and pack-centered,
    // unlike the old interest-score target that jumped between
    // battles and scouts. (totalInterest/obscurity remain for the
    // visible-units bookkeeping below.)
    Camera.medoidUnit(eligibleUnits).foreach(u => focusOn(u))
  
    if (focusUnit != null && focusUnit.battle.isDefined) {
      setCameraSpeed(With.configuration.cameraDynamicSpeedSlowest)
    }
    else {
      setCameraSpeed(With.configuration.cameraDynamicSpeedFastest)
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

object Camera {

  /** Medoid index over pixels (pure kernel for the suite): the
    * point minimizing the sum of distances to all points; ties
    * keep the first index. None on empty input. */
  def medoidIndex(pixels: Seq[Pixel]): Option[Int] =
    if (pixels.isEmpty) None
    else Some(pixels.indices.minBy(i => pixels.indices.map(j => pixels(i).pixelDistance(pixels(j))).sum))

  /** Camera focus unit (owner order 2026-12-22): medoid of all
    * dragoons; without dragoons, medoid of all weapon-capable
    * units; without either, nobody. */
  /** Start-centering predicate (pure kernel for the suite): UMS
    * only, once per game, only when a medoid exists. */
  def shouldCenterAtStart(umsMode: Boolean, alreadyCentered: Boolean, hasMedoid: Boolean): Boolean =
    umsMode && ! alreadyCentered && hasMedoid

  /** Focus-pool indices (pure kernel for the suite): dragoons if
    * any exist, else weapon-capable units, else nobody. */
  def medoidPoolIndex(isDragoon: Seq[Boolean], canAttack: Seq[Boolean]): Seq[Int] = {
    val dragoons = isDragoon.indices.filter(i => isDragoon(i))
    if (dragoons.nonEmpty) dragoons else canAttack.indices.filter(i => canAttack(i))
  }

  def medoidUnit(units: Iterable[UnitInfo]): Option[UnitInfo] = {
    val all = units.toSeq
    val pool = medoidPoolIndex(all.map(Protoss.Dragoon(_)), all.map(_.canAttack)).map(all(_))
    medoidIndex(pool.map(_.pixel)).map(pool(_))
  }
}
