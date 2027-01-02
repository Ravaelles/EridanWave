package Micro.Actions.Combat.Decisionmaking

import Mathematics.Points.Pixel
import Micro.Agency.DestinationStack
import org.scalatest.funsuite.AnyFunSuite

class CombatFormationSettleSuite extends AnyFunSuite {

  test("formation holds until latched pack contact, with no strength term") {
    assert(DestinationStack.formationBreakStreakFrames == 12.0)
    assert(Combat.shouldSettleFormation(packEngagedLatched = false, settlingFrames = 0.0))
    assert( ! Combat.shouldSettleFormation(packEngagedLatched = true, settlingFrames = 0.0))
    // Settle timeout (owner order 2026-12-27): dressing without
    // sustained contact releases after eight seconds instead of
    // holding the pack dressed forever.
    assert(Combat.settleMaxFrames == 192.0)
    assert(Combat.shouldSettleFormation(packEngagedLatched = false, settlingFrames = 191.0))
    assert( ! Combat.shouldSettleFormation(packEngagedLatched = false, settlingFrames = 192.0))
    assert( ! Combat.shouldSettleFormation(packEngagedLatched = false, settlingFrames = 5000.0))
  }

  test("settle clock ticks only inside the settle posture and restarts after long pauses (owner order 2026-12-27)") {
    assert(Combat.settleGapResetFrames == 48.0)
    // first tick of an episode seeds the clock at zero
    assert(Combat.nextSettleFrames(accum = 0.0, lastTickFrame = Int.MinValue, frame = 100, settlingPosture = true, resetEpisode = false) == ((0.0, 100)))
    // sustained posture accumulates frame deltas
    assert(Combat.nextSettleFrames(accum = 0.0, lastTickFrame = 100, frame = 130, settlingPosture = true, resetEpisode = false) == ((30.0, 130)))
    // same-frame re-evaluation never double-counts
    assert(Combat.nextSettleFrames(accum = 30.0, lastTickFrame = 130, frame = 130, settlingPosture = true, resetEpisode = false) == ((30.0, 130)))
    // outside the posture (march, retreat) the clock pauses AND
    // advances its tick, so the paused gap is never charged to
    // the budget on resume (review fix: freezing the tick spent
    // up to 48f of dressing time in marches)
    assert(Combat.nextSettleFrames(accum = 30.0, lastTickFrame = 130, frame = 140, settlingPosture = false, resetEpisode = false) == ((30.0, 140)))
    // resuming right after a pause charges only the post-pause delta
    assert(Combat.nextSettleFrames(accum = 30.0, lastTickFrame = 140, frame = 150, settlingPosture = true, resetEpisode = false) == ((40.0, 150)))
    // a gap of exactly the reset bound still accumulates...
    assert(Combat.nextSettleFrames(accum = 30.0, lastTickFrame = 130, frame = 178, settlingPosture = true, resetEpisode = false) == ((78.0, 178)))
    // ...but a pause longer than it starts a fresh episode instead of expiring on resume
    assert(Combat.nextSettleFrames(accum = 190.0, lastTickFrame = 130, frame = 179, settlingPosture = true, resetEpisode = false) == ((0.0, 179)))
    // latched contact resets the episode outright (squad rotation
    // deliberately does not - see updateSettleClock)
    assert(Combat.nextSettleFrames(accum = 190.0, lastTickFrame = 130, frame = 131, settlingPosture = true, resetEpisode = true) == ((0.0, Int.MinValue)))
  }

  test("ranged hulls stick to their slots until an enemy is inside weapon range plus half a tile (owner order 2026-12-29)") {
    // The dress posture: with a formation assigned and nothing
    // hittable within reach + 0.5 tiles, the hull travels to its
    // slot (travelToStation) instead of attack-order charging -
    // the pack forms first, contact comes to the line. Melee
    // closes regardless (its duel IS the close); slotless hulls
    // have nothing to stick to.
    def holds(isMelee: Boolean, hasFormation: Boolean, edgePx: Double, dressedWaitFrames: Int = 0): Boolean =
      Combat.slotHoldUntilContactApplies(isMelee, hasFormation, edgePx, rangeAgainstNearestPx = 192.0, dressedWaitFrames = dressedWaitFrames)
    assert(Combat.slotContactMarginPx == 16.0)
    assert(holds(isMelee = false, hasFormation = true, edgePx = 300.0))
    assert(holds(isMelee = false, hasFormation = true, edgePx = Double.PositiveInfinity))
    // boundary: exactly reach + margin is contact, charge owns it
    assert( ! holds(isMelee = false, hasFormation = true, edgePx = 208.0))
    assert(holds(isMelee = false, hasFormation = true, edgePx = 209.0))
    assert( ! holds(isMelee = false, hasFormation = true, edgePx = 100.0))
    assert( ! holds(isMelee = true, hasFormation = true, edgePx = 300.0))
    assert( ! holds(isMelee = false, hasFormation = false, edgePx = 300.0))
    // Dressed-wait timeout (owner order 2026-12-30, Steamhammer
    // choke trace: dressed hulls waited ~1555 frames in
    // travelToStation while the enemy held beyond the choke):
    // a hull dressed on its slot with no enemy entering the
    // band for over ten seconds releases to charge - the pack
    // pushes through instead of waiting forever.
    assert(Combat.slotHoldMaxFrames == 240)
    assert(holds(isMelee = false, hasFormation = true, edgePx = 300.0, dressedWaitFrames = 240))
    assert( ! holds(isMelee = false, hasFormation = true, edgePx = 300.0, dressedWaitFrames = 241))
    assert( ! holds(isMelee = false, hasFormation = true, edgePx = 300.0, dressedWaitFrames = 5000))
  }

  test("an undefended building in weapon reach breaks formation; anything shooting back does not") {
    // Review fix 2026-12-25 (HaoPan trace f25424+): dragoons cycled
    // Push/Settle around enemy buildings forever - pack contact
    // never latches against masonry that cannot shoot, so the
    // settle hold never released and slots kept shuffling.
    assert(Combat.breakFormationForBuilding(isBuilding = true, attacksGround = false, pixelsToGetInRange = 0.0))
    assert(Combat.breakFormationForBuilding(isBuilding = true, attacksGround = false, pixelsToGetInRange = -40.0))
    assert( ! Combat.breakFormationForBuilding(isBuilding = true, attacksGround = false, pixelsToGetInRange = 1.0))
    assert( ! Combat.breakFormationForBuilding(isBuilding = true, attacksGround = true, pixelsToGetInRange = -40.0))
    assert( ! Combat.breakFormationForBuilding(isBuilding = false, attacksGround = false, pixelsToGetInRange = -40.0))
  }

  test("a building in weapon reach commits the hull - no slot pull between swings (owner order 2026-12-27)") {
    // Crona f24330: zealots swung at a lone building, slot travel
    // dragged them off during cooldown, swung again - forever.
    assert(Combat.buildingCommitApplies(isBuilding = true, inRangeToAttack = true))
    assert( ! Combat.buildingCommitApplies(isBuilding = true, inRangeToAttack = false))
    assert( ! Combat.buildingCommitApplies(isBuilding = false, inRangeToAttack = true))
    assert( ! Combat.buildingCommitApplies(isBuilding = false, inRangeToAttack = false))
  }

  test("an issued attack order owns the hull: no same-frame slot pull (UMS mirror trace 2027-01-01)") {
    // ZealDrag mirror DEATHWATCH: DuelCommit->Push alternated
    // AttackUnit/Move orders every cooldown, the slot pull
    // overwriting the just-issued attack in Commander (last
    // decision wins) - zealots died without swinging.
    assert( ! Combat.slotPullApplies(attacked = true, buildingCommit = false, slotReached = false))
    assert( ! Combat.slotPullApplies(attacked = true, buildingCommit = true, slotReached = true))
    assert(Combat.slotPullApplies(attacked = false, buildingCommit = false, slotReached = false))
    assert( ! Combat.slotPullApplies(attacked = false, buildingCommit = true, slotReached = false))
    assert( ! Combat.slotPullApplies(attacked = false, buildingCommit = false, slotReached = true))
  }

