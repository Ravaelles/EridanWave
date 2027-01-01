package Macro.Facts

import org.scalatest.funsuite.AnyFunSuite

class MacroCountingSuite extends AnyFunSuite {

  test("dark templar likelihood fires on rush shape, zealot speed, or any shown indicator") {
    assert(MacroFacts.darkTemplarLikely(dtRush = true, zealotSpeedShown = false, shownIndicators = 0))
    assert(MacroFacts.darkTemplarLikely(dtRush = false, zealotSpeedShown = true, shownIndicators = 0))
    assert(MacroFacts.darkTemplarLikely(dtRush = false, zealotSpeedShown = false, shownIndicators = 1))
    assert(MacroFacts.darkTemplarLikely(dtRush = false, zealotSpeedShown = false, shownIndicators = 7))
    // the blind read behind the BetaStar Robo delay: nothing shown yet
    assert( ! MacroFacts.darkTemplarLikely(dtRush = false, zealotSpeedShown = false, shownIndicators = 0))
  }

  test("zealot production stops on live mutalisks only with gas banked past 150") {
    assert(MacroFacts.mutaliskZealotStopGas == 150)
    // live muta count at/above tier one + gas banked: zealot pumps stop
    assert(MacroFacts.stopsZealotProduction(isZealot = true, enemyMutaliskCount = 2, gas = 151))
    assert(MacroFacts.stopsZealotProduction(isZealot = true, enemyMutaliskCount = 9, gas = 600))
    // a lone scouted mutalisk does not stop zealots (tier-one threshold)
    assert( ! MacroFacts.stopsZealotProduction(isZealot = true, enemyMutaliskCount = 1, gas = 600))
    // at or below the gas line zealots keep coming (opening shape)
    assert( ! MacroFacts.stopsZealotProduction(isZealot = true, enemyMutaliskCount = 5, gas = 150))
    assert( ! MacroFacts.stopsZealotProduction(isZealot = true, enemyMutaliskCount = 5, gas = 100))
    // no live mutalisks (e.g. transitioned away): production untouched
    assert( ! MacroFacts.stopsZealotProduction(isZealot = true, enemyMutaliskCount = 0, gas = 600))
    // other units are never gated by this rule
    assert( ! MacroFacts.stopsZealotProduction(isZealot = false, enemyMutaliskCount = 9, gas = 600))
  }

  test("base cannon minimums step up at one, four and seven anti-ground air units (owner order 2026-12-23)") {
    assert(MacroFacts.airHarassTierOneCount == 1)
    assert(MacroFacts.airHarassTierTwoCount == 4)
    assert(MacroFacts.airHarassTierThreeCount == 7)
    // no anti-ground air to punish workers: no minimum
    assert(MacroFacts.minimumCannonsPerBase(enemyAirAntiGround = 0) == 0)
    // first tier (1-3): every base holds at least one cannon near its minerals
    assert(MacroFacts.minimumCannonsPerBase(enemyAirAntiGround = 1) == 1)
    assert(MacroFacts.minimumCannonsPerBase(enemyAirAntiGround = 2) == 1)
    assert(MacroFacts.minimumCannonsPerBase(enemyAirAntiGround = 3) == 1)
    // second tier (4-6): at least two per base
    assert(MacroFacts.minimumCannonsPerBase(enemyAirAntiGround = 4) == 2)
    assert(MacroFacts.minimumCannonsPerBase(enemyAirAntiGround = 5) == 2)
    assert(MacroFacts.minimumCannonsPerBase(enemyAirAntiGround = 6) == 2)
    // third tier (7+): at least three per base
    assert(MacroFacts.minimumCannonsPerBase(enemyAirAntiGround = 7) == 3)
    assert(MacroFacts.minimumCannonsPerBase(enemyAirAntiGround = 12) == 3)
  }

  test("observatory floor: past 100 supply with a known cloaked threat, detection is infrastructure (owner order 2026-12-28)") {
    // Steamhammer trace: lurkers shown at 150+ supply for 17
    // minutes, zero Observatories ever started (plan request
    // starved) - the basics floor now inserts ahead of executeMain.
    assert(MacroFacts.observatoryFloorSupply == 100)
    def due(supply: Int = 150, threat: Boolean = true, have: Boolean = false): Boolean =
      MacroFacts.observatoryDue(supply, threat, have)
    assert(due())
    assert(due(supply = 101))
    assert( ! due(supply = 100))
    assert( ! due(supply = 90))
    assert( ! due(threat = false))
    assert( ! due(have = true))
  }

