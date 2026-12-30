package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class PvPWallInSuite extends AnyFunSuite {

  test("three buildings on the choke means a wall, at any minute (owner order 2026-12-29)") {
    assert(PvPWallIn.detected(buildingCount = 3, frame = 0))
    assert(PvPWallIn.detected(buildingCount = 5, frame = 10000))
    assert(PvPWallIn.detected(buildingCount = 3, frame = 99999))
    assert( ! PvPWallIn.detected(buildingCount = 2, frame = 0))
  }

  test("one building left ends the mission; the clock never does") {
    assert(PvPWallIn.released(buildingCount = 1, frame = 0))
    assert(PvPWallIn.released(buildingCount = 0, frame = 0))
    assert( ! PvPWallIn.released(buildingCount = 3, frame = 99999))
    assert( ! PvPWallIn.released(buildingCount = 2, frame = 0))
  }

  test("the mission latches past the entry and releases on the kill") {
    def latch(count: Int, frame: Int): Boolean =
      PvPWallIn.missionLatched(count, frame)
    assert( ! latch(count = 2, frame = 0))
    assert(latch(count = 3, frame = 0))
    assert(latch(count = 2, frame = 0))
    assert( ! latch(count = 1, frame = 0))
  }

  test("fifteen wound steps off, thirteen steps back") {
    def latch(id: Int, wound: Int): Boolean =
      PvPWallIn.woundLatched(id, wound)
    assert( ! latch(id = 11, wound = 14))
    assert(latch(id = 11, wound = 15))
    assert(latch(id = 11, wound = 14))
    assert( ! latch(id = 11, wound = 13))
    assert( ! latch(id = 11, wound = 0))
  }

  test("a maxed line or a bank fights wounded") {
    assert(PvPWallIn.overrideNow(supplyUsed = 180, minerals = 0))
    assert(PvPWallIn.overrideNow(supplyUsed = 0, minerals = 1000))
    assert( ! PvPWallIn.overrideNow(supplyUsed = 179, minerals = 999))
  }

  test("holders hold, fighters fight, the bank overrules") {
    assert(PvPWallIn.shouldFightWall(withdrawing = false, supplyUsed = 0, minerals = 0))
    assert( ! PvPWallIn.shouldFightWall(withdrawing = true, supplyUsed = 0, minerals = 0))
    assert(PvPWallIn.shouldFightWall(withdrawing = true, supplyUsed = 180, minerals = 0))
    assert(PvPWallIn.shouldFightWall(withdrawing = true, supplyUsed = 0, minerals = 1000))
  }

  test("holders stand only with shields up") {
    assert(PvPWallIn.shieldsHold(shieldPoints = 80))
    assert(PvPWallIn.shieldsHold(shieldPoints = 20))
    assert( ! PvPWallIn.shieldsHold(shieldPoints = 19))
  }

  test("the wall fight is priced in dragoons, never combat evaluation") {
    // Owner order: cannons poison every skim near them, so the
    // mission counts hulls - ours strictly more dragoons than
    // theirs walks in, parity stands down.
    assert(PvPWallIn.dragoonAdvantage(oursDragoons = 5, foeDragoons = 4))
    assert( ! PvPWallIn.dragoonAdvantage(oursDragoons = 4, foeDragoons = 4))
    assert( ! PvPWallIn.dragoonAdvantage(oursDragoons = 0, foeDragoons = 0))
    assert( ! PvPWallIn.dragoonAdvantage(oursDragoons = 3, foeDragoons = 9))
  }

  test("zealots hold fifteen tiles off cannons, foes at three force the step") {
    // Owner order: blades hold at fifteen tiles - the cannon
    // trigger ring - never chew into cannon range, and never
    // cross inside eight (past the guns' reach): crossing the
    // floor latches a flee back out to fifteen. Approaching
    // inside fifteen at all needs shields at thirty plus an
    // enemy melee unit hard on one of our dragoons.
    assert(PvPWallIn.zealotHoldTiles == 15.0)
    assert(PvPWallIn.zealotHoldTiles == PvPWallIn.cannonTriggerTiles)
    assert(PvPWallIn.zealotInsideHold(distTiles = 14.9))
    assert( ! PvPWallIn.zealotInsideHold(distTiles = 15.0))
    assert(PvPWallIn.zealotFloorTiles == 8.0)
    assert(PvPWallIn.zealotInsideFloor(distTiles = 7.9))
    assert( ! PvPWallIn.zealotInsideFloor(distTiles = 8.0))
    assert(PvPWallIn.zealotApproachShields == 30)
    assert(PvPWallIn.zealotMeleeGuardTiles == 3.0)
    assert(PvPWallIn.zealotMayApproach(shieldPoints = 30, meleeNearDragoon = true))
    assert( ! PvPWallIn.zealotMayApproach(shieldPoints = 29, meleeNearDragoon = true))
    assert( ! PvPWallIn.zealotMayApproach(shieldPoints = 80, meleeNearDragoon = false))
    assert(PvPWallIn.closeFoeTiles == 3.0)
    assert(PvPWallIn.foeTooClose(distTiles = 3.0))
    assert( ! PvPWallIn.foeTooClose(distTiles = 3.1))
    assert(PvPWallIn.cannonTriggerTiles == 15.0)
    assert(PvPWallIn.cannonStandTiles == 7.3)
    // Below the squad mean (owner order): strictly under the average
    // of its own type in the squad - the lone hull never qualifies.
    assert(PvPWallIn.belowSquadAverage(60, Seq(160, 160, 60)))
    assert( ! PvPWallIn.belowSquadAverage(160, Seq(160, 160, 60)))
    assert( ! PvPWallIn.belowSquadAverage(80, Seq(80)))
    assert( ! PvPWallIn.belowSquadAverage(80, Seq.empty))
    assert( ! PvPWallIn.belowSquadAverage(100, Seq(100, 100)))
    // Kite home (owner order): inside five tiles of the choke and
    // past fifteen ground tiles from main, step-offs head home;
    // at the choke edge or near main the radial step stands.
    assert(PvPWallIn.kiteHomeChokeTiles == 5.0)
    assert(PvPWallIn.kiteHomeMainTiles == 15.0)
    assert(PvPWallIn.kitesHome(distToChokeTiles = 4.99, distMainTiles = 15.01))
    assert(PvPWallIn.kitesHome(distToChokeTiles = 0.0, distMainTiles = 80.0))
    assert( ! PvPWallIn.kitesHome(distToChokeTiles = 5.0, distMainTiles = 80.0))
    assert( ! PvPWallIn.kitesHome(distToChokeTiles = 4.99, distMainTiles = 15.0))
    assert( ! PvPWallIn.kitesHome(distToChokeTiles = 20.0, distMainTiles = 80.0))
  }

  test("attacked chewers step back a full tile; quiet shielded hulls creep forward") {
    // Owner order: inside the stand floor and taking fire, the
    // chewer steps straight back a full tile until out -
    // planting at the ring point donated volleys to the guns.
    assert(PvPWallIn.attackedStepBackTiles == 1.0)
    assert(PvPWallIn.kiteStepTiles == 1.0)
    assert(PvPWallIn.stepOutDelta(edgeTilesToCannon = 7.2, targetEdgeTiles = 7.3) == 1.0)
    assert(PvPWallIn.stepOutDelta(edgeTilesToCannon = 5.0, targetEdgeTiles = 7.3) == 2.3)
    assert(PvPWallIn.creepCannonTiles == 8.0)
    assert(PvPWallIn.stepBackWhenAttacked(underAttack = true, edgeTilesToCannon = 7.29))
    assert( ! PvPWallIn.stepBackWhenAttacked(underAttack = true, edgeTilesToCannon = 7.3))
    assert( ! PvPWallIn.stepBackWhenAttacked(underAttack = false, edgeTilesToCannon = 1.0))
    // Creep (owner order): shields up at the 20 floor, gun quiet
    // past 35 frames, not attacking now, position unchanged -
    // one 0.1-tile step toward the wall per quiet window.
    assert(PvPWallIn.creepQuietFrames == 35)
    assert(PvPWallIn.creepStillFrames == 5)
    assert(PvPWallIn.creepStepTiles == 0.6)
    assert(PvPWallIn.creepReady(shieldPoints = 20, framesSinceAttack = 36, attackingNow = false, movedTiles = 0.0))
    assert(PvPWallIn.creepReady(shieldPoints = 80, framesSinceAttack = 1000, attackingNow = false, movedTiles = 0.0))
    assert( ! PvPWallIn.creepReady(shieldPoints = 19, framesSinceAttack = 36, attackingNow = false, movedTiles = 0.0))
    assert( ! PvPWallIn.creepReady(shieldPoints = 20, framesSinceAttack = 35, attackingNow = false, movedTiles = 0.0))
    assert( ! PvPWallIn.creepReady(shieldPoints = 20, framesSinceAttack = 36, attackingNow = true, movedTiles = 0.0))
    assert( ! PvPWallIn.creepReady(shieldPoints = 20, framesSinceAttack = 36, attackingNow = false, movedTiles = 0.01))
    assert(PvPWallIn.gunLoaded(0))
    assert( ! PvPWallIn.gunLoaded(1))
  }

  test("the wall wrapper only opens in the deep cannon zone") {
    // Owner order: ONE wrapper for all Protoss Wall-In behavior,
    // firing only when the enemy is Protoss, at least one
    // completed enemy cannon is known, the hull stands past
    // fifty ground tiles from our main AND inside fifteen edge
    // tiles of an enemy cannon. Any condition failing: no wall
    // leg executes at all, generic doctrines own the frame.
    assert(PvPWallIn.zoneOpen(
      enemyIsProtoss = true, knownCompletedCannon = true,
      groundTilesFromMain = 60.0, edgeToCannonTiles = 14.9))
    assert( ! PvPWallIn.zoneOpen(
      enemyIsProtoss = false, knownCompletedCannon = true,
      groundTilesFromMain = 60.0, edgeToCannonTiles = 10.0))
    assert( ! PvPWallIn.zoneOpen(
      enemyIsProtoss = true, knownCompletedCannon = false,
      groundTilesFromMain = 60.0, edgeToCannonTiles = 10.0))
    assert( ! PvPWallIn.zoneOpen(
      enemyIsProtoss = true, knownCompletedCannon = true,
      groundTilesFromMain = 50.0, edgeToCannonTiles = 10.0))
    assert( ! PvPWallIn.zoneOpen(
      enemyIsProtoss = true, knownCompletedCannon = true,
      groundTilesFromMain = 60.0, edgeToCannonTiles = 15.0))
  }

  test("one verdict owns the hull: survival, kite, shoot, creep, advance, decline") {
    // Owner order (architectural): one decider reads the whole
    // situation instead of a chain of early returns stealing
    // frames from each other. Survival beats everything, a
    // wounded hull with a target kites, a healthy one shoots,
    // nothing hittable creeps while the mission stands, and
    // only stripped/out-of-trigger/pieceless hulls decline.
    def decide(
        underAttack: Boolean = false,
        edgeTiles: Double = 8.0,
        shields: Int = 80,
        cooldown: Int = 0,
        canFight: Boolean = true,
        worker: Boolean = false,
        warrior: Boolean = false,
        pieceInRange: Boolean = false,
        wounded: Boolean = false,
        belowMeanAttacked: Boolean = false,
        foeClose: Boolean = false,
        shieldsUpNow: Boolean = true,
        insideTrigger: Boolean = true,
        hasPieces: Boolean = true,
        atParity: Boolean = false,
        quietReady: Boolean = false,
        weakNearStatic: Boolean = false,
        hasAdvancePick: Boolean = true,
        groundTiles: Double = Double.PositiveInfinity): PvPWallIn.Verdict =
      PvPWallIn.decide(underAttack, edgeTiles, shields, cooldown, canFight,
        worker, warrior, pieceInRange, wounded, belowMeanAttacked, foeClose,
        shieldsUpNow, insideTrigger, hasPieces, atParity, quietReady, weakNearStatic, hasAdvancePick, groundTiles)

    import PvPWallIn.Verdict._
    // Survival first, even with a victim in reach.
    assert(decide(underAttack = true, edgeTiles = 5.0, warrior = true) == StepBackAttacked)
    assert(decide(edgeTiles = 5.0, warrior = true) == StepOutOfCannon)
    assert(decide(edgeTiles = 7.3, warrior = true) == Shoot)
    // Kite-away only vs melee inside three tiles (owner order):
    // wounded / below-mean / cooling-low reads alone stand and
    // shoot - ranged victims are skipped, never kited from.
    assert(decide(warrior = true, wounded = true) == Shoot)
    assert(decide(warrior = true, belowMeanAttacked = true) == Shoot)
    assert(decide(pieceInRange = true, shields = 30, cooldown = 6) == Shoot)
    assert(decide(warrior = true, foeClose = true) == KiteAway)
    assert(decide(pieceInRange = true, shields = 31, cooldown = 6) == Shoot)
    // Kite zone (owner order, BetaStar): PvPWallKite only ever
    // fires deep - enemy cannon inside fifteen edge tiles AND
    // past fifty ground tiles from our main. Outside the zone the
    // same reads stand and shoot; inside the floor near home the
    // generic legs own the step-out, never the wall label.
    assert(PvPWallIn.kiteZoneMainTiles == 50.0)
    assert(PvPWallIn.kiteZone(edgeTilesToCannon = 14.9, groundTilesFromMain = 50.01))
    assert( ! PvPWallIn.kiteZone(edgeTilesToCannon = 15.0, groundTilesFromMain = 60.0))
    assert( ! PvPWallIn.kiteZone(edgeTilesToCannon = 10.0, groundTilesFromMain = 50.0))
    assert(decide(warrior = true, wounded = true, edgeTiles = 20.0) == Shoot)
    assert(decide(warrior = true, foeClose = true, edgeTiles = 14.9) == KiteAway)
    assert(decide(warrior = true, foeClose = true, groundTiles = 30.0) == Shoot)
    assert(decide(underAttack = true, edgeTiles = 5.0, warrior = true, groundTiles = 30.0) == Shoot)
    // Healthy with a target stands and shoots - above every gate.
    assert(decide(worker = true, shieldsUpNow = false) == Shoot)
    assert(decide(warrior = true, insideTrigger = false) == Shoot)
    // Nothing hittable: stripped, out of trigger, or pieceless declines.
    assert(decide(shieldsUpNow = false) == Decline)
    assert(decide(insideTrigger = false) == Decline)
    assert(decide(hasPieces = false) == Decline)
    // Nothing hittable inside the mission: creep claims the frame.
    assert(decide(atParity = true) == CreepForward)
    assert(decide(quietReady = true) == CreepForward)
    assert(decide(wounded = true) == CreepForward)
    // Loaded gun (owner order vs BetaStar creep flap, f7803
    // series): standing with cooldown zero steps forward a
    // tenth tile instead of planting - parity, wounds and the
    // quiet window no longer gate the step. The flap it ends:
    // creep claimed one frame, Advance-with-no-pick declined
    // the next, and formation dress walked the hull back.
    assert(decide() == CreepForward)
    assert(decide(cooldown = 1) == Advance)
    // No advance pick (owner order, same flap): every piece
    // vetoed or inside the ring meant Advance declined and
    // formation dress stole the frame - the hull creeps its
    // tenth tile and claims the frame instead.
    assert(decide(cooldown = 1, hasAdvancePick = false) == CreepForward)
    // Creep zone (owner order): fifth-tile steps are the
    // near-guns gait (<=8 tiles off the nearest cannon); past
    // eight the hull just advances on the pick at full walk -
    // except with no pick at all, where creep still claims the
    // frame instead of handing it to formation dress.
    assert(decide(atParity = true, edgeTiles = 10.0) == Advance)
    assert(decide(quietReady = true, edgeTiles = 10.0) == Advance)
    assert(decide(atParity = true, edgeTiles = 8.0) == CreepForward)
    assert(decide(cooldown = 1, hasAdvancePick = false, edgeTiles = 10.0) == CreepForward)
    // Advantage with a cooling gun advances on the pick.
    assert(decide(cooldown = 40) == Advance)
    // Weak vs static defense (owner order): at or below 60 total
    // HP the hull never trades with defensive buildings and
    // keeps past 7.5 edge tiles - survival outranks even a
    // hittable warrior in reach.
    assert(PvPWallIn.weakStaticStandTiles == 7.5)
    assert(PvPWallIn.weakStaticStands(60))
    assert( ! PvPWallIn.weakStaticStands(61))
    assert(PvPWallIn.weakStaticTooClose(7.49))
    assert( ! PvPWallIn.weakStaticTooClose(7.5))
    assert(decide(warrior = true, weakNearStatic = true) == StepOutOfCannon)
    // canFight false kills engagement but not the mission claim:
    // a loaded gun still creeps its tenth tile, a cooling one
    // advances on the pick.
    assert(decide(worker = true, canFight = false) == CreepForward)
    assert(decide(worker = true, canFight = false, cooldown = 1) == Advance)
  }

  test("the idle fallback claims the frame inside the mission zone only") {
    // Owner order (BetaStar f10830): Marching to formation slot traded
    // with PvPWallCreep every planning tick - a hull the verdict
    // declined handed its frame to formation dress. Reaching the end
    // of the wall-in sequence inside the mission zone now claims the
    // frame outright (PvPWallInIdle): force a walk at the nearest
    // enemy building instead of standing. The cannon floor legs in
    // decide() run before this fallback every frame, so the push
    // stops at the stand floor and the step-out owns the crossing.
    assert(PvPWallIn.cannonTriggerTiles == 15.0)
    assert(PvPWallIn.idleClaims(hasPieces = true, nearMissionTiles = 14.9))
    assert(PvPWallIn.idleClaims(hasPieces = true, nearMissionTiles = 7.4))
    assert( ! PvPWallIn.idleClaims(hasPieces = true, nearMissionTiles = 15.0))
    assert( ! PvPWallIn.idleClaims(hasPieces = true, nearMissionTiles = 40.0))
    assert( ! PvPWallIn.idleClaims(hasPieces = false, nearMissionTiles = 5.0))
    // Floor precedence over the push: inside the stand floor the
    // verdict is survival, never a creep/idle frame.
    assert(decideIdle(edgeTiles = 5.0) == PvPWallIn.Verdict.StepOutOfCannon)
    assert(decideIdle(edgeTiles = 7.2, underAttack = true) == PvPWallIn.Verdict.StepBackAttacked)
  }

  private def decideIdle(edgeTiles: Double, underAttack: Boolean = false): PvPWallIn.Verdict =
    PvPWallIn.decide(
      underAttack = underAttack, edgeTilesToCannon = edgeTiles, shields = 10,
      cooldownLeft = 0, canFight = true, hittableWorker = false,
      hittableWarrior = false, pieceInRange = false, wounded = false,
      belowMeanAttacked = false, foeTooCloseNow = false, shieldsUpNow = false,
      insideTrigger = true, hasPieces = true, atParity = false,
      quietReady = false)

  test("weak chewers hold a tile and a half past their own reach") {
    // Owner order: below sixty HP the hull stands further out instead
    // of grinding inside cannon range - with Singularity it still
    // shoots while the cannons cannot answer; without it the hull
    // holds instead of donating.
    assert(PvPWallIn.weakHp == 60)
    assert(PvPWallIn.weakExtraTiles == 1.5)
    assert(PvPWallIn.weakStandTiles(rangeTiles = 6.0) == 7.5)
    assert(PvPWallIn.weakStandTiles(rangeTiles = 4.0) == 5.5)
  }

  test("stripped hulls never grind, cooling low shields kite off") {
    // Owner order: pressing hard never means donating - below twenty
    // shields the hull stands down, and at thirty or below with a
    // gun six-plus frames cold it steps off the way KiteAway
    // spends movement, never fire.
    assert(PvPWallIn.fightShieldFloor == 20)
    assert(PvPWallIn.kiteShields == 30)
    assert(PvPWallIn.kiteCooldownFrames == 6)
    assert(PvPWallIn.shieldsUp(20))
    assert( ! PvPWallIn.shieldsUp(19))
    assert(PvPWallIn.shouldKite(shieldPoints = 30, cooldownLeft = 6))
    assert(PvPWallIn.shouldKite(shieldPoints = 0, cooldownLeft = 100))
    assert( ! PvPWallIn.shouldKite(shieldPoints = 31, cooldownLeft = 6))
    assert( ! PvPWallIn.shouldKite(shieldPoints = 30, cooldownLeft = 5))
  }

  test("the line chews toward home, never past the guns") {
    // Owner order: a piece closer to our main, by ground, than the
    // nearest cannon is the near side.
    assert(PvPWallIn.nearSide(pieceGroundTiles = 10.0, cannonGroundTiles = 20.0))
    assert( ! PvPWallIn.nearSide(pieceGroundTiles = 20.0, cannonGroundTiles = 20.0))
    assert( ! PvPWallIn.nearSide(pieceGroundTiles = 21.0, cannonGroundTiles = 20.0))
  }
}