  test("a duel-registered melee target breaks formation to charge (UMS Zeal_v_Zeal trace 2027-01-01)") {
    // Zeal_v_Zeal DEFEAT k5/l16: DuelCommit registered the foe,
    // then pushThrough/slot travel kept cancelling the attack
    // chase with Move orders - zealots died unswung in a brawl.
    // A duel-owned target inside the revocation ring charges.
    def brk(duelOwned: Boolean = true, isMelee: Boolean = true, edgeTiles: Double = 2.0): Boolean =
      Combat.duelBreakApplies(duelOwned, isMelee, edgeTiles)
    assert(Combat.duelBreakTiles == 3.0)
    assert(brk())
    assert(brk(edgeTiles = 3.0))
    assert( ! brk(edgeTiles = 3.01))
    assert( ! brk(duelOwned = false))
    assert( ! brk(isMelee = false))
  }

  test("mean distance over the pack is empty-as-infinity") {
    assert(Combat.meanDistancePx(Seq.empty) == Double.PositiveInfinity)
    assert(Combat.meanDistancePx(Seq(100.0)) == 100.0)
    assert(Combat.meanDistancePx(Seq(100.0, 200.0, 300.0)) == 200.0)
  }

  test("slot pull grows with distance, doubles for front outliers, stands down only at combatEval 9.5") {
    assert(Combat.slotPullBaseWeight == 4.0)
    assert(Combat.slotPullBreakCombatEval == 9.5)
    // at the slot: base weight, no growth, no bonus
    assert(Combat.slotPullWeight(slotDistancePx = 0.0, enemyDistancePx = 1000.0, squadAverageEnemyDistancePx = 1000.0, combatEval = 1.0) == 4.0)
    // growth with distance (tiles), capped at eight tiles
    val w1 = Combat.slotPullWeight(slotDistancePx = 32.0, enemyDistancePx = 1000.0, squadAverageEnemyDistancePx = 1000.0, combatEval = 1.0)
    val w4 = Combat.slotPullWeight(slotDistancePx = 128.0, enemyDistancePx = 1000.0, squadAverageEnemyDistancePx = 1000.0, combatEval = 1.0)
    val w8 = Combat.slotPullWeight(slotDistancePx = 256.0, enemyDistancePx = 1000.0, squadAverageEnemyDistancePx = 1000.0, combatEval = 1.0)
    val w20 = Combat.slotPullWeight(slotDistancePx = 640.0, enemyDistancePx = 1000.0, squadAverageEnemyDistancePx = 1000.0, combatEval = 1.0)
    assert(w4 > w1 && w1 > 4.0)
    assert(w20 == w8, "growth caps at eight tiles")
    // front outlier: more than twice as close to the enemy as the pack average
    val plain = Combat.slotPullWeight(slotDistancePx = 128.0, enemyDistancePx = 400.0, squadAverageEnemyDistancePx = 500.0, combatEval = 1.0)
    val front = Combat.slotPullWeight(slotDistancePx = 128.0, enemyDistancePx = 249.0, squadAverageEnemyDistancePx = 500.0, combatEval = 1.0)
    assert(front == plain * 2.0)
    // no combatEval exception below 9.5; full stand-down at 9.5
    assert(Combat.slotPullWeight(slotDistancePx = 256.0, enemyDistancePx = 100.0, squadAverageEnemyDistancePx = 1000.0, combatEval = 9.49) > 4.0)
    assert(Combat.slotPullWeight(slotDistancePx = 256.0, enemyDistancePx = 100.0, squadAverageEnemyDistancePx = 1000.0, combatEval = 9.5) == 1.0)
    // unknown enemy distance (infinity) never triggers the front bonus
    assert(Combat.slotPullWeight(slotDistancePx = 0.0, enemyDistancePx = Double.PositiveInfinity, squadAverageEnemyDistancePx = Double.PositiveInfinity, combatEval = 1.0) == 4.0)
  }

  test("engaged streak accumulates sustained contact and decays on flicker") {
    // first contact frame seeds the streak at 0 (latched at >= 12)
    assert(DestinationStack.nextEngagedStreak(streak = 0.0, lastEvalFrame = -1, frame = 26, engagedNow = true) == ((0.0, 26)))
    // sustained contact accumulates frame deltas
    assert(DestinationStack.nextEngagedStreak(streak = 0.0, lastEvalFrame = 26, frame = 31, engagedNow = true) == ((5.0, 31)))
    assert(DestinationStack.nextEngagedStreak(streak = 5.0, lastEvalFrame = 31, frame = 43, engagedNow = true) == ((17.0, 43)))
    // same-frame re-evaluation never double-counts
    assert(DestinationStack.nextEngagedStreak(streak = 5.0, lastEvalFrame = 31, frame = 31, engagedNow = true) == ((5.0, 31)))
    // contact flicker DECAYS the streak by elapsed frames instead
    // of resetting it (owner order 2026-12-27): one gap frame at
    // the visibility edge costs one frame of streak, not all of it.
    assert(DestinationStack.nextEngagedStreak(streak = 5.0, lastEvalFrame = 31, frame = 32, engagedNow = false) == ((4.0, 32)))
    // a long silent gap still drains the streak to zero
    assert(DestinationStack.nextEngagedStreak(streak = 17.0, lastEvalFrame = 43, frame = 200, engagedNow = false) == ((0.0, 200)))
    // resume after a flicker: only the single-frame delta accrues
    assert(DestinationStack.nextEngagedStreak(streak = 4.0, lastEvalFrame = 32, frame = 33, engagedNow = true) == ((5.0, 33)))
  }

  test("zealots only fall back against speedlings at two-to-one local superiority") {
    // UMS 2Zeal_v_LingUp (owner order 2026-12-24): at parity the
    // zealot-vs-speedling Fallback transition fired on ANY adjacent
    // ling - one potshot per ~28f cycle, retreat through every
    // cooldown, dead alone while its mate fell back elsewhere. The
    // step-back potshot cycle is anti-surround behavior for swarms;
    // at parity the zealot should simply fight.
    assert(Combat.zealotFallbackApplies(speedlingsInRange = 1, friendlyMelee = 1) == false)
    assert(Combat.zealotFallbackApplies(speedlingsInRange = 2, friendlyMelee = 2) == false)
    assert(Combat.zealotFallbackApplies(speedlingsInRange = 3, friendlyMelee = 2) == false)
    assert(Combat.zealotFallbackApplies(speedlingsInRange = 4, friendlyMelee = 2))
    // a lone zealot vs two lings still wins the straight trade -
    // the step-back cycle is anti-swarm behavior, needs a real swarm
    assert(Combat.zealotFallbackApplies(speedlingsInRange = 2, friendlyMelee = 1) == false)
    assert(Combat.zealotFallbackApplies(speedlingsInRange = 8, friendlyMelee = 3))
    assert(Combat.zealotFallbackApplies(speedlingsInRange = 1, friendlyMelee = 0) == false)
  }

  test("approach attack orders only apply to closable targets (kite-chase fix)") {
    // Review fix 2026-12-27 (PurpleWave traces): a same-speed target
    // kiting straight away never closes under attack orders - the
    // hull circles after it for minutes. Attack only when closable.
    def applies(distPx: Double = 300.0, weaponRangePx: Double = 192.0, sightPx: Double = 320.0,
                visible: Boolean = true, away: Boolean = false, asFast: Boolean = false, centerDistPx: Double = -1.0): Boolean =
      Combat.approachAttackApplies(distPx, if (centerDistPx < 0) distPx else centerDistPx, weaponRangePx, sightPx, visible, away, asFast)
    // dragoon mirror chase: 300px out, fleeing away at equal speed
    assert( ! applies(distPx = 216.0, away = true, asFast = true))
    assert( ! applies(distPx = 482.0, away = true, asFast = true))
    // closing geometry resumes the attack order
    assert(applies(distPx = 216.0, away = false, asFast = true))
    assert(applies(distPx = 482.0, away = false, asFast = true))
    // slower target is ran down
    assert(applies(distPx = 482.0, away = true, asFast = false))
    // already inside weapon reach it fires regardless (volley trade)
    assert(applies(distPx = 192.0, away = true, asFast = true))
    assert( ! applies(distPx = 193.0, away = true, asFast = true))
    // Min-range blind spot (review fix): inside the weapon's minimum
    // range an attack order can never fire - not closable even when
    // already "in reach" by the max-range read.
    assert( ! Combat.approachAttackApplies(distPx = 10.0, centerDistPx = 10.0, weaponRangePx = 192.0, sightPx = 320.0,
      targetVisible = true, targetMovingAway = true, targetAtLeastAsFast = true, minRangePx = 32.0))
    assert(Combat.approachAttackApplies(distPx = 33.0, centerDistPx = 33.0, weaponRangePx = 192.0, sightPx = 320.0,
      targetVisible = true, targetMovingAway = true, targetAtLeastAsFast = true, minRangePx = 32.0))
    // unseen memory beyond sight: march to terminus instead
    assert( ! applies(distPx = 1468.0, visible = false, away = false, asFast = false))
    // sight is CENTER-based: edge inside sight but center past it
    // still counts as unseen (review fix)
    assert( ! applies(distPx = 300.0, centerDistPx = 340.0, sightPx = 320.0, visible = false, away = false, asFast = false))
    assert(applies(distPx = 300.0, centerDistPx = 320.0, sightPx = 320.0, visible = false, away = false, asFast = false))
    assert(applies(distPx = 300.0, visible = false, away = false, asFast = false))
  }