  test("lurker-capable infrastructure alone arms the observatory floor (owner order 2026-12-30)") {
    // Steamhammer GAME_16CD9B72: first Lurker Egg seen f12542,
    // Robotics started f13330, Observatory f14880, first
    // Observer f15408 - two blind minutes while burrowed
    // lurkers worked. A shown Lair + Hydralisk Den means
    // lurkers are imminent whether or not one was ever seen:
    // capable infrastructure counts as the cloaked threat.
    assert(MacroFacts.lurkerCapableThreat(hasLair = true, hasHydraliskDen = true))
    assert( ! MacroFacts.lurkerCapableThreat(hasLair = true, hasHydraliskDen = false))
    assert( ! MacroFacts.lurkerCapableThreat(hasLair = false, hasHydraliskDen = true))
    assert( ! MacroFacts.lurkerCapableThreat(hasLair = false, hasHydraliskDen = false))
    // Composition with the due kernel: capable + past floor + no
    // observatory yet = due, before any lurker is ever shown.
    assert(MacroFacts.observatoryDue(
      supplyUsed200 = 101,
      enemyCloakedThreat = MacroFacts.lurkerCapableThreat(hasLair = true, hasHydraliskDen = true),
      haveObservatory = false))
  }

  test("rich bank floors every mineral base at three cannons; harassment adds one to cap three") {
    // Owner order 2026-12-26: past 2000 minerals every base still
    // holding minerals holds at least three photon cannons; a
    // mutalisk/vulture-proven expansion pushes every base to
    // completed+1 (cap three). Air minimum still applies below.
    def target(airMinimum: Int = 0, minerals: Int = 0, baseHasMinerals: Boolean = true,
               harassedRecently: Boolean = false, completedCannons: Int = 0,
               enemyVultures: Int = 0, workersLost: Int = 0, lurkersThreateningBase: Int = 0): Int =
      MacroFacts.cannonTargetForBase(airMinimum, minerals, baseHasMinerals, harassedRecently, completedCannons, enemyVultures, workersLost, lurkersThreateningBase)
    assert(MacroFacts.richCannonMinerals == 2000)
    assert(MacroFacts.harassCannonCap == 3)
    assert(target() == 0)
    assert(target(airMinimum = 2) == 2)
    // rich floor: strictly past 2000, mineral bases only
    assert(target(minerals = 2001) == 3)
    // lurker term (review fix: folded into this single decider):
    // one threatening lurker wants one cannon, three-plus wants
    // the pair; never above the other floors by max composition
    assert(target(lurkersThreateningBase = 1) == 1)
    assert(target(lurkersThreateningBase = 2) == 1)
    assert(target(lurkersThreateningBase = 3) == 2)
    assert(target(lurkersThreateningBase = 9) == 2)
    assert(target(airMinimum = 3, lurkersThreateningBase = 1) == 3)
    assert(target(minerals = 2000) == 0)
    assert(target(minerals = 5000, baseHasMinerals = false) == 0)
    assert(target(airMinimum = 1, minerals = 2001, baseHasMinerals = false) == 1)
    // harass proofing: completed+1 capped at three, everywhere
    assert(target(harassedRecently = true, completedCannons = 0) == 1)
    assert(target(harassedRecently = true, completedCannons = 1) == 2)
    assert(target(harassedRecently = true, completedCannons = 2) == 3)
    assert(target(harassedRecently = true, completedCannons = 3) == 3)
    assert(target(harassedRecently = true, completedCannons = 7) == 3)
    // max, never sum, of the criteria
    assert(target(airMinimum = 3, minerals = 5000) == 3)
    assert(target(airMinimum = 2, harassedRecently = true, completedCannons = 0) == 2)
    // hard ceiling: never more than five cannons at a base in total
    assert(MacroFacts.maxCannonsPerBase == 5)
    assert(MacroFacts.cannonSlotsLeft(existingCannons = 0) == 5)
    assert(MacroFacts.cannonSlotsLeft(existingCannons = 3) == 2)
    assert(MacroFacts.cannonSlotsLeft(existingCannons = 5) == 0)
    assert(MacroFacts.cannonSlotsLeft(existingCannons = 9) == 0)
    // Desired-total clamp (review fix): the cap bounds the MacroSim
    // TOTAL, not the slots left - want 6 over 2 standing orders to
    // the cap (diff 3), want 4 over 3 standing still builds the 4th.
    assert(MacroFacts.cannonTotalClamped(desiredTotal = 6, existingCannons = 2) == 5)
    assert(MacroFacts.cannonTotalClamped(desiredTotal = 4, existingCannons = 3) == 4)
    assert(MacroFacts.cannonTotalClamped(desiredTotal = 3, existingCannons = 0) == 3)
    assert(MacroFacts.cannonTotalClamped(desiredTotal = 3, existingCannons = 7) == 3)
    assert(MacroFacts.cannonTotalClamped(desiredTotal = 9, existingCannons = 9) == 9)
    assert(target(airMinimum = 9) == 5)
    assert(target(minerals = 99999, harassedRecently = true, completedCannons = 9) == 3)
    // harass read needs both the harasser near and damage there
    assert(MacroFacts.harassWindowFrames == 240)
    assert(MacroFacts.harassedRecentlyApplies(harassersNearBase = 2, damagedRecentlyNearBase = true))
    assert( ! MacroFacts.harassedRecentlyApplies(harassersNearBase = 0, damagedRecentlyNearBase = true))
    assert( ! MacroFacts.harassedRecentlyApplies(harassersNearBase = 2, damagedRecentlyNearBase = false))
  }

