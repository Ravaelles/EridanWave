package Micro.Actions.Combat.Decisionmaking

import org.scalatest.funsuite.AnyFunSuite

class FightOrFleeSuite extends AnyFunSuite {

  test("fight HP floors: 33 against Protoss, 22 against Zerg (owner order 2026-12-23)") {
    assert(FightOrFlee.fightHpVsProtoss == 33)
    assert(FightOrFlee.fightHpVsZerg == 22)
    // below the floor the warrior stands down; at the floor it fights
    assert(FightOrFlee.tooHurtToFight(isWarrior = true, totalHealth = 32, enemyIsProtoss = true, enemyIsZerg = false))
    assert( ! FightOrFlee.tooHurtToFight(isWarrior = true, totalHealth = 33, enemyIsProtoss = true, enemyIsZerg = false))
    assert(FightOrFlee.tooHurtToFight(isWarrior = true, totalHealth = 21, enemyIsProtoss = false, enemyIsZerg = true))
    assert( ! FightOrFlee.tooHurtToFight(isWarrior = true, totalHealth = 22, enemyIsProtoss = false, enemyIsZerg = true))
    // non-warriors are Gather's business (supported() gates them there)
    assert( ! FightOrFlee.tooHurtToFight(isWarrior = false, totalHealth = 1, enemyIsProtoss = true, enemyIsZerg = false))
    // Terran enemy: no floor from this rule
    assert( ! FightOrFlee.tooHurtToFight(isWarrior = true, totalHealth = 1, enemyIsProtoss = false, enemyIsZerg = false))
  }

  test("a healthy reaver beside our warriors holds against statics-only opposition") {
    // Owner order 2026-12-23: reaver within 4 tiles of a friendly
    // combat unit, no enemy ground unit (buildings excluded)
    // within 15 tiles, shields whole - it does not retreat.
    assert(FightOrFlee.reaverHoldFriendlyTiles == 4.0)
    assert(FightOrFlee.reaverHoldEnemyTiles == 15.0)
    assert(FightOrFlee.reaverHoldApplies(shieldsHealthy = true, nearestFriendlyCombatTiles = 4.0, nearestEnemyGroundTiles = 15.1))
    assert(FightOrFlee.reaverHoldApplies(shieldsHealthy = true, nearestFriendlyCombatTiles = 0.0, nearestEnemyGroundTiles = Double.PositiveInfinity))
    // each condition failing releases the hold
    assert( ! FightOrFlee.reaverHoldApplies(shieldsHealthy = true, nearestFriendlyCombatTiles = 4.1, nearestEnemyGroundTiles = Double.PositiveInfinity))
    assert( ! FightOrFlee.reaverHoldApplies(shieldsHealthy = true, nearestFriendlyCombatTiles = 0.0, nearestEnemyGroundTiles = 15.0))
    assert( ! FightOrFlee.reaverHoldApplies(shieldsHealthy = false, nearestFriendlyCombatTiles = 0.0, nearestEnemyGroundTiles = Double.PositiveInfinity))
    // Air term (review fix M6): a mutalisk flock inside fifteen
    // breaks the hold even with no ground enemy near - the Reaver
    // cannot shoot up; far air does not.
    assert( ! FightOrFlee.reaverHoldApplies(shieldsHealthy = true, nearestFriendlyCombatTiles = 0.0, nearestEnemyGroundTiles = Double.PositiveInfinity, nearestEnemyAirTiles = 3.0))
    assert(FightOrFlee.reaverHoldApplies(shieldsHealthy = true, nearestFriendlyCombatTiles = 0.0, nearestEnemyGroundTiles = Double.PositiveInfinity, nearestEnemyAirTiles = 15.1))
  }

  test("a melee warrior inside two and a half tiles of enemy static defense is committed") {
    // Owner order 2026-12-24: melee hulls at the enemy defensive
    // buildings fight to the death instead of approach/retreat
    // oscillation at the static's range edge (trace f13898-13956:
    // Engage/Approach <-> Retreat every few frames). The commit is
    // stateless per frame: inside 2.5 edge tiles of a completed
    // enemy static the hull stays in - judgment and retreat legs
    // stand down until the building falls or the hull does.
    assert(FightOrFlee.staticCommitTiles == 2.5)
    assert(FightOrFlee.staticCommitApplies(isMeleeWarrior = true, nearestStaticTiles = 2.49, totalHp = 50))
    assert(FightOrFlee.staticCommitApplies(isMeleeWarrior = true, nearestStaticTiles = 0.0, totalHp = 50))
    assert( ! FightOrFlee.staticCommitApplies(isMeleeWarrior = true, nearestStaticTiles = 2.5, totalHp = 50))
    assert( ! FightOrFlee.staticCommitApplies(isMeleeWarrior = true, nearestStaticTiles = Double.PositiveInfinity, totalHp = 50))
    // ranged hulls keep their judgment: kiting is their job
    assert( ! FightOrFlee.staticCommitApplies(isMeleeWarrior = false, nearestStaticTiles = 1.0, totalHp = 50))
    // Health ceiling (owner order 2026-12-27): above 50 totalHp
    // the suicide bond stands down even at point blank - a
    // healthy zealot (160) retreats normally instead of Brawling
    // to death against the static line; at exactly 50 it holds.
    assert(FightOrFlee.suicideMaxTotalHp == 50)
    assert(FightOrFlee.staticCommitApplies(isMeleeWarrior = true, nearestStaticTiles = 0.0, totalHp = 50))
    assert( ! FightOrFlee.staticCommitApplies(isMeleeWarrior = true, nearestStaticTiles = 0.0, totalHp = 51))
    assert( ! FightOrFlee.staticCommitApplies(isMeleeWarrior = true, nearestStaticTiles = 0.0, totalHp = 160))
  }