  test("an isolated winning duel commits the melee hull to the swing") {
    // Owner order 2026-12-24: a melee warrior with more than 20
    // total HP, weapon essentially ready (cooldown <= 2),
    // combatEval >= 1.0, exactly one melee enemy within 3 tiles
    // (and it within 2), weaker than us - attack that enemy
    // instead of judgment-cycling around it.
    def duel(melee: Boolean = true, hp: Int = 100, cooldown: Int = 2, eval: Double = 1.0, within3: Int = 1, within2: Int = 1, enemyHp: Int = 35,
             shieldWound: Int = 99, strongestEnemyHp: Int = -1, isDarkTemplar: Boolean = false,
             ranged: Int = 0, outruns: Boolean = false) =
      Combat.duelCommitApplies(isMeleeWarrior = melee, totalHp = hp, shieldWound = shieldWound, cooldownLeft = cooldown, combatEval = eval,
        meleeEnemiesWithin3 = within3, meleeEnemiesWithin2 = within2, weakestEnemyHp = enemyHp,
        strongestEnemyHp = if (strongestEnemyHp < 0) enemyHp else strongestEnemyHp,
        isDarkTemplar = isDarkTemplar, rangedThreatsInRange = ranged, victimOutruns = outruns)
    assert(duel())
    assert(duel(cooldown = 0, eval = 9.5, within3 = 1, within2 = 1, enemyHp = 99))
    assert( ! duel(melee = false))
    // Dark Templars exempt (owner order 2026-12-26): their own
    // brain gates every engagement; the generic duel produced
    // walk/retreat/Unstick oscillation around defenders.
    assert( ! duel(isDarkTemplar = true))
    assert( ! duel(hp = 160, shieldWound = 0, cooldown = 0, eval = 5.0, within3 = 2, within2 = 2, enemyHp = 20, strongestEnemyHp = 20, isDarkTemplar = true))
    assert( ! duel(hp = 20))
    assert( ! duel(cooldown = 3))
    assert( ! duel(eval = 0.99))
    assert( ! duel(within3 = 2))
    assert( ! duel(within2 = 0))
    assert( ! duel(within3 = 0, within2 = 0))
    assert( ! duel(enemyHp = 100))
    assert( ! duel(enemyHp = 150))
    // Ranged isolation + closability (review fix 2026-12-27, Hao
    // Pan trace: no-speed zealot duel-claimed under vulture fire,
    // detached, died): a ranged enemy bearing on the duelist or a
    // faster fleeing victim breaks both duel branches.
    assert( ! duel(ranged = 1))
    assert( ! duel(shieldWound = 0, eval = 2.0, within3 = 2, within2 = 2, enemyHp = 20, strongestEnemyHp = 20, ranged = 1))
    assert( ! duel(outruns = true))
    assert( ! duel(shieldWound = 0, eval = 2.0, within3 = 2, within2 = 2, enemyHp = 20, strongestEnemyHp = 20, outruns = true))
    // Shielded variant (owner order 2026-12-24): shields essentially
    // whole (wound <= 2) plus a ready swing and combatEval strictly
    // past 1.0 extends the duel to TWO weaker melee enemies inside
    // 2 tiles - our totalHp above every one of them.
    assert(duel(hp = 160, shieldWound = 2, cooldown = 2, eval = 1.5, within3 = 2, within2 = 2, enemyHp = 35, strongestEnemyHp = 35))
    assert(duel(hp = 160, shieldWound = 0, cooldown = 0, eval = 10.0, within3 = 2, within2 = 2, enemyHp = 20, strongestEnemyHp = 159))
    assert( ! duel(hp = 160, shieldWound = 3, cooldown = 2, eval = 1.5, within3 = 2, within2 = 2))
    assert( ! duel(hp = 160, shieldWound = 2, cooldown = 2, eval = 1.0, within3 = 2, within2 = 2))
    assert( ! duel(hp = 160, shieldWound = 2, cooldown = 3, eval = 1.5, within3 = 2, within2 = 2))
    assert( ! duel(hp = 160, shieldWound = 2, cooldown = 2, eval = 1.5, within3 = 3, within2 = 3))
    assert( ! duel(hp = 160, shieldWound = 2, cooldown = 2, eval = 1.5, within3 = 2, within2 = 2, strongestEnemyHp = 160))
    assert( ! duel(melee = false, hp = 160, shieldWound = 2, cooldown = 2, eval = 1.5, within3 = 2, within2 = 2))
    // Review fix: reinforcements inside the 3-tile ring veto the
    // shielded duel too - two inside 2 plus two more at 2-3 tiles is
    // a pack fight, not a duel (the within-3 count was never read).
    assert( ! duel(hp = 160, shieldWound = 0, cooldown = 2, eval = 1.5, within3 = 4, within2 = 2, enemyHp = 35, strongestEnemyHp = 35))
    assert( ! duel(hp = 160, shieldWound = 0, cooldown = 2, eval = 1.5, within3 = 3, within2 = 1, enemyHp = 35, strongestEnemyHp = 35))
  }

  test("a duel registration revokes on target death, isolation loss, ranged fire or outrun") {
    // Owner order 2026-12-27 (Crona trace f11447 mass hang): the
    // old revocation read only ranged/outrun, so a dead or departed
    // target pinned Combat at the stale pixel forever.
    def revoked(ranged: Int = 0, outruns: Boolean = false, alive: Boolean = true, within3: Int = 1, shaped: Boolean = true, reachable: Boolean = true) =
      Combat.duelRevoked(rangedThreatsInRange = ranged, victimOutruns = outruns, targetAlive = alive,
        meleeEnemiesWithin3 = within3, targetMeleeShaped = shaped, targetReachable = reachable)
    assert(revoked(alive = false))
    assert(revoked(within3 = 0))
    assert(revoked(ranged = 1))
    assert(revoked(outruns = true))
    // Terrain-barrier term (Crona f4595): near through a cliff is
    // not reachable - the registration must not pin the hull.
    assert(revoked(reachable = false))
    assert( ! revoked())
    assert( ! revoked(within3 = 2))
    // Non-melee-shaped registrations (Target.choose picks) are
    // never duel-revoked, whatever their state.
    assert( ! revoked(alive = false, shaped = false))
    assert( ! revoked(ranged = 3, shaped = false))
    // Provenance (review fix Major 5): only this brain's own recorded
    // registration may be revoked - other brains' targets never match.
    assert(Combat.duelProvenanceMatches(Some(9), 9))
    assert( ! Combat.duelProvenanceMatches(Some(8), 9))
    assert( ! Combat.duelProvenanceMatches(None, 9))
  }

  test("walk routes via tile path only across a terrain barrier, not on open ground") {
    // Owner order 2026-12-27 (Crona formation crawl): direct BW
    // move orders wedge the pack at mineral/cliff edges.
    assert(Combat.walkNeedsTilePath(destTraversable = false, travellingPx = 100.0, centerPx = 100.0))
    assert(Combat.walkNeedsTilePath(destTraversable = true, travellingPx = 200.0, centerPx = 100.0))
    assert( ! Combat.walkNeedsTilePath(destTraversable = true, travellingPx = 164.0, centerPx = 100.0))
    assert( ! Combat.walkNeedsTilePath(destTraversable = true, travellingPx = 100.0, centerPx = 100.0))
    assert( ! Combat.walkNeedsTilePath(destTraversable = true, travellingPx = 50.0, centerPx = 100.0))
  }

