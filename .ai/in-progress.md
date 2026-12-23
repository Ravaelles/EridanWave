# In progress: formation holding (written 2026-12-21, end of context)

## Mission context

Branch `f/e` on the PurpleWave ancestor base. Owner direction for the
formation work: we want the pack to actually dress into its formation
slots BEFORE contact (close to its own depth, facing the enemy mass),
instead of attack-moving straight at the enemy. Owner repeatedly
observed: units perform `Approach` from the first frames and never
visibly form up. This file records what was tried, what the logs proved,
and what remains open, so work can resume after a context refresh.

## Current state (HEAD)

Formation geometry is the ANCESTOR geometry plus two measured changes:
- Anchor: vanguard centroid (ancestor weighted exemplar), NOT medoid.
- Enemy anchor/face: mean position of ALL enemy warriors inside
  20 tiles of our pack centroid (`FormationStandard.meanWithin`,
  owner order 2026-12-21 evening), falling back to nearest target /
  ancestor path face. The earlier five-nearest-inside-11-tiles mean
  measured empty at the first formation on 16Drag (f25: one enemy
  inside 20 tiles), leaving the ancestor goal-path face 78 degrees
  off the enemy centroid - the "standing sideways" reports.
- Apex: when that mean exists, apex is built directly at the pack's
  current gap (minus 1 tile) from the mean along the mean->pack-centroid
  bearing (`apexPointAtRadius` from `group.centroidGround` - a smooth
  mean, NOT the vanguard exemplar pixel, whose identity flips moved the
  bearing by tens of degrees between rebuilds). Otherwise ancestor
  pace-scored apex.
- Formation hold (2026-12-21, after the rollback): inside engage(),
  `settleBeforeContact` widens pushThrough so the pack travels to its
  station (act "Settle", Shove escalation) until LATCHED pack contact
  (12 sustained engaged frames, `DestinationStack.formationBreakStreakFrames`
  - owner order 2026-12-22, replacing the any-hull trigger that broke
  at first formation on 8Drag); no combatEval term (measured ~1.0
  parity at spawn, gated nothing - owner ordered it dropped). Engage slots are LIVE
  placements again (owner order 2026-12-22 evening): the frozen-slot
  experiment was removed as a measured mutant - stations constant
  f26->f1770 on 8Drag while live formations rebuilt elsewhere, then
  a wholesale jump at release; units visually ignored the moving
  formation. Live slots creep with the pack (median station jump
  39px per rebuild on 8Drag), break stays simultaneous via the latch
  (spread 4f), last-Settle distance 63px mean at the break. Batches
  x5: 8Drag 3W-2L (35:30), 15Drag 4W-1L (74:50), 16Drag 4W-1L (77:49)
  (`DestinationStack.nextFrozenStation` kernel + suite): tactic-tick
  rebuilds otherwise jump the slots exactly at the break (pack mean
  distance jumped 72px -> 336px at the frame-52 rebuild on 16Drag).
  The old dress leg / walk settle remain deleted. Movement to slots
  is otherwise the ancestor way: march terminus = formation slot
  (`SquadAutomation.getTravel`). `ERIDANWAVE_FORMATION_ORIGINAL` env
  switch was deleted with the rollback.

Kept from the whole campaign (separate tasks, do not re-litigate):
Army.strength/strengthUnits reads, skimStrengthUnits accumulator,
TempUnitLog + rule 41, ums-batch --ab harness + compare-ab.py,
wounded-dragoon kite (env-gated, default OFF), shuttle survival,
all final-review fixes, ShowStations debug view, placements audit
(FormationPathAudit.logPlacements, gated by auditFormationPaths /
ERIDANWAVE_FORMATION_AUDIT), HUD AS/ASU (ShowHeader top-right).

## Evidence (temp-unit logs, population ALL mode, 16Drag_v_16Drag)

Early phase (<300f), distance of each dragoon to its station pixel:
- Current HEAD (ancestor geometry + enemy-mean anchor + centroid bearing):
  median 118px, arrivals <=48px: 325 samples, station jumps 13% of pairs.
- ORIGINAL env mode (pure ancestor): median 180px, arrivals 65, jumps 12%.
- Rolled-back stack (medoid anchor + closing apex + settle/dress):
  median 201-292px, arrivals ~0 in selected-unit sampling, jumps 31%.