  test("a retreat cannot end inside fifty frames while threats remain and no static commit holds") {
    // Owner order 2026-12-24 (MadMixT trace): early zealots jittered
    // Fight/Retreat every 2-8 frames against a few marines at the
    // range edge, eating free damage without ever escaping or
    // closing. The Flee technique now latches for a 50-frame floor:
    // judgment may flip freely, the hull keeps retreating until the
    // floor elapses - unless the threat dies first or a static
    // commit (inside 2.5 tiles) overrides the retreat entirely.
    assert(FightOrFlee.retreatLatchFrames == 50)
    assert(FightOrFlee.retreatLatched(framesSinceFleeStart = 0, threatsRemain = true, committed = false))
    assert(FightOrFlee.retreatLatched(framesSinceFleeStart = 49, threatsRemain = true, committed = false))
    assert( ! FightOrFlee.retreatLatched(framesSinceFleeStart = 50, threatsRemain = true, committed = false))
    assert( ! FightOrFlee.retreatLatched(framesSinceFleeStart = 10, threatsRemain = false, committed = false))
    assert( ! FightOrFlee.retreatLatched(framesSinceFleeStart = 10, threatsRemain = true, committed = true))
    // Melee floor is tripled (owner order 2026-12-27, Steamhammer
    // f5818: ~140-frame Approach/Retreat cycles at the marine range
    // edge - judgment is favorable at retreat distance, so the
    // 50-frame floor expired mid-cycle and the hull re-entered).
    assert(FightOrFlee.meleeRetreatLatchFrames == 150)
    assert(FightOrFlee.retreatLatched(framesSinceFleeStart = 149, threatsRemain = true, committed = false, isMeleeWarrior = true))
    assert( ! FightOrFlee.retreatLatched(framesSinceFleeStart = 150, threatsRemain = true, committed = false, isMeleeWarrior = true))
    assert( ! FightOrFlee.retreatLatched(framesSinceFleeStart = 60, threatsRemain = false, committed = false, isMeleeWarrior = true))
    // Fight latch mirror (owner order 2026-12-28, 1Drag_v_1Drag:
    // equal-duel judgment flipped Fight->Flee on a one-volley
    // deficit x5 - the turn donated the volleys that lost it):
    // inside the floor a hull whose target stays in reach keeps
    // Fight; no threats or target out of reach releases it.
    assert(FightOrFlee.fightLatchFrames == 150)
    assert(FightOrFlee.fightLatched(framesSinceFightStart = 0, threatsRemain = true, targetInSight = true))
    assert(FightOrFlee.fightLatched(framesSinceFightStart = 149, threatsRemain = true, targetInSight = true))
    assert( ! FightOrFlee.fightLatched(framesSinceFightStart = 150, threatsRemain = true, targetInSight = true))
    assert( ! FightOrFlee.fightLatched(framesSinceFightStart = 10, threatsRemain = false, targetInSight = true))
    assert( ! FightOrFlee.fightLatched(framesSinceFightStart = 10, threatsRemain = true, targetInSight = false))
    // Local-outmatch release (PurpleWave trace f8432/f9407,
    // 2026-12-28): fragments held Fight by latch refresh at any
    // local deficit (2v5, 3v4) while the army regrouped elsewhere
    // - past the margin judgment owns the verdict again. Parity
    // trades (incl. one-volley HP swings ~11%) keep the hold.
    assert(FightOrFlee.fightLatchLocalMargin == 1.25)
    def outmatched(usSkim: Double = 2.0, foeSkim: Double = 5.0, usEff: Double = 2.0, foeEff: Double = 5.0): Boolean =
      FightOrFlee.locallyOutmatched(usSkim, foeSkim, usEff, foeEff)
    assert(outmatched())
    assert(outmatched(usSkim = 3.0, foeSkim = 4.0, usEff = 3.0, foeEff = 4.0))
    assert(outmatched(usSkim = 4.0, foeSkim = 5.0, usEff = 4.0, foeEff = 5.01))
    assert( ! outmatched(usSkim = 4.0, foeSkim = 5.0, usEff = 4.0, foeEff = 5.0))
    assert( ! outmatched(usSkim = 2.0, foeSkim = 5.0, usEff = 2.0, foeEff = 2.5))
    // parity counts never release at any HP level: a low-HP
    // parity trade swings >25% per volley and must keep the hold
    assert( ! outmatched(usSkim = 1.0, foeSkim = 1.0, usEff = 0.89, foeEff = 1.0))
    assert( ! outmatched(usSkim = 1.0, foeSkim = 1.0, usEff = 0.378, foeEff = 0.478))
    assert( ! outmatched(usSkim = 4.0, foeSkim = 4.0, usEff = 3.1, foeEff = 4.0))
    assert( ! outmatched(usSkim = 0.0, foeSkim = 0.0, usEff = 0.0, foeEff = 0.0))
    assert( ! outmatched(usSkim = 12.0, foeSkim = 5.0, usEff = 12.0, foeEff = 5.0))
    // Weaker-army hold skim deficit (owner order 2026-12-28):
    // any local skim deficit holds formation; parity advances.
    assert(FightOrFlee.locallyBehind(localUsSkim = 15.0, localFoeSkim = 16.0))
    assert(FightOrFlee.locallyBehind(localUsSkim = 2.0, localFoeSkim = 5.0))
    assert( ! FightOrFlee.locallyBehind(localUsSkim = 15.0, localFoeSkim = 15.0))
    assert( ! FightOrFlee.locallyBehind(localUsSkim = 16.0, localFoeSkim = 15.0))
    assert( ! FightOrFlee.locallyBehind(localUsSkim = 0.0, localFoeSkim = 0.0))
    // Global-retreat density (owner order 2026-12-28, radius
    // widened 2026-12-29): more than four squadmates within ten
    // tiles, or at least a quarter of the squad within ten tiles,
    // propagates a fleeing hull's retreat to the whole squad
    // (Steamhammer split-army trace; GAME_D0A51A92 f10480: back
    // zealots fled unanimously while the front dragoon re-engaged
    // alone once the 6-tile density thinned as the blob dispersed).
    assert(FightOrFlee.retreatPropagationTiles == 10.0)
    assert(FightOrFlee.retreatPropagates(friendliesWithin10Tiles = 5, squadSize = 17))
    assert(FightOrFlee.retreatPropagates(friendliesWithin10Tiles = 5, squadSize = 40))
    assert(FightOrFlee.retreatPropagates(friendliesWithin10Tiles = 4, squadSize = 16))
    assert(FightOrFlee.retreatPropagates(friendliesWithin10Tiles = 2, squadSize = 8))
    assert( ! FightOrFlee.retreatPropagates(friendliesWithin10Tiles = 4, squadSize = 17))
    assert( ! FightOrFlee.retreatPropagates(friendliesWithin10Tiles = 1, squadSize = 8))
    assert( ! FightOrFlee.retreatPropagates(friendliesWithin10Tiles = 0, squadSize = 4))
    // Stamp freshness (owner order 2026-12-29): the forced-retreat
    // stamp holds for the retreat-latch floor after the last
    // fleeing hull stamped it - a hull whose judgment flips Fight
    // inside that window is still forced out with the squad
    // instead of re-engaging alone the moment the stampers'
    // density thins or their own latch releases.
    assert(FightOrFlee.retreatForcedFresh(lastForcedFrame = 10480, frame = 10480))
    assert(FightOrFlee.retreatForcedFresh(lastForcedFrame = 10480, frame = 10480 + FightOrFlee.retreatLatchFrames - 1))
    assert( ! FightOrFlee.retreatForcedFresh(lastForcedFrame = 10480, frame = 10480 + FightOrFlee.retreatLatchFrames))
    // Flip scope (review fix): inside the band + threats remain
    assert(FightOrFlee.retreatForcedApplies(distToMedoidTiles = 10.0, threatsRemain = true))
    assert(FightOrFlee.retreatForcedApplies(distToMedoidTiles = 0.0, threatsRemain = true))
    assert( ! FightOrFlee.retreatForcedApplies(distToMedoidTiles = 10.1, threatsRemain = true))
    assert( ! FightOrFlee.retreatForcedApplies(distToMedoidTiles = 0.0, threatsRemain = false))
    assert( ! FightOrFlee.retreatForcedFresh(lastForcedFrame = Int.MinValue, frame = 10480))
  }

