package Information.Geography.Pathfinding

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class BroodWarGroundDistanceSuite extends AnyFunSuite {

  private val graph: Array[BroodWarGroundDistance.Region] = Array(
    BroodWarGroundDistance.Region(Pixel(50, 50), group = 0, walkable = true, neighbors = Vector(1)),
    BroodWarGroundDistance.Region(Pixel(150, 50), group = 0, walkable = true, neighbors = Vector(0)),
    BroodWarGroundDistance.Region(Pixel(250, 50), group = 1, walkable = true, neighbors = Vector.empty))

  private def regionAt(p: Pixel): Int =
    if (p.x < 100) 0 else if (p.x < 200) 1 else if (p.x < 300) 2 else 99

  private val distance = new BroodWarGroundDistance(graph, regionAt)

  test("reachability is region-group equality, whatever the regions") {
    // different regions, same accessibility group: walkable between
    assert(distance.reachable(Pixel(10, 10), Pixel(150, 10)))
    assert(distance.reachable(Pixel(10, 10), Pixel(90, 10)))
    // different group: sealed off by unwalkable ground
    assert( ! distance.reachable(Pixel(10, 10), Pixel(250, 10)))
  }

  test("invalid regions and out-of-bounds pixels are unreachable") {
    assert( ! distance.reachable(Pixel(10, 10), Pixel(350, 10)))
    assert( ! distance.reachable(Pixel(-1, 10), Pixel(10, 10)))
    assert( ! distance.reachable(Pixel(10, 10), Pixel(70000, 10)))
  }
}
