package Micro.Actions.Protoss.Detector

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

/**
 * Observer forward scout (owner order): the eye belongs ten tiles ahead
 * of the foremost cluster hull toward the enemy - babysitting the pack
 * buys no vision. Flee legs own threatened frames; this owns the calm
 * ones. Pinned here, read by BeDetector.
 */
class ObserverScoutSuite extends AnyFunSuite {

  test("the post sits ten tiles past the foremost hull toward the foe") {
    val anchor = ObserverScout.scoutAnchor(Pixel(0, 0), Pixel(640, 0))
    assert(anchor.x == 320 && anchor.y == 0)
  }

  test("a foe exactly a post away parks the eye on it") {
    val anchor = ObserverScout.scoutAnchor(Pixel(0, 0), Pixel(320, 0))
    assert(anchor.x == 320 && anchor.y == 0)
  }

  test("the post follows the foe axis, never the map axes") {
    val anchor = ObserverScout.scoutAnchor(Pixel(100, 100), Pixel(100 + 640, 100))
    assert(anchor.x == 420 && anchor.y == 100)
  }

  test("the eye holds inside two tiles, steps out beyond it") {
    assert(ObserverScout.holdsPost(0.0))
    assert(ObserverScout.holdsPost(2.0))
    assert( ! ObserverScout.holdsPost(2.01))
  }
}