  test("a long retreat ends when only token anti-ground threat remains and the local fight is a crush (owner order 2026-12-30)") {
    // Iron Bot trace GAME_C58B7F14 unit 259: WalkToSlot at
    // f12490, Retreat from f12496 held ~900 frames while the
    // army sat at the natural - token anti-ground presence
    // inside fifteen tiles, army elsewhere crushing. Past
    // ninety frames of retreat, at most two anti-ground
    // enemies inside the band and combatEval >= 8 (8x local
    // skim ratio): the retreat releases instead of marching
    // the army home. Inside ninety frames the latch owns the
    // hull regardless - a fresh retreat is a verdict, not a bug.
    def release(retreatFrames: Int = 91, antiGroundWithin15: Int = 0, combatEval: Double = 8.0): Boolean =
      FightOrFlee.crushRetreatReleaseApplies(retreatFrames, antiGroundWithin15, combatEval)
    assert(FightOrFlee.crushRetreatReleaseFrames == 90)
    assert(FightOrFlee.crushRetreatReleaseMaxAntiGround == 2)
    assert(FightOrFlee.crushRetreatReleaseMinCombatEval == 8.0)
    assert(FightOrFlee.crushRetreatReleaseTiles == 15.0)
    assert(release())
    assert(release(retreatFrames = 900, antiGroundWithin15 = 2, combatEval = 10.0))
    assert( ! release(retreatFrames = 90))
    assert( ! release(retreatFrames = 89))
    assert( ! release(antiGroundWithin15 = 3))
    assert( ! release(combatEval = 7.99))
    assert( ! release(combatEval = 1.0))
    assert( ! release(retreatFrames = 0))
  }

  test("a zealot beside fighting workers does not retreat; it guards and kite-steps (owner order 2026-12-29)") {
    // GAME_D9280E88 f4219-4607: zealots oscillated Push<->Retreat
    // beside a fighting mineral line while lings killed the
    // miners. Kernel: zealot + fighting worker within twenty
    // edge tiles. The guard permits the hit-and-run (the Combat
    // hub's ZealotKiteAway leg owns the step-off) - it forbids
    // only the retreat verdict.
    def guard(isZealot: Boolean = true, nearestWorkerTiles: Double = 20.0): Boolean =
      FightOrFlee.workerGuardApplies(isZealot, nearestWorkerTiles)
    assert(FightOrFlee.workerGuardTiles == 20.0)
    assert(guard())
    assert(guard(nearestWorkerTiles = 0.0))
    assert( ! guard(nearestWorkerTiles = 20.1))
    assert( ! guard(nearestWorkerTiles = Double.PositiveInfinity))
    assert( ! guard(isZealot = false))
  }

  test("the worker-guard pack answers together: seeds plus every zealot chained within the band (owner order 2027-01-01)") {
    // Steamhammer trace f9582: one scout zealot (152) qualified
    // beside fighting workers and fought alone for 300 frames
    // while the defense pack stood at its slots; it died f9719.
    // The verdict is now pack-uniform: seeds (within twenty
    // tiles of fighting workers) plus every zealot linked by
    // twenty-tile hops - a disconnected pack never joins.
    def pack(seeds: Set[Int], links: Map[Int, Set[Int]]): Set[Int] =
      FightOrFlee.workerGuardPackMembers(seeds, links)
    assert(pack(Set(152), Map(152 -> Set(136), 136 -> Set(152))) == Set(152, 136))
    assert(pack(Set(152), Map(152 -> Set(159), 159 -> Set(167), 167 -> Set(159))) == Set(152, 159, 167))
    assert(pack(Set(152), Map(152 -> Set(159), 200 -> Set(201), 201 -> Set(200))) == Set(152, 159))
    assert(pack(Set.empty, Map(152 -> Set(159))) == Set.empty)
    assert(pack(Set(152), Map.empty) == Set(152))
  }