  test("walk holds inside the two-tile slot deadband instead of chasing slot drift") {
    // Owner order 2026-12-27 (Crona crawl: pack at ~6% speed for
    // 5300 frames chasing live slots creeping with the centroid).
    assert(Combat.walkSlotDeadbandPx == 64.0)
    assert(Combat.walkSlotHeld(0.0))
    assert(Combat.walkSlotHeld(64.0))
    assert( ! Combat.walkSlotHeld(64.1))
    assert( ! Combat.walkSlotHeld(5000.0))
  }

  test("travel arrival: one tile always counts, two tiles count when the hull has stopped (owner order 2026-12-30)") {
    // Iron Bot trace GAME_26FA9038 f25886+: dragoons looped
    // Unstick<->Push at the destroyed enemy base - slots were
    // occupied by mates, hulls sat 20-60px short pushing into
    // the occupant, Unstick stopped them every ~30f, Push
    // resumed into the same body. Arrival semantics: <=1 tile
    // is arrived outright; <=2 tiles is arrived once the hull
    // has not changed pixel for three frames (blocked by the
    // occupant, not en route - a moving hull changes pixel
    // every frame and keeps its slot pull).
    def arrived(distPx: Double, stillFrames: Int): Boolean =
      Combat.travelArrivalApplies(distPx, stillFrames)
    assert(arrived(distPx = 0.0, stillFrames = 0))
    assert(arrived(distPx = 32.0, stillFrames = 0))
    assert(arrived(distPx = 16.0, stillFrames = 0))
    assert( ! arrived(distPx = 33.0, stillFrames = 0))
    assert( ! arrived(distPx = 33.0, stillFrames = 2))
    assert(arrived(distPx = 33.0, stillFrames = 3))
    assert(arrived(distPx = 64.0, stillFrames = 3))
    assert(arrived(distPx = 64.0, stillFrames = 30))
    assert( ! arrived(distPx = 64.1, stillFrames = 30))
    assert( ! arrived(distPx = 200.0, stillFrames = 30))
  }

  test("opening dressing window: formation hulls walk slots for three seconds before engaging (owner order 2026-12-28)") {
    // 15Drag_v_16Drag temp-log: slots teleport at the enemy-mean
    // face flip (~f25) and recede at pack speed; hulls chased them
    // through first contact undressed while eastern hulls
    // Approach-dragged the centroid from f9. Inside the window a
    // formation hull with no enemy in reach walks its slot; an
    // enemy in weapon reach (or packs already in latched contact)
    // always fights; slotless hulls (DTs) are exempt.
    assert(Combat.formationDressFrames == 72)
    def dress(frame: Int = 10, hasFormation: Boolean = true, latched: Boolean = false, inRange: Boolean = false, outmatched: Boolean = false,
              packDressed: Boolean = true, stateBasedHold: Boolean = false): Boolean =
      Combat.dressingWindowApplies(frame, hasFormation, latched, inRange, outmatched, packDressed, stateBasedHold)
    assert(dress())
    assert(dress(frame = 71))
    assert( ! dress(frame = 72))
    assert( ! dress(frame = 200))
    assert( ! dress(hasFormation = false))
    assert( ! dress(latched = true))
    assert( ! dress(inRange = true))
    assert( ! dress(outmatched = true))
    // State-based hold (owner order 2026-12-29, A/B): the 72f
    // clock expires long before contact on wide spawns - the
    // pack charges out of spawn scatter undressed. With the
    // hold armed, the window extends until the pack actually
    // dresses (median station distance inside the deadband);
    // contact (inRange) still exempts instantly.
    assert(dress(frame = 200, packDressed = false, stateBasedHold = true))
    assert(dress(frame = 2000, packDressed = false, stateBasedHold = true))
    assert( ! dress(frame = 200, packDressed = true, stateBasedHold = true))
    assert( ! dress(frame = 200, packDressed = false, stateBasedHold = true, inRange = true))
    assert( ! dress(frame = 200, packDressed = false, stateBasedHold = true, latched = true))
    assert( ! dress(frame = 200, packDressed = false, stateBasedHold = true, outmatched = true))
    assert( ! dress(frame = 200, packDressed = false, stateBasedHold = false))
  }

  test("a walking hull that barely moves for eight seconds past its deadband yields sideways (owner order 2026-12-28)") {
    // PurpleWave trace: a dragoon pair stood in bare Fight/Walk
    // for 832 frames while the army advanced - head-on slot or
    // barrier deadlock, and the Walk leg (unlike Settle) had no
    // timeout at all. The watchdog fires only when BOTH terms
    // hold: displacement under 128px (four tiles) over the window
    // AND the destination still past the slot deadband (a hull
    // dressed at its slot never yields).
    assert(Combat.walkStallFrames == 192)
    assert(Combat.walkStallDisplacementPx == 128.0)
    assert(Combat.walkYieldSidestepPx == 96.0)
    assert(Combat.walkStalled(displacementPx = 0.0, destinationDistPx = 500.0))
    assert(Combat.walkStalled(displacementPx = 127.9, destinationDistPx = 64.1))
    // blob crawl (~48px per window at 0.25px/f) is stalled too -
    // a healthy walk covers ~750px in the window
    assert(Combat.walkStalled(displacementPx = 48.0, destinationDistPx = 2000.0))
    assert( ! Combat.walkStalled(displacementPx = 128.0, destinationDistPx = 500.0))
    assert( ! Combat.walkStalled(displacementPx = 0.0, destinationDistPx = 64.0))
    assert( ! Combat.walkStalled(displacementPx = 0.0, destinationDistPx = 0.0))
    assert( ! Combat.walkStalled(displacementPx = 400.0, destinationDistPx = 5000.0))
    // travelToStation's own per-leg deadband (16px, distinct from
    // the walk leg's 64px - cross-referenced in both docstrings)
    assert(Combat.travelSlotDeadbandPx == 16.0)
    // Sidestep geometry (review fix): geometric-left of travel
    // direction - facing hulls (opposite vectors) part to
    // opposite world sides with no shared counter to desync.
    assert(Combat.walkYieldPerp(dirX = 1.0, dirY = 0.0) == ((0.0, 1.0)))
    assert(Combat.walkYieldPerp(dirX = -1.0, dirY = 0.0) == ((0.0, -1.0)))
    assert(Combat.walkYieldPerp(dirX = 0.0, dirY = 1.0) == ((-1.0, 0.0)))
    // Anchor verdict lifecycle (review fix): unready defers
    // without consuming the judgement; a gap past two windows
    // reseeds instead of judging across it; the first ready
    // frame at/past one window judges.
    assert(Combat.walkAnchorVerdict(anchorFrame = 100, frame = 292, ready = false, hasAnchor = true) == "Defer")
    assert(Combat.walkAnchorVerdict(anchorFrame = 100, frame = 292, ready = true, hasAnchor = false) == "Seed")
    assert(Combat.walkAnchorVerdict(anchorFrame = 100, frame = 200, ready = true, hasAnchor = true) == "Wait")
    assert(Combat.walkAnchorVerdict(anchorFrame = 100, frame = 292, ready = true, hasAnchor = true) == "Judge")
    assert(Combat.walkAnchorVerdict(anchorFrame = 100, frame = 300, ready = true, hasAnchor = true) == "Judge")
    assert(Combat.walkAnchorVerdict(anchorFrame = 100, frame = 485, ready = true, hasAnchor = true) == "Reseed")
  }