  test("more than one enemy vulture floors every base at one cannon; two lost workers double it (owner order 2026-12-27)") {
    def target(enemyVultures: Int = 0, workersLost: Int = 0, airMinimum: Int = 0): Int =
      MacroFacts.cannonTargetForBase(airMinimum, 0, true, false, 0, enemyVultures, workersLost)
    assert(MacroFacts.vultureCannonThreshold == 1)
    assert(MacroFacts.vultureCannonFloor == 1)
    assert(MacroFacts.workerLossCannonThreshold == 2)
    assert(MacroFacts.workerLossCannonFloor == 2)
    // presence alone arms the floor - no damage proofing, no air tier
    assert(target() == 0)
    assert(target(enemyVultures = 1) == 0)
    assert(target(enemyVultures = 2) == 1)
    assert(target(enemyVultures = 6) == 1)
    // proven worker losses double the floor
    assert(target(workersLost = 1) == 0)
    assert(target(workersLost = 2) == 2)
    assert(target(workersLost = 9) == 2)
    assert(target(enemyVultures = 3, workersLost = 2) == 2)
    // max over criteria, never a sum; higher floors still win
    assert(target(enemyVultures = 2, workersLost = 2, airMinimum = 3) == 3)
    assert(MacroFacts.vultureDefenseFloor(enemyVultures = 2, workersLost = 0) == 1)
    assert(MacroFacts.vultureDefenseFloor(enemyVultures = 0, workersLost = 2) == 2)
    assert(MacroFacts.vultureDefenseFloor(enemyVultures = 1, workersLost = 1) == 0)
  }

