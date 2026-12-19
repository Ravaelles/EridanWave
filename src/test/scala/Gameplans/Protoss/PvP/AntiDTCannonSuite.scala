package Gameplans.Protoss.PvP

import Mathematics.Points.{Pixel, Tile}
import org.scalatest.funsuite.AnyFunSuite

class AntiDTCannonSuite extends AnyFunSuite {

  test("the choke cannons anchor seven tiles off the choke toward the main") {
    // Owner order 2026-12-17: seven tiles inside, so the cannon's
    // own range reaches the choke center exactly - deeper mineral
    // cover, harder to snipe from the mouth, was two.
    assert(AntiDTCannon.chokeCannonTiles == 7.0)
    val choke = Pixel(3200, 3200)
    val main  = Pixel(3200, 3200 + 32 * 40)
    val tile  = AntiDTCannon.frontAnchor(choke, main, AntiDTCannon.chokeCannonTiles).tile
    assert(tile.tileDistanceChebyshev(Tile(100, 100)) == 7)
  }

  test("the hall cannon sits at the front, two and a half tiles toward the choke") {
    assert(AntiDTCannon.hallFrontTiles == 2.5)
    val front = AntiDTCannon.frontAnchor(Pixel(3200, 3200), Pixel(3200, 4480), AntiDTCannon.hallFrontTiles)
    assert(front.x == 3200)
    assert(front.y == 3200 + (2.5 * 32).toInt)
    assert(Tile(100, 102).tileDistanceChebyshev(Tile(100, 100)) >= 1)
  }

  test("urgent Forge fires on suspicion with no Forge, never twice") {
    assert(AntiDTCannon.urgentForgeNow(dtLikely = true, haveForge = false))
    assert( ! AntiDTCannon.urgentForgeNow(dtLikely = true, haveForge = true))
    assert( ! AntiDTCannon.urgentForgeNow(dtLikely = false, haveForge = false))
  }

  test("our Citadel waits for the Forge, and for our own DT plan") {
    assert(AntiDTCannon.urgentCitadelNow(dtLikely = true, onDTPlan = true, haveForge = true, haveCitadel = false))
    assert( ! AntiDTCannon.urgentCitadelNow(dtLikely = true, onDTPlan = true, haveForge = false, haveCitadel = false))
    assert( ! AntiDTCannon.urgentCitadelNow(dtLikely = true, onDTPlan = false, haveForge = true, haveCitadel = false))
    assert( ! AntiDTCannon.urgentCitadelNow(dtLikely = true, onDTPlan = true, haveForge = true, haveCitadel = true))
    assert( ! AntiDTCannon.urgentCitadelNow(dtLikely = false, onDTPlan = true, haveForge = true, haveCitadel = false))
  }

  test("our Archives waits for the Citadel behind the Forge") {
    assert(AntiDTCannon.urgentArchivesNow(dtLikely = true, onDTPlan = true, haveForge = true, haveCitadel = true, haveArchives = false))
    assert( ! AntiDTCannon.urgentArchivesNow(dtLikely = true, onDTPlan = true, haveForge = true, haveCitadel = false, haveArchives = false))
    assert( ! AntiDTCannon.urgentArchivesNow(dtLikely = true, onDTPlan = true, haveForge = false, haveCitadel = true, haveArchives = false))
    assert( ! AntiDTCannon.urgentArchivesNow(dtLikely = false, onDTPlan = true, haveForge = true, haveCitadel = true, haveArchives = false))
  }

  test("history suspects DT vs Protoss only") {
    assert(AntiDTCannon.suspectByHistory(recentDT = true, vsProtoss = true))
    assert( ! AntiDTCannon.suspectByHistory(recentDT = true, vsProtoss = false))
    assert( ! AntiDTCannon.suspectByHistory(recentDT = false, vsProtoss = true))
  }

  test("clock plus backbone suspects DT past four minutes at 160") {
    assert(AntiDTCannon.suspectMinutes == 4.0)
    assert(AntiDTCannon.suspectArmyUnits == 160.0)
    assert(AntiDTCannon.suspectByClockAndArmy(minutes = 4.0, armyUnits = 160.0, vsProtoss = true))
    assert(AntiDTCannon.suspectByClockAndArmy(minutes = 10.0, armyUnits = 500.0, vsProtoss = true))
    assert( ! AntiDTCannon.suspectByClockAndArmy(minutes = 3.9, armyUnits = 500.0, vsProtoss = true))
    assert( ! AntiDTCannon.suspectByClockAndArmy(minutes = 10.0, armyUnits = 159.9, vsProtoss = true))
    assert( ! AntiDTCannon.suspectByClockAndArmy(minutes = 10.0, armyUnits = 500.0, vsProtoss = false))
  }

