package Micro.Actions.Combat.Decisioning

import Utilities.Time.Minutes
import bwapi.UnitType
import org.scalatest.funsuite.AnyFunSuite
import testkit.TestKit
import Micro.Actions.Combat.Decisioning.Combat.Search.HuntBehavior

class HuntBehaviorSuite extends AnyFunSuite {

  private def hunt(
    umsMode             : Boolean = true,
    hasVisibleEnemies   : Boolean = false,
    isWarrior           : Boolean = true,
    isReaver            : Boolean = false,
    canMove             : Boolean = true,
    hasTarget           : Boolean = false,
    targetVisible       : Boolean = true,
    targetBeyondPursuit : Boolean = false,
    targetBeyondSight   : Boolean = false,
    verdictDuel         : Boolean = false,
    dressHeld           : Boolean = false,
    roamHeld            : Boolean = false,
    stuck               : Boolean = false): Boolean =
    HuntBehavior.shouldHunt(
      umsMode,
      hasVisibleEnemies,
      isWarrior,
      isReaver,
      canMove,
      hasTarget,
      targetVisible,
      targetBeyondPursuit,
      targetBeyondSight,
      verdictDuel,
      dressHeld,
      roamHeld,
      stuck)

  test("a blind walker with no target mops up") {
    assert(hunt())
  }

  test("a fresh memory holds, a stale one releases (buildings excepted)") {
    assert(HuntBehavior.isFresh(framesSinceSeen = 0, isBuilding = false))
    assert(HuntBehavior.isFresh(framesSinceSeen = 72, isBuilding = false))
    assert( ! HuntBehavior.isFresh(framesSinceSeen = 73, isBuilding = false))
    assert(HuntBehavior.isFresh(framesSinceSeen = 10000, isBuilding = true))
    assert( ! HuntBehavior.isFresh(framesSinceSeen = 10000, isBuilding = false))
  }

  test("any visible enemy warrior owns the frame: no ghost hunt beside it") {
    assert( ! hunt(hasVisibleEnemies = true))
    assert( ! hunt(hasVisibleEnemies = true, hasTarget = true, targetBeyondPursuit = true))
  }

  test("macro columns never chase remembered contacts") {
    assert( ! hunt(umsMode = false))
  }

  test("reavers keep the pair doctrine") {
    assert( ! hunt(isReaver = true))
  }

  test("a unit with a useful target fights it instead of hunting") {
    assert( ! hunt(hasTarget = true))
  }

  test("immobile hulls never hunt") {
    assert( ! hunt(canMove = false))
  }

  test("non-warriors never hunt") {
    assert( ! hunt(isWarrior = false))
  }

  test("a far assigned target pins nothing: the walker hunts") {
    assert(hunt(hasTarget = true, targetBeyondPursuit = true))
  }

  test("a ghost past sight plus margin gets hunted, not posed at") {
    assert(hunt(hasTarget = true, targetVisible = false, targetBeyondSight = true))
  }

  test("sight-edge flicker keeps the line steady instead of flapping") {
    assert( ! hunt(hasTarget = true, targetVisible = false, targetBeyondSight = false))
  }

  test("a latched duel pins the hull beside a live duel, never a stale one") {
    // The pin protects a live duel from memory-chasing beside it - with
    // no target there is no live duel, only a stale latch, so the fresh
    // trail owns the frame instead of the march mill (1DragWounded
    // f176-189: 13 blind frames milling while the volley window rotted).
    assert( ! hunt(hasTarget = true, verdictDuel = true))
    assert( ! hunt(hasTarget = true, targetBeyondPursuit = true, verdictDuel = true))
    assert(hunt(verdictDuel = true))
  }

  test("a dressed line holds instead of hunting through the wait") {
    assert( ! hunt(dressHeld = true))
    assert( ! hunt(hasTarget = true, targetBeyondPursuit = true, dressHeld = true))
  }

  test("a fresh mobile contact is remembered") {
    assert(HuntBehavior.remembersMobile(Minutes(3)() - 1))
  }

  test("a three-minute-old mobile contact is forgotten") {
    assert( ! HuntBehavior.remembersMobile(Minutes(3)()))
  }

  test("only mobile warriors hunt, never Reavers or the immobile") {
    TestKit.seedWorld()
    assert(HuntBehavior.appliesToUnit(TestKit.friendly(UnitType.Protoss_Dragoon, 1)))
    assert(HuntBehavior.appliesToUnit(TestKit.friendly(UnitType.Protoss_Zealot, 2)))
    assert( ! HuntBehavior.appliesToUnit(TestKit.friendly(UnitType.Protoss_Probe, 3)))
    assert( ! HuntBehavior.appliesToUnit(TestKit.friendly(UnitType.Protoss_Reaver, 4)))
    assert( ! HuntBehavior.appliesToUnit(TestKit.friendly(UnitType.Protoss_Pylon, 5)))
  }

  test("a held roam rides out distant sighting blips, local contact releases it") {
    // Owner order (unit-state follow-up N1, ZealDrag_v_Lings mill):
    // global sightings flicker as edge lings pop in and out - a held
    // roam keeps walking its spot through the blips instead of
    // ping-ponging with the terminus walk every few frames. Local
    // contact releases immediately: the duel owns live contacts, never
    // the roam (the caller latches the release, the kernel only reads it).
    assert(hunt(hasVisibleEnemies = true, roamHeld = true))
    assert(hunt(hasVisibleEnemies = false, roamHeld = true))
    assert( ! hunt(hasVisibleEnemies = true))
    assert(hunt(hasVisibleEnemies = false))
  }

  test("an unmoved hull hunts through distant blips, a moving hull keeps today's gate") {
    // Owner order (Drag_v_LingsUpg): the stuck bypass only opens the
    // blind gate for unmoved hulls - the march mill owns feet that go
    // nowhere, while moving hulls keep the exact old verdicts.
    assert(hunt(hasVisibleEnemies = true, stuck = true))
    assert(hunt(hasVisibleEnemies = true, hasTarget = true, targetBeyondPursuit = true, stuck = true))
    assert( ! hunt(hasVisibleEnemies = true))
    assert( ! hunt(hasVisibleEnemies = true, hasTarget = true, targetBeyondPursuit = true))
    assert(hunt(hasVisibleEnemies = false))
  }
}