  test("a ground warrior beside a friendly reaver does not retreat while no shuttle is near (owner order 2026-12-29)") {
    // The Reaver is the pack's center unit: escorts inside five
    // tiles defend it in place - unless a shuttle is within ten
    // tiles, in which case the Reaver keeps its escape-by-
    // shuttle doctrine and escorts may fall back.
    def guard(eligible: Boolean = true, distToReaver: Double = 4.9, shuttleNear: Boolean = false): Boolean =
      FightOrFlee.reaverGuardApplies(eligible, distToReaver, shuttleNear)
    assert(FightOrFlee.reaverGuardTiles == 5.0)
    assert(FightOrFlee.reaverGuardShuttleTiles == 10.0)
    assert(guard())
    assert(guard(distToReaver = 0.0))
    assert( ! guard(distToReaver = 5.0))
    assert( ! guard(distToReaver = 12.0))
    assert( ! guard(shuttleNear = true))
    assert( ! guard(eligible = false))
    assert( ! guard(distToReaver = Double.PositiveInfinity))
  }

  test("melee warriors stand at local parity instead of judgment-retreating into a loss") {
    // UMS 2Zeal_v_LingUp (owner order 2026-12-24): judgment fled
    // 2v3 upgraded lings frame after frame - each zealot alone in
    // retreat, never trading. Melee-vs-melee at near parity is a
    // straight fight the zealots win together; only a real swarm
    // (more than one extra) keeps the judgment retreat.
    assert(FightOrFlee.meleeStandApplies(isMeleeWarrior = true, friendlyMelee = 2, enemyMelee = 3))
    assert(FightOrFlee.meleeStandApplies(isMeleeWarrior = true, friendlyMelee = 1, enemyMelee = 2))
    assert(FightOrFlee.meleeStandApplies(isMeleeWarrior = true, friendlyMelee = 2, enemyMelee = 2))
    assert( ! FightOrFlee.meleeStandApplies(isMeleeWarrior = true, friendlyMelee = 2, enemyMelee = 4))
    assert( ! FightOrFlee.meleeStandApplies(isMeleeWarrior = true, friendlyMelee = 1, enemyMelee = 3))
    assert( ! FightOrFlee.meleeStandApplies(isMeleeWarrior = true, friendlyMelee = 2, enemyMelee = 0))
    assert( ! FightOrFlee.meleeStandApplies(isMeleeWarrior = false, friendlyMelee = 2, enemyMelee = 2))
  }

  test("a dragoon outranging its deepest threat kites instead of judgment-fleeing") {
    // UMS 3Drag_v_HydraUpg: dragoon range 6 beats hydra 5, but the
    // judgment verdict fled whenever hydras closed in - and hydras
    // are faster, so fleeing dragoons died caught. One full tile of
    // range advantage is the kite line (Reaver-hold shape): Combat's
    // Reposition cycle owns the hull from there.
    assert(FightOrFlee.dragoonKiteApplies(isDragoon = true, rangeAdvantageTiles = 1.0))
    assert(FightOrFlee.dragoonKiteApplies(isDragoon = true, rangeAdvantageTiles = 2.5))
    assert( ! FightOrFlee.dragoonKiteApplies(isDragoon = true, rangeAdvantageTiles = 0.99))
    assert( ! FightOrFlee.dragoonKiteApplies(isDragoon = true, rangeAdvantageTiles = -1.0))
    assert( ! FightOrFlee.dragoonKiteApplies(isDragoon = false, rangeAdvantageTiles = 3.0))
  }

  test("melee followers retreat when every ranged squadmate is already fleeing") {
    // Owner order 2026-12-24: dragoons leaving the fight must not
    // strand the zealots mid-field without support - and zealots
    // must not chase potshot-steps (Fallback) frame by frame.
    // The gate is unanimity: every ranged warrior in the squad in
    // the Flee technique (kernel counts only arrive already-gated).
    assert(FightOrFlee.squadRetreatFollowApplies(isMeleeWarrior = true, rangedSquadmates = 2, rangedRetreating = 2))
    assert(FightOrFlee.squadRetreatFollowApplies(isMeleeWarrior = true, rangedSquadmates = 1, rangedRetreating = 1))
    assert( ! FightOrFlee.squadRetreatFollowApplies(isMeleeWarrior = true, rangedSquadmates = 2, rangedRetreating = 1))
    assert( ! FightOrFlee.squadRetreatFollowApplies(isMeleeWarrior = true, rangedSquadmates = 0, rangedRetreating = 0))
    assert( ! FightOrFlee.squadRetreatFollowApplies(isMeleeWarrior = false, rangedSquadmates = 2, rangedRetreating = 2))
  }

  test("a melee hull touching an enemy building finishes it instead of judgment-fleeing") {
    // Owner order 2026-12-24 (SuicideVsBuilding): inside half a
    // tile of any enemy building the hull is already spending
    // swings on it - retreat verdicts flicker it off the wall
    // face for free damage. The wider static-commit (2.5 tiles
    // vs defenses) stays the outer ring; this is the inner one.
    assert(FightOrFlee.suicideVsBuildingApplies(isMeleeWarrior = true, nearestEnemyBuildingTiles = 0.5, totalHp = 50))
    assert(FightOrFlee.suicideVsBuildingApplies(isMeleeWarrior = true, nearestEnemyBuildingTiles = 0.0, totalHp = 50))
    assert( ! FightOrFlee.suicideVsBuildingApplies(isMeleeWarrior = true, nearestEnemyBuildingTiles = 0.51, totalHp = 50))
    assert( ! FightOrFlee.suicideVsBuildingApplies(isMeleeWarrior = true, nearestEnemyBuildingTiles = Double.PositiveInfinity, totalHp = 50))
    assert( ! FightOrFlee.suicideVsBuildingApplies(isMeleeWarrior = false, nearestEnemyBuildingTiles = 0.0, totalHp = 50))
    // Health ceiling (owner order 2026-12-27): healthy hulls keep
    // the normal retreat against buildings - only crippled hulls
    // (<= 50 totalHp) finish the building at the wall.
    assert(FightOrFlee.suicideVsBuildingApplies(isMeleeWarrior = true, nearestEnemyBuildingTiles = 0.0, totalHp = 50))
    assert( ! FightOrFlee.suicideVsBuildingApplies(isMeleeWarrior = true, nearestEnemyBuildingTiles = 0.0, totalHp = 51))
    assert( ! FightOrFlee.suicideVsBuildingApplies(isMeleeWarrior = true, nearestEnemyBuildingTiles = 0.0, totalHp = 160))
  }