  test("a melee warrior farther than six tiles from its nearest dragoon is leashed back to the ball (owner order 2026-12-28)") {
    // E_14:50:45 PurpleWave trace: both zealots in the game
    // stranded 1100+ frames in bare-Fight Walk after retreat
    // latches while the dragoons fought alone - a split army.
    // The leash bound is strict: at exactly six tiles the melee
    // hull is inside the formation's reach and keeps its slot walk.
    // Gates (owner clarification): at least four dragoons alive
    // AND the nearest within twenty tiles - past twenty the
    // dragoon is another battle, not a rendezvous. Generalized
    // to all melee warriors (archons included) same day.
    assert(Combat.meleeLeashTiles == 6.0)
    assert(Combat.meleeLeashHoldTiles == 4.0)
    assert(Combat.meleeLeashMinDragoons == 1)
    assert(Combat.meleeLeashMaxTiles == 20.0)
    def leash(isMeleeWarrior: Boolean = true, dist: Double = 10.0, dragoons: Int = 8,
              hasSingularityCharge: Boolean = true, enemyIsTerran: Boolean = false,
              enemyVultures: Int = 0, isZealot: Boolean = false, shieldWound: Int = 0): Boolean =
      Combat.meleeLeashApplies(isMeleeWarrior, dist, dragoons,
        Combat.meleeLeashBoundTiles(hasSingularityCharge, enemyIsTerran, enemyVultures, isZealot, shieldWound))
    // Without Singularity Charge (dragoon range 192px, two tiles
    // shorter than the upgraded 256px) the leash bound tightens
    // by exactly that range difference (owner order 2026-12-30).
    assert(Combat.meleeLeashNoSingularityDiscountTiles == 2.0)
    assert(Combat.meleeLeashTilesFor(hasSingularityCharge = true) == 6.0)
    assert(Combat.meleeLeashTilesFor(hasSingularityCharge = false) == 4.0)
    assert(leash(dist = 4.1, hasSingularityCharge = false))
    assert( ! leash(dist = 4.0, hasSingularityCharge = false))
    assert( ! leash(dist = 5.0))
    assert(leash(dist = 6.1))
    assert(leash(dist = 20.0))
    // Lone-dragoon remnant still anchors (Monster trace f9150:
    // one dragoon alive, floor 4 silenced the leash entirely
    // while a guard zealot solo-chased hydras and died).
    assert(leash(dist = 10.0, dragoons = 1))
    assert( ! leash(dist = 60.0, dragoons = 3))
    assert( ! leash(dist = 20.1))
    assert( ! leash(dist = 60.0))
    assert( ! leash(dist = 6.0))
    assert( ! leash(dist = 0.0))
    assert( ! leash(isMeleeWarrior = false))
    assert( ! leash(dist = Double.PositiveInfinity))
    // PvT vulture bound (owner order 2027-01-01): against two or
    // more Vultures, a shield-wounded zealot (shieldWound>=5)
    // leashes at 1.8 tiles - tight enough that spider mines and
    // vulture passes cannot peel it off the dragoon ball.
    assert(Combat.meleeLeashVultureBoundTiles == 1.8)
    assert(Combat.meleeLeashVultureMinCount == 2)
    assert(Combat.meleeLeashVultureMinShieldWound == 5)
    assert(Combat.meleeLeashBoundTiles(true, enemyIsTerran = true, enemyVultureCount = 2, isZealot = true, shieldWound = 5) == 1.8)
    assert(Combat.meleeLeashBoundTiles(false, enemyIsTerran = true, enemyVultureCount = 9, isZealot = true, shieldWound = 40) == 1.8)
    assert(Combat.meleeLeashBoundTiles(true, enemyIsTerran = true, enemyVultureCount = 1, isZealot = true, shieldWound = 5) == 6.0)
    assert(Combat.meleeLeashBoundTiles(true, enemyIsTerran = true, enemyVultureCount = 2, isZealot = true, shieldWound = 4) == 6.0)
    assert(Combat.meleeLeashBoundTiles(true, enemyIsTerran = false, enemyVultureCount = 2, isZealot = true, shieldWound = 5) == 6.0)
    assert(Combat.meleeLeashBoundTiles(true, enemyIsTerran = true, enemyVultureCount = 2, isZealot = false, shieldWound = 5) == 6.0)
    assert(leash(dist = 1.9, enemyIsTerran = true, enemyVultures = 2, isZealot = true, shieldWound = 5))
    assert( ! leash(dist = 1.8, enemyIsTerran = true, enemyVultures = 2, isZealot = true, shieldWound = 5))
    assert( ! leash(dist = 2.0, enemyIsTerran = true, enemyVultures = 2, isZealot = true, shieldWound = 4))
  }

  test("the melee leash rendezvous never lands ahead of the dragoon line (owner order 2027-01-01)") {
    // BetaStar trace f8023+/f8650: a guard zealot stood six
    // tiles ahead of the army at the choke, leash-looping
    // WalkToSlot<->MeleeLeash and dying untouched by its own
    // dragoons. Enemy-side hulls rendezvous BEHIND the
    // dragoon (home side by the hold distance); home-side
    // hulls keep the hull-side ring.
    def dest(unitX: Int, unitY: Int, enemyX: Int = 2000, enemyY: Int = 1000): Pixel =
      Combat.meleeLeashDest(Pixel(1000, 1000), Pixel(unitX, unitY), Pixel(enemyX, enemyY), holdTiles = 4.0)
    assert(dest(1400, 1000) == Pixel(872, 1000))
    assert(dest(600, 1000) == Pixel(872, 1000))
    assert(dest(1000, 600) == Pixel(1000, 872))
  }

  test("a warrior more than six tiles behind its pack medoid rallies to the pack (owner order 2026-12-29)") {
    // BetaStar PvP trace GAME_BFAAFAD9 f8248-9932 (sixth report of
    // this defect): dragoons #152/#182 stuck in WalkToSlot for
    // 500-1700 frames while the pack fought without them - the
    // stall watchdog only fires on no-displacement, but a lagger
    // chasing a receding live slot keeps moving without ever
    // arriving. Hard distance rule: farther than six tiles from
    // the medoid AND behind it (arc slots are equidistant from
    // face, so flank dressing never reads as behind) -> rally.
    assert(Combat.packLeashTiles == 6.0)
    assert(Combat.packLeashHoldTiles == 4.0)
    def leash(eligible: Boolean = true, dist: Double = 10.0, behind: Double = 9.0): Boolean =
      Combat.packLeashApplies(eligible, dist, behind)
    assert(leash())
    assert(leash(dist = 10.0, behind = 6.1))
    assert( ! leash(dist = 6.1, behind = 0.5))
    assert( ! leash(dist = 10.0, behind = 6.0))
    assert( ! leash(dist = 6.0))
    assert( ! leash(dist = 0.0, behind = 0.0))
    assert( ! leash(behind = 0.0))            // lateral/flank: dressing, not lagging
    assert( ! leash(behind = -3.0))           // ahead of the medoid: vanguard, not lagger
    assert( ! leash(eligible = false))
    assert( ! leash(dist = Double.PositiveInfinity, behind = 50.0))
    // Flank characterization flipped (review fix 2026-12-29):
    // a wide-arc flanker is >6 tiles from the medoid and
    // epsilon-behind by arc geometry - the kernel must NOT
    // rally it (behind now needs the full six-tile band too).
    assert( ! leash(dist = 8.0, behind = 0.5))
  }

  test("an available in-range target is shot when the designated prey is out of reach (owner order 2026-12-30)") {
    // Steamhammer trace GAME_08EBCA66 unit 223 (Corsair, f9875-
    // 10073): Engage<->ChargeHold oscillation with NO Attack act
    // in the window - the designated prey stayed out of firing
    // reach while a hittable overlord stood in range, and the
    // hull flew past it. Available targets are top priority:
    // the fallback pick is the nearest ready in-range enemy.
    assert(Combat.bestAvailableShotId(Seq((11, 300.0), (22, 120.0), (33, 200.0))).contains(22))
    assert(Combat.bestAvailableShotId(Seq((11, 120.0))).contains(11))
    assert(Combat.bestAvailableShotId(Seq.empty).isEmpty)
  }

  test("a point-blank ready shot fires before the abuse spacing step-off (owner order 2026-12-29)") {
    // Iron Bot trace GAME_04FD82B1 f11435-11635: dragoons circled
    // SCVs/Vultures at <1 tile for ~470 frames without firing -
    // abuse() retreated for spacing FIRST, consuming the very
    // readiness attackIfReady needed, every cycle.
    assert(Combat.abuseShotFirstApplies(threatInOurRange = true, gunReadyAgainstThreat = true))
    assert( ! Combat.abuseShotFirstApplies(threatInOurRange = true, gunReadyAgainstThreat = false))
    assert( ! Combat.abuseShotFirstApplies(threatInOurRange = false, gunReadyAgainstThreat = true))
    assert( ! Combat.abuseShotFirstApplies(threatInOurRange = false, gunReadyAgainstThreat = false))
  }

