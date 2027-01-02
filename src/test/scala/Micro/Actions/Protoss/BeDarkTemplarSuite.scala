package Micro.Actions.Protoss

import org.scalatest.funsuite.AnyFunSuite

class BeDarkTemplarSuite extends AnyFunSuite {

  test("engagement opens at the 7.5-tile static floor") {
    // Owner order: cannon/sunken range is 7/6 tiles, so past 7.5 edge
    // tiles a Dark Templar takes clear shots generic Combat would
    // talk it out of; inside the floor it keeps its hands off.
    assert(BeDarkTemplar.cannonSafeTiles == 7.5)
    assert(BeDarkTemplar.mayEngagePastStatic(7.5))
    assert(BeDarkTemplar.mayEngagePastStatic(12.0))
    assert(BeDarkTemplar.mayEngagePastStatic(Double.PositiveInfinity))
    assert( ! BeDarkTemplar.mayEngagePastStatic(7.49))
    assert( ! BeDarkTemplar.mayEngagePastStatic(3.0))
    assert( ! BeDarkTemplar.mayEngagePastStatic(0.0))
  }

  test("shelling never picks a Forge; unfinished shells are not shelling picks (owner order 2026-12-27)") {
    assert(BeDarkTemplar.shellableBuilding(complete = true, isForge = false))
    assert( ! BeDarkTemplar.shellableBuilding(complete = true, isForge = true))
    assert( ! BeDarkTemplar.shellableBuilding(complete = false, isForge = false))
    assert( ! BeDarkTemplar.shellableBuilding(complete = false, isForge = true))
  }

  test("shelling claims the nearest sensible building within reach instead of marching to another base (owner order 2026-12-28)") {
    // DT 196 trace: after mineral kills at the enemy main the
    // blade walked back toward the enemy natural for its nearest
    // building while attackable buildings stood at its feet -
    // terminus arrival gated the pick and the pick was unbounded.
    assert(BeDarkTemplar.shellingClaimTiles == 12.0)
    assert(BeDarkTemplar.shellingClaimApplies(arrivedAtTerminus = true, nearestShellableTiles = 60.0))
    assert(BeDarkTemplar.shellingClaimApplies(arrivedAtTerminus = false, nearestShellableTiles = 12.0))
    assert(BeDarkTemplar.shellingClaimApplies(arrivedAtTerminus = false, nearestShellableTiles = 0.0))
    assert( ! BeDarkTemplar.shellingClaimApplies(arrivedAtTerminus = false, nearestShellableTiles = 12.1))
    assert( ! BeDarkTemplar.shellingClaimApplies(arrivedAtTerminus = false, nearestShellableTiles = Double.PositiveInfinity))
  }

  test("early DT ladder: Photon Cannon -> Forge -> Observatory -> Robotics, only before nine minutes (owner order 2026-12-28)") {
    assert(BeDarkTemplar.earlyShellingFrameLimit == 9 * 60 * 24)
    assert(BeDarkTemplar.earlyGame(frame = 0))
    assert(BeDarkTemplar.earlyGame(frame = BeDarkTemplar.earlyShellingFrameLimit - 1))
    assert( ! BeDarkTemplar.earlyGame(frame = BeDarkTemplar.earlyShellingFrameLimit))
    // tier order, first match wins
    assert(BeDarkTemplar.earlyShellingTier(isPhotonCannon = true, isForge = true, isObservatory = true, isRoboticsFacility = true) == 0)
    assert(BeDarkTemplar.earlyShellingTier(isPhotonCannon = false, isForge = true, isObservatory = true, isRoboticsFacility = true) == 1)
    assert(BeDarkTemplar.earlyShellingTier(isPhotonCannon = false, isForge = false, isObservatory = true, isRoboticsFacility = true) == 2)
    assert(BeDarkTemplar.earlyShellingTier(isPhotonCannon = false, isForge = false, isObservatory = false, isRoboticsFacility = true) == 3)
    assert(BeDarkTemplar.earlyShellingTier(isPhotonCannon = false, isForge = false, isObservatory = false, isRoboticsFacility = false) == -1)
    // eligibility: early DT buildings only on the ladder; workers,
    // late game, and non-DTs always pass
    def eligible(isDarkTemplar: Boolean = true, frame: Int = 1000, isBuilding: Boolean = true, tier: Int = -1): Boolean =
      BeDarkTemplar.dtTargetEligibleEarly(isDarkTemplar, frame, isBuilding, tier)
    assert(eligible(tier = 0))
    assert(eligible(tier = 3))
    assert( ! eligible(tier = -1))
    assert(eligible(isBuilding = false, tier = -1))
    assert(eligible(frame = BeDarkTemplar.earlyShellingFrameLimit, tier = -1))
    assert(eligible(isDarkTemplar = false, tier = -1))
  }