  test("a healthy reaver behind the centroid does not retreat from a fight it is not in") {
    // Owner order 2026-12-24: shieldWound <= 17, scarab cooldown
    // essentially ready (<= 5), and the reaver farther (ground
    // distance) from the enemy main than the squad centroid is -
    // the backline hull keeps shelling instead of taking the
    // retreat order and dragging the pack backward with it.
    assert(FightOrFlee.reaverBacklineApplies(isReaver = true, shieldWound = 17, cooldownLeft = 5,
      reaverDistToEnemyBase = 50.0, centroidDistToEnemyBase = 40.0))
    assert(FightOrFlee.reaverBacklineApplies(isReaver = true, shieldWound = 0, cooldownLeft = 0,
      reaverDistToEnemyBase = 40.1, centroidDistToEnemyBase = 40.0))
    assert( ! FightOrFlee.reaverBacklineApplies(isReaver = true, shieldWound = 18, cooldownLeft = 5,
      reaverDistToEnemyBase = 50.0, centroidDistToEnemyBase = 40.0))
    assert( ! FightOrFlee.reaverBacklineApplies(isReaver = true, shieldWound = 17, cooldownLeft = 6,
      reaverDistToEnemyBase = 50.0, centroidDistToEnemyBase = 40.0))
    assert( ! FightOrFlee.reaverBacklineApplies(isReaver = true, shieldWound = 17, cooldownLeft = 5,
      reaverDistToEnemyBase = 40.0, centroidDistToEnemyBase = 40.0))
    assert( ! FightOrFlee.reaverBacklineApplies(isReaver = true, shieldWound = 17, cooldownLeft = 5,
      reaverDistToEnemyBase = 30.0, centroidDistToEnemyBase = 40.0))
    assert( ! FightOrFlee.reaverBacklineApplies(isReaver = false, shieldWound = 0, cooldownLeft = 0,
      reaverDistToEnemyBase = 50.0, centroidDistToEnemyBase = 40.0))
  }

  test("a fully healthy ready reaver shoulder-to-shoulder and not foremost stands and shells (owner order 2026-12-28)") {
    // Stricter sibling of ReaverBackline: wound exactly 0 (not
    // <=17), cooldown exactly 0 (not <=5), ally within 1 tile
    // (not 4), local frontness vs nearest enemy (not centroid
    // vs enemy main). Trace f15905-15953: ReloadScarabs reaver
    // cycling Settle/Push instead of firing on cycle.
    def ready(isReaver: Boolean = true, shieldWound: Int = 0, cooldownLeft: Int = 0, hasScarabs: Boolean = true,
              nearestAlly: Double = 1.0, reaverDist: Double = 8.0, minAllyDist: Double = 6.0): Boolean =
      FightOrFlee.reaverReadyApplies(isReaver, shieldWound, cooldownLeft, hasScarabs, nearestAlly, reaverDist, minAllyDist)
    assert(FightOrFlee.reaverReadyMaxShieldWound == 0)
    assert(FightOrFlee.reaverReadyAllyTiles == 1.0)
    assert(ready())
    assert(ready(reaverDist = 6.0))              // tied with the foremost ally: stands with the line
    assert(ready(nearestAlly = 0.0, minAllyDist = 0.0, reaverDist = 0.0))
    assert( ! ready(shieldWound = 1))
    assert( ! ready(cooldownLeft = 1))
    assert( ! ready(hasScarabs = false))
    assert( ! ready(nearestAlly = 1.1))
    assert( ! ready(reaverDist = 5.9))           // foremost hull toward the enemy: no stand order
    assert( ! ready(isReaver = false))
  }

  test("a ready unhit reaver with an ally shoulder-to-shoulder and no enemy in range stands even foremost (owner order 2026-12-29)") {
    // BetaStar trace GAME_BFD717E5: a healthy ready Reaver was
    // retreat-hopped into its shuttle (Hop f16370/f16562, shuttle
    // Hover/Park far off the fight f16405+) instead of shelling.
    // ReaverReady already covers wound==0 + not-foremost; this
    // kernel drops the frontness term in exchange for explicit
    // safety terms: not under attack and no enemy weapon in range.
    def stand(isReaver: Boolean = true, shields: Int = 80, cooldownLeft: Int = 0, hasScarabs: Boolean = true,
              underAttack: Boolean = false, enemyInRange: Boolean = false, nearestAlly: Double = 1.0): Boolean =
      FightOrFlee.reaverStandApplies(isReaver, shields, cooldownLeft, hasScarabs, underAttack, enemyInRange, nearestAlly)
    assert(FightOrFlee.reaverStandMinShield == 25)
    assert(FightOrFlee.reaverStandAllyTiles == 1.0)
    assert(stand())
    assert(stand(shields = 25))
    assert(stand(nearestAlly = 0.0))
    assert( ! stand(shields = 24))
    assert( ! stand(cooldownLeft = 1))
    assert( ! stand(hasScarabs = false))
    assert( ! stand(underAttack = true))
    assert( ! stand(enemyInRange = true))
    assert( ! stand(nearestAlly = 1.1))
    assert( ! stand(isReaver = false))
  }

  test("a squad with a reaver five to twenty tiles behind its centroid waits for it") {
    // Owner order 2026-12-24: centroid-to-nearest-reaver beyond
    // five tiles but inside twenty - the pack pulls back onto its
    // own splash support (and covers it) instead of fighting on
    // without it. Inside five it is already covered; past twenty
    // it is a separate fight, not a cohesion problem.
    assert(FightOrFlee.reaverCohesionApplies(hasReaver = true, centroidToReaverTiles = 5.1))
    assert(FightOrFlee.reaverCohesionApplies(hasReaver = true, centroidToReaverTiles = 19.9))
    assert( ! FightOrFlee.reaverCohesionApplies(hasReaver = true, centroidToReaverTiles = 5.0))
    assert( ! FightOrFlee.reaverCohesionApplies(hasReaver = true, centroidToReaverTiles = 20.0))
    assert( ! FightOrFlee.reaverCohesionApplies(hasReaver = true, centroidToReaverTiles = 0.0))
    assert( ! FightOrFlee.reaverCohesionApplies(hasReaver = false, centroidToReaverTiles = 10.0))
  }