  test("dt by silence: a near-empty enemy army at 4:20-4:30 means DTs (owner order 2026-12-24 revision)") {
    // Revision: the 4:00 window fired on a normal-looking early
    // game (Andrew Smith trace: dtSuspect from f5760 on a 1-base
    // enemy with dragoons coming, forge built beside robotics,
    // army ruined). Earliest suspicion is now 4:20, and the
    // dragoon cap drops to one - two dragoons is a normal army.
    assert(MacroFacts.dtSilenceStartSeconds == 260.0)
    assert(MacroFacts.dtSilenceEndSeconds == 270.0)
    // inside the window, inside every cap: suspect DTs
    assert(MacroFacts.darkTemplarBySilence(
      gameSeconds = 265.0, enemyBasesSeen = 1, enemyZealots = 1, enemyDragoons = 1, enemyCombatUnits = 2))
    assert(MacroFacts.darkTemplarBySilence(
      gameSeconds = 260.0, enemyBasesSeen = 1, enemyZealots = 0, enemyDragoons = 0, enemyCombatUnits = 0))
    assert(MacroFacts.darkTemplarBySilence(
      gameSeconds = 270.0, enemyBasesSeen = 2, enemyZealots = 1, enemyDragoons = 1, enemyCombatUnits = 3))
    // outside the window: no inference, whatever the army looks like
    assert( ! MacroFacts.darkTemplarBySilence(
      gameSeconds = 259.9, enemyBasesSeen = 1, enemyZealots = 1, enemyDragoons = 1, enemyCombatUnits = 2))
    assert( ! MacroFacts.darkTemplarBySilence(
      gameSeconds = 255.0, enemyBasesSeen = 1, enemyZealots = 1, enemyDragoons = 1, enemyCombatUnits = 2))
    assert( ! MacroFacts.darkTemplarBySilence(
      gameSeconds = 270.1, enemyBasesSeen = 1, enemyZealots = 1, enemyDragoons = 1, enemyCombatUnits = 2))
    // over any cap: a normal army, not a silent one
    assert( ! MacroFacts.darkTemplarBySilence(
      gameSeconds = 265.0, enemyBasesSeen = 1, enemyZealots = 2, enemyDragoons = 1, enemyCombatUnits = 3))
    assert( ! MacroFacts.darkTemplarBySilence(
      gameSeconds = 265.0, enemyBasesSeen = 1, enemyZealots = 1, enemyDragoons = 3, enemyCombatUnits = 4))
    assert( ! MacroFacts.darkTemplarBySilence(
      gameSeconds = 265.0, enemyBasesSeen = 1, enemyZealots = 1, enemyDragoons = 2, enemyCombatUnits = 3))
    assert( ! MacroFacts.darkTemplarBySilence(
      gameSeconds = 265.0, enemyBasesSeen = 1, enemyZealots = 1, enemyDragoons = 1, enemyCombatUnits = 4))
    // never scouted the enemy: silence is ignorance, not evidence
    assert( ! MacroFacts.darkTemplarBySilence(
      gameSeconds = 265.0, enemyBasesSeen = 0, enemyZealots = 0, enemyDragoons = 0, enemyCombatUnits = 0))
  }

  test("dt by silence never fires once we field a Robotics Facility (owner order 2026-12-30)") {
    // BetaStar trace: dt flipped true at 4:38 on the silence
    // inference while our Robo opening had a facility coming
    // from 3:42 - with Robotics we answer a REAL DT sighting by
    // pumping Observers in seconds, so guessing from silence
    // only buys false alarms (and the board dt=true lie). The
    // latch also releases the moment Robotics stands.
    assert( ! MacroFacts.darkTemplarBySilence(
      gameSeconds = 265.0, enemyBasesSeen = 1, enemyZealots = 0, enemyDragoons = 0, enemyCombatUnits = 0,
      haveRoboticsFacility = true))
    assert(MacroFacts.darkTemplarBySilence(
      gameSeconds = 265.0, enemyBasesSeen = 1, enemyZealots = 0, enemyDragoons = 0, enemyCombatUnits = 0,
      haveRoboticsFacility = false))
    assert(MacroFacts.dtSilenceReleases(dtShown = false, cannonComplete = false, gameSeconds = 300.0, roboticsReady = true))
    assert( ! MacroFacts.dtSilenceReleases(dtShown = false, cannonComplete = false, gameSeconds = 300.0, roboticsReady = false))
  }

  test("observer pump caps at one with no invisible enemy shown below 120 supply (owner order 2026-12-30)") {
    // BetaStar game: two Observers built early with no DT ever
    // shown. Cap: no shown invisible threat and supply < 120
    // => at most one Observer however many were requested;
    // a shown cloaked threat or late supply lifts the cap.
    assert(MacroFacts.observerCapSupply == 120)
    assert(MacroFacts.observerPumpCapMaximum(supplyUsed200 = 119, enemyInvisibleShown = false, requestedMaximum = 2) == 1)
    assert(MacroFacts.observerPumpCapMaximum(supplyUsed200 = 0, enemyInvisibleShown = false, requestedMaximum = 400) == 1)
    assert(MacroFacts.observerPumpCapMaximum(supplyUsed200 = 120, enemyInvisibleShown = false, requestedMaximum = 2) == 2)
    assert(MacroFacts.observerPumpCapMaximum(supplyUsed200 = 50, enemyInvisibleShown = true, requestedMaximum = 2) == 2)
    assert(MacroFacts.observerPumpCapMaximum(supplyUsed200 = 50, enemyInvisibleShown = false, requestedMaximum = 1) == 1)
    // PvP early cap (owner order 2027-01-01): at supply <= 90
    // against at most two shown Dark Templars, never more
    // than one Observer at a time - even with an invisible
    // threat shown (which lifts the general cap above).
    assert(MacroFacts.pvpObserverCapMaxSupply == 90)
    assert(MacroFacts.pvpObserverCapMaxDarkTemplars == 2)
    assert(MacroFacts.observerPumpCapMaximum(supplyUsed200 = 90, enemyInvisibleShown = true, requestedMaximum = 2, enemyIsProtoss = true, enemyDarkTemplarCount = 2) == 1)
    assert(MacroFacts.observerPumpCapMaximum(supplyUsed200 = 0, enemyInvisibleShown = true, requestedMaximum = 400, enemyIsProtoss = true, enemyDarkTemplarCount = 0) == 1)
    assert(MacroFacts.observerPumpCapMaximum(supplyUsed200 = 91, enemyInvisibleShown = true, requestedMaximum = 2, enemyIsProtoss = true, enemyDarkTemplarCount = 2) == 2)
    assert(MacroFacts.observerPumpCapMaximum(supplyUsed200 = 90, enemyInvisibleShown = true, requestedMaximum = 2, enemyIsProtoss = true, enemyDarkTemplarCount = 3) == 2)
    assert(MacroFacts.observerPumpCapMaximum(supplyUsed200 = 90, enemyInvisibleShown = true, requestedMaximum = 2, enemyIsProtoss = false, enemyDarkTemplarCount = 2) == 2)
  }

