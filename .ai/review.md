# Code review — branch `f/m` vs `f/k` (2026-12-27)

> Scope: 89 commits from merge-base `12dd17fea` (`f/k`) to HEAD
> `d4cd3eb53` (`f/m`): the 2026-12-26 review-fix batches (B1 spread
> metric, B2 cannon cap, M1–M3 latch/vintage/pool, M5–M8, M13–M14,
> hunt gate, dance poll, AirFlee paths, single worker dodge,
> scripts safety, lifecycle tail), plus new work since: hold-to-
> shoot v1/v2 + rendezvous plant promotion, DuelCommit revocation
> v2 (terrain barrier, anti-starvation, act-label fixes), tangent
> assignment promotion, total-main reads, AAIR narrowing +
> ReaverAlwaysAttackInRange, walk slot deadband, DT pressure,
> zealot hold-back, melee retreat latch 50→150f, scarab kill
> credit, hug-tier reliability reads, MacroLite harness, ShotLog.
> Baseline at review time: base suite 482 green, decision-writers
> gate green (163 writers pinned). Every finding below was checked
> against current HEAD; status tags: OPEN / PARTIAL / FIXED.

## Verdict in one paragraph

The 2026-12-26 findings were mostly landed well: the funnel held
(one intent slot, Agent pre-gate claims, intent-written hunts,
163 writers pinned), kernels are pinned almost everywhere a pure
decider exists, and several fixes (spread metric composition,
technique vintage snapshot, stepwise onEnd guards, ledger-before-
render) are genuinely correct. What remains open clusters in
three shapes: (1) geometry/metric seams where kernel and caller
disagree on units (rendezvous center-vs-edge is the worst — the
aim knob's documented meaning is wrong by the radii sum);
(2) one-question-many-homes deciders that grew again since the
last review (rich-hold ×4, small-army hold ×3 with the new hug
tier, closability ×2 thresholds, army-roll memos ×3); (3) state
machines whose releases are claim-gated or unverified live
(plant races with no multi-threat term, DuelCommit shape-keyed
revocation without provenance, melee latch 150f explicitly
unverified). No crash-class blockers were found in the new work.

## Fixed since the 2026-12-26 review (verified at HEAD)

- **B1 spread refire** — center metric on both sides with +16px
  overshoot, gate+destination composed in `SeparationSuite`.
  Residuals in Minors (border clamp, zero-vector).
- **B2 cannon cap (mostly)** — `cannonQuantityForQuery` routes
  through accepted-existing at the shared seams (`MacroActions`,
  `PvZFE`, `PvZ1GateCoreExpand`, `PvZ1BaseOpenings`, `Pv4Pool`).
  Two seams remain — see Major 1.
- **M1 retreat latch exemptions** — suicide/`canFlee=false` join
  the committed set overriding the latch (`Combat.scala:238-240`).
- **M2 technique vintage** — `lastFrameTechnique` snapshot;
  squad seams read only that vintage, choke-retreat excludes self.
- **M3 parity pool** — single pool keyed on squad presence,
  `isEnemyOf` on both pools.
- **M5/M6** — vulture-hold pool ground warriors only; ReaverHold
  air term present and kernel-pinned (StarEngine pilot omits it,
  Minors).
- **M7/M13 (+M8)** — zealot stop inside `Pump.apply` (PumpRatio
  funnels through), live-presence counts, UMS guard + mining-base
  + completed-town-hall cap in the fallback seams.
- **M9 forge-skip** — measures observer against earliest arrival
  under suspicion (`e3a288d25`; commit-claim verified, not
  line-audited).
- **M14** — extender `reset()` wired into `CherryVis.initialize`;
  affordability counts only the threatened base's production.
- **Hunt gate / dance poll / single worker dodge / AirFlee
  paths** — activity-scoped hunts `{AceHunt, AceExplore}`, dance
  poll with release, `AvoidDarkTemplar.act` stands down for
  workers, detector uses scored flee.
- **Lifecycle tail** — stepwise onEnd guards, ledger finished
  before and after render, Logger UTF-8 + `checkError` before
  rename, atomic trend writes, GG one-shot latch.
- **Scripts safety (owner batch + `d2e1c44fd`)** — dedupe inside
  the flock, ladder env var/timeout/trap/PNG pairing, scoped
  kills; plus this review round's own batch: lock override now
  refuses instead of unlink-and-proceed, ums-batch per-attempt
  runlog truncation, `--ab` denylist gains the default-ON knobs,
  shot-report exact-basename matching + row guards.
- **Tangent promotion** — default genuinely flipped, `=0`
  restores greedy+loyalty through the single call site, windows/
  loyalty/depth covered by suite. No per-frame correctness issue.
- **Total-main reads** — all combat-reachable seams use
  `mainBaseOrBuilding`; macro-map behavior unchanged (same base
  when held). One diagnostic read remains (Minors).
- **CorsairHuntSuite swapped-args** — fixed in the minor batch
  (now calls shipped `fleeTriggerTiles` + latch composition).
- **AAIR widening reverted** (`047d99da5`) — special victims only;
  the vulture case lives in the dragoon case as intended.

## Open majors

### 1. Two cannon writers still bypass the cap helper (B2 residual)

`src/Gameplans/Protoss/PvP/PvPIdeas.scala:251-255`,
`src/Macro/Actions/EmergencyCannonExtender.scala:158-161`

The DT-here direct request still clamps with the physical count
(`bestBase.ourUnits.count(PhotonCannon)`) against a prefer-only
query — capped, but by physical units, not the query's accepted
set; a wall/labels-mismatched cannon is invisible to the sim diff
and visible to this clamp (and vice versa). The extender's
`BuildDefense(1, ...)` bypasses `cannonQuantityForQuery` entirely,
mitigated only by its local physical `cannonSlotsLeft` guard.
Route both through the helper (the extender's query is
tile-shaped; acceptExisting on a requireTile query is exactly the
right existing-set).

### 2. Rendezvous firing point mixes center and edge distances

`src/Micro/Actions/Protoss/BeDragoonVsSlowlot.scala:147-149,154`,
`src/Micro/Actions/Combat/Maneuvering/HoldToShoot.scala:185-186`,
`src/Mathematics/Points/Pixel.scala:49-54`

`pixelRangeAgainst` is an edge-distance allowance
(`inRangeToAttack` compares it against `pixelDistanceEdge`), but
`foeFuture.project(unit.pixel, effectiveRangePx)` lands at that
many pixels **center-to-center**. The point therefore sits roughly
the half-dims sum (~1 tile) inside the intended edge stance, and
the −1-frame aim default (~4px at zealot speed) cannot compensate
a ~32px systematic offset. The 1Drag_v_1Zeal sweep tuned *around*
the offset for those hull dims; the documented meaning ("weapon
range + closing·aimFrames from the predicted enemy",
`Combat.scala:923-932`) is not what the code computes, and it
will silently mis-aim for any other target dims. Related:
reachability `topSpeed * readyIn` (Slowlot `:154`) counts latency
frames during which the hull cannot yet move. Fix direction:
compute the center distance from the edge allowance (one
correction step via the `pixelDistanceEdge(other, usAt, otherAt)`
overload), **re-sweep the aim knob** on 1Drag_v_1Zeal (the −1
default was calibrated against the offset), and pin the seam
units in the suite (kernel tests currently pin arithmetic only).

### 3. Combat plant execution ≠ kernel braking model

`src/Micro/Actions/Combat/Maneuvering/HoldToShoot.scala:197-219`,
`src/Micro/Actions/Combat/Decisionmaking/Combat.scala:717-730`

`shouldStandRace` assumes the hull stops over `brakingFrames=4`
(signed velocity decay, average half). The shipped plant never
stops: it zeroes `leaving`/`threat` and `moveForcefully()`s toward
the perch with urgency-scaled target force — a hull far from its
perch transits at speed for the whole race window, and spacing/
pushing forces still leak in (only two labels are zeroed). The
positive A/B is real, but the kernel is not describing the shipped
movement, so kernel-level tuning reasoning (margin arithmetic)
is unmoored. Either make the execution brake (stop-like plant)
or rewrite the model's braking term to describe drift-to-perch
transit — and say which in the header. The
`DragoonHoldGeneralizationSuite` mirrors a *stop*-plant pilot
with latched state production doesn't have (Minors/Tests), so it
cannot adjudicate this.

### 4. Plant races judge one chaser; no multi-threat guard

`src/Micro/Actions/Combat/Decisionmaking/Combat.scala:83-124`,
`src/Micro/Actions/Protoss/BeDragoonVsSlowlot.scala:97-124`

Both race seams evaluate exactly one hull (designated-or-nearest /
nearest threat). Slowlot's plant runs before its own
margin/safety logic and bypasses `marginDelta` retreat entirely:
a dragoon vs two zealots plants beside the second closer when the
nearest one's race passes. Combat's plant zeroes the threat force
for **all** threats based on one chaser's arrival. There is no
isolation term comparable to DuelCommit's. (Iter2's pack
over-hold regression, correctly reverted, is evidence this risk
class is real.) Add a second-approaching-threat veto term to
both seams behind one kernel, suite-pinned.