  test("melee reach is center-based: a worker across a mineral tile is not swingable") {
    // Review fix 2026-12-26 (BetaStar trace): the blade swung at a
    // worker separated by a mineral tile for ~1400 frames - edge
    // math said in-range, BW center-distance reach said whiff.
    // DT range 15px + radii (26+20)/2 = 38px center threshold.
    assert(BeDarkTemplar.meleeReachable(centerDistPx = 38.0, rangePx = 15.0, ownDimMax = 26, targetDimMax = 20))
    assert(BeDarkTemplar.meleeReachable(centerDistPx = 20.0, rangePx = 15.0, ownDimMax = 26, targetDimMax = 20))
    assert( ! BeDarkTemplar.meleeReachable(centerDistPx = 39.0, rangePx = 15.0, ownDimMax = 26, targetDimMax = 20))
    assert( ! BeDarkTemplar.meleeReachable(centerDistPx = 74.0, rangePx = 15.0, ownDimMax = 26, targetDimMax = 20))
  }

  test("worker swing priority opens at five frames of cooldown") {
    // Owner order: a worker in range outranks every other pick once
    // the swing is nearly ready.
    assert(BeDarkTemplar.workerSwingCooldown == 5)
    assert(BeDarkTemplar.workerSwingReady(cooldownLeft = 0))
    assert(BeDarkTemplar.workerSwingReady(cooldownLeft = 5))
    assert( ! BeDarkTemplar.workerSwingReady(cooldownLeft = 6))
    assert( ! BeDarkTemplar.workerSwingReady(cooldownLeft = 24))
  }

  test("target pick prefers an untargeted worker over a mate's weaker one") {
    // (health, mateTargeted): the untargeted 60hp worker beats the
    // mate-claimed 40hp one; with every candidate claimed, weakest wins.
    val candidates = Seq((60, false), (40, true))
    assert(BeDarkTemplar.pickByHealthSkippingMateTargets(candidates, (c: (Int, Boolean)) => c._2, (c: (Int, Boolean)) => c._1).contains((60, false)))
    val allClaimed = Seq((60, true), (40, true))
    assert(BeDarkTemplar.pickByHealthSkippingMateTargets(allClaimed, (c: (Int, Boolean)) => c._2, (c: (Int, Boolean)) => c._1).contains((40, true)))
    assert(BeDarkTemplar.pickByHealthSkippingMateTargets(Seq.empty[(Int, Boolean)], (c: (Int, Boolean)) => c._2, (c: (Int, Boolean)) => c._1).isEmpty)
  }

  test("detector buildings outrank every shell target: Missile Turret first, then Comsat (owner order 2026-12-30)") {
    // Iron Bot trace GAME_FBCCB8F1 unit 215: DT shelled the base
    // (Engage<->Approach, no Attack priority change) while a
    // Missile Turret warped in beside it, completed, revealed
    // the blade and it died at f10687. Detector buildings are
    // 100% priority: turret rank 0, Comsat rank 1, everything
    // else rank 2; within a rank, nearest edge wins.
    assert(BeDarkTemplar.detectorBuildingRank(isMissileTurret = true, isComsat = false) == 0)
    assert(BeDarkTemplar.detectorBuildingRank(isMissileTurret = false, isComsat = true) == 1)
    assert(BeDarkTemplar.detectorBuildingRank(isMissileTurret = false, isComsat = false) == 2)
    // (id, rank, edgePx): the far turret beats the near Comsat
    assert(BeDarkTemplar.bestDetectorBuilding(Seq((11, 2, 50.0), (22, 0, 400.0), (33, 1, 10.0))).contains(22))
    assert(BeDarkTemplar.bestDetectorBuilding(Seq((33, 1, 10.0), (11, 2, 50.0))).contains(33))
    // within rank: nearest wins
    assert(BeDarkTemplar.bestDetectorBuilding(Seq((11, 0, 300.0), (22, 0, 100.0))).contains(22))
    assert(BeDarkTemplar.bestDetectorBuilding(Seq.empty).isEmpty)
  }

