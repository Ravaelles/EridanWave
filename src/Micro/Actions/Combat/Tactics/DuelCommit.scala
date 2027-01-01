package Micro.Actions.Combat.Tactics

import Micro.Actions.Action
import Micro.Actions.Combat.Decisionmaking.Combat
import Micro.Actions.Combat.Maneuvering.CrucialAirSnipe
import Micro.Agency.{Commander, UnitBehavior}
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Winning-duel commit (owner order 2026-12-24): a healthy melee
 * warrior with the swing essentially ready, favorable local
 * combat evaluation, and exactly one weaker melee enemy on its
 * doorstep (inside 2 tiles, none other within 3) attacks that
 * enemy outright instead of cycling around it. Cheap gates
 * (hp/cooldown/eval) run before any scan; the claim issues one
 * attack order and generic Combat owns the follow-through.
 * Revocation is provenance-gated (owner order 2026-12-27): only
 * registrations this brain recorded (claim/register paths) are
 * cleared on gate loss - see duelRevoked/duelProvenanceMatches.
 *
 * Dark Templars are EXEMPT (owner order 2026-12-26): the generic
 * duel bypasses the DT brain's own gates (worker-swing priority,
 * detector evade, cannon ring, covered-target filter) and
 * produced walk/retreat/Unstick oscillation around defenders.
 * BeDarkTemplar's cannon-safe leg still takes the same fights
 * when they are safe - through the DT's own reads, not this one.
 */
object DuelCommit extends Action with UnitBehavior {

  // Last attack-claim frame per hull (owner order 2026-12-27,
  // Crona f3859 barrier hang, measured flicker justifying the
  // stored state): an attack order sleeps the hull, so claiming
  // the same target every ready cycle starved Combat of every
  // frame - the hull shuffled at a mineral/cliff barrier for
  // 1706 frames with Combat's tile path never running. One claim
  // per weapon cooldown per hull (any target - per-target keying
  // let alternating picks defeat it, f5081); between claims
  // Combat owns the chase. Reset per game from CherryVis.initialize.
  private val lastClaimByUnit = scala.collection.mutable.HashMap.empty[Int, (Int, Int)]

  def reset(): Unit = lastClaimByUnit.clear()

  /** Duel-owned registration read (owner order 2027-01-01):
    * true when the hull's designated target is the one this
    * brain claimed (provenance match) - Combat's duel break
    * routes such hulls to charge() instead of slot travel. */
  def duelOwned(unit: FriendlyUnitInfo): Boolean =
    unit.agent.toAttack.exists(t =>
      Combat.duelProvenanceMatches(lastClaimByUnit.get(unit.id).map(_._1), t.id))

