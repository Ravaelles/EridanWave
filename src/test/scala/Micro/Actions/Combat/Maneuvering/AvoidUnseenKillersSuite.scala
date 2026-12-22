package Micro.Actions.Combat.Maneuvering

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class AvoidUnseenKillersSuite extends AnyFunSuite {

  test("avoidance starts strictly inside the radius") {
    assert(AvoidUnseenKillers.shouldAvoid(distTiles = 7.99, radiusTiles = 8.0))
    assert(AvoidUnseenKillers.shouldAvoid(distTiles = 0.0, radiusTiles = 8.0))
    assert( ! AvoidUnseenKillers.shouldAvoid(distTiles = 8.0, radiusTiles = 8.0))
    assert( ! AvoidUnseenKillers.shouldAvoid(distTiles = 12.0, radiusTiles = 8.0))
  }

  test("the escape point lies straight away from the killer") {
    val own = Pixel(320, 320)
    val killer = Pixel(416, 320) // three tiles east
    val away = AvoidUnseenKillers.awayFrom(own, killer, tiles = 2.0)
    assert(away.x < own.x && away.y == own.y)
    assert(Math.abs(own.pixelDistance(away) - 64.0) < 1.0)
    assert(away.pixelDistance(killer) > own.pixelDistance(killer))
  }
}