### 5. DuelCommit revocation: shape-keyed, no provenance (partially fixed)

`src/Micro/Actions/Combat/Tactics/DuelCommit.scala:68,113-114,138-143`

Coverage is fixed (dead target, isolation loss, terrain barrier,
anti-starvation per hull — `9be9ce4b8..2f9d33784`, all
kernel-pinned). What remains from this review's pass: revocation
still clears **any** alive ground-melee `toAttack` (no
`== pick` check, no duel registration, no `isEnemyOf`) — targets
registered by other brains (BeZealotVsZealot, DT prey) can be
false-cleared, while `victimOutruns` reads only the weakest-
within-2 `pick`: if the registered victim ≠ pick, or flees past
2 tiles, no revocation fires. A per-unit duel registration (set
on claim, cleared on revoke/death) is the single provenance
decider; the shape heuristic was chosen because `lastAction` is
overwritten by Combat sub-acts — registration on the agent
doesn't have that problem.

### 6. Closability decided twice, inconsistently

`src/Micro/Actions/Combat/Tactics/DuelCommit.scala:113-114` vs
`src/Micro/Actions/Combat/Decisionmaking/Combat.scala:782-788`

DuelCommit: `topSpeed >` own (strict), weakest-victim-only,
claims via direct `Commander.attack`. Approach: `topSpeed >=`,
any Combat target. An equal-speed fleeing victim is claimable by
the duel and march-gated by Combat charge in the same frame.
"Can this victim be finished?" needs one kernel/one threshold.

