package Debugging.Visualizations.Views.Micro

import Debugging.Visualizations.Rendering.DrawMap
import Debugging.Visualizations.Views.DebugView
import Debugging.Visualizations.{Colors, CombatEvalLabel, Forces}
import Lifecycle.With
import Mathematics.Maff
import Micro.Agency.AgentActionLog
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import bwapi.Color
import bwapi.Text

object ShowUnitsFriendly extends DebugView {
  
  var selectedOnly    : Boolean = false
  var showClient      : Boolean = false
  var showAction      : Boolean = true
  var showOrder       : Boolean = true
  def showPaths       : Boolean = ShowUnitPaths.inUse
  var showDesire      : Boolean = true
  var showDistance    : Boolean = false
  var showCombatEval  : Boolean = true
  var showForces      : Boolean = true
  var showLeaders     : Boolean = true
  var showCharge      : Boolean = true
  var showTarget      : Boolean = true
  
  override def renderMap(): Unit = {
    val foes = With.units.enemy.view.filter(_.alive).map(_.pixel).toSeq
    val focus = HudFocus.pickFocus(With.units.ours.view.filter(_.alive).map(unit =>
      HudFocus.Hull(
        unit.id,
        Protoss.Dragoon(unit),
        unit.unitClass.isWarrior,
        if (foes.isEmpty) Double.PositiveInfinity else foes.view.map(unit.pixelDistanceCenter(_)).min)).toSeq)
    With.units.ours.foreach(unit => renderUnitState(unit, focus.contains(unit.id)))
  }
  
