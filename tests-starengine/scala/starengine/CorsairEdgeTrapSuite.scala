package starengine

import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Combat.Maneuvering.{AirFlee, CornerAntiStuckGuard}
import ProxyBwapi.Races.{Protoss, Zerg}
import Tactic.Corsair.CorsairRangedFlee
import org.scalatest.funsuite.AnyFunSuite

/**
 * Corsair side-edge escape: Hydralisks press a Corsair sitting three tiles
 * off the side edge, mid-height - the plain away-ray points straight into
 * the edge, so the run mills up and down there until the guns close in
 * (the live death). The pilot flees the shipped rule verbatim (ten-tile
 * focus, corner blend inside the corner zone, corner-averaged focus inside
 * the five-tile edge trap with the destination fifteen tiles from it,
 * guard on the Corsair width), so the escape slides along the edge
 * instead of into it. Survival plus displacement is the proof: a Corsair
 * outruns a Hydralisk, so dying or milling in the trap means the direction
 * was wrong, not the legs. A literal fifteen-tile flight is NOT shipped:
 * from the edge it overshoots the map and the corner guard throws it
 * through the pack (first engine run: dead at f414) - distance-from-threat
 * owns the leg instead. The blind-ray mill itself does not reproduce in
 * this engine (no relocate rotation, no re-issue throttle), so only the
 * shipped escape is pinned here.
 */
class CorsairEdgeTrapSuite extends AnyFunSuite with StarEngineSuite {

  private val mapPx = 2048
  private val startX = mapPx - 3 * 32.0
  private val startY = mapPx / 2.0

  /** Shipped CorsairRangedFlee math, verbatim: focus, corner blend, edge blend, guard. */
  private class EdgeFlee extends Pilot {
    var lastDest0: Option[(Double, Double)] = None
    var latchedCorner: Option[Pixel] = None

    override def direct(me: Body, world: World): Directive = {
      val own = Pixel(me.x.toInt, me.y.toInt)
      if ( ! CorsairRangedFlee.inEdgeTrap(own, mapPx, mapPx)) latchedCorner = None
      val threats = world.foes.filter(f => f.alive && f.kind.canAttack(me.kind)).map(f => Pixel(f.x.toInt, f.y.toInt))
      val marginPx = AirFlee.marginTiles(me.lossFraction, AirFlee.marginLowTiles, AirFlee.marginHighTiles) * 32.0
      val focus = CorsairRangedFlee.fleeFocus(own, threats)
      val cornered = CornerAntiStuckGuard.inCornerZone(own, mapPx, mapPx, CornerAntiStuckGuard.corsairTiles) ||
        CornerAntiStuckGuard.inCornerSquare(own, mapPx, mapPx, CornerAntiStuckGuard.corsairTiles)
      val away = focus.map(focused => {
        val raw =
          if (cornered)
            CornerAntiStuckGuard.blendedEscape(own, focused, CornerAntiStuckGuard.nearestCorner(own, mapPx, mapPx), marginPx)
          else if (CorsairRangedFlee.inEdgeTrap(own, mapPx, mapPx)) {
            val corner = CorsairRangedFlee.latchedEdgeCorner(latchedCorner, own, mapPx, mapPx)
            latchedCorner = Some(corner)
            val blend = CorsairRangedFlee.edgeBlendFocus(focused, corner)
            own.project(blend, -CorsairRangedFlee.edgeEscapeLegPixels(marginPx, own.pixelDistance(blend)))
          } else
            own.project(focused, -marginPx)
        if (cornered || ! CornerAntiStuckGuard.inCornerSquare(raw, mapPx, mapPx, CornerAntiStuckGuard.corsairTiles)) raw
        else CornerAntiStuckGuard.blendedEscape(own, focused, CornerAntiStuckGuard.nearestCorner(own, mapPx, mapPx), marginPx)
      })
      away.map(dest0 => {
        lastDest0 = Some((dest0.x.toDouble, dest0.y.toDouble))
        val dest = CornerAntiStuckGuard.guard(dest0, mapPx, mapPx, CornerAntiStuckGuard.corsairTiles)
        MoveTo(dest.x, dest.y)
      }).getOrElse(Hold)
    }
  }

  private def runWorld(label: String, flee: EdgeFlee): (Body, Double) = {
    val corsair = new Body(Protoss.Corsair, startX, startY, Protoss.Corsair.maxTotalHealth)
    val hydras = Seq(
      new Body(Zerg.Hydralisk, startX - 200.0, startY, Zerg.Hydralisk.maxTotalHealth),
      new Body(Zerg.Hydralisk, startX - 60.0, startY - 200.0, Zerg.Hydralisk.maxTotalHealth),
      new Body(Zerg.Hydralisk, startX - 60.0, startY + 200.0, Zerg.Hydralisk.maxTotalHealth))
    val pilots: Map[Body, Pilot] = Map(corsair -> flee) ++ hydras.map(_ -> new Pilots.ZombieAttack(_.ours, (startX, startY))).toMap
    val world = new World(Seq(corsair), hydras, pilots, Seq.empty)
    println(s"DIAG $label speeds: corsair=${corsair.speed} hydra=${hydras.head.speed} hydraRange=${hydras.head.rangeAgainst(corsair)}")
    val sampled = new StringBuilder
    // The trap question is the first seconds: a mill dies here (the
    // literal fifteen-tile leg died at f414), a clean slide is hundreds
    // of pixels out by f400. The marathon chase after that belongs to
    // relocation and real-game micro, not to this escape.
    while (world.frame < 400 && corsair.alive) {
      world.step()
      if (world.frame % 100 == 0) {
        val d = flee.lastDest0.map(p => f"->(${p._1.toInt},${p._2.toInt})").getOrElse("")
        sampled.append(f" (${corsair.x.toInt},${corsair.y.toInt})$d")
      }
    }
    val displacement = Math.hypot(corsair.x - startX, corsair.y - startY)
    println(s"DIAG $label end=(${corsair.x.toInt},${corsair.y.toInt}) displacement=${displacement.toInt}px alive=${corsair.alive} frames=${world.frame} path:$sampled")
    (corsair, displacement)
  }

  test("the pressed corsair slides along the edge and outruns the guns", StarEngineTags.Corsair) {
    val (corsair, displacement) = runWorld("shipped", new EdgeFlee)
    assert(corsair.alive, "the corsair outruns the hydras - dying means the escape aimed wrong")
    assert(displacement > 10 * 32, f"the escape milled in the trap: displaced ${displacement.toInt}px only")
  }
}
