package Tactic.Corsair

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class CorsairRangedFleeSuite extends AnyFunSuite {

  private val own = Pixel(1000, 1000)

  test("the run bends off guns inside ten tiles, never further ones") {
    assert(CorsairRangedFlee.fleeFocusTiles == 10.0)
    assert(CorsairRangedFlee.fleeFocus(own, Seq(Pixel(1000 + 320, 1000))).isDefined)
    assert(CorsairRangedFlee.fleeFocus(own, Seq(Pixel(1000 + 321, 1000))).isEmpty)
    assert(CorsairRangedFlee.fleeFocus(own, Seq.empty).isEmpty)
  }

  test("at most the three nearest guns bend the run") {
    // Owner order: the escape runs straight off the centroid of up to
    // three nearest attack-capable foes - a distant fourth never drags
    // it sideways.
    assert(CorsairRangedFlee.fleeFocusFoes == 3)
    val three = Seq(Pixel(1320, 1000), Pixel(1000, 1320), Pixel(680, 1000))
    val four = three :+ Pixel(1000, 680)
    assert(CorsairRangedFlee.fleeFocus(own, three) == CorsairRangedFlee.fleeFocus(own, four))
  }

  test("nearer guns outrank further ones for the three slots") {
    val near = Pixel(1100, 1000)
    val far = Pixel(1300, 1000)
    val fillers = Seq(Pixel(1000, 1100), Pixel(1000, 900))
    // With two fillers plus near the focus ignores the far gun.
    assert(CorsairRangedFlee.fleeFocus(own, Seq(near, far) ++ fillers) ==
      CorsairRangedFlee.fleeFocus(own, Seq(near) ++ fillers))
  }

  test("the focus is the centroid of the focused guns") {
    // Symmetric pair: the centroid sits between them, the run bends
    // straight off the middle instead of either gun.
    val focus = CorsairRangedFlee.fleeFocus(own, Seq(Pixel(1320, 1000), Pixel(680, 1000)))
    assert(focus.contains(Pixel(1000, 1000)))
  }

  test("near the side edge the run bends off the guns averaged with the nearest corner") {
    // Owner order: pinned between the guns and the edge the escape mills
    // up and down and dies - inside five tiles of the edge the focus
    // becomes the average of the enemy centroid and the nearest corner,
    // so the leg slides along the edge instead of into it.
    val mapW = 200 * 32
    val mapH = 200 * 32
    val edge = Pixel(mapW - 3 * 32, 100 * 32)
    assert(CorsairRangedFlee.edgeTrapTiles == 5.0)
    assert(CorsairRangedFlee.inEdgeTrap(edge, mapW, mapH))
    assert( ! CorsairRangedFlee.inEdgeTrap(Pixel(100 * 32, 100 * 32), mapW, mapH))
    assert( ! CorsairRangedFlee.inEdgeTrap(Pixel(mapW - 5 * 32, 100 * 32), mapW, mapH))
    val focus = Pixel(mapW - 10 * 32, 100 * 32)
    val corner = Pixel(mapW, mapH)
    assert(CorsairRangedFlee.edgeBlendFocus(focus, corner) ==
      Pixel((focus.x + corner.x) / 2, (focus.y + corner.y) / 2))
  }

  test("the trap corner latches on entry and holds across the midline") {
    // The quadrant corner flips the frame the hull crosses the middle and
    // an unlatched blend swings the escape 180 degrees - entry latches,
    // the hold stands all visit, leaving the trap releases it.
    val mapW = 200 * 32
    val mapH = 200 * 32
    val south = Pixel(mapW - 3 * 32, 110 * 32)
    val north = Pixel(mapW - 3 * 32, 90 * 32)
    val latched = CorsairRangedFlee.latchedEdgeCorner(None, south, mapW, mapH)
    assert(latched == Pixel(mapW, mapH))
    assert(CorsairRangedFlee.latchedEdgeCorner(Some(latched), north, mapW, mapH) == latched)
    assert(CorsairRangedFlee.latchedEdgeCorner(None, north, mapW, mapH) == Pixel(mapW, 0))
  }

  test("the edge escape lands fifteen tiles from the blended focus") {
    // Owner order: inside the edge trap the destination sits at least
    // fifteen tiles from the blended focus - a literal fifteen-tile
    // flight overshoots the map and the corner guard throws it through
    // the pack, so distance-from-threat owns the leg, not pride.
    assert(CorsairRangedFlee.edgeEscapeTiles == 15.0)
    assert(CorsairRangedFlee.edgeEscapeLegPixels(3.0 * 32.0, 16.0 * 32.0) == 3.0 * 32.0)
    assert(CorsairRangedFlee.edgeEscapeLegPixels(3.0 * 32.0, 0.0) == 15.0 * 32.0)
    assert(CorsairRangedFlee.edgeEscapeLegPixels(20.0 * 32.0, 0.0) == 20.0 * 32.0)
  }

  test("an escape shorter than five tiles falls back to the main base") {
    // Owner order (Steamhammer edge mill): a destination the edge ate
    // strands the hull to die for free - below five tiles the run owns
    // no frame and the main base does instead.
    assert(CorsairRangedFlee.minRunTiles == 5.0)
    assert(CorsairRangedFlee.shouldFleeHome(distTiles = 4.99))
    assert(CorsairRangedFlee.shouldFleeHome(distTiles = 0.0))
    assert( ! CorsairRangedFlee.shouldFleeHome(distTiles = 5.0))
    assert( ! CorsairRangedFlee.shouldFleeHome(distTiles = 20.0))
  }
}
