package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class TargetingStrategySuite extends AnyFunSuite {

  val costs: Map[Int, Int] = Map(7 -> 4, 98 -> 2, 111 -> 3)
  val queue: Vector[Int] = Vector(7, 98, 111)

  test("most wounded takes the cheapest in reach, no matter the shooter") {
    assert(MostWounded.pick(queue, Set(7, 98, 111), costs) == Some(98))
    assert(MostWounded.pick(queue, Set(7, 111), costs) == Some(111))
    assert(MostWounded.pick(queue, Set.empty, costs) == None)
    // Cost ties break by id so the line agrees.
    assert(MostWounded.pick(Vector(98, 7), Set(98, 7), Map(7 -> 2, 98 -> 2)) == Some(7))
  }

  test("bonus four hunts the same way, only farther out") {
    assert(MostWoundedBonusFour.bonusTiles == 4.0)
    assert(MostWoundedBonusFour.pick(queue, Set(7, 98, 111), costs) == Some(98))
    assert(MostWoundedBonusFour.pick(queue, Set(98), costs) == Some(98))
    assert(MostWoundedBonusFour.pick(queue, Set.empty, costs) == None)
  }

  test("nearest holds the queue order, never the cheaper kill behind") {
    assert(Nearest.pick(queue, Set(7, 98, 111), costs) == Some(7))
    assert(Nearest.pick(queue, Set(98, 111), costs) == Some(98))
    assert(Nearest.pick(queue, Set.empty, costs) == None)
  }
}
