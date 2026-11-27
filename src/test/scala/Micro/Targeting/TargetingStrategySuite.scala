package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class TargetingStrategySuite extends AnyFunSuite {

  // Raw missing HP: higher means more wounded.
  val wounds: Map[Int, Int] = Map(7 -> 40, 98 -> 120, 111 -> 60)
  val queue: Vector[Int] = Vector(7, 98, 111)

  test("most wounded takes the rawest victim in reach, no matter the shooter") {
    assert(MostWounded.pick(queue, Set(7, 98, 111), wounds) == Some(98))
    assert(MostWounded.pick(queue, Set(7, 111), wounds) == Some(111))
    assert(MostWounded.pick(queue, Set.empty, wounds) == None)
    // Wound ties break by id so the line agrees.
    assert(MostWounded.pick(Vector(98, 7), Set(98, 7), Map(7 -> 50, 98 -> 50)) == Some(7))
  }

  test("bonus eight hunts the same way, only farther out") {
    assert(MostWoundedBonusEight.bonusTiles == 4.0)
    // Eight is the total reach: weapon range 4 plus bonus 4.
    assert(MostWoundedBonusEight.pick(queue, Set(7, 98, 111), wounds) == Some(98))
    assert(MostWoundedBonusEight.pick(queue, Set(98), wounds) == Some(98))
    assert(MostWoundedBonusEight.pick(queue, Set.empty, wounds) == None)
  }

  test("a shared reach set aims every hull at the same victim") {
    // Rawest over the pack-wide set does not depend on hull order:
    // same queue, same set, same wounds - one answer for all.
    val shared = Set(7, 98, 111)
    assert(MostWoundedBonusEight.pick(queue, shared, wounds) == Some(98))
    assert(MostWoundedBonusEight.pick(queue.reverse, shared, wounds) == Some(98))
  }

  test("nearest holds the queue order, never the rawest kill behind") {
    assert(Nearest.pick(queue, Set(7, 98, 111), wounds) == Some(7))
    assert(Nearest.pick(queue, Set(98, 111), wounds) == Some(98))
    assert(Nearest.pick(queue, Set.empty, wounds) == None)
  }

  test("overkill cut drops whatever dies without us") {
    assert(FocusFire.isDoomed(committedDamage = 40, totalHealth = 40))
    assert(FocusFire.isDoomed(committedDamage = 60, totalHealth = 5))
    assert( ! FocusFire.isDoomed(committedDamage = 39, totalHealth = 40))
    assert( ! FocusFire.isDoomed(committedDamage = 0, totalHealth = 100))
  }
}
