package Micro.Actions.Protoss.Detector

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

/**
 * Observer forward scout (adapted port of the old branch's
 * ObserverScoutSuite to this tree's BeDetector.scoutPost kernel):
 * the eye belongs ten tiles ahead of the foremost cluster hull
 * toward the enemy - babysitting the pack buys no vision. Flee
 * legs own threatened frames; this owns the calm ones.
 */
class ObserverScoutSuite extends AnyFunSuite {

  test("the post sits ten tiles past the foremost hull toward the foe") {
    val post = BeDetector.scoutPost(Pixel(0, 0), Pixel(640, 0), Pixel(0, 0), vsZerg = false)
    assert(post.x == 320 && post.y == 0)
    assert(BeDetector.scoutForwardTiles == 10.0)
  }

  test("a foe exactly a post away parks the eye on it") {
    val post = BeDetector.scoutPost(Pixel(0, 0), Pixel(320, 0), Pixel(0, 0), vsZerg = false)
    assert(post.x == 320 && post.y == 0)
  }

  test("the post follows the foe axis, never the map axes") {
    val post = BeDetector.scoutPost(Pixel(100, 100), Pixel(100 + 640, 100), Pixel(100, 100), vsZerg = false)
    assert(post.x == 420 && post.y == 100)
  }

  test("the eye holds inside two tiles, steps out beyond it") {
    assert(BeDetector.postHoldTiles == 2.0)
    assert(BeDetector.holdsPost(0.0))
    assert(BeDetector.holdsPost(2.0))
    assert( ! BeDetector.holdsPost(2.01))
  }

  test("against Zerg the post never leaves seven tiles of the pack centroid") {
    // Owner order: Scourge and Mutalisks punish a stray eye, so the
    // Zerg leash pins the post to the pack ring - inside it the
    // anchor stands untouched, past it the eye pulls back onto the ring.
    assert(BeDetector.scoutLeashTiles == 7.0)
    // Inside the leash the anchor stands (foremost 96px out, post at
    // 96+320=416px... beyond 224px leash: use a foe close behind the
    // foremost so the projected post stays inside the ring).
    val inside = BeDetector.scoutPost(Pixel(0, 0), Pixel(0, 0), Pixel(0, 0), vsZerg = true)
    assert(inside.pixelDistance(Pixel(0, 0)) <= 7.0 * 32.0)
    val leashed = BeDetector.scoutPost(Pixel(320, 0), Pixel(640, 0), Pixel(0, 0), vsZerg = true)
    assert(leashed.y == 0 && leashed.x > 0)
    assert(math.abs(leashed.pixelDistance(Pixel(0, 0)) - 7.0 * 32.0) <= 1.0)
    // Non-Zerg matchups ignore the leash entirely.
    val unleashed = BeDetector.scoutPost(Pixel(320, 0), Pixel(640, 0), Pixel(0, 0), vsZerg = false)
    assert(unleashed.x == 640)
  }

  test("expansion legs never take a post inside five tiles of a threat (owner order 2026-12-27)") {
    // Crona trace f21839-22000: ObserverScout <-> DetectorSpread
    // walked the eye in front of guns; ObserverFlee claimed 8
    // frames before death. The destination floor is the fix.
    assert(BeDetector.expansionEnemyFloorTiles == 5.0)
    assert(BeDetector.expansionAllowed(5.0))
    assert( ! BeDetector.expansionAllowed(4.99))
    assert( ! BeDetector.expansionAllowed(0.0))
    assert(BeDetector.expansionAllowed(Double.PositiveInfinity))
  }

  test("Spot never flies more than one tile from the nearest friendly ground unit (owner order 2026-12-27)") {
    // Crona f17653-18748: ObserverEscortCentroid -> ObserverSpot
    // pulled the eye off the army into an enemy air cloud;
    // ObserverFlee claimed 19 frames before the kill.
    assert(Micro.Actions.Combat.Tactics.Spot.spotGroundLeashTiles == 1.0)
    assert(Micro.Actions.Combat.Tactics.Spot.spotDestAllowed(1.0))
    assert(Micro.Actions.Combat.Tactics.Spot.spotDestAllowed(0.0))
    assert( ! Micro.Actions.Combat.Tactics.Spot.spotDestAllowed(1.01))
    assert( ! Micro.Actions.Combat.Tactics.Spot.spotDestAllowed(Double.PositiveInfinity))
  }
}