  def renderUnitState(unit: FriendlyUnitInfo, focused: Boolean): Unit = {
    val agent = unit.agent

    var marker: Option[String] = None
    var origin = unit.pixel
    unit.transport.foreach(transport => {
      marker = Some(f"Loaded ${unit.unitClass}")
      val index = transport.loadedUnits.zipWithIndex.find(p => p._1 == unit).map(_._2).getOrElse(0)
      origin = unit.pixel.subtract(0, 32 * (1 + index))
    })
    if ( ! unit.complete && ! unit.morphing && ! unit.unitClass.isBuilding) {
      marker = Some(f"Training ${unit.unitClass}")
      origin.add(0, 16)
    }
    
    if (selectedOnly && ! unit.selected && ! unit.transport.exists(_.selected)) return
    if ( ! With.viewport.contains(origin)) return
    if ( ! unit.unitClass.orderable) return

    var labelY = -28
    
    def drawNextLabel(value: String, color: Option[Text] = None): Unit = {
      DrawMap.label(value, origin.add(0, labelY), drawBackground = false, textColor = color)
      labelY += 7
    }

    marker.foreach(m => drawNextLabel(m))

    if (showLeaders) {
      if (agent.leader().contains(unit)) {
        val start = origin.add(0, unit.unitClass.dimensionDownInclusive + 8)
        DrawMap.circle(start, 5, color = unit.player.colorMidnight, solid = true)
        DrawMap.star(start, 4, Colors.NeonYellow)
      }
    }

    if (showDesire && unit.battle.isDefined && (unit.canMove || unit.canAttack)) {
      val color = if (agent.shouldFight) Colors.NeonGreen else Colors.NeonRed
      val pixel = origin.subtract(0, 6 + unit.unitClass.height / 2)
      DrawMap.box(pixel.subtract(4, 4), pixel.add(4, 4), Color.Black, solid = true)
      DrawMap.box(pixel.subtract(3, 3), pixel.add(3, 3), color,       solid = true)
    }

    if (showCharge) {
      if (unit.unitClass.spells.exists(spell => spell() && spell.energyCost > 0 && unit.energy >= spell.energyCost)) {
        val degrees = System.currentTimeMillis() % 360
        val radians = degrees * Math.PI / 360
        DrawMap.circle(origin.radiateRadians(radians, 10), 2, Colors.NeonYellow, solid = true)
        DrawMap.circle(origin.radiateRadians(radians, -10), 2, Colors.NeonYellow, solid = true)
      }
    }

    if (showPaths && (unit.selected || unit.transport.exists(_.selected) || With.units.selected.isEmpty)) {
      unit.agent.path.foreach(_.renderMap(unit.unitColor, Some(origin)))
    }

    if (showForces) {
      val forceLengthMax = unit.unitClass.radialHypotenuse + 16.0
      val forceRadiusMin = 4
      val maxForce = Maff.max(agent.forces.values.view.map(_.lengthSlow)).getOrElse(0.0)
      if (maxForce > 0.0) {
        DrawMap.circle(origin, forceRadiusMin, Color.White)
        (agent.forces.view ++ Seq((Forces.sum, agent.forces.sum)))
          .filter(_._2.lengthSquared > 0)
          .foreach(pair => {
            val force           = pair._2
            val forceNormalized = force.normalize(Math.max(24, forceLengthMax * force.lengthSlow / maxForce))
            val to = origin.add(
              forceNormalized.x.toInt,
              forceNormalized.y.toInt)
            DrawMap.arrow(origin.project(to, 8), to, pair._1.color)
          })
        }
    }

    if (showCombatEval) {
      val hasFoe = unit.matchups.threats.nonEmpty
      DrawMap.label(
        CombatEvalLabel.text(unit.confidence11, hasFoe),
        origin.add(0, labelY),
        drawBackground = false,
        textColor = Some(CombatEvalLabel.color(unit.confidence11, hasFoe)))
      labelY += 7
    }
    if (showClient)       drawNextLabel(unit.friendly.map(_.client.toString).getOrElse(""))
    // Non-focus hulls show only their newest behavior, gray, nothing
    // else - the full readout lives on the oldest dragoon and on the
    // combat unit nearest the foe.
    if ( ! focused) {
      if (showAction) agent.actionLog.reverseIterator.find { case (_, action) => ! agent.isFeetOnly(action) }.foreach { case (frame, action) => drawNextLabel(AgentActionLog.label(frame, action), Some(Text.Grey)) }

      return
    }
    // Order on top, gray (owner order): the current order owns the
    // frame, the log below explains how it got there.
    if (showOrder)        drawNextLabel(unit.order.toString, Some(Text.Grey))
    // Action log below, newest first with the newest yellow (owner
    // order): a one-frame behavior stays readable instead of flickering
    // past while the order above it never moves.
    if (showAction) {
      val logged = agent.actionLog.filter { case (_, action) => ! agent.isFeetOnly(action) }.takeRight(AgentActionLog.historySize).reverse
      logged.headOption.foreach { case (frame, action) => drawNextLabel(AgentActionLog.label(frame, action), Some(Text.Yellow)) }
      logged.drop(1).foreach { case (frame, action) => drawNextLabel(AgentActionLog.label(frame, action)) }
    }

    if (showDistance) {
      DrawMap.arrow(origin, agent.destinationFinal(), Color.Black)
      DrawMap.label(
        unit.pixelDistanceTravelling(unit.agent.destinationFinal()).toInt.toString,
        unit.pixel.add(0, 21),
        drawBackground = true,
        Color.Black)
    }

    if (showTarget) {
      unit.orderTarget.foreach(t => {
        DrawMap.box(t.topLeft, t.bottomRightInclusive, unit.unitColor)
        DrawMap.line(unit.pixel, t.pixel, unit.unitColor)
      })
      unit.orderTargetPixel.filter(p => p.x > 0 && p.y > 0).foreach(t => {
        val tp = if (t.pixelDistance(unit.pixel) < 16) t else t.project(unit.pixel, 2)
        DrawMap.line(tp, unit.pixel, unit.unitColor)
        DrawMap.circle(t, 2, unit.unitColor)
      })
    }
  }
}
