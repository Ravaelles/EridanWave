# Architecture consensus

New code follows this file; it outranks local habits.

## 1. Squad WHERE, unit HOW

- Squad: destination, continuity, roles - vicinity, latch, centroid,
  scouts, bombs (`SquadAcePilots.chooseActivity`, missions).
- Unit: execution in contact - duels, cooldowns, holds, boarding.
- Cluster concepts (centroid, latch, shared targets) live only at
  squad level.

## 2. Arbitration: first-claims chain

Ordered behaviors, first `applies` wins (one `*Behavior` object per
decision, orchestrated by `CombatEngagement.engage`). Order is the
contract and reads as documentation. The engage frame itself is split
the same way: `Combat/Engage/*` holds one narrow seam per phase
(advance vote, pursuit latch, tail covers, break-formation, audit
ledgers) over pure suite-pinned kernels - `CombatEngagement` owns the
order and nothing else.

## 3. Override contract (unit over squad)

The unit brain may redirect iff it takes targets (preferring the
squad's own), makes a bounded local adjustment (holds, dances,
offsets), or runs an explicit time-boxed scout task with a staleness
gate. Never widen the search to a farther/staler target. Best case:
the unit never touches destination at all.

## 4. Testability

Branch with 2+ thresholds -> pure function with a suite (`KiteAway`,
`ReaverBoardLogic`, ...). Game-coupled reads go through a snapshot
(`ReaverSituation.read`). Squad choosers and missions stay untested
but thin; kernels go pure. `testkit.TestKit` seeds a game-free
world; matchups/battles stay game-only - next seam on demand.

## 5. Layer guide

Gameplan (tech/army) -> squad activity (where) -> unit behavior
(how) -> missions (multi-unit jobs with locks, drops only).
Shared combat vocabulary lives in `Combat` + `Decisioning/Combat/`.
`Be*` = dispatched Actions, `*Behavior` = engage helpers,
`*Brain` = first-claims chain.

## 6. From Atlantis: decisions, not plumbing

Port the decision (unload safety, hold-to-fire, tank evac), keep our
plumbing. Risky rewrites hide behind a Strategy switch with the old
code intact and the new behavior default.

## 7. New behavior = new object + dispatch line + contract comment

One `*Behavior` object per decision (when it fires, what it yields
to). Split methods past 15 lines. No new run-everything lists.

## Standing tensions (not doctrine, not debt)

- March vs technique movement ownership: both write movement
  (terminus/intent vs decision/move) and only convention separates
  them - MotionVerdict bus, first-claims order, one raw outlier vote.
  Every locomotion flap is this seam disagreeing with itself: unify
  on a game showing it, never by re-deriving one side alone.

## Load-bearing invariants (owner order 2026-12-13: the rules PurpleWave
never wrote down, so every refactor preserved the parts and broke the
whole - these are pinned here instead)

1. **Every frame ends in a deliberate order.** No unclaimed frames:
   a declined frame is a verdict, and a verdict names feet + gun.
   The dispatch default for "nobody claimed" is a fight posture
   (hold/shoot/close), never a march, dress, or stale-order drift.
2. **A veto is a pair: condition plus fallback.** Every gate that says
   "no" names who owns the stolen frames, decided from the same sight
   picture, in the same place. A bare `Declined` with no owner is a
   hole, not a decision.
3. **Shooting permission lives with the shot.** A loaded gun with a
   hittable victim gets an order on the same frame from the same leg -
   never from a separate permission kernel with vetoes, never two
   frames later, never from a march leg that happens to pass by.
4. **Designation and firing solution share one vintage.** "Hittable"
   and "designated" never disagree: no geometric epsilon, margin, or
   crowd veto between seeing a victim in range and being allowed to
   shoot it, unless the veto's fallback spends the volley itself.
5. **Priority is visible in one place.** The dispatch table reads top
   to bottom, first claim wins, fallthrough default explicit. No
   second ladder, bus, or latch re-orders the table behind its back.
6. **One verdict per question.** Retreat, motion, targeting: a single
   object owns it and every reader obeys. A new vote-holder merges
   into the existing one instead.
7. **No movement without a movement owner.** Feet are written by the
   march (terminus), a formation slot, or an explicit duel close -
   never by pipeline position, never by a stale order nobody refreshed.
8. **Hysteresis lives in `Latch`.** Every threshold ships entry and
   release; unit-keyed holds go through `Latch`, never a fresh map.
9. **Kernels stay pure, decisions stay co-located.** Split computation
   freely (pure kernels with suites); never split one decision across
   layers - the vote, its permission, and its fallback live together,
   or the frame falls between them.
10. **Best kept wins; single reps decide nothing.** Behavior changes
    ship A/B-tested on batches, keepers decided on W-L plus kills plus
    mechanism - never on one game, never on a void-by-mechanism batch.

## Decision audit map (periodic check: every live doctrine below must
satisfy every invariant above; the auditor is `scripts/tests.sh` plus
the per-game ledgers - terminal-declined share, volley waste, flap
pairs, stillness deaths)

- Volley dispatch (VolleyDuelStage + VolleyHold + ContainFire): I1 (an
  unclaimed loaded frame holds and shoots), I3 (permission inline
  with the shot), I4 (designated == hittable vintage).
- Retreat (RetreatVote bus + RetreatStage + MotionVerdict): I6 (one
  verdict), I8 (held verdict, timed release), I7 (march owns
  withdrawing feet only through its own verdict).
- Kite (cut 2026-12: stage in src-unused): while cut, I1/I2 are
  checked at the Volley gate instead - a margin/crowd-blocked volley
  must name its owner every frame (kite, hold, or charge), never
  dress-march by fallthrough.
- Close (CloseDuelStage + ForcedAttack + packfought hold): I2 (a
  declined charge names the owner: forced-attack window, formation
  slot, or explicit hold - never an unclaimed frame).
- Formation (FormationDuelStage + slots + drill): I7 (slots own feet),
  I8 (drill latch with contact release), I9 (dress never vetoes a
  loaded volley).
- Targeting (Target ladder + filters): I4 (in-range means pickable;
  worker discipline as the race-gated exception), I5 (one ladder,
  first claim wins, TargetVeto log on refusal).
- Leash (cut 2026-12: stage in src-unused): while cut, blades are
  owned by Close/ForceAttack only - no screen/home fallback may
  reappear without an I2 owner.
- Force-victim tail (disabled 2026-12-12, tail file live): I2 - an
  unclaimed frame stays unclaimed (explicit hold + probe label),
  never a walk at a designee.
- Corsair ceiling (PvZCorsairCap): I9-adjacent (production doctrine,
  pure kernel, red-first suite).
- Zerg static discipline (TargetFilterForceStatic Zerg branch,
  mayHitZergStatic + zergStaticAttackScore 196): I3 (permission lives
  with the pick), I2 (free shots stay legal instead of an unclaimed
  frame), I4 (in-range static stays hittable).
- Worker discipline (TargetFilterWorkerDiscipline): I2 (far workers
  illegal vs P/Z, in-range cleanup stays legal), I9 (pure kernel).
- Contact hold (MarchDress.holdForContact + marchLegs fallthrough):
  I1/I7 (duel owns in-range feet; march never walks slots/goal
  through contact), I9 (pure kernel, red-first suite).
- Join discipline (SquadRally.mayJoin): I7 (flying support never
  rejoins - flee owns those feet), I9.
- Choke hold (MainChokeHold + SquadDefendBase): I8 (post range with
  release), I6 (one posture vote per squad).