  test("dt by silence needs a base scouted inside two minutes (review fix)") {
    // A scout that died at 2:00 leaves stale counts by 4:20: the seam
    // passes only recently-scouted bases to the kernel, so the same
    // near-empty army convicts only with fresh eyes on it.
    assert(MacroFacts.dtSilenceScoutWindowFrames == 2 * 24 * 60)
    assert(MacroFacts.darkTemplarBySilence(
      gameSeconds = 265.0, enemyBasesSeen = 1, enemyZealots = 1, enemyDragoons = 1, enemyCombatUnits = 2))
    assert( ! MacroFacts.darkTemplarBySilence(
      gameSeconds = 265.0, enemyBasesSeen = 0, enemyZealots = 1, enemyDragoons = 1, enemyCombatUnits = 2))
  }

  test("dt silence hold releases on a shown DT, a completed cannon, or 8:00") {
    assert(MacroFacts.dtSilenceReleaseSeconds == 480.0)
    assert(MacroFacts.dtSilenceReleases(dtShown = true, cannonComplete = false, gameSeconds = 300.0))
    assert(MacroFacts.dtSilenceReleases(dtShown = false, cannonComplete = true, gameSeconds = 300.0))
    assert(MacroFacts.dtSilenceReleases(dtShown = false, cannonComplete = false, gameSeconds = 480.0))
    assert( ! MacroFacts.dtSilenceReleases(dtShown = false, cannonComplete = false, gameSeconds = 479.9))
    assert( ! MacroFacts.dtSilenceReleases(dtShown = false, cannonComplete = false, gameSeconds = 270.0))
  }

  test("banked minerals force expansion below five bases (owner order 2026-12-23)") {
    assert(MacroFacts.expansionMineralBank == 650)
    assert(MacroFacts.expansionBaseCap == 5)
    // over the bank line with fewer than five bases: expand
    assert(MacroFacts.expansionFallbackApplies(minerals = 651, bases = 3))
    assert(MacroFacts.expansionFallbackApplies(minerals = 2000, bases = 4))
    assert(MacroFacts.expansionFallbackApplies(minerals = 900, bases = 1))
    // at/under the bank line: spending stays the plans' business
    assert( ! MacroFacts.expansionFallbackApplies(minerals = 650, bases = 3))
    assert( ! MacroFacts.expansionFallbackApplies(minerals = 400, bases = 2))
    // already at the base cap: no forced expansion
    assert( ! MacroFacts.expansionFallbackApplies(minerals = 2000, bases = 5))
    assert( ! MacroFacts.expansionFallbackApplies(minerals = 2000, bases = 8))
  }

