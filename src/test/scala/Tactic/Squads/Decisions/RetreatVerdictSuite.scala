package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class RetreatVerdictSuite extends AnyFunSuite {

  private def hold(
    isWarrior: Boolean = true,
    isReaver: Boolean = false,
    isCorsair: Boolean = false,
    canFlee: Boolean = true,
    stormHold: Boolean = false,
    shouldFight: Boolean = false,
    totalHp: Int = 200,
    unitsScore: Double = 100.0,
    nearestArmedTiles: Double = 40.0,
    proxyRush: Boolean = false,
    hardCounterKnown: Boolean = false,
    nearestFoeWarriorTiles: Double = 0.0,
    pressSlowlot: Boolean = false,
    nearestEnemyGroundTiles: Double = 0.0,
    enemyIsProtoss: Boolean = false,
    dragoons: Int = 0,
    frame: Int = Int.MaxValue,
    enemyCannonKnown: Boolean = false,
    maxDragoonShieldWound: Int = Int.MaxValue,
    wallInActive: Boolean = false): Boolean =
    RetreatVerdict.shouldHold(
      isWarrior,
      isReaver,
      isCorsair,
      canFlee,
      stormHold,
      shouldFight,
      totalHp,
      unitsScore,
      nearestArmedTiles,
      proxyRush,
      hardCounterKnown,
      nearestFoeWarriorTiles,
      pressSlowlot,
      nearestEnemyGroundTiles,
      enemyIsProtoss,
      dragoons,
      frame,
      enemyCannonKnown,
      maxDragoonShieldWound,
      wallInActive)

  test("a pressing dragoon never holds the retreat (DragZeal)") {
    // Owner order: dragoons are faster than slow zealots, so with only
    // slowlots on the field the duel presses instead of withdrawing -
    // same kernel the sim vote reads, so the bus and the technique
    // never disagree about it.
    assert(hold(nearestArmedTiles = 5.0))
    assert( ! hold(nearestArmedTiles = 5.0, pressSlowlot = true))
  }

  test("retreat labels carry the reason plus both skim shares in tens") {
    assert(RetreatVerdict.retreatLabel("OutOfContact", 80.0, 20.0) == "OutOfContact 80vs20")
    assert(RetreatVerdict.retreatLabel("OutmatchedGoon", 185.0, 100.0) == "OutmatchedGoon 60vs40")
    assert(RetreatVerdict.retreatLabel("Sim", 0.0, 0.0) == "Sim")
    assert(RetreatVerdict.retreatLabel("", 80.0, 20.0) == "80vs20")
  }

  test("the UMS opening grace suppresses retreats for ten seconds") {
    assert(RetreatVerdict.suppressUmsOpening(umsMode = true, frame = 0))
    assert(RetreatVerdict.suppressUmsOpening(umsMode = true, frame = 239))
    assert( ! RetreatVerdict.suppressUmsOpening(umsMode = true, frame = 240))
    assert( ! RetreatVerdict.suppressUmsOpening(umsMode = false, frame = 0))
  }

  test("a beaten warrior with room to run holds the retreat") {
    assert(hold(nearestArmedTiles = 5.0))
  }

  test("winning the verdict releases the retreat") {
    assert( ! hold(shouldFight = true))
  }

  test("clear skies read max eval so the release lets go at once") {
    // Owner order: with no live armed enemy inside fifteen tiles there
    // is nothing to run from - the eval reads +999% instead of the
    // global skim, so a held retreat drops the same frame instead of
    // locking into a death spiral at parity.
    assert(RetreatVerdict.evalClearTiles == 15.0)
    assert(RetreatVerdict.maxAdvantageRatio == 9.99)
    assert(RetreatVerdict.advantageOrMax(1.0, noArmedFoeNear = true) == 9.99)
    assert(RetreatVerdict.advantageOrMax(1.0, noArmedFoeNear = false) == 1.0)
    assert(RetreatVerdict.advantageOrMax(0.5, noArmedFoeNear = true) == 9.99)
  }

  test("a quiet front never retreats, neither voting nor obeying") {
    // Owner order, Crona scatter: against Zerg a hull with nothing
    // armed inside fifteen tiles stays out of the retreat entirely -
    // stragglers stop riding the army bus home while the pack fights.
    assert(RetreatVerdict.quietFront(vsZerg = true, noArmedFoeNear = true))
    assert( ! RetreatVerdict.quietFront(vsZerg = true, noArmedFoeNear = false))
    assert( ! RetreatVerdict.quietFront(vsZerg = false, noArmedFoeNear = true))
  }

  test("non-warriors never hold a warrior retreat") {
    assert( ! hold(isWarrior = false))
  }

  test("reavers keep their own brain") {
    assert( ! hold(isReaver = true))
  }

  test("corsairs are never managed by the retreat, only by their own flee") {
    // Owner order (Steamhammer flap): a retreating Corsair walks into the
    // guns that outrange it and dies - Retreat/CorsairSpread every other
    // frame. The duel owns no retreat frames for them at all.
    assert( ! hold(isCorsair = true))
    assert( ! hold(isCorsair = true, nearestFoeWarriorTiles = 1.0))
    assert(hold(isCorsair = false, nearestArmedTiles = 3.0))
  }

  test("a committed hull holds no retreat (sides with the technique arm)") {
    assert( ! hold(canFlee = false))
  }

  test("a casting templar holds its storm instead") {
    assert( ! hold(stormHold = true))
  }

  test("retreat permission still gates the verdict") {
    assert( ! hold(unitsScore = 866.0, proxyRush = false))
    assert(hold(unitsScore = 866.0, nearestArmedTiles = 3.0, hardCounterKnown = true))
    assert( ! hold(unitsScore = 866.0, nearestArmedTiles = 3.0))
    assert( ! hold(unitsScore = 238.0, nearestArmedTiles = 3.0))
    assert( ! hold(unitsScore = 100.0, proxyRush = true))
  }

  test("a dying hull always keeps its way out") {
    assert(hold(totalHp = 35, unitsScore = 866.0, nearestArmedTiles = 40.0, proxyRush = true))
    assert( ! hold(totalHp = 36, unitsScore = 866.0, nearestArmedTiles = 40.0, proxyRush = true))
  }

  test("an unknown unit holds no retreat") {
    RetreatVerdict.reset()
    assert( ! RetreatVerdict.held(id = 7, frame = 100))
  }

  test("the shared bus enters sharp and releases past the hold") {
    RetreatVerdict.reset()
    RetreatVerdict.update(id = 7, rawHold = true, frame = 100)
    assert(RetreatVerdict.held(id = 7, frame = 100))
    RetreatVerdict.update(id = 7, rawHold = false, frame = 110)
    assert(RetreatVerdict.held(id = 7, frame = 110))
    assert(RetreatVerdict.held(id = 7, frame = 110 + RetreatVerdict.holdFrames - 1))
    assert( ! RetreatVerdict.held(id = 7, frame = 110 + RetreatVerdict.holdFrames))
  }

  test("one warrior's retreat retreats the whole army") {
    RetreatVerdict.reset()
    RetreatVerdict.update(id = 7, rawHold = true, frame = 100)
    RetreatVerdict.update(id = 8, rawHold = false, frame = 100)
    RetreatVerdict.update(id = 8, rawHold = false, frame = 101)
    assert(RetreatVerdict.heldArmy(frame = 101))
  }

  test("a per-hull UMS fallback never routes the army") {
    // Owner order (4+3Zeal): one hull's one-frame mirror-duel fallback
    // walked six fighting hulls home - toArmy=false keeps the unit bus
    // (the hull still runs alone) while the army bus stays on fight.
    RetreatVerdict.reset()
    RetreatVerdict.update(id = 7, rawHold = true, frame = 100, toArmy = false)
    RetreatVerdict.update(id = 8, rawHold = false, frame = 100)
    RetreatVerdict.update(id = 8, rawHold = false, frame = 101)
    assert( ! RetreatVerdict.heldArmy(frame = 101))
    assert(RetreatVerdict.held(id = 7, frame = 101))
  }

  test("a unanimous fight releases the army past the hold") {
    RetreatVerdict.reset()
    RetreatVerdict.update(id = 7, rawHold = true, frame = 100)
    RetreatVerdict.update(id = 7, rawHold = false, frame = 101)
    RetreatVerdict.update(id = 8, rawHold = false, frame = 101)
    for (f <- 102 to 126) RetreatVerdict.update(id = 8, rawHold = false, frame = f)
    assert(RetreatVerdict.heldArmy(frame = 125))
    assert( ! RetreatVerdict.heldArmy(frame = 127))
  }

  test("parity never releases a held retreat, fifteen percent does") {
    // Owner order (BetaStar f18729): the sim flips Yes/No on noise at
    // parity, and every flip must not re-arm the whole army - hold
    // through 1.0, let go at 1.15 like the release kernel demands.
    RetreatVerdict.reset()
    RetreatVerdict.update(id = 7, rawHold = true, frame = 100, advantageRatio = 1.0)
    for (f <- 101 to 200) RetreatVerdict.update(id = 7, rawHold = false, frame = f, advantageRatio = 1.0)
    assert(RetreatVerdict.heldArmy(frame = 200))
    RetreatVerdict.reset()
    RetreatVerdict.update(id = 7, rawHold = true, frame = 100, advantageRatio = 1.0)
    for (f <- 101 to 150) RetreatVerdict.update(id = 7, rawHold = false, frame = f, advantageRatio = 1.15)
    assert( ! RetreatVerdict.held(id = 7, frame = 151))
  }

  test("the retreat token exists exactly while the army holds the retreat") {
    RetreatVerdict.reset()
    assert(RetreatVerdict.token(frame = 100).isEmpty)
    RetreatVerdict.update(id = 7, rawHold = true, frame = 100)
    RetreatVerdict.update(id = 8, rawHold = false, frame = 101)
    assert(RetreatVerdict.token(frame = 101).isDefined)
    for (f <- 102 to 130) RetreatVerdict.update(id = 8, rawHold = false, frame = f)
    assert(RetreatVerdict.token(frame = 131).isEmpty)
  }

  test("re-entering re-arms the window") {
    RetreatVerdict.reset()
    RetreatVerdict.update(id = 7, rawHold = true, frame = 100)
    RetreatVerdict.update(id = 7, rawHold = false, frame = 110)
    RetreatVerdict.update(id = 7, rawHold = true, frame = 115)
    assert(RetreatVerdict.held(id = 7, frame = 200))
  }

  test("units do not share a bus") {
    RetreatVerdict.reset()
    RetreatVerdict.update(id = 7, rawHold = true, frame = 100)
    assert( ! RetreatVerdict.held(id = 8, frame = 100))
  }

  test("reset clears the bus for the next game") {
    RetreatVerdict.update(id = 7, rawHold = true, frame = 100)
    RetreatVerdict.reset()
    assert( ! RetreatVerdict.held(id = 7, frame = 100))
  }

  test("no visible enemy ground warriors inside twenty tiles means no retreat, ever") {
    assert(RetreatVerdict.lonelyTiles == 20.0)
    assert(RetreatVerdict.lonely(20.01))
    assert( ! RetreatVerdict.lonely(20.0))
    assert( ! RetreatVerdict.lonely(0.0))
    assert(hold(nearestFoeWarriorTiles = 20.0, nearestArmedTiles = 3.0))
    assert( ! hold(nearestFoeWarriorTiles = 20.01))
    assert( ! hold(nearestFoeWarriorTiles = 100.0))
    assert(hold(nearestFoeWarriorTiles = 19.9, nearestArmedTiles = 3.0))
  }

  test("no enemy unit inside fifteen ground tiles means no retreat, ever") {
    // Owner order: back-line dragoons never route while the army fights
    // ahead - with no enemy unit inside fifteen ground tiles of the hull
    // there is nothing to retreat from. Ground path, not air: across a
    // cliff the enemy is no pressure.
    assert(RetreatVerdict.noContactTiles == 15.0)
    assert(RetreatVerdict.noContact(15.01))
    assert(RetreatVerdict.noContact(Double.PositiveInfinity))
    assert( ! RetreatVerdict.noContact(15.0))
    assert( ! RetreatVerdict.noContact(0.0))
    assert(hold(nearestEnemyGroundTiles = 15.0, nearestArmedTiles = 3.0))
    assert( ! hold(nearestEnemyGroundTiles = 15.01))
    assert( ! hold(nearestEnemyGroundTiles = 100.0))
    assert(hold(nearestEnemyGroundTiles = 14.9, nearestArmedTiles = 3.0))
  }

  test("no visible enemy inside twenty tiles: the bus neither enters nor sustains a retreat") {
    // Owner order (BetaStar f7825 flap): the pack stood dozens of tiles
    // from the nearest enemy and still spiralled Rallying to pack medoid
    // / Retreat every planning tick - the release hysteresis sustained
    // the verdict on fog-memory readings alone, so cohesion never
    // closed. No VISIBLE enemy inside twenty tiles means retreat is
    // not considered at all: entry blocked, held verdict released.
    assert(RetreatVerdict.visibleContactTiles == 20.0)
    assert(RetreatVerdict.visibleContact(20.0))
    assert( ! RetreatVerdict.visibleContact(20.01))
    assert( ! RetreatVerdict.visibleContact(Double.PositiveInfinity))
    RetreatVerdict.reset()
    RetreatVerdict.update(id = 7, rawHold = true, frame = 100, nearestVisibleEnemyTiles = 25.0)
    RetreatVerdict.update(id = 8, rawHold = false, frame = 101, nearestVisibleEnemyTiles = 25.0)
    assert( ! RetreatVerdict.heldArmy(frame = 101))
    // Sustained at parity while contact lasts, released the same tick
    // the visible enemy leaves twenty tiles - fog advantage cannot
    // keep the army walking home after that.
    RetreatVerdict.reset()
    RetreatVerdict.update(id = 7, rawHold = true, frame = 100, advantageRatio = 1.0, nearestVisibleEnemyTiles = 5.0)
    for (f <- 101 to 150) RetreatVerdict.update(id = 7, rawHold = false, frame = f, advantageRatio = 1.0, nearestVisibleEnemyTiles = 5.0)
    assert(RetreatVerdict.heldArmy(frame = 150))
    RetreatVerdict.update(id = 7, rawHold = false, frame = 151, advantageRatio = 1.0, nearestVisibleEnemyTiles = 25.0)
    RetreatVerdict.update(id = 8, rawHold = false, frame = 152, nearestVisibleEnemyTiles = 25.0)
    assert( ! RetreatVerdict.heldArmy(frame = 152 + RetreatVerdict.holdFrames + 1))
  }

  test("early cannons hold fresh dragoons, holed ones route unless the wall is on") {
    // Owner order (PvP): before nine minutes with Dragoons out and a
    // known Cannon the line holds - fresh hulls chew, only holed ones
    // route, and never while the wall mission grinds.
    assert(RetreatVerdict.earlyCannonFrames == 9 * 60 * 24)
    assert(RetreatVerdict.cannonHoldWound == 60)
    assert(RetreatVerdict.holdsVsEarlyCannons(
      enemyIsProtoss = true, dragoons = 1, frame = 0,
      enemyCannonKnown = true, maxDragoonShieldWound = 0, wallInActive = false))
    assert(RetreatVerdict.holdsVsEarlyCannons(
      enemyIsProtoss = true, dragoons = 3, frame = 9 * 60 * 24 - 1,
      enemyCannonKnown = true, maxDragoonShieldWound = 60, wallInActive = false))
    assert(RetreatVerdict.holdsVsEarlyCannons(
      enemyIsProtoss = true, dragoons = 1, frame = 0,
      enemyCannonKnown = true, maxDragoonShieldWound = 100, wallInActive = true))
    assert( ! RetreatVerdict.holdsVsEarlyCannons(
      enemyIsProtoss = true, dragoons = 1, frame = 0,
      enemyCannonKnown = true, maxDragoonShieldWound = 61, wallInActive = false))
    assert( ! RetreatVerdict.holdsVsEarlyCannons(
      enemyIsProtoss = true, dragoons = 1, frame = 9 * 60 * 24,
      enemyCannonKnown = true, maxDragoonShieldWound = 0, wallInActive = false))
    assert( ! RetreatVerdict.holdsVsEarlyCannons(
      enemyIsProtoss = true, dragoons = 1, frame = 0,
      enemyCannonKnown = false, maxDragoonShieldWound = 0, wallInActive = false))
    assert( ! RetreatVerdict.holdsVsEarlyCannons(
      enemyIsProtoss = true, dragoons = 0, frame = 0,
      enemyCannonKnown = true, maxDragoonShieldWound = 0, wallInActive = false))
    assert( ! RetreatVerdict.holdsVsEarlyCannons(
      enemyIsProtoss = false, dragoons = 1, frame = 0,
      enemyCannonKnown = true, maxDragoonShieldWound = 0, wallInActive = false))
  }

  test("formation never executes while retreating") {
    // Owner order (BetaStar f16582): Returning to slot overwrote
    // the flee every planning tick and the hull died - while
    // retreating, no slot return and no Guard-slot destination:
    // the retreat walks the choke chain or the medoid only.
    assert(RetreatVerdict.blocksFormation(retreating = true))
    assert( ! RetreatVerdict.blocksFormation(retreating = false))
  }
}