  override def allowed(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWarrior && unit.unitClass.melee && unit.canAttack && ! Protoss.DarkTemplar(unit)

  override protected def perform(unit: FriendlyUnitInfo): Unit = {
    // Entry-credit removal (owner order 2026-12-27, Crona traces):
    // Action.act credits "DuelCommit" before perform runs; on
    // decline paths the credit stays in this frame's action
    // buffer and restoreAction puts it back as lastAction - once
    // stuck, the label self-perpetuates (bare DuelCommit chains
    // of 1900f+ through legitimate station holds: hull at its
    // station, stuck counters 0/0, Combat silent by design),
    // masking real hangs in traces. Remove the entry credit up
    // front; the claim path re-acts below. Declined frames then
    // chain honestly under Combat's own labels.
    val creditIdx = unit.agent.actions.lastIndexOf("DuelCommit")
    if (creditIdx >= 0) unit.agent.actions.remove(creditIdx)
    if (unit.agent.actionLog.lastOption.exists { case (f, label) => f == Lifecycle.With.frame && label == "DuelCommit" }) {
      unit.agent.actionLog = unit.agent.actionLog.dropRight(1)
    }

    if (Protoss.DarkTemplar(unit)) return
    // Stale registration guard (owner order 2026-12-27, Crona
    // trace f11447 mass hang): a dead melee-shaped target is
    // revoked before every cheap gate below - Combat never
    // re-chooses while toAttack is Defined, so a corpse
    // registration pinned each zealot at the corpse pixel for
    // ~6000 frames. Kernel params isolate the dead term here.
    if (unit.agent.toAttack.exists(t => Combat.duelRevoked(
      rangedThreatsInRange = 0, victimOutruns = false, targetAlive = t.alive,
      meleeEnemiesWithin3 = Int.MaxValue, targetMeleeShaped = ! t.flying && t.unitClass.melee))) {
      unit.agent.toAttack.foreach(t =>
        if (lastClaimByUnit.get(unit.id).exists(_._1 == t.id)) lastClaimByUnit.remove(unit.id))
      unit.agent.toAttack = None
    }

    if (unit.totalHp <= Combat.duelCommitMinHp) return
    if (unit.cooldownLeft > Combat.duelCommitMaxCooldown) return
    val eval = unit.combatEval()
    if (eval < Combat.duelCommitMinCombatEval) return


    // Isolation counts EVERY living ground melee enemy (review
    // fix): within3/within2 measure "alone on the doorstep", and
    // an unreachable or undetectable pack-mate still breaks the
    // isolation - filtering first committed the hull into packs.
    // Reachability + canAttack gate only the CHOSEN target below
    // (review fix 2026-12-26, PvZ trace: zealot claimed DuelCommit
    // ~1000 frames against a drone behind a mineral tile - edge
    // range said in reach, BW center reach whiffed forever).
    val meleeEnemies = unit.matchups.enemies.view.filter(e =>
      e.alive && e.isEnemyOf(unit) && ! e.unitClass.isFlyer && e.unitClass.melee)
    val within3 = meleeEnemies.filter(unit.pixelDistanceEdge(_) <= 3 * 32).toSeq
    val within2 = within3.filter(unit.pixelDistanceEdge(_) <= 2 * 32).toSeq
    // Ranged isolation (review fix 2026-12-27): any ranged enemy
    // already bearing on this hull breaks the duel - the Hao Pan
    // trace zealot dueled under vulture fire, detached, and died.
    // Revocation (review fix, supersedes claim-time-only): when
    // the isolation/closability gates fail, a melee-shaped duel
    // registration is cleared so Combat re-chooses with the pack
    // instead of following the stale duel target under fire
    // (verify trace: zealot 284 cycled DuelCommit follow-through
    // to death after the gates closed mid-chase) - and likewise
    // when the target dies or leaves the 3-tile ring entirely
    // (owner order 2026-12-27, Crona f11447 mass hang).
    // Reach + chase margin: a vulture sitting just past its guns
    // still owns the zealot's next steps (it steps in as the duel
    // chase closes) - isolation reads the margin, not just today.
    val rangedThreatsInRange = unit.matchups.enemies.count(e =>
      e.alive && e.isEnemyOf(unit) && e.unitClass.ranged && e.canAttack(unit) &&
        e.canAttackWithBonus(CrucialAirSnipe.chaseMarginTiles, unit))
    // Pick first (weakest inside 2): closability reads the victim.
    // Deadband on the velocity read (review fix): a victim standing
    // to fire reads ~0 closing and must not flap the gate.
    val pick = Mathematics.Maff.minBy(within2)(t => (t.totalHealth, unit.pixelDistanceEdge(t)))
    // Closability threshold unified with Combat.approachAttackApplies
    // (review fix Major 6): at-least-as-fast (>=) counts as outrunnable -
    // an equal-speed fleeing victim is claimable by NEITHER decider.
    val victimOutruns = pick.exists(t =>
      t.topSpeed >= unit.topSpeed && t.speedApproaching(unit) < -0.25)
    val applies = Combat.duelCommitApplies(
      isMeleeWarrior = true,
      totalHp = unit.totalHp,
      shieldWound = unit.shieldWound,
      cooldownLeft = unit.cooldownLeft,
      combatEval = eval,
      meleeEnemiesWithin3 = within3.size,
      meleeEnemiesWithin2 = within2.size,
      weakestEnemyHp = within2.map(_.totalHealth).reduceOption(_ min _).getOrElse(Int.MaxValue),
      strongestEnemyHp = within2.map(_.totalHealth).reduceOption(_ max _).getOrElse(Int.MaxValue),
      isDarkTemplar = Protoss.DarkTemplar(unit),
      rangedThreatsInRange = rangedThreatsInRange,
      victimOutruns = victimOutruns)
    if ( ! applies) {
      // Revoke a live duel registration when isolation/closability
      // is lost mid-chase (review fix): provenance-gated (review fix
      // Major 5) - only a registration THIS brain recorded (claim or
      // register path below) is cleared, and outrun reads THAT
      // victim, not the current pick. Other brains' melee targets
      // (BeZealotVsZealot, DT prey) are never false-cleared.
      // Terms (owner orders 2026-12-27): dead target, isolation gone
      // (no melee enemy inside 3 tiles - the Crona mass hang: the
      // old ranged/outrun-only read never fired once the duel target
      // died or left), ranged fire, outrun, or terrain-unreachable
      // (Crona f4595 barrier hang) - see duelRevoked.
      val registeredTarget = unit.agent.toAttack.filter(t =>
        Combat.duelProvenanceMatches(lastClaimByUnit.get(unit.id).map(_._1), t.id))
      val registeredReachable = registeredTarget.forall(t =>
        unit.pixelDistanceTravelling(t.pixel) <= unit.pixelDistanceCenter(t.pixel) + 64.0)
      val registeredOutruns = registeredTarget.exists(t =>
        t.topSpeed >= unit.topSpeed && t.speedApproaching(unit) < -0.25)
      if (registeredTarget.exists(t => Combat.duelRevoked(
        rangedThreatsInRange = rangedThreatsInRange, victimOutruns = registeredOutruns,
        targetAlive = t.alive, meleeEnemiesWithin3 = within3.size,
        targetMeleeShaped = ! t.flying && t.unitClass.melee,
        targetReachable = registeredReachable))) {
        unit.agent.toAttack = None
        lastClaimByUnit.remove(unit.id)
      }

      return
    }

    if (applies) {
      // Weakest foe inside 2 tiles takes the swing (classic case:
      // the single enemy; shielded case: faster kill, less return dps).
      // Nonempty here: the kernel only holds with an enemy inside 2.
      // Reachability gate on the pick only: BW center reach +
      // detection-aware canAttack - if the weakest foe cannot
      // actually be hit from here (mineral tile between, cloaked),
      // no claim; Combat's tile-path owns the chase around it.
      val target = pick.get
      if ( ! unit.canAttack(target) ||
        ! Combat.meleeReachable(
          centerDistPx = unit.pixelDistanceCenter(target.pixel),
          rangePx = unit.pixelRangeAgainst(target),
          ownDimMax = unit.unitClass.dimensionMax,
          targetDimMax = target.unitClass.dimensionMax)) return
      // Terrain barrier (owner order 2026-12-27, Crona f4595):
      // edge/center distance through a cliff or mineral line kept
      // every geometric gate green while BW never arrived - the
      // re-issued attack order slept the hull every frame and
      // Combat's tile path never ran. Travelling distance well
      // past center distance = barrier: no claim, Combat routes
      // around it on its own frames (2 tiles of path curvature OK).
      if (unit.pixelDistanceTravelling(target.pixel) >
        unit.pixelDistanceCenter(target.pixel) + 64.0) return
      // Already committed to this exact foe (review fix 2026-12-25,
      // Crona trace: zealots hung at DuelCommit-only chains for
      // 1000+ frames): register the target for Combat follow-through
      // and do NOT re-claim the frame - reissuing the attack order
      // every ready cycle starved Combat's force movement, so a
      // kiting ling around the mineral line pinned the zealot in
      // place shuffling against the minerals. Combat owns the chase
      // (separation/pathing forces) from here; DuelCommit re-fires
      // only for a NEW pick once the hull is free again.
      // Anti-starvation (owner order 2026-12-27, Crona f3859: still
      // 1706f frozen after the barrier gate - BW completes/clears
      // attack orders at barriers in ways orderTarget checks cannot
      // see): one claim per weapon cooldown per HULL (any target -
      // per-target keying let the pick alternate between two foes
      // and defeat the cooldown entirely, BA926942 f5081: 5360f
      // frozen), and no claim at all while BW is already executing
      // an attack order on anyone. Between claims Combat always
      // gets its frames.
      val claimCooling = lastClaimByUnit.get(unit.id).exists { case (_, claimedFrame) =>
        Lifecycle.With.frame - claimedFrame < unit.cooldownMaxAirGround
      }
      if (unit.orderTarget.contains(target) || unit.orderTarget.isDefined || claimCooling) {
        if (unit.orderTarget.contains(target) || claimCooling) {
          unit.agent.toAttack = Some(target)
          // Provenance (review fix Major 5): record the duel-owned
          // registration (frame preserved from the original claim,
          // so anti-starvation measures from the claim, not here).
          val claimFrame = lastClaimByUnit.get(unit.id).map(_._2).getOrElse(Lifecycle.With.frame)
          lastClaimByUnit(unit.id) = (target.id, claimFrame)
        }

        return
      }

      unit.agent.toAttack = Some(target)
      unit.agent.act(this)
      lastClaimByUnit(unit.id) = (target.id, Lifecycle.With.frame)
      Commander.attack(unit)
    }
  }
}
