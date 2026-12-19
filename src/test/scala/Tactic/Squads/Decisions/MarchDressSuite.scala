package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class MarchDressSuite extends AnyFunSuite {

  test("no enemy inside twenty tiles means no dressing") {
    assert( ! MarchDress.enemyNear(20.01))
    assert( ! MarchDress.enemyNear(200.0))
    assert(MarchDress.enemyNear(20.0))
    assert(MarchDress.enemyNear(0.0))
  }

  test("a squad that fought inside thirty frames fights on, cooling hulls may adjust") {
    // Owner order (Drag_v_LingsUpg): half the pack must never pose
    // while the other half duels - attacked or fired inside thirty
    // frames means contact. Hot guns hold the exception: only cooling
    // hulls still dress while the line fights.
    assert(MarchDress.fightingFrames == 30)
    assert(MarchDress.fightingCooldownFrames == 10)
    assert(MarchDress.foughtRecently(framesSinceDamage = 0, framesSinceFired = 1000))
    assert(MarchDress.foughtRecently(framesSinceDamage = 1000, framesSinceFired = 0))
    assert(MarchDress.foughtRecently(framesSinceDamage = 30, framesSinceFired = 30))
    assert( ! MarchDress.foughtRecently(framesSinceDamage = 31, framesSinceFired = 1000))
    assert( ! MarchDress.foughtRecently(framesSinceDamage = 1000, framesSinceFired = 31))
  }

  test("an armed enemy in sight always dresses") {
    assert( ! MarchDress.shouldSkipWait(1000.0, 0.0, armedEnemyVisible = true))
  }

  test("a weak or strung-out pack dresses even unopposed") {
    assert( ! MarchDress.shouldSkipWait(149.0, 1.0, armedEnemyVisible = false))
    assert( ! MarchDress.shouldSkipWait(500.0, 3.01, armedEnemyVisible = false))
  }

  test("a strong compact pack marches through instead of dressing") {
    assert(MarchDress.shouldSkipWait(150.0, 3.0, armedEnemyVisible = false))
    assert(MarchDress.shouldSkipWait(900.0, 0.5, armedEnemyVisible = false))
  }

  test("six friendlies inside four tiles never wait for the line") {
    assert(MarchDress.isMassed(6))
    assert(MarchDress.isMassed(40))
    assert( ! MarchDress.isMassed(5))
    assert( ! MarchDress.isMassed(0))
  }

  test("nobody dresses inside static reach") {
    assert(MarchDress.staticNear(0.0))
    assert(MarchDress.staticNear(8.0))
    assert( ! MarchDress.staticNear(8.01))
  }

  test("no formation while no enemy stands inside fifteen tiles") {
    // Owner order (BetaStar march-out): dressing, drilling and slotting
    // with nothing in sight poses at nothing - the march owns the walk
    // out until a visible warrior closes inside fifteen.
    assert( ! MarchDress.skipsFormation(0.0))
    assert( ! MarchDress.skipsFormation(15.0))
    assert(MarchDress.skipsFormation(15.01))
  }

  test("nobody rallies or slots inside ten tiles of static guns") {
    assert(MarchDress.shouldPushPastStatics(0.0))
    assert(MarchDress.shouldPushPastStatics(10.0))
    assert( ! MarchDress.shouldPushPastStatics(10.01))
  }

  test("the push through statics needs local advantage, not just proximity") {
    assert(MarchDress.pushAdvantageScore == 100.0)
    assert(MarchDress.pushLocalTiles == 12.0)
    assert(MarchDress.shouldPushThrough(10.0, 100.0, 100.0))
    assert(MarchDress.shouldPushThrough(0.0, 200.0, 100.0))
    assert( ! MarchDress.shouldPushThrough(10.01, 200.0, 100.0))
    assert( ! MarchDress.shouldPushThrough(10.0, 99.0, 100.0))
    assert( ! MarchDress.shouldPushThrough(10.0, 50.0, 100.0))
    assert(MarchDress.shouldPushThrough(10.0, 0.0, 0.0))
  }


  test("dress wait latches: enter past two and a half, march below one and a half") {
    val id = 424242
    assert( ! MarchDress.holdDress(id, 0.0))
    assert(MarchDress.holdDress(id, 3.0))
    assert(MarchDress.holdDress(id, 2.0))
    assert(MarchDress.holdDress(id, 2.0))
    assert( ! MarchDress.holdDress(id, 1.0))
    assert( ! MarchDress.holdDress(id, 2.0))
    assert(MarchDress.holdDress(424243, 2.2))
    assert( ! MarchDress.holdDress(424244, 1.8))
  }

  test("no dressing while the pack fights") {
    // Owner order: a mate fighting means the line joins instead of
    // posing - no drill slots, no dress holds, the duel owns the feet.
    assert(MarchDress.noDressWhilePackFights(mateFighting = false))
    assert( ! MarchDress.noDressWhilePackFights(mateFighting = true))
  }

  test("outlier wait latches the same band on its own home") {
    val id = 515151
    assert( ! MarchDress.outlierHold(id, 0.0))
    assert(MarchDress.outlierHold(id, 3.0))
    assert(MarchDress.outlierHold(id, 2.0))
    assert( ! MarchDress.outlierHold(id, 1.0))
    assert( ! MarchDress.outlierHold(id, 2.0))
  }

  test("a hull with a shot holds nothing") {
    assert(MarchDress.shouldHoldForPack(true, true, false, false, false, holdDress = true, targetsInRange = false))
    assert( ! MarchDress.shouldHoldForPack(true, true, false, false, false, holdDress = true, targetsInRange = true))
    assert( ! MarchDress.shouldHoldForPack(false, true, false, false, false, holdDress = true, targetsInRange = false))
    assert( ! MarchDress.shouldHoldForPack(true, false, false, false, false, holdDress = true, targetsInRange = false))
    assert( ! MarchDress.shouldHoldForPack(true, true, true, false, false, holdDress = true, targetsInRange = false))
    assert( ! MarchDress.shouldHoldForPack(true, true, false, true, false, holdDress = true, targetsInRange = false))
    assert( ! MarchDress.shouldHoldForPack(true, true, false, false, true, holdDress = true, targetsInRange = false))
    assert( ! MarchDress.shouldHoldForPack(true, true, false, false, false, holdDress = false, targetsInRange = false))
  }

  test("no dress wait under guns that can already walk us down") {
    assert(MarchDress.shouldHoldForPack(true, true, false, false, false, holdDress = true, targetsInRange = false, threatInReach = false))
    assert( ! MarchDress.shouldHoldForPack(true, true, false, false, false, holdDress = true, targetsInRange = false, threatInReach = true))
    assert( ! MarchDress.shouldHoldForPack(true, true, false, true, false, holdDress = true, targetsInRange = false, threatInReach = true))
  }

  // (Far dress-and-wait + creep cadence retired (owner order):
  // no leg waits for the pack - their tests retired with them.)

  test("the slot fallthrough holds under retreat or approach contact") {
    // Owner order (review, BetaStar f16582/f30526): the deepest
    // legs fallthrough walked formation slots while fleeing or
    // while a victim stood in approach reach - mill between
    // volleys and an overwritten flee. Both stand the slot walk
    // down; only clear ground marches the fallthrough.
    assert(MarchDress.holdFallthrough(verdictRetreat = true, hasApproachTarget = false))
    assert(MarchDress.holdFallthrough(verdictRetreat = false, hasApproachTarget = true))
    assert(MarchDress.holdFallthrough(verdictRetreat = true, hasApproachTarget = true))
    assert( ! MarchDress.holdFallthrough(verdictRetreat = false, hasApproachTarget = false))
  }

  test("contact holds the march: the duel owns in-range feet") {
    // Owner order, Steamhammer grind: a hull with something hittable or
    // something shooting it never walks a slot or the squad goal through
    // the contact - far contact still forms, only the in-range band holds.
    assert(MarchDress.holdForContact(hasHittable = true, threatInRange = false))
    assert(MarchDress.holdForContact(hasHittable = false, threatInRange = true))
    assert( ! MarchDress.holdForContact(hasHittable = false, threatInRange = false))
  }

  test("PvZ dragoons never contact-hold: the hold plants guns under lings") {
    // Owner order: for Dragoons in PvZ the contact hold does more harm
    // than good - a planted gun under closing lings donates the hull
    // instead of kiting it. Other matchups and units keep today's hold.
    assert(MarchDress.holdsContactVsZerg(isDragoon = true, vsZerg = false))
    assert(MarchDress.holdsContactVsZerg(isDragoon = false, vsZerg = true))
    assert( ! MarchDress.holdsContactVsZerg(isDragoon = true, vsZerg = true))
    // Static-only contact (owner order, BetaStar Sunken mill): a
    // colony cannot close - holding the pixel lets the duel spend
    // its volleys instead of slot-walking between them.
    assert(MarchDress.holdsContactVsZerg(isDragoon = true, vsZerg = true, onlyStaticContact = true))
    assert( ! MarchDress.holdsContactVsZerg(isDragoon = true, vsZerg = true, onlyStaticContact = false))
  }

  test("contact breaks the wait: a foe inside six tiles is a duel, never patience") {
    // Owner order: zealots with an enemy inside six tiles never wait
    // for the pack - waiting through the only volleys they will ever
    // get donates the pack one hull at a time. The first engager
    // breaks the wait for the rest: nobody has fired yet, so the
    // recent-fire reads stay clean and the line would pose forever.
    assert(MarchDress.duelEngageTiles == 6.0)
    assert(MarchDress.yieldsNearFoe(5.9))
    assert(MarchDress.yieldsNearFoe(0.0))
    assert( ! MarchDress.yieldsNearFoe(6.1))
    assert( ! MarchDress.yieldsNearFoe(Double.PositiveInfinity))
  }
}