  test("an absent army past 270 seconds suspects DT only against repeat offenders") {
    // Owner order: past 270s with at most two enemy combat units
    // visible the enemy is teching, not matching army - in PvP
    // that tech is Dark Templar. Gated on this opponent's DT
    // history: a clean record never orders the Forge on absence
    // alone, and an unscouted-but-building enemy is exactly the
    // case the history gate exists for.
    assert(AntiDTCannon.absentArmySeconds == 270.0)
    assert(AntiDTCannon.absentArmyMaxUnits == 2)
    assert(AntiDTCannon.suspectByAbsentArmy(seconds = 270.0, enemyCombatUnits = 2, recentDT = true, vsProtoss = true))
    assert(AntiDTCannon.suspectByAbsentArmy(seconds = 600.0, enemyCombatUnits = 0, recentDT = true, vsProtoss = true))
    assert( ! AntiDTCannon.suspectByAbsentArmy(seconds = 269.9, enemyCombatUnits = 0, recentDT = true, vsProtoss = true))
    assert( ! AntiDTCannon.suspectByAbsentArmy(seconds = 600.0, enemyCombatUnits = 3, recentDT = true, vsProtoss = true))
    assert( ! AntiDTCannon.suspectByAbsentArmy(seconds = 600.0, enemyCombatUnits = 0, recentDT = false, vsProtoss = true))
    assert( ! AntiDTCannon.suspectByAbsentArmy(seconds = 600.0, enemyCombatUnits = 0, recentDT = true, vsProtoss = false))
  }

  test("emergency cannon fires on a seen blade or hard build signs with no cannon, never on suspicion") {
    assert(AntiDTCannon.emergencyCannonNow(enemyDTShown = true, haveAnyCannon = false))
    assert(AntiDTCannon.emergencyCannonNow(enemyDTShown = false, haveAnyCannon = false, dtBuildSigns = true))
    assert(AntiDTCannon.emergencyCannonNow(enemyDTShown = false, haveAnyCannon = false, dtContactSigns = true))
    assert( ! AntiDTCannon.emergencyCannonNow(enemyDTShown = true, haveAnyCannon = true))
    assert( ! AntiDTCannon.emergencyCannonNow(enemyDTShown = false, haveAnyCannon = true, dtBuildSigns = true))
    assert( ! AntiDTCannon.emergencyCannonNow(enemyDTShown = false, haveAnyCannon = true, dtContactSigns = true))
    assert( ! AntiDTCannon.emergencyCannonNow(enemyDTShown = false, haveAnyCannon = false))
  }

  test("suspicion alone orders the choke cannon; Robo money waits for confirmation") {
    // Owner order (vs BetaStar verification series): suspected DT
    // with no complete main cannon builds the emergency set
    // ahead of any observer chain; Robotics/Observatory spend
    // waits for a confirmed blade or a seen Archives.
    assert(AntiDTCannon.suspicionCannonNow(dtLikely = true, haveMainCannon = false))
    assert( ! AntiDTCannon.suspicionCannonNow(dtLikely = true, haveMainCannon = true))
    assert( ! AntiDTCannon.suspicionCannonNow(dtLikely = false, haveMainCannon = false))
    assert(AntiDTCannon.roboOkForDt(confirmedDarkTemplar = true, templarArchivesShown = false))
    assert(AntiDTCannon.roboOkForDt(confirmedDarkTemplar = false, templarArchivesShown = true))
    assert( ! AntiDTCannon.roboOkForDt(confirmedDarkTemplar = false, templarArchivesShown = false))
  }

  test("cannons queue the moment the Forge is queued or standing, never on a paced estimate") {
    // Owner order (2026-12-10 vs MegaBot): a far expectedArrival held a
    // funded cannon out for twenty-five seconds - suspicion with a Forge
    // commitment starts power and cannons now. Mere suspicion with no
    // Forge order keeps the old pacing.
    assert(AntiDTCannon.orderCannonsNow(doForgeCannon = true, haveForge = false, dtLikely = true))
    assert(AntiDTCannon.orderCannonsNow(doForgeCannon = true, haveForge = true, dtLikely = false))
    assert(AntiDTCannon.orderCannonsNow(doForgeCannon = true, haveForge = true, dtLikely = true))
    assert( ! AntiDTCannon.orderCannonsNow(doForgeCannon = true, haveForge = false, dtLikely = false))
    assert( ! AntiDTCannon.orderCannonsNow(doForgeCannon = false, haveForge = true, dtLikely = true))
    assert( ! AntiDTCannon.orderCannonsNow(doForgeCannon = false, haveForge = false, dtLikely = false))
  }