Break metrics (owner order 2026-12-21; per-unit first duel act after
holding, 16Drag ALL temp-log): distance to the held slot on the last
Settle sample before the break, and the break frame itself.
- Contact-only settle, no freeze: break median f53, last-Settle
  distance mean 176.8px / median 78px (slots jumped at the f52 rebuild).
- + frozen slot, ancestor-facing slots (previous commit): break
  median f87, mean 28.7px / median 12.5px, min held median 4px.
- Face-angle audit (FormationPathAudit, unthrottled, enemy20/enemyAll
  logged; early <300f): 5-nearest/11t face vs enemy-all centroid
  median 13deg / mean 16deg / max 78deg (f25 first formation).
  MEAN20 (current): median 0deg / mean 1deg / max 9deg; first
  formation f25 already Engage with face = enemy centroid.
  Cost on 16Drag: correct-angle arc slots sit ~180-450px from spawn
  positions, contact at ~f72 arrives before dressing finishes
  (last-Settle mean 183px) - physics of the close-spawn map, not a
  gate problem. Two variants measured worse and reverted: centroid
  gap for the apex radius (216px) and ancestor apex with MEAN20 face
  (228px, break f54). Batch x5 MEAN20: 1W-3L + 1 NOATTACH (kills
  57:53) - weak but inside mirror variance at this n; not verdicted.
- Pre-formation hold experiment (hold frames 0-25 before the first
  tactic tick): measured WORSE (mean 51.1px / median 41px) - reverted.
- First duel act overall is still frame 0 (Chase/Approach before any
  formation exists at ~f26); the hold governs the post-station phase.

15Drag_v_16Drag experiments (owner order 2026-12-22; baseline =
MEAN20 + settle-to-contact + frozen slots):
- Baseline: batch 5W-0L, kills 80:48; break median f197,
  last-Settle mean 41.5px; pre-contact duel acts only f0-24
  (30x Chase, no station yet), zero from f26 to contact.
- Dressed-mean gate (release only at contact AND mean distance
  <=1.5 tiles): batch 0W-5L, kills 45:69. Owner corrected the
  premise himself (after contact we MUST break and fight) -
  reverted uncommitted the same day; never landed.
- Pre-formation hold (suppress charge()/chase() until the first
  engage formation exists; f0-24 shows Forming, zero Chase):
  batch 2W-3L, kills 57:56; break f105 at 121px mean (contact
  arrives before dressing finishes). The f0-25 charge actually
  pre-positions the pack into the slot arc - same lesson as the
  16Drag E2. Reverted uncommitted; verdict stands unless the
  owner overrides knowing the batch cost.

8Drag_v_8Drag diagnosis (owner order 2026-12-22, "some units lunge
forward"): act discipline in the hold window is clean (zero duel
acts f32-166, pack break spread 2f at f167-169) - the visible
lunge is the f26-29 window: at first formation the any-hull
squadEngagedUpon trigger is already true (front hull in enemy
range after the mutual f0-25 charge) so settle releases into
Approach, then contact flickers off through the visibility edge
and settle re-engages at f31. Fix landed: latched pack contact
(DestinationStack streak, 12 frames sustained) gates BOTH the
Combat hold and the frozen-slot release - one decider, pack-wide
simultaneous break by construction. Measured: 8Drag batch
3W-2L (33:25) -> 4W-1L (39:16) and 4W-1L (39:23) on two runs;
15Drag batch stays 4W-1L (79:37) vs 5W-0L baseline (80:48).
Rejected variants, measured and reverted: quarter-pack fraction
threshold (8Drag 5W-0L but 15Drag 1W-4L - held under fire too
long on the bigger pack) and gating charge()/chase() through
travelToStation (abuse's closing poke starved the latch of
sustained contact; diagnostic DEFEAT, break f791).

