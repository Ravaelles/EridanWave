package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class FocusFireSuite extends AnyFunSuite {

  test("shots to kill rounds up and never returns zero") {
    assert(FocusFire.shotsToKill(100.0, 20.0) == 5)
    assert(FocusFire.shotsToKill(101.0, 20.0) == 6)
    assert(FocusFire.shotsToKill(5.0, 20.0) == 1)
  }

  test("no damage per shot cannot kill anything") {
    assert(FocusFire.shotsToKill(100.0, 0.0) == Int.MaxValue)
  }

  test("volleys are priced for the squad, not the shooter") {
    // Same total damage from different hulls: the same number of volleys.
    assert(FocusFire.volleysToKill(120.0, Seq(20, 20)) == 3)
    assert(FocusFire.volleysToKill(120.0, Seq(40)) == 3)
    assert(FocusFire.volleysToKill(120.0, Seq(5, 5, 5, 5)) == 6)
    // A stronger line needs fewer volleys for the same target.
    assert(FocusFire.volleysToKill(120.0, Seq(60)) == 2)
    assert(FocusFire.volleysToKill(120.0, Seq(20)) == 6)
    // No damage still means no kill.
    assert(FocusFire.volleysToKill(120.0, Seq(0)) == Int.MaxValue)
  }

  test("kill-ease counts the guns already on the target, plus one average volley") {
    // Nearly-dead with one gun on it dies sooner than fresh with two.
    assert(FocusFire.effectiveVolleys(healthWithShields = 40.0, committedDamage = 20.0, avgDamage = 20.0) == 1)
    assert(FocusFire.effectiveVolleys(healthWithShields = 160.0, committedDamage = 40.0, avgDamage = 20.0) == 3)
    // An untouched fresh hull waits behind a joined-up kill.
    assert(FocusFire.effectiveVolleys(healthWithShields = 140.0, committedDamage = 0.0, avgDamage = 20.0) == 7)
    assert(FocusFire.effectiveVolleys(healthWithShields = 150.0, committedDamage = 60.0, avgDamage = 20.0) == 2)
    // No guns, no average: no kill.
    assert(FocusFire.effectiveVolleys(healthWithShields = 100.0, committedDamage = 0.0, avgDamage = 0.0) == Int.MaxValue)
  }

  test("two guns already share a target, one mills alone") {
    assert( ! FocusFire.enoughShooters(1))
    assert(FocusFire.enoughShooters(2))
    assert(FocusFire.enoughShooters(14))
  }

  test("a lone survivor designates on UMS, mills on ladder") {
    // Owner order (1Drag_v_4Zeal): the file's own doctrine calls the
    // lone survivor the purest focus case, but the pair quorum gates
    // it out - the duel ladder flip-flops instead of finishing.
    // Ladder keeps the pair: unwatched singletons there mill.
    assert(FocusFire.loneSurvivorDesignates(shooterCount = 1, umsMode = true))
    assert( ! FocusFire.loneSurvivorDesignates(shooterCount = 1, umsMode = false))
    assert( ! FocusFire.loneSurvivorDesignates(shooterCount = 0, umsMode = true))
    assert( ! FocusFire.loneSurvivorDesignates(shooterCount = 2, umsMode = true))
  }

  test("two targets left still share one pick, one is trivially shared") {
    assert( ! FocusFire.enoughTargets(1))
    assert(FocusFire.enoughTargets(2))
    assert(FocusFire.enoughTargets(4))
  }

  test("the pack fight latches on contact and releases past the band") {
    assert(FocusFire.packFights(holding = false, engaged = true, nearestFoeTiles = 3.0))
    assert(FocusFire.packFights(holding = true, engaged = false, nearestFoeTiles = 4.0))
    assert(FocusFire.packFights(holding = true, engaged = false, nearestFoeTiles = FocusFire.releaseTiles))
    assert( ! FocusFire.packFights(holding = true, engaged = false, nearestFoeTiles = FocusFire.releaseTiles + 0.1))
    assert( ! FocusFire.packFights(holding = false, engaged = false, nearestFoeTiles = 3.0))
  }

  test("the reach band is the matchup, not the experiment switch") {
    assert(MostWoundedBonusEight.bonusTiles == 4.0)
    assert(FocusFire.reachBonusTiles(vsZerg = false, vsProtossMirror = false) == 4.0)
  }

  test("a wounded head holds while it stands in scope, doomed or not") {
    val queue = Vector(7, 98, 111)
    val wounds = Map(7 -> 40, 98 -> 120, 111 -> 60)
    assert(FocusFire.designate(queue, Set(7, 98, 111), wounds, _ => false) == Some(7))
    assert(FocusFire.designate(queue, Set(7, 98, 111), wounds, _ == 7) == Some(7))
    assert(FocusFire.designate(queue, Set(98, 111), wounds, _ => false) == Some(98))
  }

  test("a healthy head yields the moment anything bleeds") {
    assert(FocusFire.designate(Vector(7), Set(7, 98), Map(7 -> 0, 98 -> 50), _ => false) == Some(98))
    assert(FocusFire.designate(Vector(7), Set(7, 98), Map(7 -> 0, 98 -> 0), _ => false) == Some(7))
  }

  test("reach past the gun is matchup-gated, not unanimous") {
    assert(FocusFire.pvpBonusTiles == 3.0)
    assert(FocusFire.reachBonusTiles(vsZerg = true, vsProtossMirror = false) == 0.0)
    assert(FocusFire.reachBonusTiles(vsZerg = false, vsProtossMirror = true) == 3.0)
    assert(FocusFire.reachBonusTiles(vsZerg = false, vsProtossMirror = false) == MostWoundedBonusEight.bonusTiles)
  }

  test("the shared take needs the gun, never a walk-down (2Drag_v_3Zeal)") {
    // The pack pick binds only inside the gun - an out-of-range head
    // belongs to the most-wounded hittable, never to a walk across
    // the map into the guns.
    assert(FocusFire.takesShared(inRange = true))
    assert( ! FocusFire.takesShared(inRange = false))
  }

  test("with nothing wounded the pack walks the nearest down") {
    assert(FocusFire.orderForPick(Vector(7, 98), Some(98), anyWounded = true) == Vector(7, 98))
    assert(FocusFire.orderForPick(Vector(7, 98), Some(98), anyWounded = false) == Vector(98, 7))
    assert(FocusFire.orderForPick(Vector(7, 98), None, anyWounded = false) == Vector(7, 98))
  }

  test("fresh designation hunts wounded first, unwounded second") {
    val wounds = Map(7 -> 0, 98 -> 120, 111 -> 0)
    // Head out of scope: rawest wounded victim wins.
    assert(FocusFire.designate(Vector(7), Set(98, 111), wounds, _ => false) == Some(98))
    // Nothing wounded: lowest id wins.
    assert(FocusFire.designate(Vector(7), Set(98, 111), Map(98 -> 0, 111 -> 0), _ => false) == Some(98))
    // Doomed victims wait unless everything is doomed.
    assert(FocusFire.designate(Vector(7), Set(98, 111), wounds, _ == 98) == Some(111))
    assert(FocusFire.designate(Vector(7), Set(98), wounds, _ == 98) == Some(98))
  }

  test("out of the head's reach the hull joins its mates, not the wound rank") {
    // Owner order (2Drag_v_3Zeal): two bleeding victims split the finish
    // when every hull ranks alone - the fallback shoots whoever the pack
    // already shoots, most wounded of those. Nobody joined yet means no
    // pick here; the most-wounded fallback below owns that frame.
    val wounds = Map(108 -> 102, 126 -> 115)
    // Mates on 108: join 108 however much 126 bleeds.
    assert(FocusFire.joinMates(wounds, mateTargets = Set(108)) == Some(108))
    // Mates on both: most wounded of the joined wins.
    assert(FocusFire.joinMates(wounds, mateTargets = Set(108, 126)) == Some(126))
    // Mates on nobody hittable: no pick, fall back to the wound rank.
    assert(FocusFire.joinMates(wounds, mateTargets = Set.empty).isEmpty)
    assert(FocusFire.joinMates(wounds, mateTargets = Set(999)).isEmpty)
    // Ties break toward the lower id, like every wound rank.
    assert(FocusFire.joinMates(Map(108 -> 100, 126 -> 100), mateTargets = Set(108, 126)) == Some(108))
  }
}