  test("the emergency refund never touches the eyes") {
    // Owner order (2026-12-14, BetaStar 2026-11-25 game): the Observatory
    // and morphing Observers are the fallback when the ordered cannon
    // never breaks ground - the funders below still pay for the Forge
    // and the first cannon, the eyes never do.
    val set = AntiDTCannon.emergencyCancelSet
    assert( ! set.contains(ProxyBwapi.Races.Protoss.Observer))
    assert( ! set.contains(ProxyBwapi.Races.Protoss.Observatory))
    assert(set.contains(ProxyBwapi.Races.Protoss.Probe))
    assert(set.contains(ProxyBwapi.Races.Protoss.Gateway))
    assert( ! set.contains(ProxyBwapi.Races.Protoss.DarkTemplar))
    assert( ! set.contains(ProxyBwapi.Races.Protoss.CitadelOfAdun))
    assert( ! set.contains(ProxyBwapi.Races.Protoss.TemplarArchives))
  }

  test("funding cancels fire only on a physically seen DT with no cannon anywhere") {
    // Owner order (BetaStar f4674 churn): cancel NOTHING unless
    // all three hold - a Dark Templar physically seen (shown or
    // visible, never mere suspicion, fingerprints or build
    // signs), no Photon Cannon of ours at all, and no Photon
    // Cannon in production (queued or morphing). The f4674
    // trainees, upgrades and Citadel line died to funding
    // cancels evaluated after the cannon was already queued.
    assert(AntiDTCannon.fundingCancelAllowed(
      dtPhysicallySeen = true, haveAnyCannon = false, cannonInProduction = false))
    assert( ! AntiDTCannon.fundingCancelAllowed(
      dtPhysicallySeen = false, haveAnyCannon = false, cannonInProduction = false))
    assert( ! AntiDTCannon.fundingCancelAllowed(
      dtPhysicallySeen = true, haveAnyCannon = true, cannonInProduction = false))
    assert( ! AntiDTCannon.fundingCancelAllowed(
      dtPhysicallySeen = true, haveAnyCannon = false, cannonInProduction = true))
    assert( ! AntiDTCannon.fundingCancelAllowed(
      dtPhysicallySeen = false, haveAnyCannon = true, cannonInProduction = true))
    // Cannon-intent block (owner order): in a Protoss mirror with
    // a Photon Cannon pending in the producer queue, NO cancel
    // orders land at all - whatever the branch, whatever the bank.
    assert(AntiDTCannon.cannonIntentBlocksCancel(vsProtoss = true, cannonPending = true))
    assert( ! AntiDTCannon.cannonIntentBlocksCancel(vsProtoss = true, cannonPending = false))
    assert( ! AntiDTCannon.cannonIntentBlocksCancel(vsProtoss = false, cannonPending = true))
    assert( ! AntiDTCannon.cannonIntentBlocksCancel(vsProtoss = false, cannonPending = false))
  }

  test("the DT ladder is one late Forge plus one late cannon, ready by four-thirty") {
    // Owner order (BetaStar f4809): stop the aggressive early
    // cannon spam - vs Dark Templar, ONE late Forge and ONE late
    // Photon Cannon only, with the cannon standing by 4:30 game
    // time (frame 6480). The Forge order frame walks back from
    // ready-by over both build times plus travel buffer.
    assert(AntiDTCannon.dtCannonReadyByFrames == 6480)
    assert(AntiDTCannon.dtTravelBufferFrames == 240)
    assert(AntiDTCannon.forgeOrderFrame(
      readyByFrame = 6480, forgeBuildFrames = 2400, cannonBuildFrames = 2400,
      travelBufferFrames = 240) == 1440)
    assert(AntiDTCannon.forgeOrderFrame(
      readyByFrame = 6480, forgeBuildFrames = 2400, cannonBuildFrames = 1200,
      travelBufferFrames = 240) == 2640)
    assert(AntiDTCannon.forgeOrderFrame(
      readyByFrame = 100, forgeBuildFrames = 2400, cannonBuildFrames = 2400,
      travelBufferFrames = 240) == 0)
    assert(AntiDTCannon.cannonStartFrame(forgeOrderFrame = 1440, forgeBuildFrames = 2400) == 3840)
    // The ladder opens on evidence, never before its frame.
    assert( ! AntiDTCannon.ladderActive(
      hardEvidence = true, suspected = false, frame = 1439, orderFrame = 1440))
    assert(AntiDTCannon.ladderActive(
      hardEvidence = true, suspected = false, frame = 1440, orderFrame = 1440))
    assert(AntiDTCannon.ladderActive(
      hardEvidence = false, suspected = true, frame = 2000, orderFrame = 1440))
    assert( ! AntiDTCannon.ladderActive(
      hardEvidence = false, suspected = false, frame = 5000, orderFrame = 1440))
  }

  test("the choke cannon sits inside a tight disc around its seven-tile anchor") {
    // Owner order (BetaStar): cannons landed deep inside the base
    // where a blade walks past them to the mineral line - the
    // placement disc keeps the gun as close to the anchor (seven
    // tiles off the main choke toward main) as the map allows.
    assert(AntiDTCannon.chokeCannonTiles == 7.0)
    assert(AntiDTCannon.chokeCannonNearTiles == 4)
  }
}