Unstick diagnosis (owner order 2026-12-22, Idle->Unstick seen in
visible games): seeminglyStuck has two counters - failing-to-move
(>24f pixel-identical while tryingToMove) and failing-to-attack
(>42f in range, cooldown 0, no volley). Temp-unit counters on
8Drag: attack counter max 8 (never fires headless), move counter
climbs to exactly 24 on slot-settling hulls (stationary at their
slot, force-sum destination >32px away, blocked by neighbors) and
Commander.stop() resets it - Unstick fires mid-Idle-chain and is
invisible in last-act logs. Essence fix landed: Unstick.allowed
also requires nine still frames (pixel != pixel(9) blocks it), so
the stop only fires on genuinely wedged hulls; maneuvering units
flagged by the attack counter are left alone (the move counter
already implies 24 still frames, so true wedges are unaffected).
Selected-unit chains still show Unstick on hulls stationary for
30f+ (mop-up), as intended. Batches: 8Drag 4W-1L (39:28, third
consistent latch-era series); 15Drag 2W-3L (59:56) this series -
inside this map's observed swing (57-80 kills across series);
owner visual check at normal speed remains the arbiter for the
original visible-mode report, since headless latency differs.

Detached-unit audit (owner order 2026-12-22 evening;
Debugging.DetachedUnitAudit, env ERIDANWAVE_DETACHED_AUDIT=1,
every 5f for the dragoon nearest the enemy: allyEdge/enemyEdge/
slot distances + behavior chain; DETACHED = holding AND ally
edge >1 tile AND slot >1 tile): on 8Drag the selected hull
flags detached in short episodes (f30-45 unit115 ahead of its
slot line after the opening charge, ally edge 122px; f75-80
after a break->re-form flicker with the enemy already in
range). Two true-latch variants were measured and REVERTED
uncommitted: entry12/release12 (oscillation reduced but
approach re-form f50 -> detached f50-165) and entry12/release48
(8Drag batch 1W-4L - entry fires on spawn-proximity contact,
whole approach undressed). The shipped streak semantics stay.
Open next experiment (not landed): entry on fraction>=0.25 AND
exit on sustained disengagement - fraction entry alone broke
15Drag (1W-4L), so this needs its own A/B. StarEngine scenario
DetachedUnitScenarioSuite pins the kernel in engine physics;
force-summation detachment itself is only observable live.

Slot guarantee (owner order 2026-12-22 evening, landed):
no orderable unit may lack an anchor. Kernel fallback now
picks the produced slot nearest the leftover unit (duplicate
allowed), the cross-class leftover pass does the same, and
FriendlyUnitInfo.formationEngage no longer filters by
placement: stationEngage falls back to the nearest produced
placement (engage formation, then disengage) - the read-time
guarantee for hulls that join after a rebuild. Mean pack
slot distance on 8Drag f26-160: 124px (base) -> 109px (slot
pull) -> 96px (guarantee); early detached episodes for the
front hull remain (opening-charge overshoot past the slot
line, push override), batch 4W-1L (35:27).

Slot-pull weight (owner order 2026-12-22 evening, landed):
while settling, Forces.travel toward the station is scaled by
Combat.slotPullWeight - base 4x, exponential in slot tiles
(capped 8), x2 for a front outlier (>2x closer to its nearest
enemy than the pack average), and NO combatEval exception
below 9.5 (stand-down only at >=9.5). Measured on 8Drag:
slot distance at f110 for the front hull 52px vs 154px
baseline, detached samples 8 vs 9 - early episodes persist
because MicroPathing.moveForcefully follows the strongest
push radians over the force sum whenever a push touches the
hull (push override), which no weight can beat. Batches:
8Drag 4W-1L (37:23), 15Drag 2W-3L (71:72, inside this map's
swing). The push override is the next root cause to attack
if detachment still reads wrong visually.

Batch series lost/game on 16Drag x5 (speed 0 + frameskip 1000):
14.2 (early stack) -> 9.8 -> 8.5 (dress A/B arm) -> 9.4 (creep) ->
7.0 (ancestor rollback) -> 11.8 (current HEAD, wins avg 10.75) ->
12.6 (hold + freeze, 3W-2L). Mirror variance at n=5 is large;
treat single series as indicative only.

## Root causes found (in order of proof)

1. **Flicker**: memoryless settle gate at the 12-tile edge flipped
   Settling<->NoEnemyNear every few frames (break-log sequences).
   Fixed by latch, then removed with the gate itself in simplification.