  test("a healthy dragoon trades in place through cooldown; only the heavily wounded kite (owner order 2026-12-28)") {
    // ZealDrag_v_ZealDrag trace: healthy dragoons repositioned
    // every cooldown (volley waste) - reposition fallthrough was
    // health-blind. Bold hold = NOT (shields at the wounded-kite
    // line AND cooling): shields 80/40 trade, shields 5 cooling
    // kite, shields 5 gun-ready trades.
    assert(Combat.dragoonBoldHoldApplies(shields = 80, cooldownLeft = 40))
    assert(Combat.dragoonBoldHoldApplies(shields = 80, cooldownLeft = 0))
    assert(Combat.dragoonBoldHoldApplies(shields = 6, cooldownLeft = 40))
    assert(Combat.dragoonBoldHoldApplies(shields = 5, cooldownLeft = 6))
    assert(Combat.dragoonBoldHoldApplies(shields = 0, cooldownLeft = 0))
    assert( ! Combat.dragoonBoldHoldApplies(shields = 5, cooldownLeft = 7))
    assert( ! Combat.dragoonBoldHoldApplies(shields = 0, cooldownLeft = 40))
  }

  test("dragoon plants vs dragoons at or above the kite-forbid HP line (owner order 2026-12-29, A/B)") {
    // 15Drag_v_16Drag barely-won fights: does forbidding the
    // kite-away step-off vs enemy dragoons while OUR dragoon is
    // still healthy (totalHp at/above the line) beat the
    // reposition fallthrough? Kernel is threshold-parameterized
    // for the env A/B arms (140/120/100/80/60).
    def plant(totalHealth: Int = 140, enemyIsDragoon: Boolean = true, minTotalHp: Int = 140): Boolean =
      Combat.dragoonPlantVsDragoonApplies(totalHealth, enemyIsDragoon, minTotalHp)
    assert(plant())
    assert(plant(totalHealth = 180))
    assert( ! plant(totalHealth = 139))
    assert(plant(totalHealth = 120, minTotalHp = 120))
    assert( ! plant(totalHealth = 119, minTotalHp = 120))
    assert(plant(totalHealth = 80, minTotalHp = 80))
    assert(plant(totalHealth = 60, minTotalHp = 60))
    assert( ! plant(totalHealth = 59, minTotalHp = 60))
    assert( ! plant(enemyIsDragoon = false))
  }

  test("charge hold never applies to reavers or melee (owner order 2026-12-29)") {
    def hold(isMelee: Boolean = false, isReaver: Boolean = false, cooldown: Int = 10, inRange: Boolean = true, enabled: Boolean = true): Boolean =
      Combat.chargeHoldApplies(isMelee, isReaver, cooldown, inRange, enabled)
    assert(hold())
    assert( ! hold(isReaver = true))
    assert( ! hold(isMelee = true))
    assert( ! hold(cooldown = 0))
    assert( ! hold(inRange = false))
    assert( ! hold(enabled = false))
  }

  test("plant drift runs full speed after a non-closing out-of-range target (owner order 2026-12-28)") {
    // 1Drag_v_1Drag trace: enemy kited away during our cooldown,
    // urgency creep donated ~5 tiles, volley gaps hit 71f.
    def scale(urgency: Double = 0.1, melee: Boolean = false, inRange: Boolean = false, closing: Double = -1.0): Double =
      Combat.plantDriftScale(urgency, melee, inRange, closing)
    assert(scale() == 1.0)
    assert(scale(closing = 0.25) == 1.0)
    assert(scale(urgency = 0.0) == 1.0)
    assert(scale(closing = 0.26, urgency = 0.4) == 0.4)
    assert(scale(closing = 3.9, urgency = 0.7) == 0.7)
    assert(scale(melee = true) == 0.0)
    assert(scale(inRange = true) == 0.0)
  }

  test("minority zealots hold back only while no dragoon has engaged yet (owner order 2026-12-27)") {
    def hold(zealots: Int = 2, warriors: Int = 10, onCooldown: Int = 0, attackOrdered: Int = 0) =
      Combat.zealotHoldBackApplies(zealots = zealots, combatUnits = warriors,
        dragoonsOnCooldown = onCooldown, dragoonsAttackOrdered = attackOrdered)
    assert(hold())
    assert(hold(zealots = 1, warriors = 4))
    assert( ! hold(zealots = 3, warriors = 10)) // exactly 30% releases
    assert( ! hold(zealots = 5, warriors = 10))
    assert( ! hold(onCooldown = 1))
    assert( ! hold(attackOrdered = 1))
    assert( ! hold(zealots = 0, warriors = 0))
  }

  test("a shields-spent dragoon kites only when enabled and unable to fire yet") {
    assert(Combat.woundedKiteMaxShields == 5)
    assert(Combat.woundedKiteMinCooldown == 7)
    assert(Combat.woundedDragoonKites(shields = 5, cooldownLeft = 7, enabled = true))
    assert(Combat.woundedDragoonKites(shields = 0, cooldownLeft = 40, enabled = true))
    assert( ! Combat.woundedDragoonKites(shields = 6, cooldownLeft = 40, enabled = true))
    assert( ! Combat.woundedDragoonKites(shields = 80, cooldownLeft = 40, enabled = true))
    assert( ! Combat.woundedDragoonKites(shields = 5, cooldownLeft = 6, enabled = true))
    assert( ! Combat.woundedDragoonKites(shields = 0, cooldownLeft = 0, enabled = true))
    assert( ! Combat.woundedDragoonKites(shields = 0, cooldownLeft = 40, enabled = false))
  }

  test("a cooling dragoon hugs its sieged tank down to touching distance (owner order 2026-12-30)") {
    // While the gun cools past seven frames the dragoon closes
    // on the tank instead of standing at max range trading
    // volleys from afar; at seven or fewer it stands and fires.
    def hug(isDragoon: Boolean = true, sieged: Boolean = true, cooldown: Int = 30, edgeTiles: Double = 6.0, maxEdge: Double = 99.0): Boolean =
      Combat.tankHugApplies(isDragoon, sieged, cooldown, edgeTiles, maxEdge)
    assert(Combat.tankHugCooldownLine == 7)
    assert(Combat.tankHugEdgeTiles == 0.05)
    assert(hug())
    assert(hug(cooldown = 8))
    assert( ! hug(cooldown = 7))
    assert( ! hug(cooldown = 0))
    assert( ! hug(edgeTiles = 0.05))
    assert( ! hug(edgeTiles = 0.0))
    assert(hug(edgeTiles = 0.06))
    assert( ! hug(sieged = false))
    assert( ! hug(isDragoon = false))
    // Close cap (review fix): past weapon reach plus
    // cooldown travel the ordinary approach owns the hull.
    assert(hug(edgeTiles = 8.0, maxEdge = 8.0))
    assert( ! hug(edgeTiles = 8.1, maxEdge = 8.0))
  }

  test("a lone ranged hull far ahead of the medoid and losing locally rallies back (owner order 2026-12-31)") {
    // BetaStar trace f22576-22651: one dragoon detached twenty
    // tiles ahead, ChargeHold-trading alone (the swinging
    // exemption read it as fighting, never lagging) and died.
    // Melee charge-ahead stays exempt; a losing ranged hull
    // beyond the leash band in BOTH axes comes back.
    def fwd(eligibleRanged: Boolean = true, dist: Double = 20.0, ahead: Double = 18.0, eval: Double = 0.5, latched: Boolean = false, minDist: Double = 12.0): Boolean =
      Combat.packLeashForwardApplies(eligibleRanged, dist, ahead, eval, latched, minDist)
    assert(Combat.packLeashForwardMaxCombatEval == 1.0)
    assert(fwd())
    assert(fwd(dist = 12.1, ahead = 6.1, eval = 0.99))
    assert(Combat.packLeashForwardMinDistTiles == 12.0)
    assert( ! fwd(dist = 12.0, ahead = 10.0))
    assert( ! fwd(eligibleRanged = false))
    assert( ! fwd(ahead = 6.0, dist = 10.0))
    assert( ! fwd(ahead = -3.0, dist = 10.0))
    assert( ! fwd(eval = 1.0))
    assert( ! fwd(eval = 1.5))
    assert( ! fwd(dist = Double.PositiveInfinity))
    // Release band (review fix): latched holds to eight tiles
    // and eval 1.25 - no charge/rally strobe at the entry line.
    assert(Combat.packLeashForwardReleaseDistTiles == 8.0)
    assert(Combat.packLeashForwardReleaseCombatEval == 1.25)
    assert(fwd(dist = 9.0, ahead = 2.0, eval = 1.1, latched = true))
    assert( ! fwd(dist = 8.0, ahead = 2.0, eval = 1.1, latched = true))
    assert( ! fwd(dist = 9.0, ahead = 0.0, eval = 1.1, latched = true))
    assert( ! fwd(dist = 9.0, ahead = 2.0, eval = 1.25, latched = true))
    assert( ! fwd(dist = 9.0, ahead = 2.0, eval = 1.1))
    // Ranged-medoid floor (Iron trace f13044: dragoons slipping
    // formation to hug tanks solo, never rallied past eight
    // tiles from a dragoon medoid; crush no longer exempts
    // the forward rally - the seam bypasses noFormations).
    assert(Combat.packLeashForwardRangedMedoidMinDistTiles == 8.0)
    assert(fwd(dist = 8.1, ahead = 7.0, minDist = 8.0))
    assert( ! fwd(dist = 8.0, ahead = 7.0, minDist = 8.0))
    // Lateral detachment: past sixteen tiles the axis
    // projection no longer matters - distance alone rallies.
    assert(Combat.packLeashForwardLateralDistTiles == 16.0)
    assert(fwd(dist = 16.1, ahead = 0.0))
    assert( ! fwd(dist = 16.0, ahead = 0.0))
    assert(fwd(dist = 11.0, ahead = 0.0, eval = 1.1, latched = true))
  }

