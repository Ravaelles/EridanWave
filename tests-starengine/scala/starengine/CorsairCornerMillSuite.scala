package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Combat.Maneuvering.{AirFlee, CornerAntiStuckGuard}
import ProxyBwapi.Races.{Protoss, Zerg}
import Tactic.Corsair.CorsairRangedFlee
import org.scalatest.funsuite.AnyFunSuite

/**
 * Corsair corner mill (owner order, Steamhammer edge mill): a Corsair
 * pressed north of a Hydralisk pack, ten tiles off the top edge outside
 * the corner zones, mills instead of escaping - the away ray points
 * straight into the map edge, the guard clamps it to a three-tile hop,
 * and the hull re-issues the hop every frame while the guns close in.
 * The shipped rule bends off the enemy centroid only, so nothing ever
 * bends the run off the edge. The fix under test bends off the nearest
 * corner too and falls back to the main base once the run lands inside
 * five tiles. Home sits east of the trap, perpendicular to the push -
 * the test measures the rule, not home-placement luck. No hunt leg:
 * the overlord flap in the live log belongs to the hunt doctrine, this
 * suite pins the escape leg alone (leashed guns keep the question local).
 */
class CorsairCornerMillSuite extends AnyFunSuite with StarEngineSuite {

  private val mapPx = 2048
  private val startX = 1024.0
  private val startY = 300.0
  private val home = (1900.0, 900.0)

  /** Shipped flee, old rule (plain ray outside zone/trap) vs new rule. */
  private class MillFlee(useNew: Boolean) extends Pilot {
    var lastDest0: Option[(Double, Double)] = None

    override def direct(me: Body, world: World): Directive = {
      val own = Pixel(me.x.toInt, me.y.toInt)
      val threats = world.foes.filter(f => f.alive && f.kind.canAttack(me.kind)).map(f => Pixel(f.x.toInt, f.y.toInt))
      val marginPx = AirFlee.marginTiles(me.lossFraction, AirFlee.marginLowTiles, AirFlee.marginHighTiles) * 32.0
      val focus = CorsairRangedFlee.fleeFocus(own, threats)
      val corner = CornerAntiStuckGuard.nearestCorner(own, mapPx, mapPx)
      val cornered = CornerAntiStuckGuard.inCornerZone(own, mapPx, mapPx, CornerAntiStuckGuard.corsairTiles) ||
        CornerAntiStuckGuard.inCornerSquare(own, mapPx, mapPx, CornerAntiStuckGuard.corsairTiles)
      val away = focus.map(focused => {
        val raw =
          if (cornered)
            CornerAntiStuckGuard.blendedEscape(own, focused, corner, marginPx)
          else if (useNew)
            CornerAntiStuckGuard.blendedEscape(own, focused, corner, marginPx)
          else
            own.project(focused, -marginPx)
        if (cornered || ! CornerAntiStuckGuard.inCornerSquare(raw, mapPx, mapPx, CornerAntiStuckGuard.corsairTiles)) raw
        else CornerAntiStuckGuard.blendedEscape(own, focused, corner, marginPx)
      })
      away.map(dest0 => {
        lastDest0 = Some((dest0.x.toDouble, dest0.y.toDouble))
        var dest = CornerAntiStuckGuard.guard(dest0, mapPx, mapPx, CornerAntiStuckGuard.corsairTiles)
        if (useNew && CorsairRangedFlee.shouldFleeHome(own.pixelDistance(dest) / 32.0))
          dest = Pixel(home._1.toInt, home._2.toInt)
        MoveTo(dest.x, dest.y)
      }).getOrElse(Hold)
    }
  }

  /** Leashed guns: chase near the post, walk back once the chase leaves it. */
  private class LeashedChase(post: (Double, Double), rangePx: Double) extends Pilot {
    private def distHome(me: Body): Double = Math.hypot(me.x - post._1, me.y - post._2)

    override def direct(me: Body, world: World): Directive =
      if (distHome(me) > rangePx) MoveTo(post._1, post._2)
      else world.nearestFoeOf(me, world.ours, (a, b) => a.canHit(b)).map(Chase).getOrElse(MoveTo(post._1, post._2))
  }

  private def runWorld(label: String, useNew: Boolean): (Body, Double, Double) = {
    val corsair = new Body(Protoss.Corsair, startX, startY, Protoss.Corsair.maxTotalHealth)
    val hydraPosts = Seq(
      (startX, startY + 280.0),
      (startX - 140.0, startY + 260.0),
      (startX + 140.0, startY + 260.0))
    val hydras = hydraPosts.map { case (hx, hy) => new Body(Zerg.Hydralisk, hx, hy, Zerg.Hydralisk.maxTotalHealth) }
    val flee = new MillFlee(useNew)
    val world = new World(
      Seq(corsair), hydras,
      Map(corsair -> flee) ++ hydras.zip(hydraPosts).map { case (h, post) =>
        h -> new LeashedChase(post, 500.0)
      }.toMap,
      Seq.empty)
    println(s"DIAG $label speeds: corsair=${corsair.speed} hydra=${hydras.head.speed} hydraRange=${hydras.head.rangeAgainst(corsair)}")
    val sampled = new StringBuilder
    while (world.frame < 800 && corsair.alive) {
      world.step()
      if (world.frame % 100 == 0) {
        val d = flee.lastDest0.map(p => f"->(${p._1.toInt},${p._2.toInt})").getOrElse("")
        val hs = hydras.map(h => f"(${h.x.toInt},${h.y.toInt})").mkString(",")
        sampled.append(f" (${corsair.x.toInt},${corsair.y.toInt},hp${corsair.hp.toInt})$d hydras[$hs]")
      }
    }
    val distHome = Math.hypot(corsair.x - home._1, corsair.y - home._2)
    println(s"DIAG $label end=(${corsair.x.toInt},${corsair.y.toInt}) hp=${corsair.hp.toInt} home=${distHome.toInt} alive=${corsair.alive} frames=${world.frame} path:$sampled")
    (corsair, distHome, Math.hypot(corsair.x - startX, corsair.y - startY))
  }

  test("the old upward flee never makes it home", StarEngineTags.Corsair) {
    val (corsair, distHome, _) = runWorld("old", useNew = false)
    assert(distHome > 300.0, f"old escape reached home, ends ${distHome.toInt}px out - trap did not reproduce")
  }

  test("the corner-aware escape with a five-tile minimum goes home", StarEngineTags.Corsair) {
    val (corsair, distHome, _) = runWorld("new", useNew = true)
    assert(corsair.alive, "the escape died on the way it was built to leave")
    assert(distHome < 400.0, f"the escape never reached home, ends ${distHome.toInt}px out")
  }
}