2. **Push override**: moveForcefully follows the strongest traffic
   push's radians instead of the force sum; settling hulls drifted
   away from stations. Mitigated by Shove escalation (still in dress
   code paths that remain? dress was rolled back - escalation only
   survives inside removed code; pushThrough is ancestor nudged-only).
3. **Dress shadowed**: dressLeg sat behind pushThrough and never fired
   (0 samples) until reordered. Now deleted with the rollback.
4. **Moving-target slots**: closing-radius apex tied slots to the
   pack's current average gap, so slots advanced at pack speed and
   arrivals stayed ~0 while stations jumped ~300px between samples.
   Ancestor apex (enemy-vulnerability edge along the vanguard path) is
   static once reached, so arrivals happen (above).
5. **Vanguard exemplar bearing flips**: apex bearing measured from an
   actual unit pixel whose identity flips between front hulls swung
   the bearing by tens of degrees per rebuild (station jumps 31%).
   Centroid bearing (current HEAD) removes the identity flip.

## Open problems (ranked)

1. **Approach dominance from frame 0.** On close-spawn maps (16Drag)
   armies spawn in sight: Fight technique triggers immediately,
   charge()/Reposition own the frames, and units attack-move before
   any dressing can complete. Partially addressed 2026-12-21 by the
   engage()-slot settle + frozen slot (see Evidence): post-station
   breaks now happen at 28.7px mean held distance, but units still
   charge during frames 0-25 before the first formation exists, and
   back-rank slots ~300px ahead cannot be reached before contact on
   close-spawn maps. The pre-formation-hold variant measured worse
   and was reverted. Remaining candidates: earlier slot assignment
   and slot-assignment churn (problem 2). A/B via ums-batch --ab
   (harness exists).
2. **Slot assignment churn.** OutwardFromCentroid greedy assignment can
   swap slots between rebuilds (station jumps still 13%). Tangent-order
   assignment (old CrescentLine) is the candidate stabilizer.
3. **Wounded-dragoon kite verdict. CLOSED 2026-12-23.** Env-gated
   (ERIDANWAVE_WOUNDED_KITE=1), default OFF. A/B vs Protoss:
   harmful (v1) / waste-down but W-L noisy (v2). Zerg A/B run
   2026-12-23 (Drag_v_LingsUpg x5/arm, out/ab-woundedkite-zerg2):
   A 5W-0L k40.0 l2.0 vs B 4W-1L k39.6 l5.6 - harmful there too.
   Stays off permanently; reopen only with a different trigger.
4. **Attach flake.** BWAPI pipe attach intermittently dies/loops
   (~10-30% of launches, worse in clusters after many runs).
   Mitigations in place: kill-cleanup sweep, --override-box-lock,
   HELLO_GRACE=180, smoke retry x3. Root cause (JBWAPI/ChaosLauncher
   timing vs stale Wine session state) undiagnosed.
5. **Owner visual verification pending.** Owner watches visible games;
   our metrics are headless logs. Formation angle looked correct in
   audits after the enemy-mean anchor, but the owner's last visible
   check was before the rollback - recheck on ancestor geometry.

## Measurement recipes

- Selected unit behavior sequence:
  `ERIDANWAVE_TEMP_UNIT_LOG=1 bash scripts/run.sh --map=... --speed=0`
  then read `bwapi-data/write/temp-unit.log`
  (dragoon nearest the enemy, change-only, with station distance).
- Whole-population distances: `ERIDANWAVE_TEMP_UNIT_LOG_ALL=1` same path
  (per-dragoon per-perform samples; file resets per game).
- Formation geometry audit: direct wine-run with `--formation-audit`
  (run.sh --formation-audit is rejected by LaunchConfig unknown-arg;
  env ERIDANWAVE_FORMATION_AUDIT=1 is overwritten to 0 by wine-run
  unless the flag is passed to wine-run directly).
- A/B: `bash scripts/ums-batch.sh --ab=<ENVNAME> --maps=... --times=N`
  (arm A env unset, arm B env=1, same jar; compare-ab.py prints table).
- Verification ritual: build-jar.sh, scripts/tests.sh, decision-writers
  gate, check-blank-lines on touched files. Agent runs: headless only,
  --speed=0 (tools.md).

## Branch composition (f/a..HEAD, oldest first)