  test("the home last line fights in PvZ: small army, at main, healthy hulls stand") {
    // Owner order 2026-12-25 (Crona trace f7227+: zealots in our own
    // base trading DuelCommit <-> Retreat while lings walked in):
    // PvZ with fewer than 8 combat units, <= 15 ground tiles from
    // main, totalHp >= 30 - no retreat through the guarded base.
    def holds(isWarrior: Boolean = true, enemyIsZerg: Boolean = true, combatUnits: Int = 5,
              distToMainTiles: Double = 10.0, totalHp: Int = 100): Boolean =
      FightOrFlee.homeLastLineApplies(isWarrior, enemyIsZerg, combatUnits, distToMainTiles, totalHp)
    assert(FightOrFlee.homeLastLineMaxCombatUnits == 8)
    assert(FightOrFlee.homeLastLineMaxDistTiles == 15.0)
    assert(FightOrFlee.homeLastLineMinTotalHp == 30)
    assert(holds())
    assert(holds(combatUnits = 7))
    assert(holds(distToMainTiles = 15.0))
    assert(holds(totalHp = 30))
    assert( ! holds(combatUnits = 8))
    assert( ! holds(distToMainTiles = 15.01))
    assert( ! holds(totalHp = 29))
    assert( ! holds(enemyIsZerg = false))
    assert( ! holds(isWarrior = false))
  }

  test("baseless hulls stop retreating after ten seconds with nothing in range (owner order 2026-12-29)") {
    // Restored EriWave2 UMS endgame in situation form: holding
    // no base anywhere (baseless duel maps - there is nowhere
    // to rout to, a retreat loses the scenario by itself) and
    // past the opening ten seconds, a hull with nothing in
    // weapon range holds its ground instead of withdrawing.
    // A hull actually trading hits keeps its duel vote. This is
    // the hard sibling of JudgmentModifiers' baseless retreat
    // scale (0.25): the scale dampens judgment bars, this hold
    // covers the latch/propagation paths that read holdsGround.
    def holds(holdsNoBase: Boolean = true, frame: Int = 1000, hasTargetInRange: Boolean = false, isMeleeWarrior: Boolean = false): Boolean =
      FightOrFlee.baselessHoldApplies(holdsNoBase, frame, hasTargetInRange, isMeleeWarrior)
    assert(FightOrFlee.baselessHoldFrames == 240)
    assert(holds())
    assert(holds(frame = 240))
    assert( ! holds(frame = 239))
    assert( ! holds(hasTargetInRange = true))
    assert( ! holds(holdsNoBase = false))
    // Melee warriors hold through contact (review fix, Zeal_v_Lings
    // trace: zealots oscillated Retreat<->Push at contact - the
    // range clause dropped the hold exactly when lings arrived,
    // judgment voted retreat, and the hull walked away swinging
    // never). Ranged hulls keep the measured dragoon-duel clause.
    assert(holds(hasTargetInRange = true, isMeleeWarrior = true))
    assert(holds(frame = 239, hasTargetInRange = true, isMeleeWarrior = true) == false)
    assert( ! holds(holdsNoBase = false, hasTargetInRange = true, isMeleeWarrior = true))
  }

  test("weak armies may not close within ten tiles of enemy static defense (owner order 2026-12-30)") {
    // Sunken/Cannon fields eat even trades from weak armies:
    // at ASU <= 125 with no crushing local eval (> 2.5) the
    // approach stops at the ten-tile band edge instead of
    // walking into the static field. Inside touching distance
    // (<= 0.5t) the existing suicide-commit owns the hull -
    // the ban governs the approach, not the finish. Reavers
    // are exempt (range 8 outranges sunken 5 / cannon 7 - the
    // designed sunken answer); air hulls keep their own dance.
    def banned(isReaver: Boolean = false, nearestStaticTiles: Double = 10.0,
               armyStrengthUnits: Double = 125.0, combatEval: Double = 2.5,
               staticCommitted: Boolean = false, isZealot: Boolean = false, dragoonShare: Double = 1.0): Boolean =
      FightOrFlee.staticStandoffApplies(isReaver, nearestStaticTiles, armyStrengthUnits, combatEval, staticCommitted, isZealot, dragoonShare)
    assert(FightOrFlee.staticStandoffTiles == 10.0)
    assert(FightOrFlee.staticStandoffMaxArmyStrengthUnits == 125.0)
    assert(FightOrFlee.staticStandoffMaxCombatEval == 2.5)
    assert(banned())
    assert(banned(nearestStaticTiles = 5.0, armyStrengthUnits = 100.0, combatEval = 1.0))
    assert( ! banned(nearestStaticTiles = 10.1))
    assert( ! banned(armyStrengthUnits = 125.1))
    assert( ! banned(combatEval = 2.51))
    assert( ! banned(nearestStaticTiles = 0.5))
    assert(banned(nearestStaticTiles = 0.51))
    assert( ! banned(isReaver = true))
    assert( ! banned(nearestStaticTiles = Double.PositiveInfinity))
    // StaticCommit precedence (review fix): a crippled melee hull
    // inside the 2.5-tile commit band (here 1.0 tile) is still in
    // the standoff band numerically, but the commit owns the kill;
    // the standoff must not turn it into Flee.
    assert(FightOrFlee.staticCommitTiles == 2.5)
    assert(FightOrFlee.staticCommitApplies(isMeleeWarrior = true, nearestStaticTiles = 1.0, totalHp = 40))
    assert(banned(nearestStaticTiles = 1.0))
    assert( ! banned(nearestStaticTiles = 1.0, staticCommitted = true))
    assert( ! banned(nearestStaticTiles = 5.0, staticCommitted = true))
    assert(banned(nearestStaticTiles = 5.0))
    // Zealot weak band (owner order 2026-12-31, merged verdict):
    // zealots under the 130/3.0 ban lines retreat from the
    // standoff band only when dragoons are under forty percent
    // of the pack; at forty percent the pack contains (no
    // standoff for the blade - dragoons shell, blades screen).
    // Non-zealots keep the classic 125/2.5 standoff regardless.
    assert(banned(isZealot = true, dragoonShare = 0.39, armyStrengthUnits = 130.0, combatEval = 3.0))
    assert( ! banned(isZealot = true, dragoonShare = 0.40, armyStrengthUnits = 130.0, combatEval = 3.0))
    assert( ! banned(isZealot = true, dragoonShare = 0.39, armyStrengthUnits = 130.1, combatEval = 3.0))
    assert( ! banned(isZealot = true, dragoonShare = 0.39, armyStrengthUnits = 130.0, combatEval = 3.1))
    assert(banned(isZealot = true, dragoonShare = 0.80, armyStrengthUnits = 125.0, combatEval = 2.5) == false)
    assert(banned(dragoonShare = 0.80))
  }