### 7. Approach fix bypassable via `shouldChase`

`src/Micro/Actions/Combat/Decisionmaking/Combat.scala:577`

`shouldChase && idealDistanceForward>=32 → chase()` still runs
before the closability gate: a confident dragoon vs an
equal-speed kiting dragoon move-chases the presumptive point
past the terminus. The attack-order circling is killed; the
confident-regime follow is not. The StarEngine mirror has no
confidence/ideal-distance concept, so it cannot catch this.

### 8. Rich-hold and small-army hold keep multiplying homes

`src/Information/Battles/Types/JudgmentModifiers.scala:77-93`,
`src/Micro/Actions/Combat/Decisionmaking/FightOrFlee.scala:51,107`,
`src/Micro/Actions/Combat/Decisionmaking/Combat.scala:137-192`,
`src/Micro/Actions/Combat/Decisionmaking/PvZFightGate.scala`,
`src/Micro/Actions/Combat/Decisionmaking/BaseHug.scala`, hug tier
(`a9b746d4b`, `c703f002a`)

Rich-hold: still four implementations (judgment scale-zero
region, 190/1200 decide above the false decides, broader
`RichHold` below Scarabless/Disrupted, technique/latch guards
re-evaluating seams). Small-army hold: now **three** deciders —
PvZ gate (release ASU ≥145), BaseHug (≥8 warriors or ASU ≥120),
and the new PvZ hug tier (under 10 warriors and ASU ≤160,
terminus = main heart) — for one doctrine sentence. Rules 23/33
ask for one decider with named slot/vintage/override and the
exceptions as terms of that kernel. The hug tier's
reliability-floored ASU read (`c703f002a`) is correct in itself;
it should land as a term of the merged decider, not a third home.