```
fe7286d65 Rename PurpleWave references to EridanWave
740a16c24 Delete the legacy PurpleWaveSCHNAIL native launcher source
52c376396 Trim vendored dependencies to sources we compile
38046a628 pom: drop dead commons-lang3 and javajps source, filter natives
83bc89883 Ignore dashboard run history (regenerated per game)
71ceb4dfc Per-unit behavior history above units (port from f/step-a)
da241f57c CombatEval readout at the bottom of the unit stack
616486d39 UMS ground-path gate on target acquisition
ecdf7a0f1 Restore dashboard static files
1c9b19dd6 Record UMS smoke baseline (pretty JSON)
bc463e779 Port GameSummary score board from f/step-a
7ba6542ea Escape % in map labels; smoke frame check reads real log homes
2889b30df ums-smoke: frame check reads only the newest bot log
1b67320c1 CherryVis parity stage 1-2: tasks, probe notes, first-seen deferral
8a953ab9a Headless frameskip 1000 by default
e7eb16500 Port Bases/BaseLocations/Chokes geography concepts
c72b4cd49 CherryVis board rows: ArmyStrength and MiddleChoke
e993be4f1 ExpansionReasons ledger + board row
7950649ff ums-smoke: per-map fail flag for the retry pass
392ff9aac Sweep stale Wine session state; smoke retries up to 3 attempts
20570fbb5 wine-run: HELLO_GRACE env instead of hard-coded 60s
f5adec448 Color the action history: %c marker, newest yellow
c9b61f98e Transfer knowledge base from f/dropped-messy-2026, pruned
2f13d8668 Exit on game end in any Wine session, not only marked ones
260ea21c2 Port test batch 1: HitCounter, ArmyStrength, WoundMargin suites
f75ae9802 Record deferred conventions decisions; relax rule 30
63b04eb2e Queue test migration in .ai/next with review discipline
b09b0f6f6 Record architecture-difference analysis in MIGRATE-TO-FRESH
c3a4f9a51 Conventions: architecture guardrails (rules 32-37)
494a28923 Conventions: intent contract rule + glossary of PurpleWave terms
e6a846e81 Baseless maps: guard scout zones against empty ourBases
014f58c46 UnitBehavior marker: only order-issuers log as unit behavior
0b9508e23 Adopt UnitBehavior marker in dragoon/zealot brains + Retreat
81007101d mainBaseOrBuilding: total main accessor + situation rule 39
6bf651812 Commited generic files
20f079b2c Per-class breakdown in the end-of-game score box
610e3cf76 Group Fight chain by race with section comments
6ff6e8b71 Clean up
2154632af --override-box-lock: kill stale lock holders and take the box
5dca75afd DT_v_ maps: painting on, speed clamped to 20
0169e261f Enemy/We race helpers delegating to exists/self semantics
edf3c09f2 DT engages past the 7.5-tile static floor
4fc41017b SquadDarkTemplar: extract named methods, drop dead hideyhole code
ed7195fb0 Conventions rule 40: tests before refactoring
7d8a57628 Pin SquadDarkTemplar behavior with pure kernels + suite
a6e0ed60a Delete disabled jbweb / JBWEBWrapper
e05d86754 .ai cleanup: outdated facts, line-ending rule retired, history recorded
b94de4591 Record why the old branch died and the check-first lesson
da95eaadf Decide MIGRATE sections 1-2: light contract, tests-first settled
18592f8c7 Second overriding principle: skepticism toward owner directions
81de4ca9f Decide MIGRATE sections 3, 4, 6; refresh decision-writers gate
d5560b398 Delete MIGRATE-TO-FRESH.md: every section decided or encoded
f2196c861 ShowStations: grey slot circle + line per warrior, visible-local only
5f5db6b52 Tools: agent verification games are always headless
de63288fd VolleyWaste: idle-blade channel + stdout score lines
a73ae466d Formation settle: threat-centroid face and slot travel before contact
aaf11cbde Review A: exact-speed frameskip, env shadowing, UmsMode path gate
2ca596344 Review B: bwapi.ini path resolution for post-launch readers
a9cd0c184 Review C+E: DT berserk latch, choke pick/cache, ledger hygiene
015afea2c Review D: DT static-target filter, O(1) reachability, act logging
cca2966b8 Wounded shuttle survival: evacuate instead of delivering into fire
c66b1898e ums-batch --ab: two-arm A/B comparison from one jar
1aa2b2a93 Wounded-dragoon kite behind env flag (A/B-ready)
56287e87a Wounded-dragoon kite v2: edge hold during cooldown only
21dda1291 Formation hold stack: medoid anchor, closing apex, frozen dress slots
96772094f Final review fixes S1+S3: settle guards, slot lifetime, dead code/docs
24a10bf79 Final review fixes S2: compare-ab correctness, --ab validation, guards
059f23a6d Final review fixes S1 (FormationStandard): scoped siege/anchor
056da6827 Pack anchor is the enemy medoid of the four nearest warriors
86df0c2d9 Anchor and creep on warrior medoids, not worker-inclusive means
7a2ec94d2 Revert formation stack to ancestor geometry
b54739fda Formation anchor: mean of five nearest enemies within 11 tiles
04a1bbef1 Apex bearing from pack centroid, not vanguard exemplar
```