  test("banked resources force gateway production: zealots past 600 minerals, dragoons too past 200 gas") {
    // Owner order 2026-12-24 (MadMixT incident: 142 supply, ~2000
    // minerals banked, idle gateways): composition ratio caps are
    // targets, not production stops. Past the mineral line zealots
    // always flow; with gas banked too dragoons flow alongside
    // (dragoon preferred, ~50/50 emerges from the pair of pumps).
    assert(MacroFacts.bankFloorMinerals == 600)
    assert(MacroFacts.bankFloorGas == 200)
    assert(MacroFacts.bankFloorZealots(minerals = 601))
    assert(MacroFacts.bankFloorZealots(minerals = 2000))
    assert( ! MacroFacts.bankFloorZealots(minerals = 600))
    assert( ! MacroFacts.bankFloorZealots(minerals = 0))
    assert(MacroFacts.bankFloorDragoons(minerals = 601, gas = 200))
    assert(MacroFacts.bankFloorDragoons(minerals = 2000, gas = 512))
    assert( ! MacroFacts.bankFloorDragoons(minerals = 601, gas = 199))
    assert( ! MacroFacts.bankFloorDragoons(minerals = 600, gas = 200))
  }

  test("natural base holds at most one cannon below 120 supply (owner order 2026-12-30)") {
    // HaoPan match: two cannons went up at the natural for
    // vulture defense well before they were worth their cost.
    // Below 120 supply the natural target caps at one whatever
    // the floor criteria computed; at 120 it lifts. Other
    // bases (main, expansions) are never capped by this rule.
    def cap(isNatural: Boolean = true, supply: Int = 119, target: Int = 3): Int =
      MacroFacts.naturalCannonTargetCap(isNatural, supply, target)
    assert(MacroFacts.naturalCannonCapSupply == 120)
    assert(cap() == 1)
    assert(cap(supply = 0) == 1)
    assert(cap(supply = 120) == 3)
    assert(cap(supply = 200) == 3)
    assert(cap(isNatural = false) == 3)
    assert(cap(target = 1) == 1)
    assert(cap(target = 0) == 0)
  }

  test("base-defense cannons stand at least five and a half tiles apart (owner order 2026-12-30)") {
    assert(MacroFacts.cannonSpacingTiles == 5.5)
  }

  test("past seven hundred minerals and six hundred gas every used line researches (owner order 2026-12-31)") {
    def banked(minerals: Int = 701, gas: Int = 601): Boolean =
      MacroFacts.bankedResearchApplies(minerals, gas)
    assert(MacroFacts.bankedResearchMinerals == 700)
    assert(MacroFacts.bankedResearchGas == 600)
    assert(banked())
    assert(banked(minerals = 3000, gas = 2000))
    assert( ! banked(minerals = 700))
    assert( ! banked(gas = 600))
    assert( ! banked(minerals = 700, gas = 600))
    assert( ! banked(minerals = 0, gas = 0))
  }

  test("carriers never outgrow two per three dragoons (owner order 2026-12-31)") {
    def cap(carriers: Int = 0, dragoons: Int = 3, requested: Int = 400): Int =
      MacroFacts.carrierPumpCapMaximum(carriers, dragoons, requested)
    assert(MacroFacts.carrierDragoonRatioNumerator == 2)
    assert(MacroFacts.carrierDragoonRatioDenominator == 3)
    assert(cap() == 2)
    assert(cap(dragoons = 0) == 0)
    assert(cap(dragoons = 1) == 0)
    assert(cap(dragoons = 2) == 1)
    assert(cap(carriers = 2, dragoons = 3) == 2)
    assert(cap(carriers = 5, dragoons = 10) == 6)
    assert(cap(carriers = 3, dragoons = 3) == 2)
    assert(cap(carriers = 0, dragoons = 30, requested = 4) == 4)
    assert(cap(carriers = 0, dragoons = 30, requested = 8) == 8)
  }

  test("never more than sixty-five workers ever produced in a game (owner order 2026-12-31)") {
    def cap(requested: Int = 400, ever: Int = 0, live: Int = 0): Int =
      MacroFacts.workerPumpCapMaximum(requested, ever, live)
    assert(MacroFacts.maximumWorkersEver == 65)
    assert(cap() == 65)
    assert(cap(requested = 21) == 21)
    assert(cap(ever = 65, live = 65) == 65)
    // dead workers are not replaced past the lifetime budget:
    // the desired live total is live + (65 - ever) = live here
    assert(cap(ever = 65, live = 40) == 40)
    assert(cap(ever = 50, live = 40) == 55)
    assert(cap(requested = 70, ever = 50, live = 40) == 55)
    // a roster already past the line (e.g. a UMS start) never
    // grows further, and the live total never exceeds 65 either
    assert(cap(ever = 70, live = 60) == 60)
    assert(cap(ever = 0, live = 4) == 65)
    assert(cap(ever = 20, live = 20) == 65)
  }
}