  test("once the static standoff fires, the retreat latches until fifteen tiles clear (owner order 2027-01-01)") {
    // Steamhammer trace f13013+: at the sunken band the pack
    // yo-yoed Push<->Retreat for 600+ frames (154 died f13816) -
    // Push legs walked back into band edge shots, Retreat legs
    // stepped out, neither fighting nor leaving. Entry is the
    // standoff verdict itself; the latch holds the retreat (no
    // attack, no Push back in) until the nearest static defense
    // stands past fifteen tiles.
    assert(FightOrFlee.staticRetreatReleaseTiles == 15.0)
    assert( ! FightOrFlee.staticRetreatReleaseApplies(15.0))
    assert(FightOrFlee.staticRetreatReleaseApplies(15.01))
    assert(FightOrFlee.staticRetreatReleaseApplies(Double.PositiveInfinity))
    def latched(unitId: Int, standoffNow: Boolean, nearestStaticTiles: Double): Boolean =
      FightOrFlee.staticRetreatLatched(unitId, standoffNow, nearestStaticTiles)
    assert(latched(9101, standoffNow = true, nearestStaticTiles = 8.0))
    assert(latched(9101, standoffNow = false, nearestStaticTiles = 12.0))
    assert(latched(9101, standoffNow = false, nearestStaticTiles = 15.0))
    assert( ! latched(9101, standoffNow = false, nearestStaticTiles = 15.01))
    assert( ! latched(9101, standoffNow = false, nearestStaticTiles = 12.0))
    assert( ! latched(9102, standoffNow = false, nearestStaticTiles = 12.0))
    assert(latched(9101, standoffNow = true, nearestStaticTiles = 9.0))
  }

  test("in PvP/PvT an enemy at the main choke forbids retreat (owner order 2026-12-28)") {
    // PurpleWave early loss: the army retreated while the enemy
    // stood at our main choke. The line is geographic, not a
    // trade read: nearest enemy combat unit within
    // (main -> main choke distance + 1 tile) of the main base
    // heart means no Retreat - race (Protoss/Terran), hull and
    // army size do not matter, but a missing choke read or a
    // non-warrior hull never fires it.
    def holds(enemyIsProtossOrTerran: Boolean = true, enemyDist: Double = 10.0,
              chokeDist: Double = 12.0, isWarrior: Boolean = true, unitDist: Double = 10.0): Boolean =
      FightOrFlee.homeLastLineRangedApplies(isWarrior, enemyIsProtossOrTerran, unitDist, enemyDist, chokeDist)
    assert(FightOrFlee.homeLastLineMarginTiles == 1.0)
    assert(holds())
    assert(holds(enemyDist = 13.0))            // exactly choke + margin holds
    assert(holds(enemyDist = 0.0))             // inside the base itself
    assert( ! holds(enemyDist = 13.1))         // one step past the margin releases
    assert( ! holds(enemyIsProtossOrTerran = false))
    assert( ! holds(isWarrior = false))
    assert( ! holds(chokeDist = Double.PositiveInfinity))
    assert( ! holds(enemyDist = Double.PositiveInfinity))
    // Locality (review fix): a hull far from main is not drafted
    // into the home line by an enemy poking our choke.
    assert(holds(unitDist = 13.0))
    assert( ! holds(unitDist = 13.1))
    assert( ! holds(unitDist = 60.0))
  }

  test("one fleeing warrior pulls the whole squad out of a PvP choke") {
    // Owner order 2026-12-25: centroid inside ten tiles of the choke
    // center in PvP, at least one squad warrior already in Flee -
    // back units stop pushing into the blocked lane and leave too.
    def holds(enemyIsProtoss: Boolean = true, centroidToChokeTiles: Double = 9.9, retreatingWarriors: Int = 1): Boolean =
      FightOrFlee.squadChokeRetreatApplies(enemyIsProtoss, centroidToChokeTiles, retreatingWarriors)
    assert(FightOrFlee.squadChokeRetreatTiles == 10.0)
    assert(holds())
    assert(holds(centroidToChokeTiles = 0.0, retreatingWarriors = 4))
    assert( ! holds(centroidToChokeTiles = 10.0))
    assert( ! holds(centroidToChokeTiles = 25.0))
    assert( ! holds(retreatingWarriors = 0))
    assert( ! holds(enemyIsProtoss = false))
  }

  test("the lagging reaver, not the nearest, carries the cohesion pull") {
    // Review fix: reavers at 2 and 12 tiles - the nearest read saw
    // nobody lagging and the 12-tile hull fought on alone.
    assert(FightOrFlee.laggingReaverDistance(Seq(2.0, 12.0)).contains(12.0))
    assert(FightOrFlee.laggingReaverDistance(Seq(6.0, 12.0, 18.0)).contains(18.0))
    assert(FightOrFlee.laggingReaverDistance(Seq(2.0, 25.0)).isEmpty)
    assert(FightOrFlee.laggingReaverDistance(Seq.empty).isEmpty)
    // hysteresis: release only a full tile past the entry band
    assert(FightOrFlee.reaverCohesionReleases(4.0))
    assert(FightOrFlee.reaverCohesionReleases(21.0))
    assert( ! FightOrFlee.reaverCohesionReleases(5.0))
    assert( ! FightOrFlee.reaverCohesionReleases(20.0))
    assert( ! FightOrFlee.reaverCohesionReleases(12.0))
  }