## Key files

- `src/Micro/Formation/FormationStandard.scala` - formation geometry
  (vanguard anchor, enemyMean face/apex, arcSlots, placements audit call).
- `src/Micro/Actions/Combat/Decisionmaking/Combat.scala` - duel dispatch
  (techniques, pushThrough, kite env gate, TempUnitLog hook at perform end).
- `src/Tactic/Squads/SquadAutomation.scala` - send(): march terminus =
  formation slot (the ancestor movement mechanism).
- `src/Debugging/TempUnitLog.scala` - rule-41 diagnostic helper (keep the
  call site; disable via env, do not delete).
- `src/Information/Battles/Army.scala` - global strength reads (AS/ASU).
- `scripts/ums-batch.sh` + `scripts/compare-ab.py` - A/B harness.

## Why this took six rounds (post-mortem, owner order 2026-12-21)

The formation saga consumed many turns and several commits without
converging, while smaller tasks around it landed cleanly. Causes,
in order of damage:

1. **Gates instead of measurements.** Each "units don't form up"
   report was answered with a new gate/branch (settle verdicts,
   thresholds, latch, dress leg) instead of first measuring the
   movement orders themselves. The temp-unit log - added only at
   round three - immediately showed the real early behavior
   (Approach/Reposition dominating from frame 0, stations moving
   under settling hulls). Rule 41 now mandates this, but the
   deeper error was treating every symptom as a missing condition
   rather than as missing evidence.
2. **Stacked variables.** Anchor, apex geometry, face selection,
   settle gates, slot freezing and creep were changed in
   overlapping combinations, so no outcome could be attributed to
   any one change. Several changes also cancelled each other
   (settle travel vs push override vs charge preemption).
3. **Root-cause claims ahead of causal proof.** "Moving slots"
   and "push override" were stated as causes from correlational
   logs; the push-override reading had an equally consistent
   alternative (the target force in the same branch), and the
   moving-slot theory was never tested with a frozen-slot
   experiment before being built upon. Proven defects (flicker,
   dress shadowing) were real but secondary.
4. **No acceptance metric defined upfront.** "Looks better" and
   W-L at n=3-5 (mirror variance larger than any effect) were
   used as verdicts for several rounds. The arrival-based
   criteria (median distance-to-station early, arrivals <=48px,
   station jump rate) existed only from the temp-log work on.
5. **Environment noise treated as signal.** Attach flakes
   (dead clients, UNKNOWN rows, stale temp logs) repeatedly
   masqueraded as behavior changes and poisoned measurements;
   two "regressions" during the saga were attach flakes.
6. **Geometry treated as one blob.** Anchor (medoid vs vanguard),
   apex selection, face selection, slot arc generation, slot
   assignment and movement dispatch are separate decisions with
   separate failure modes; changing them together made the
   90-degree reports undiagnosable until each was measured
   separately (audit lines for geometry, temp log for movement).

Process fix (conventions rule 42, same commit): define the
metric before the change, baseline it, change ONE variable,
re-measure, and revert the change if the metric does not move.
After two failed attempts on the same symptom, code changes
stop and only measurement instrumentation lands until the
mechanism is evidenced - the temp log is that instrument, and
it should have been the first step, not the third.