  test("dress requirement shrinks with army strength: max(10, 85 - sqrt(ASU)) (owner order 2026-12-31)") {
    // Steamhammer trace f10067+: at board ASU 369 the pack
    // cycled AttackWalk/WalkToSlot dressing instead of
    // fighting. The dressed-percent bar the hold waits for
    // now scales down with measured strength.
    assert(Math.abs(Combat.dressPercentRequired(0.0) - 85.0) < 1e-9)
    assert(Math.abs(Combat.dressPercentRequired(100.0) - 75.0) < 1e-9)
    assert(Math.abs(Combat.dressPercentRequired(369.0) - (85.0 - math.sqrt(369.0))) < 1e-9)
    assert(Math.abs(Combat.dressPercentRequired(5625.0) - 10.0) < 1e-9)
    assert(Math.abs(Combat.dressPercentRequired(10000.0) - 10.0) < 1e-9)
    assert(Math.abs(Combat.dressPercentRequired(-50.0) - 85.0) < 1e-9)
  }

  test("with no enemy inside twenty tiles the dress bar drops to a third (owner order 2027-01-01)") {
    // Iron trace f7801-10598: dragoons stood 2000+ frames at
    // guard slots before the choke while no enemy was inside
    // sight - dressing to 85% for a fight that is not there
    // paralyzes the march. No enemy within twenty tiles: a
    // third dressed is enough to move.
    def req(asu: Double = 0.0, nearestEnemyTiles: Double = Double.PositiveInfinity): Double =
      Combat.dressPercentRequiredFor(asu, nearestEnemyTiles)
    assert(Combat.dressNoEnemyTiles == 20.0)
    assert(math.abs(Combat.dressNoEnemyPercent - 100.0 / 3.0) < 1e-9)
    assert(math.abs(req() - 100.0 / 3.0) < 1e-9)
    assert(math.abs(req(asu = 369.0, nearestEnemyTiles = 21.0) - 100.0 / 3.0) < 1e-9)
    assert(math.abs(req(asu = 0.0, nearestEnemyTiles = 20.0) - 85.0) < 1e-9)
    assert(math.abs(req(asu = 100.0, nearestEnemyTiles = 10.0) - 75.0) < 1e-9)
  }

  test("a hull holding its slot deadband past the timeout advances when no enemy is near (owner order 2027-01-01)") {
    // Iron trace f7848-10598 (2750 frames): live guard slots
    // recompute around the pack centroid, so a dressed pack at
    // a static station equilibrates forever - the Walk
    // deadband had no timeout. Entry: held 240f+, no enemy
    // within twenty tiles, forward point past the station.
    def adv(holdFrames: Int = 240, nearestEnemyTiles: Double = Double.PositiveInfinity, forwardStationDistTiles: Double = 20.0): Boolean =
      Combat.walkAdvanceApplies(holdFrames, nearestEnemyTiles, forwardStationDistTiles)
    assert(Combat.walkAdvanceNoEnemyTiles == 20.0)
    assert(Combat.walkAdvanceMinForwardTiles == 8.0)
    assert(adv())
    assert(adv(holdFrames = 1000))
    assert( ! adv(holdFrames = 239))
    assert( ! adv(nearestEnemyTiles = 20.0))
    assert(adv(nearestEnemyTiles = 20.01))
    assert( ! adv(forwardStationDistTiles = 8.0))
    assert(adv(forwardStationDistTiles = 8.01))
  }

  test("at a narrow choke with no crushing eval the pack holds slots instead of pushing through (owner order 2027-01-01)") {
    def hold(diameterTiles: Double = 6.0, distToChokeTiles: Double = 5.0,
             combatEval: Double = 3.5, destBeyondChoke: Boolean = true): Boolean =
      Combat.narrowChokeHoldApplies(diameterTiles, distToChokeTiles, combatEval, destBeyondChoke)
    assert(Combat.narrowChokeMaxDiameterTiles == 7.0)
    assert(Combat.narrowChokeHoldTiles == 5.0)
    assert(Combat.narrowChokeHoldMaxCombatEval == 3.5)
    assert(hold())
    assert(hold(diameterTiles = 0.0, distToChokeTiles = 0.0, combatEval = 0.0))
    assert( ! hold(diameterTiles = 7.0))
    assert( ! hold(distToChokeTiles = 5.01))
    assert( ! hold(combatEval = 3.51))
    assert(hold(combatEval = 10.0) == false)
    assert( ! hold(destBeyondChoke = false))
  }

  test("the pack reads dressed at the required percentile, not the median") {
    val dists = Seq(10.0, 20.0, 30.0, 40.0, 50.0, 60.0, 70.0, 80.0, 90.0, 100.0)
    assert(Combat.packDressedPercentileApplies(dists, requiredPercent = 60.0, deadbandPx = 64.0))
    assert( ! Combat.packDressedPercentileApplies(dists, requiredPercent = 85.0, deadbandPx = 64.0))
    assert(Combat.packDressedPercentileApplies(dists, requiredPercent = 10.0, deadbandPx = 64.0))
    assert(Combat.packDressedPercentileApplies(Seq.empty, requiredPercent = 85.0, deadbandPx = 64.0))
    assert(Combat.packDressedPercentileApplies(Seq.fill(10)(32.0), requiredPercent = 85.0, deadbandPx = 64.0))
  }

  test("dodge frames name the concrete push case, never bare Dodge (owner order 2027-01-01)") {
    def label(pushSimpleName: String): String = Combat.dodgeCauseLabel(pushSimpleName)
    assert(label("ExplosionPsionicStorm") == "DodgePsionicStorm")
    assert(label("ExplosionScarab") == "DodgeScarab")
    assert(label("ExplosionSpiderMineBlast") == "DodgeSpiderMineBlast")
    assert(label("ExplosionSpiderMineTrigger") == "DodgeSpiderMineTrigger")
    assert(label("ExplosionEMP") == "DodgeEMP")
    assert(label("ExplosionIrradiateSplash") == "DodgeIrradiateSplash")
    assert(label("CircularPush") == "DodgeCircularPush")
    assert(label("") == "DodgePush")
  }

  test("march legs name their destination kind (owner order 2027-01-01)") {
    def kind(level: Int): String = Combat.marchDestLabel(level)
    assert(kind(2) == "ToSlot")
    assert(kind(0) == "ToTerminus")
    assert(kind(1) == "ToPerch")
    assert(kind(3) == "ToForced")
    assert(kind(4) == "ToDecision")
    assert(kind(-1) == "ToRedoubt")
    assert(kind(-2) == "ToHome")
    assert(kind(99) == "March")
  }

  test("a dead force sum marches to the terminus instead of shuffling in place (owner order 2027-01-02)") {
    // UMS survey timer-defeats (Reaver family @4820f, zero
    // losses): a Reaver in Push/WalkToSlot oscillation - slot
    // pull toward a station inside rubble cancelled by
    // separation forces, sum ~0, moveForcefully shuffles in
    // place forever. Under the dead-force floor the hull
    // marches the tile path to the terminus instead.
    assert(Combat.deadForceFloor == 0.05)
    assert(Combat.deadForceApplies(forceSumSquared = 0.0))
    assert(Combat.deadForceApplies(forceSumSquared = 0.0024))
    assert( ! Combat.deadForceApplies(forceSumSquared = 0.0026))
    assert( ! Combat.deadForceApplies(forceSumSquared = 1.0))
    // nonpositive reads as dead (no pull at all)
    assert(Combat.deadForceApplies(forceSumSquared = -1.0))
  }