  test("after a retreat, re-engagement waits for combatEval past seven (owner order 2027-01-02)") {
    // Steamhammer trace f12111-12182: zealots cycled
    // Retreat (CE ~1.0) -> WorkerGuard Approach/Chase ->
    // Retreat with zero swings landed - every true-decide
    // (WorkerGuard/MeleeParity) flipped the hull back into
    // fire alone. Owner rule: once retreating, do not attack
    // again until combatEval > 7 (a crushing local edge) -
    // retreat and re-attack are decided as one verdict.
    assert(FightOrFlee.reengageEvalLine == 7.0)
    assert( ! FightOrFlee.reengageAllowed(combatEval = 7.0, wasRetreating = true))
    assert(FightOrFlee.reengageAllowed(combatEval = 7.01, wasRetreating = true))
    assert(FightOrFlee.reengageAllowed(combatEval = 20.0, wasRetreating = true))
    assert( ! FightOrFlee.reengageAllowed(combatEval = 1.0, wasRetreating = true))
    // never retreated: judgment owns the hull as before
    assert(FightOrFlee.reengageAllowed(combatEval = 1.0, wasRetreating = false))
    assert(FightOrFlee.reengageAllowed(combatEval = 0.0, wasRetreating = false))
  }

  test("never-retreat roster covers committed and rich-scale hulls (review fix 2027-01-02)") {
    // Slice-2 review: Committed (gate-exempt) and RichHold
    // (retreatScale == 0) decides were missing from
    // holdsGround - both could be latch/stamp/standoff-flipped
    // into Flee by Combat side-doors despite hard decides.
    def roster(committed: Boolean = false, richScaleZero: Boolean = false): Boolean =
      FightOrFlee.neverRetreatRosterApplies(committed, richScaleZero)
    assert( ! roster())
    assert(roster(committed = true))
    assert(roster(richScaleZero = true))
  }

  test("gate vintage is the label vintage and hard holds carry the gate (review fix 2027-01-02)") {
    // The re-engagement gate read battle-pool combatEval (384px)
    // while CrushingEvalHold reads the global label pool (480px)
    // - cross-cliff hulls read 9 global / 1.2 battle: hold
    // suppressed, hard-hold Walk clears the gate next frame.
    // Gate now reads combatEvalGlobal; wasRetreating also true
    // across a hard-hold Walk frame.
    assert(FightOrFlee.reengageEvalLine == 7.0)
    assert( ! FightOrFlee.reengageAllowedGlobal(combatEvalGlobal = 7.0, wasRetreating = true))
    assert(FightOrFlee.reengageAllowedGlobal(combatEvalGlobal = 7.01, wasRetreating = true))
    assert( ! FightOrFlee.reengageAllowedGlobal(combatEvalGlobal = 6.0, wasRetreating = true))
    def wr(lastIsFlee: Boolean = false, lastIsWalk: Boolean = false, hardHold: Boolean = false): Boolean =
      FightOrFlee.wasRetreatingApplies(lastIsFlee, lastIsWalk, hardHold)
    assert( ! wr())
    assert(wr(lastIsFlee = true))
    assert( ! wr(lastIsWalk = true))
    assert(wr(lastIsWalk = true, hardHold = true))
  }

  test("baseless hold is gate-exempt like the other committed stands (review fix 2027-01-02)") {
    // BaselessHold is functionally CantFlee (retreat on a
    // baseless map loses outright) but was not in the gate
    // exemption set - a retreating baseless hull at eval <= 7
    // got its hold suppressed into estimation/Flee.
    assert(FightOrFlee.gateExempt("BaselessHold"))
    assert(FightOrFlee.gateExempt("CantFlee"))
    assert(FightOrFlee.gateExempt("Static"))
    assert(FightOrFlee.gateExempt("Committed"))
    assert( ! FightOrFlee.gateExempt("WorkerGuard"))
    assert( ! FightOrFlee.gateExempt("MeleeParity"))
    assert( ! FightOrFlee.gateExempt("Yes"))
  }

  test("acceptance: re-engagement gate lifecycle (2027-01-02)") {
    // never retreated: free at any eval
    assert(FightOrFlee.reengageAllowedGlobal(combatEvalGlobal = 0.0, wasRetreating = false))
    // retreating: only crushing global eval releases
    assert( ! FightOrFlee.reengageAllowedGlobal(combatEvalGlobal = 3.0, wasRetreating = true))
    assert( ! FightOrFlee.reengageAllowedGlobal(combatEvalGlobal = 7.0, wasRetreating = true))
    assert(FightOrFlee.reengageAllowedGlobal(combatEvalGlobal = 7.5, wasRetreating = true))
    // hard-hold Walk carries the gate; plain Walk does not
    assert(FightOrFlee.wasRetreatingApplies(lastIsFlee = false, lastIsWalk = true, hardHold = true))
    assert( ! FightOrFlee.wasRetreatingApplies(lastIsFlee = false, lastIsWalk = true, hardHold = false))
    assert(FightOrFlee.wasRetreatingApplies(lastIsFlee = true, lastIsWalk = false, hardHold = false))
  }

  test("acceptance: gate exemption set is closed (2027-01-02)") {
    // exactly the four committed stands; every attack verdict
    // (WorkerGuard/MeleeParity/Yes/judgment) stays gated
    for (d <- Seq("CantFlee", "Static", "Committed", "BaselessHold"))
      assert(FightOrFlee.gateExempt(d), d)
    for (d <- Seq("WorkerGuard", "MeleeParity", "DragoonKite", "Yes", "No", "ReaverHold", ""))
      assert( ! FightOrFlee.gateExempt(d), d)
  }
}
