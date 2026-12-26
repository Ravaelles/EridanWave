package Gameplans.Protoss.PvP

import org.scalatest.funsuite.AnyFunSuite

class PvPIdeasSuite extends AnyFunSuite {

  test("confirmed DT timing keeps the scouting arrival estimate instead of the late default") {
    // blind read: contained/proxy late defaults apply
    assert(PvPIdeas.expectedArrivalFrame(
      expectEarliest = false, dtConfirmed = false, containedOrProxy = false,
      earliest = 5000, lateOneBase = 10800, twoBase = 22200) == 22200)
    assert(PvPIdeas.expectedArrivalFrame(
      expectEarliest = false, dtConfirmed = false, containedOrProxy = true,
      earliest = 5000, lateOneBase = 10800, twoBase = 22200) == 10800)
    // early expectation or confirmed timing (Citadel/DT shown): scouting estimate wins
    assert(PvPIdeas.expectedArrivalFrame(
      expectEarliest = true, dtConfirmed = false, containedOrProxy = false,
      earliest = 5000, lateOneBase = 10800, twoBase = 22200) == 5000)
    assert(PvPIdeas.expectedArrivalFrame(
      expectEarliest = false, dtConfirmed = true, containedOrProxy = false,
      earliest = 5000, lateOneBase = 10800, twoBase = 22200) == 5000)
  }

  test("forge-cannon precaution fires on DT suspicion, not only on a shown Citadel") {
    // owner order 2026-12-23: suspected DTs (silent opening) get the
    // same forge+cannon precaution as a shown Citadel or our own DT plan
    assert(PvPIdeas.forgeCannonPrecaution(dtPossible = true, ownDtPlan = false, shownCitadel = false, suspected = true))
    assert(PvPIdeas.forgeCannonPrecaution(dtPossible = true, ownDtPlan = false, shownCitadel = true, suspected = false))
    assert(PvPIdeas.forgeCannonPrecaution(dtPossible = true, ownDtPlan = true, shownCitadel = false, suspected = false))
    // no possibility, or no trigger at all: no precaution
    assert( ! PvPIdeas.forgeCannonPrecaution(dtPossible = false, ownDtPlan = false, shownCitadel = false, suspected = true))
    assert( ! PvPIdeas.forgeCannonPrecaution(dtPossible = true, ownDtPlan = false, shownCitadel = false, suspected = false))
  }

  test("defensive forge is skipped when a confirmed DT is early and the observer lands in time") {
    // Owner order 2026-12-23: detected DT + observer in time -> no
    // forge at all (no cannons come later either); suspicion alone
    // or a late observer keeps the forge+cannon precaution.
    assert(PvPIdeas.skipDefensiveForge(dtConfirmed = true, observerInTime = true, roboticsStarted = false, dtPrecedesObserver = false))
    assert( ! PvPIdeas.skipDefensiveForge(dtConfirmed = true, observerInTime = false, roboticsStarted = false, dtPrecedesObserver = false))
    assert( ! PvPIdeas.skipDefensiveForge(dtConfirmed = false, observerInTime = true, roboticsStarted = false, dtPrecedesObserver = false))
    assert( ! PvPIdeas.skipDefensiveForge(dtConfirmed = false, observerInTime = false, roboticsStarted = false, dtPrecedesObserver = false))
    // Robotics already underway covers suspicion-only cases (owner
    // order 2026-12-24): forge beside robotics wasted the army in
    // the Andrew Smith game. Critical exception: a confirmed DT
    // that lands before the observer still gets its cannon.
    assert(PvPIdeas.skipDefensiveForge(dtConfirmed = false, observerInTime = false, roboticsStarted = true, dtPrecedesObserver = false))
    assert(PvPIdeas.skipDefensiveForge(dtConfirmed = true, observerInTime = false, roboticsStarted = true, dtPrecedesObserver = false))
    assert( ! PvPIdeas.skipDefensiveForge(dtConfirmed = true, observerInTime = false, roboticsStarted = true, dtPrecedesObserver = true))
    assert( ! PvPIdeas.skipDefensiveForge(dtConfirmed = false, observerInTime = false, roboticsStarted = false, dtPrecedesObserver = false))
  }

  test("the observer only counts as in time once it is on station, travel included") {
    // Review fix: build completion alone let a distant/proxy robo
    // skip the defensive forge while the DT arrived before the eye
    // reached the base - travel frames join the build projection.
    assert(PvPIdeas.dtPrecedesObserver(
      framesUntilArrival = 100, framesUntilObserverBuilt = 50, observerTravelFrames = 60,
      dtConfirmed = true))
    assert( ! PvPIdeas.dtPrecedesObserver(
      framesUntilArrival = 200, framesUntilObserverBuilt = 50, observerTravelFrames = 60,
      dtConfirmed = true))
    assert( ! PvPIdeas.dtPrecedesObserver(
      framesUntilArrival = 110, framesUntilObserverBuilt = 50, observerTravelFrames = 60,
      dtConfirmed = true))
    assert( ! PvPIdeas.dtPrecedesObserver(
      framesUntilArrival = 100, framesUntilObserverBuilt = 50, observerTravelFrames = 60,
      dtConfirmed = false))
  }

  test("the scheduled chain, not the ASAP projection, decides the forge skip") {
    // Review fix: framesUntilUnit is an ASAP projection, but the actual
    // robo/observatory requests are just-in-time. The seam passes
    // max(ASAP, scheduledRemaining); with the scheduled chain landing
    // after the blade the forge must NOT be skipped even though the
    // ASAP build would make it.
    val asap = 100
    val scheduled = 950
    assert(PvPIdeas.dtPrecedesObserver(
      framesUntilArrival = 1000, framesUntilObserverBuilt = math.max(asap, scheduled),
      observerTravelFrames = 60, dtConfirmed = true))
    assert(!PvPIdeas.dtPrecedesObserver(
      framesUntilArrival = 1000, framesUntilObserverBuilt = asap,
      observerTravelFrames = 60, dtConfirmed = true))
  }

  test("a shown Dark Templar starts Robotics now, whatever the schedule says") {
    assert(PvPIdeas.roboStartFrame(dtShownNow = true, scheduled = 20396, frame = 9000) == 9000)
    assert(PvPIdeas.roboStartFrame(dtShownNow = false, scheduled = 20396, frame = 9000) == 20396)
  }
}