  test("walk slot-hold marches when the destination is dead (owner order 2027-01-02)") {
    // Sunkens4 timer-defeat focus log: WalkHold<->WalkToSlot
    // oscillation - hull parked inside the destination
    // deadband of a station that never arrives (slot inside
    // rubble / occupancy churn), hold <-> re-walk forever.
    // A destination the hull cannot close on (still frames
    // past the stall line at deadband distance) marches to
    // the terminus instead of holding the equilibrium.
    assert(Combat.walkSlotMarchApplies(
      atDestination = true, stillFrames = 192, deadbandPx = 64.0))
    assert( ! Combat.walkSlotMarchApplies(
      atDestination = true, stillFrames = 191, deadbandPx = 64.0))
    assert( ! Combat.walkSlotMarchApplies(
      atDestination = false, stillFrames = 500, deadbandPx = 64.0))
    assert( ! Combat.walkSlotMarchApplies(
      atDestination = true, stillFrames = 500, deadbandPx = 0.0))
  }

  test("a shield-healthy Dark Templar never takes a modified path (owner order 2027-01-02)") {
    // Owner order: DT with full shields (dt.shieldHealthy) walks
    // the direct line - no WalkTilePath waypoint reshaping, no
    // sneaky-path detours. The barrier routing exists for the
    // pack crawl; a healthy blade outruns barriers on its own
    // line and a reshaped path only advertises it. Kernel:
    // healthy DT never needs the tile path, whatever the barrier.
    def tp(isDT: Boolean = true, healthy: Boolean = true,
           destTraversable: Boolean = false, travellingPx: Double = 9999.0,
           centerPx: Double = 0.0): Boolean =
      Combat.dtHealthyDirectApplies(isDT, healthy, destTraversable, travellingPx, centerPx)
    assert(tp())
    assert(tp(destTraversable = true, travellingPx = 10.0, centerPx = 10.0))
    // wounded (any shield missing): barrier routing as before
    assert( ! tp(healthy = false))
    // other hulls: unchanged walkNeedsTilePath verdict
    assert( ! tp(isDT = false))
  }

  test("a fighting packmate forbids slot walking squad-wide (owner order 2027-01-02)") {
    // Steamhammer trace f9052-9186: half the army fought
    // (CrushingEvalHold Chase/Approach orders) while the other
    // half walked slots (WalkToSlot/RallyToPack/WalkYield) -
    // split-brain army, nobody traded as one. Rule: while ANY
    // squadmate fights (weapon in reach, any hull), nobody
    // walks slots - the whole pack attacks or all retreat.
    def walk(hasFormation: Boolean = true, anyFoeInRange: Boolean = true): Boolean =
      Combat.slotWalkForbiddenApplies(hasFormation, anyFoeInRange)
    assert(walk())
    assert( ! walk(anyFoeInRange = false))
    assert( ! walk(hasFormation = false))
  }

  test("walk slot-march reads a real stillness clock that can reach the line (review fix 2027-01-02)") {
    // Slice-3 review: the branch fed stillFramesNow (max 3
    // frames back) into walkSlotMarchApplies (>= 192) - dead
    // code since birth; the Sunkens4 WalkHold equilibrium it
    // was built for persisted. The clock now anchors like the
    // walk-stall watchdog (pixel anchor + frame stamp): kernel
    // shape is frames-since-anchor while pixel unchanged.
    assert(Combat.stillClockApplies(
      framesSinceAnchor = 192, pixelMoved = false))
    assert( ! Combat.stillClockApplies(
      framesSinceAnchor = 191, pixelMoved = false))
    assert( ! Combat.stillClockApplies(
      framesSinceAnchor = 500, pixelMoved = true))
    assert(Combat.walkSlotMarchFrames == 192)
  }

  test("slot-stick release latches until contact (review fix 2027-01-02)") {
    // Slice-1 review: past the 240f dressed-wait the hull
    // charges, but moving off its station undresses it and
    // the wait re-arms - slot pull overwrites the attack order
    // for another 240f cycle. The release latches until the
    // enemy enters the contact band.
    def rel(waitFrames: Int = 240, inBand: Boolean = false, latched: Boolean = false): Boolean =
      Combat.slotStickReleasedApplies(waitFrames, inBand, latched)
    assert(rel())
    assert(rel(waitFrames = 500))
    assert(rel(latched = true))
    assert( ! rel(latched = true, inBand = true))
    assert( ! rel(waitFrames = 239))
  }

  test("squad latch staleness reads option equality (review fix 2027-01-02)") {
    // Slice-1 review: squadless walkAdvance self-cleared next
    // frame (stored None .contains(null) is true, so the clear
    // fired every frame); forwardLeashLatched and the slot-wait
    // clock were never squad-keyed at all.
    def stale(stored: Boolean = true, same: Boolean = true): Boolean =
      Combat.squadLatchStaleApplies(stored, same)
    assert( ! stale())
    assert(stale(same = false))
    assert( ! stale(stored = false, same = false))
  }

  test("acceptance: push-march band edges and slot-pull composition (2027-01-02)") {
    // Review A: the band is >12t (no foe); at exactly 12t the
    // foe is still a dress target - slot pull owns the hull.
    assert( ! Combat.pushMarchApplies(nearestEnemyTiles = 12.0))
    assert(Combat.pushMarchApplies(nearestEnemyTiles = 12.0001))
    assert(Combat.pushMarchApplies(nearestEnemyTiles = 60.0))
    // composition: attacked hulls never slot-pull even in-band
    assert( ! Combat.slotPullApplies(attacked = true, buildingCommit = false, slotReached = false))
    assert(Combat.slotPullApplies(attacked = false, buildingCommit = false, slotReached = false))
  }

  test("acceptance: dead-force floor edges (2027-01-02)") {
    assert(Combat.deadForceApplies(forceSumSquared = 0.0))
    assert(Combat.deadForceApplies(forceSumSquared = 0.001))
    assert( ! Combat.deadForceApplies(forceSumSquared = 0.01))
    assert( ! Combat.deadForceApplies(forceSumSquared = 4.0))
  }

  test("acceptance: slot-stick latch lifecycle (2027-01-02)") {
    // never latched, fresh wait: sticks
    assert( ! Combat.slotStickReleasedApplies(waitFrames = 0, inBand = false, latched = false))
    // timed out: released
    assert(Combat.slotStickReleasedApplies(waitFrames = 240, inBand = false, latched = false))
    // latched persists across undressed frames
    assert(Combat.slotStickReleasedApplies(waitFrames = 0, inBand = false, latched = true))
    // in-band contact always clears
    assert( ! Combat.slotStickReleasedApplies(waitFrames = 999, inBand = true, latched = true))
  }

  test("acceptance: walk slot-march composition (2027-01-02)") {
    // all three conjuncts needed
    assert(Combat.walkSlotMarchApplies(atDestination = true, stillFrames = 192, deadbandPx = 32.0))
    assert( ! Combat.walkSlotMarchApplies(atDestination = true, stillFrames = 192, deadbandPx = 0.0))
    assert( ! Combat.walkSlotMarchApplies(atDestination = false, stillFrames = 500, deadbandPx = 32.0))
    assert(Combat.stillClockApplies(framesSinceAnchor = 192, pixelMoved = false))
    assert( ! Combat.stillClockApplies(framesSinceAnchor = 192, pixelMoved = true))
  }

  test("acceptance: healthy DT direct line needs BOTH flags (2027-01-02)") {
    assert(Combat.dtHealthyDirectApplies(
      isDarkTemplar = true, shieldHealthy = true,
      destTraversable = false, travellingPx = 9999.0, centerPx = 0.0))
    assert( ! Combat.dtHealthyDirectApplies(
      isDarkTemplar = true, shieldHealthy = false,
      destTraversable = false, travellingPx = 9999.0, centerPx = 0.0))
    assert( ! Combat.dtHealthyDirectApplies(
      isDarkTemplar = false, shieldHealthy = true,
      destTraversable = false, travellingPx = 9999.0, centerPx = 0.0))
  }
}
