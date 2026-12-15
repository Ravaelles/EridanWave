package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class SquadStateSuite extends AnyFunSuite {

  import SquadState._

  test("no enemy near means no line to form") {
    assert(next(Chaotic, medianGapTiles = 30.0, spreadTiles = 9.0, medianContact = false, retreating = false) == Chaotic)
    assert(next(FormationPending, medianGapTiles = 30.0, spreadTiles = 9.0, medianContact = false, retreating = false) == Chaotic)
    assert(next(FormationReady, medianGapTiles = 30.0, spreadTiles = 1.0, medianContact = false, retreating = false) == Chaotic)
  }

  test("a scattered pack facing the enemy forms") {
    assert(next(Chaotic, medianGapTiles = 8.0, spreadTiles = 9.0, medianContact = false, retreating = false) == FormationPending)
    assert(next(Chaotic, medianGapTiles = 12.0, spreadTiles = 9.0, medianContact = false, retreating = false) == FormationPending)
  }

  test("an already tight pack facing the enemy stands formed") {
    assert(next(Chaotic, medianGapTiles = 8.0, spreadTiles = 1.0, medianContact = false, retreating = false) == FormationReady)
    assert(next(FormationPending, medianGapTiles = 8.0, spreadTiles = 1.5, medianContact = false, retreating = false) == FormationReady)
  }

  test("the line holds formed through small breathing, reforms past three") {
    assert(next(FormationReady, medianGapTiles = 8.0, spreadTiles = 2.5, medianContact = false, retreating = false) == FormationReady)
    assert(next(FormationReady, medianGapTiles = 8.0, spreadTiles = 3.01, medianContact = false, retreating = false) == FormationPending)
  }

  test("sight flicker at the edge never flaps the line") {
    assert(next(FormationPending, medianGapTiles = 13.4, spreadTiles = 9.0, medianContact = false, retreating = false) == FormationPending)
    assert(next(FormationPending, medianGapTiles = 13.51, spreadTiles = 9.0, medianContact = false, retreating = false) == Chaotic)
  }

  test("contact is the handover: anyone bitten fights, the pack joins") {
    assert(next(FormationPending, medianGapTiles = 1.0, spreadTiles = 9.0, medianContact = true, retreating = false) == Fighting)
    assert(next(Chaotic, medianGapTiles = 1.0, spreadTiles = 9.0, medianContact = true, retreating = false) == Fighting)
    assert(next(FormationPending, medianGapTiles = 8.0, spreadTiles = 9.0, medianContact = true, retreating = false) == Fighting)
    assert(next(FormationReady, medianGapTiles = 2.0, spreadTiles = 1.0, medianContact = false, retreating = false) == Fighting)
  }

  test("any fighting member ends the drill: Pending yields to Fighting") {
    assert(next(FormationPending, medianGapTiles = 8.0, spreadTiles = 9.0, medianContact = false, retreating = false, anyFighting = true) == Fighting)
    assert(next(FormationPending, medianGapTiles = 8.0, spreadTiles = 9.0, medianContact = false, retreating = false, anyFighting = false) == FormationPending)
    assert(next(FormationReady, medianGapTiles = 8.0, spreadTiles = 1.0, medianContact = false, retreating = false, anyFighting = true) == FormationReady)
  }

  test("a commanding pack skips the drill and engages") {
    // Owner order (BetaStar grind): at +50% the pack fights instead of
    // dressing - no formation poses while the window is open. Far packs
    // still march, retreats still dissolve.
    assert(engageAdvantage == 1.5)
    assert(next(Chaotic, medianGapTiles = 8.0, spreadTiles = 9.0, medianContact = false, retreating = false, advantaged = true) == Fighting)
    assert(next(FormationPending, medianGapTiles = 8.0, spreadTiles = 9.0, medianContact = false, retreating = false, advantaged = true) == Fighting)
    assert(next(Chaotic, medianGapTiles = 30.0, spreadTiles = 9.0, medianContact = false, retreating = false, advantaged = true) == Chaotic)
    assert(next(Chaotic, medianGapTiles = 8.0, spreadTiles = 9.0, medianContact = false, retreating = true, advantaged = true) == Withdrawing)
    assert(next(Chaotic, medianGapTiles = 8.0, spreadTiles = 9.0, medianContact = false, retreating = false, advantaged = false) == FormationPending)
  }

  test("a fighting squad never re-pends on scatter: the lull re-forms, the grind does not") {
    // Owner order: without this a trading pack wider than three tiles
    // flaps Pending/Fighting every frame (dress through its own grind).
    // Fighting plus a live trade holds even scattered; the lull below
    // still reads the line again, and a formed line still waits out
    // its own contact.
    assert(next(Fighting, medianGapTiles = 8.0, spreadTiles = 9.0, medianContact = false, retreating = false, anyFighting = true) == Fighting)
    assert(next(Fighting, medianGapTiles = 8.0, spreadTiles = 9.0, medianContact = true, retreating = false, anyFighting = true) == Fighting)
    assert(next(Fighting, medianGapTiles = 8.0, spreadTiles = 1.0, medianContact = false, retreating = false, anyFighting = true) == Fighting)
  }

  test("the lull re-forms: Fighting without contact reads the line again") {
    assert(next(Fighting, medianGapTiles = 8.0, spreadTiles = 9.0, medianContact = false, retreating = false) == FormationPending)
    assert(next(Fighting, medianGapTiles = 8.0, spreadTiles = 1.0, medianContact = false, retreating = false) == FormationReady)
    assert(next(Fighting, medianGapTiles = 8.0, spreadTiles = 9.0, medianContact = false, retreating = true) == Withdrawing)
  }

  test("retreat moves to Withdrawing, whose end dissolves to chaos") {
    assert(next(FormationPending, medianGapTiles = 8.0, spreadTiles = 9.0, medianContact = false, retreating = true) == Withdrawing)
    assert(next(FormationReady, medianGapTiles = 8.0, spreadTiles = 1.0, medianContact = false, retreating = true) == Withdrawing)
    assert(next(Fighting, medianGapTiles = 8.0, spreadTiles = 1.0, medianContact = false, retreating = true) == Withdrawing)
    assert(next(Withdrawing, medianGapTiles = 8.0, spreadTiles = 9.0, medianContact = false, retreating = false) == Chaotic)
    assert(next(Withdrawing, medianGapTiles = 8.0, spreadTiles = 9.0, medianContact = true, retreating = false) == Fighting)
  }

  test("the rear holds, the middle falls back to it, the lost wait") {
    assert(backStepTiles(myGapTiles = 10.0, rearGapTiles = 10.0) == 0.0)
    assert(backStepTiles(myGapTiles = 9.0, rearGapTiles = 10.0) == 0.0)
    assert(backStepTiles(myGapTiles = 8.0, rearGapTiles = 10.0) == 0.5)
    assert(backStepTiles(myGapTiles = 4.0, rearGapTiles = 10.0) == 4.5)
    assert(backStepTiles(myGapTiles = 0.5, rearGapTiles = 10.0) == 0.0)
  }

  test("the forced drill holds FormationPending for sixty frames, a hundred while safe") {
    assert(requiredFormFrames(minGapTiles = 3.0) == 60)
    assert(requiredFormFrames(minGapTiles = 4.0) == 60)
    assert(requiredFormFrames(minGapTiles = 4.01) == 100)
    assert(requiredFormFrames(minGapTiles = 30.0) == 100)
    assert(enforceMinForm(FormationPending, FormationReady, framesInForming = 0, requiredFrames = 60) == FormationPending)
    assert(enforceMinForm(FormationPending, FormationReady, framesInForming = 59, requiredFrames = 60) == FormationPending)
    assert(enforceMinForm(FormationPending, FormationReady, framesInForming = 60, requiredFrames = 60) == FormationReady)
    assert(enforceMinForm(FormationPending, FormationReady, framesInForming = 99, requiredFrames = 100) == FormationPending)
    assert(enforceMinForm(FormationPending, FormationReady, framesInForming = 100, requiredFrames = 100) == FormationReady)
    assert(enforceMinForm(FormationPending, FormationPending, framesInForming = 0, requiredFrames = 60) == FormationPending)
    assert(enforceMinForm(Chaotic, FormationReady, framesInForming = 0, requiredFrames = 60) == FormationReady)
    assert(enforceMinForm(FormationPending, FormationPending, framesInForming = 60, requiredFrames = 60) == FormationReady)
    assert(enforceMinForm(FormationPending, FormationPending, framesInForming = 200, requiredFrames = 100) == FormationReady)
  }

  test("the commander owns the fight vote: no fighting while drilling pre-contact") {
    assert( ! mayFightState(FormationPending, contactAny = false, minGapTiles = 8.0))
    assert(mayFightState(FormationPending, contactAny = true, minGapTiles = 8.0))
    assert(mayFightState(FormationPending, contactAny = false, minGapTiles = 2.0))
    assert(mayFightState(FormationPending, contactAny = false, minGapTiles = 1.0))
    assert(mayFightState(FormationPending, contactAny = true, minGapTiles = 1.0))
    assert(mayFightState(Fighting, contactAny = true, minGapTiles = 8.0))
    assert(mayFightState(Fighting, contactAny = false, minGapTiles = 8.0))
    assert(mayFightState(FormationReady, contactAny = false, minGapTiles = 8.0))
    assert(mayFightState(Chaotic, contactAny = false, minGapTiles = 8.0))
    assert( ! mayFightState(Withdrawing, contactAny = false, minGapTiles = 8.0))
    assert( ! mayFightState(Withdrawing, contactAny = true, minGapTiles = 8.0))
  }

  test("an outlier rejoins instead of dueling alone: ahead, bitten, heart clean") {
    assert( ! SquadState.outlierYields(holdDress = false, ownContact = true, medianContact = false))
    assert( ! SquadState.outlierYields(holdDress = true, ownContact = false, medianContact = false))
    assert( ! SquadState.outlierYields(holdDress = true, ownContact = true, medianContact = true))
    assert(SquadState.outlierYields(holdDress = true, ownContact = true, medianContact = false))
  }

  test("guns never enter contact before blades: screen holds the approach") {
    assert( ! SquadState.screenHolds(bladesExist = false, ownContact = false, bladeContact = false))
    assert( ! SquadState.screenHolds(bladesExist = true, ownContact = true, bladeContact = false))
    assert( ! SquadState.screenHolds(bladesExist = true, ownContact = false, bladeContact = true))
    assert(SquadState.screenHolds(bladesExist = true, ownContact = false, bladeContact = false))
  }

  test("each state owns its behavior list, nothing more") {
    assert(Chaotic.allowed == Set(
      "ClusterRejoin", "Walk", "CoolingSlide",
      "TopPriority", "Aim", "ForceRally"))
    assert(FormationPending.allowed == Set(
      "Formation", "ForceAttack", "Kite",
      "ClusterRejoin", "Walk", "CoolingSlide",
      "TopPriority", "Aim", "ForceRally"))
    assert(FormationReady.allowed == Set(
      "Formation", "ForceAttack",
      "ClusterRejoin", "Walk", "CoolingSlide",
      "ContainFire",
      "TopPriority", "Aim", "ForceRally"))
    assert(Fighting.allowed == Set(
      "Volley", "Kite", "Close", "ForceAttack", "ContainFire", "CoolingSlide",
      "DragoonStand",
      "ClusterRejoin", "Walk",
      "TopPriority", "Aim", "ForceRally",
      "Retreat"))
    assert(Withdrawing.allowed == Set(
      "Retreat",
      "TopPriority", "Aim", "ForceRally",
      "ClusterRejoin", "Walk", "CoolingSlide"))
  }

  test("the drill reads the heart, never a latched outlier") {
    val heart = Seq(9.5, 9.75, 10.0, 10.25, 10.5, 10.5).map(_ -> false)
    assert(heartSpread(heart) == 1.0)
    val chase = heart :+ (4.2 -> true)
    assert(heartSpread(chase) == 1.0)
    val noOutlier = heart :+ (4.2 -> false)
    assert(noOutlier.map(_._1).max - noOutlier.map(_._1).min == heartSpread(noOutlier))
    assert(heartSpread(Seq((9.5 -> false), (4.2 -> true))) == 5.3)
    assert(heartSpread(Seq((9.5 -> true), (4.2 -> true))) == 5.3)
    assert(heartSpread(Seq.empty[(Double, Boolean)]) == 0.0)
    assert(heartSpread(Seq(9.5 -> false)) == 0.0)
  }

  test("the opening drill holds the line through the first three seconds (4+3Zeal)") {
    // Owner order: no duels out of the gate - the forming line owns
    // every frame until it stands shoulder-to-shoulder, so nobody
    // trickles out ahead of the pack. UMS duels only; ladder keeps
    // its scouting opening. Pressure releases it early: a foe that
    // can already hit us ends the drill, the line fights instead of
    // posing through the first volley.
    assert(SquadState.forcedFormOpeningFrames == 72)
    assert(SquadState.forcedForming(umsMode = true, frame = 0, pressured = false))
    assert(SquadState.forcedForming(umsMode = true, frame = 71, pressured = false))
    assert( ! SquadState.forcedForming(umsMode = true, frame = 72, pressured = false))
    assert( ! SquadState.forcedForming(umsMode = false, frame = 0, pressured = false))
    assert( ! SquadState.forcedForming(umsMode = true, frame = 0, pressured = true))
  }

  test("a pack that fired or bled inside the window fights, range flags or not") {
    // Owner order: a kiting front reads clean between volleys on the
    // instantaneous range flags - recent fire and damage own those
    // frames, so the rear joins instead of pending. Same window the
    // dress wait reads, one vintage.
    assert(SquadState.packFighting(engagedUpon = true, engagingOn = false, framesSinceDamage = 9999, framesSinceFired = 9999))
    assert(SquadState.packFighting(engagedUpon = false, engagingOn = true, framesSinceDamage = 9999, framesSinceFired = 9999))
    assert(SquadState.packFighting(engagedUpon = false, engagingOn = false, framesSinceDamage = 10, framesSinceFired = 9999))
    assert(SquadState.packFighting(engagedUpon = false, engagingOn = false, framesSinceDamage = 9999, framesSinceFired = 29))
    assert( ! SquadState.packFighting(engagedUpon = false, engagingOn = false, framesSinceDamage = 9999, framesSinceFired = 9999))
    assert( ! SquadState.packFighting(engagedUpon = false, engagingOn = false, framesSinceDamage = 31, framesSinceFired = 31))
  }

  test("a bleeding worker drafts the line: wounds mean a real fight, potshots do not") {
    // Owner order (Steamhammer worker defense): zealots must support
    // fighting workers instead of posing - a worker taking damage is
    // a fight, a worker merely potshotting is Saturday. Same thirty
    // frames as the dress wait, one vintage.
    assert(SquadState.workerHelpTiles == 12.0)
    assert(SquadState.workersNeedHelp(workerDamagedRecently = true, workerDistTiles = 11.9))
    assert( ! SquadState.workersNeedHelp(workerDamagedRecently = false, workerDistTiles = 0.0))
    assert( ! SquadState.workersNeedHelp(workerDamagedRecently = true, workerDistTiles = 12.1))
  }
}