### 9. DT-silence latch release still PvP-shaped (partially fixed)

`src/Macro/Facts/MacroCounting.scala:307-308,346-354`

Release gained a `dtShown` term, but for Terran/Zerg the
cannon-complete term can never fire, so a PvP-shaped inference
can still hold TvP/ZvP anti-DT reactions until DTs are shown or
the 8:00 release. Release should also fire on the race's own
detection (turret/comsat spawned) — or the latch should be
Protoss-only with the momentary read exported for other races.

### 10. Melee retreat latch 150f is unverified live (by its own commit)

`src/Micro/Actions/Combat/Decisionmaking/Combat.scala:238-240`,
`src/Micro/Actions/Combat/Decisionmaking/FightOrFlee.scala` (`retreatLatched`)

`55acb0787` triples the melee floor on trace evidence and states
plainly that live re-verification rides the next Steamhammer
capture (jar rebuild deferred). The kernel is pinned both
floors; the *behavior* claim (cycle break) is currently
unmeasured on the shipped jar. Treat as an open verification
item, not a defect — but it should not be quoted as measured
until the capture lands.

### 11. New army-roll memos duplicate each other

`src/Micro/Actions/Combat/Decisionmaking/PvZFightGate.scala` (rollMemo,
now also DT counts for pressure), Combat zealot-hold-back roll
(`10f4c177f`), `WorkerCombatSupport` army scan memo

Three per-frame army rolls (warrior counts, DT counts, ASU) with
independent memoization. One home (an `Army` roll memo) with the
fields as terms would give every reader the same vintage — rule
43's "one vintage" applied to the roll itself. Also note DT
pressure now forces posture+consensus from inside the gate's
memo (`7a23f3ca1`): the forcing is kernel-pinned and fine, but
the gate object is accreting responsibilities (gate latch +
roll + pressure) that belong in the posture decider.

## Minors / nits (open)

- **AAIR vintage + deadband:** vulture case reads live
  `agent.combat.technique` instead of the uniform
  `lastFrameTechnique` (`AlwaysAttackInRange.scala:90-93`), and
  its facing term has no 0.25px/f deadband while Combat/Slowlot
  do — flap-prone at swing cadence. The vulture branch also lacks
  the alignment/canAttack terms of the closer branch (union of
  two deciders, `AlwaysAttackInRange.scala:108-125`).
- **Approach kernel ignores min-range** (`Combat.scala:782-788`):
  a fleeing equal-speed target inside a min-range blind spot at
  dist ≤ weapon range passes and gets an unfireable attack order.
  Add the `pixelRangeMin` term `inRangeToAttack` already carries.
- **Sight term half-rule** (`Combat.scala:786`): visible-via-ally
  beyond own sight passes; cloaked-in-sight passes then falls
  through Commander's fallback. Kernel comment overstates.
- **Env parsing sharp edges:** `contains("0")` gates
  (`Combat.scala:909,921`, `UnassignedFormation.scala:117`) mean
  `=10` disables and `=false` enables; garbage
  `ERIDANWAVE_RENDEZVOUS_AIM` silently falls back; `aimRangePx`
  doesn't clamp a wildly negative aim to a sane range.
- **Walk deadband scope:** `walkSlotHeld` gates **any**
  `destinationNext` within 64px (Decision/Forced/Station outrank
  Terminus in the stack), not only formation slots
  (`Combat.scala:422-427`). Probably intended (hold near any
  destination) — say so in the comment; today it reads slot-only.