  test("within four tenths of a tile of the terminus counts as arrived") {
    // Owner order 2026-12-23 (MegaBot trace): blades that reached
    // the raid terminus stood there chaining Approach/Chase for
    // thousands of frames instead of shelling the base - inside
    // 0.4 tiles the terminus counts as occupied and the structure
    // leg takes over.
    assert(BeDarkTemplar.terminusArriveTiles == 0.4)
    assert(BeDarkTemplar.arrivedAtTerminus(distTiles = 0.4))
    assert(BeDarkTemplar.arrivedAtTerminus(distTiles = 0.0))
    assert( ! BeDarkTemplar.arrivedAtTerminus(distTiles = 0.41))
    assert( ! BeDarkTemplar.arrivedAtTerminus(distTiles = 3.0))
  }

  test("in PvT a focus unit inside four tiles outranks ordinary buildings (owner order 2027-01-01)") {
    def focus(enemyTerran: Boolean = true, nearestFocusTiles: Double = 4.0): Boolean =
      BeDarkTemplar.pvtFocusApplies(enemyTerran, nearestFocusTiles)
    assert(BeDarkTemplar.pvtFocusTiles == 4.0)
    assert(focus())
    assert(focus(nearestFocusTiles = 0.0))
    assert( ! focus(nearestFocusTiles = 4.01))
    assert( ! focus(enemyTerran = false))
    assert( ! focus(nearestFocusTiles = Double.PositiveInfinity))
  }

  test("the arrival latch releases only when the blade is far from its terminus again") {
    // Review fix: the latch never released, so a DT that arrived,
    // got recalled or fled home, and was re-sent to the same base
    // (same terminus pixel) counted as arrived anywhere on the map.
    // Inside the release band the chase-outward tolerance holds;
    // past it the latch drops and the blade walks in again.
    assert(BeDarkTemplar.terminusReleaseTiles == 12.0)
    assert(BeDarkTemplar.arrivedAtTerminus(distTiles = 0.4))
    assert( ! BeDarkTemplar.terminusLatchReleases(distTiles = 12.0))
    assert( ! BeDarkTemplar.terminusLatchReleases(distTiles = 5.0))
    assert(BeDarkTemplar.terminusLatchReleases(distTiles = 12.1))
    assert(BeDarkTemplar.terminusLatchReleases(distTiles = 40.0))
  }

  test("a ready blade swings at the worker in reach before the detector snipe (owner order 2027-01-02)") {
    // Steamhammer DT trace f8912-9011: DTDetectorBuilding legs
    // owned the hull while a cooldown==0 DT stood next to enemy
    // workers - the worker swing sat below the detector snipe in
    // perform order, so a warping/walking turret claim starved
    // the swing every frame. Ready swing first: the snipe owns
    // the next frame; a worker in reach dies now.
    def swing(cooldownLeft: Int = 0): Boolean =
      BeDarkTemplar.workerSwingReady(cooldownLeft)
    assert(swing())
    assert(swing(cooldownLeft = 1))
    assert( ! swing(cooldownLeft = 22))
    assert(BeDarkTemplar.workerSwingFirstApplies(
      swingReady = true, workerInRange = true))
    assert( ! BeDarkTemplar.workerSwingFirstApplies(
      swingReady = false, workerInRange = true))
    assert( ! BeDarkTemplar.workerSwingFirstApplies(
      swingReady = true, workerInRange = false))
  }
}