- **ReaverAAIR as a separate object** (`ReaverAlwaysAttackInRange.scala`):
  actor-keyed split is the rule-36 idiom, but a third AAIR-family
  writer beside `AlwaysAttackInRange` invites drift (its
  registration pattern already copies AAIR's lesson by hand).
  A case inside AAIR would keep one kill-switch and one ladder.
- **Spread border/zero residuals:** `clamp(32)` can pull the
  destination back inside the gate near corners and re-fire;
  exactly-stacked hulls get move-to-self (`Pixel.project` returns
  `this` at zero distance). Guard callers: skip the claim when
  the clamped destination still fails the gate or equals the
  hull pixel (`BeDetector.scala:245`, `BeCorsair.scala:253`).
- **Corsair flee overshoot:** margin passed is
  `pixelDistance(focus) + 10*32` into `blendDest` (which lands
  `own + away·margin`), so the destination is a further
  `dist(focus)` px out than the old hand-rolled ray it replaced
  (`BeCorsair.scala:228`). BeScout's leg matches its old dest;
  the corsair's doesn't — pass `10*32` alone for parity.
- **`RetreatPenalties.farWithdrawLive`** still reads partial
  `ourMain` (`RetreatPenalties.scala:54`); only caller is the
  CherryVis-gated posture board, so impact is skipped board rows
  on baseless maps. Cheap to total-ize like its siblings.
- **DT-silence seam evidence** is global counts + "a base scouted
  ≤2 min ago"; production at an unscouted second base is absent
  from the pool, so a normal army can read silent
  (`MacroCounting.scala:310-330`). Kernel clean, seam weak.
- **`unitsProduced` edge:** incomplete-at-frame-0 starters that
  complete later count as produced (display-only)
  (`MacroCounting.scala:107-109`).
- **ShotLog attribution limits** are now documented in its
  header; the header-sync was fixed in `d2e1c44fd`. Remaining:
  per-shot file IO on the firing path when enabled (duel-scale,
  acceptable).
- **ErrorLedger key:** `exceptionKey` still prefixes the simple
  class name (`ErrorLedger.scala:74`) despite the "fully
  qualified" claim for the frame part — same-named classes at
  the same line in different packages collide.
- **Doc drift:** `Separation` header says lands "exactly
  minTiles" (code: +16px overshoot); DuelCommit docs predate
  `duelRevoked` terms; AAIR header claim order (closer first)
  vs code (ladder first); shared `"HoldShot"` act label conflates
  Combat plant and Slowlot plant in logs/probes.
- **`bwapiInWeaponRange` silent-false** when either `unitInfo` is
  absent: simulated/memory hulls never fire from the Slowlot
  plant and degrade silently to move/stop (`CombatUnit.scala:174`).
  Fail-safe direction; worth a debug line.
- **Tangent cost asymmetry:** `windowCost` reprices unplaced
  hulls raw (no loyalty term) — bounded ≤1024px² bias, negligible
  at squad scale; noted for completeness.

## Architecture — concepts vs PurpleWave shape

1. **Funnel placement is right where it exists.** Combat plant is
   a Reposition sub-branch writing through forces +
   `moveForcefully`; AAIR/ReaverAAIR are pre-gate claims in
   `Fight.perform`; Slowlot rendezvous writes via the pinned
   `decision.set` slot; hunts write intent; DT pressure writes
   posture/consensus at squad level. No new movement writer
   outside the allowlist (163 pinned, gate green).
2. **Plant is now three executions sharing kernels** (AAIR
   potshot, Combat drift-plant, Slowlot track/stop/fire). The
   kernels are shared, which is good; the executions diverge
   (stop vs drift vs track-then-stop) and only Combat's matches
   its kernel model (Major 3). One execution shape with the
   fire discipline as a term would be the rule-23 endpoint;
   today the Slowlot brain remains the odd one out (it also
   sets `toAttack` before its own `Target.choose` and issues
   `Commander.attack/move/stop` directly — the funnel's
   re-decision on the edge reconstruction means its
   "attack order cannot move the hull" comment is not
   guaranteed by the code it calls).
3. **Decider multiplication is the recurring smell.** Rich-hold
   ×4, small-army hold ×3, closability ×2, army rolls ×3,
   AAIR-family writers ×3 (AAIR, ReaverAAIR, DuelCommit claim
   path). Each arrived as a measured trace fix; none was folded
   into the existing decider it neighbors. Rules 23/33/35 are
   the review standard here: name the closest existing object,
   prove a parameter/term doesn't suffice, cite the flicker
   measurement for stored state.
4. **Stored state mostly earned.** Latches cite traces (retreat
   latch, dance poll, DT-silence). The exceptions are the plant
   races (stateless per-frame — good) and the new army-roll
   memos (Major 11 — memos, not latches; still three homes).
5. **Env-gate defaults match promotion claims** (verified:
   tangent ON, hold-to-shoot v2 ON, rendezvous ON, aim −1).
   The remaining sharp edge is parse semantics (`contains("0")`),
   not defaults.

## Tests — fidelity notes

- **Solid:** kernel suites grew to 482 green with boundary-exact
  rows (duelRevoked terms, approachAttack equalities, hold-to-
  shoot thresholds, walkSlotHeld). Dead-kernel removal after
  AAIR narrowing is clean (zero consumers).
- **Mirror pilots remain the weak layer.** `DragoonHold-
  GeneralizationSuite` models a latched stop-plant with invented
  brake traversal, center distances where production uses edge,
  and `latencyFrames = 3` hardcoded while `World` defaults to 0
  and is never set — it validates kernels inside a pilot
  production doesn't ship. `DragoonKiteChaseSuite` has no
  confidence/ideal-distance concept (Major 7 invisible to it).
  `ReaverHoldSuite` pilot omits the new air term (relies on the
  +Inf default). Per rule 44 these are kernel-floor tests wearing
  acceptance clothes; either import the shipped seams or rename
  the claims.
- **Orphan-kernel suites:** `ReaverShuttleStaticAttack` kernels
  (`shouldLand`, `shouldStepOut`, margins) have no shipped caller
  (only `advantageBackoff` is reached, by a StarEngine pilot) —
  thorough tests pinning dead code. `TargetFilterFocus`'s
  `isSuicideMission` is hardcoded `false` in `legal()` while its
  suite tests the suicide branch as shipped behavior. Both
  should say "pilot seam, unwired" in their headers or be wired.
- **MacroLite honesty:** the treated arm asserts an urgent-cannon
  dispatch the shipped code cannot produce (shipped filters
  foundations to `Accepted` only; no urgent term in dispatch),
  and `MaxCurrencyFrames=1200` is hardcoded vs the shipped
  blackboard-scaled value. The harness doc admits the mirrors;
  test names/comments overclaim ("shipped formulas dispatch…").
  Rename the claims, or exercise `ProduceBuilding` directly.
- **Missing pins:** no seam test for rendezvous metric units
  (Major 2 — the suite pins `aimRangePx` arithmetic with a
  literal −1 instead of reading `Combat.rendezvousAimFrames`, so
  a default drift stays green); no state-machine test for
  DuelCommit revocation→repick cycling (Major 5); plant
  multi-threat term has no kernel yet (Major 4); `GG.onRun`
  gating/repeat-leave unpinned (kernel only).

## What looks correct (spot-verified at HEAD)

- Kernel math signs/units in HoldToShoot (approach components
  are true dots, signed own-component handled, single explicit
  tile conversion); BWAPI range direction matches JBWAPI
  semantics including min-range; iter2/3 reverts are real in
  code (`brakingFrames=4`, inside-branch loaded-gun-only).
- DuelCommit coverage fixes: dead-target pre-gate guard,
  terrain-barrier term, per-hull anti-starvation — each
  trace-cited and kernel-pinned; scarab credit resolves through
  one pure kernel with booked-hull precedence and no
  double-booking path.
- DT pressure / zealot hold-back: pure kernels with boundary
  suites, forcing rides existing posture/consensus slots.
- Walk deadband and tile-path routing are pure-kernel gated;
  hug-tier reliability read prevents fog flicker.
- Scripts: lock wait bounded and logged, retry bounds clamped,
  INT/TERM traps present, condition polls all bounded.
