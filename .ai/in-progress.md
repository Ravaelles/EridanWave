# In progress: formation holding (rewritten 2026-12-27)

## Handoff 2026-12-27 (session end — resume here)

Branch: `f/l`, pushed, clean tree at `f/l` tip (see git log).
Last verification games: Hao Pan W/L/W/L across the weekend
variance — single games decide nothing (rule 27).

Landed this session (all on f/l, newest last):
- Tangent assignment promoted to DEFAULT (env=0 restores greedy).
- HoldToShoot race ported from EriWave2 (kernels in
  `Maneuvering/HoldToShoot.scala`), dragoon HoldShot plant in
  Combat.reposition DEFAULT ON (gate deleted at promotion;
  minimap A/B fresh games: B never lost a fresh game).
- Dragoon-vs-vulture narrow case in AlwaysAttackInRange
  (dragoon + cooldownLeft<=4 + in-range + closing vulture ->
  shot now; prey ladder keeps Scourge priority). File split
  into SRP methods (run/dragoonVsVulture/preyLadder/...).
- DuelCommit: ranged isolation (reach + 1.5t margin) and
  victim-outruns gates + revocation of the registered duel
  target on isolation loss (keyed on target shape, not
  lastAction). Zealot-detachment pattern from Hao Pan traces.
- Approach closability gate (charge) + perch-clear march.
- ArmyStrength unseen semantics: display 999 (army fielded) /
  0 (none), never even-by-default; gates keep reliable 100.
  AS/ASU count ALL tracked foes incl. fogged (never-visible
  hulls cannot count - no information exists).
- Baseless-UMS crash class fixed: eager `ourMain` reads on
  combat paths (homeLastLine, PvpFarWithdraw, JudgmentModifiers,
  BaseHug, Tickle, BeCorsair hunt, RevealExpansion) now use
  `mainBaseOrBuilding` total accessor. Pattern: ourMain throws
  on empty pools; per-frame paths must use the total accessor.
- StarEngine: foe storm casters (World.castSide both sides, HT
  bodies start charged); MacroLite harness adapted to THIS
  tree's extracted kernels (ProduceBuilding companion:
  builderAdvanceFrames/needBuilderWindow; MacroSim companion
  maximumFramesAhead) + MacroLiteScenarioSuite +
  BuildOrderDTSuite (engine-derived detection).
- Attach flake ROOT-CAUSED and fixed: box-lock teardown race
  (wine-run refused while previous session tore down; batch
  counted stale logs). Now: bounded lock wait in wine-run,
  transient relaunch loop in ums-batch, condition polls
  instead of fixed sleeps across the launch path. Verified
  5/5 fresh launches. NOATTACH rate is now the honest metric.
- Test migration batches 1-4 landed (adapted suites) and the
  long tail STOPPED by owner decision (see next/test-migration.md).
- .ai pruned: REVIEW.md + followup-plan deleted (all verdict-ed),
  README/in-progress/starengine/tools updated to current state.

Critical learnings (do not rediscover):
- Transient batch rows are box-lock refusals, not pipe deaths;
  count only fresh-trace games in A/B verdicts until proven
  otherwise (ums-batch now retries + reports honestly).
- `speedApproaching` is instantaneous velocity: standing-to-fire
  units read ~0 and flap velocity gates; deadband 0.25px/f.
- Claim-once registrations outlive their gates: Combat follows
  `agent.toAttack` until re-chosen - gate revocation must clear
  the registration, keyed on target shape not act labels.
- Perch is sticky per frame and destinationNext() resolves
  perch ABOVE terminus: any "march to terminus" path must
  clear the perch first (walk() does).
- Env vars may not reach the bot JVM through scbw launchers;
  local run.sh paths do propagate (A/B batches prove it).
  TempUnitLog also arms via `bwapi-data/write/temp-log.txt`.

Open threads (owner validation first):
1. Owner replays: Terran vulture matchups (HoldShot plant +
   dragoon potshot case + DuelCommit revocation) and formation
   dressing on current geometry. Adjust from replay evidence.
   Follow-up analysis queued (next/README): widen the potshot
   case beyond vultures - kernel is already kind-generic pure
   numbers; verify speed-relative calibration on drag-vs-ling /
   drag-vs-zealot minimaps before widening the seam filters.
2. Tangent env-gate deletion after a confirming batch (same
   pattern as HoldToShoot promotion).
3. StarEngine residues: MacroLite supply blocking v2,
   EMP/feedback foe spells, acceleration (blocked upstream).

## Hold-to-shoot v2 generalization (2026-12-27, PROMOTED)

Vector race kernels (`HoldToShoot.shouldStandRace` /
`shouldPotshotCloser` / `alignedApproach`, brakingFrames=4):
both velocity components along the gap axis + braking decay +
alignment gate; potshot widened from vultures to any aligned
ground warrior (dragoons only); Slowlot plant claim added
(BeDragoonVsSlowlot owns early-PvP zealot frames). Dragoon-only
scope (owner order). Default ON; `ERIDANWAVE_HOLD_TO_SHOOT_V2=0`
restores v1. ShotLog instrumentation
(`ERIDANWAVE_SHOT_LOG=1` -> shot-log.csv; `scripts/shot-report.py`)
measures first-shot frame/edge tiles, hp pre-first/total,
durations per map.

A/B iter1 (n=5/arm, 1Zeal/3Zeal/1Ling/2LingUpg, out/ab-20261227-150832):
16W-4L vs v1 15W-5L; volley waste down everywhere; hp down 3/4
maps; durations down 3/4; 3Zeal flipped (1W-4L, k3 vs 0W-5L k0);
first-shot frame far earlier on ling maps (30->15f, 21->14f),
first-shot distance better on 2LingUpg (2.34->3.38t) but below
the spawn-advance baseline on zealot maps (3.91->3.38t - baseline
already fires at physical max there; subsequent-volley median
distance improved instead). Iter2 (braking2 + potshot inside
branch) regressed packs - reverted. Iter3 slowlot hold-window
fixed 1Zeal distance (3.88t, partial n=3) but cost hp on every
map - reverted. Lean 5-game smoke on the promoted default
(out/lean-v2promoted): consistent with iter1; 8Drag pack sane
(shot median 3.47t, plant rare in pack Engage).

Rendezvous follow-up (owner order 2026-12-27, 1Drag_v_1Zeal only,
n=5/arm): the Slowlot plant now TRACKS the firing point vs the
enemy's predicted position at gun-ready time instead of stopping
in place (stop = emergency fallback only). Vs stop-plant iter1 on
that map: first shot 23f->17f (baseline v1: 21f), first tiles
3.38->3.44 (v1 3.91 - spawn-advance baseline stays ahead on this
one number), hp 38.6->36.6, duration 492->483f, all-volley median
2.49->2.53t. Dominant vs stop-plant on every metric -> promoted
default ON (`ERIDANWAVE_HOLD_RENDEZVOUS=0` restores stop).
Combat-side plant unchanged (urgency drift). Produced display
now counts only units completed during play (unitsProduced;
starting roster excluded - verified "Produced : none" on 1v1 UMS).
Fire gate is the BWAPI-native range read
(`CombatUnit.bwapiInWeaponRange`): attack orders issue only in a
frame BWAPI itself reports in-range; out of range the plant only
moves (owner order - no chase-step waste). Aim calibrated by
sweep (aimFrames = closure frames past weapon range):
+2 22f/3.16t/hp30.8, +1 23f/3.34t, 0 17f/3.44t/hp27.8,
-1 17f/3.56t/hp25.4/473f (best, default), -2 17f/3.25t.
Stop-to-stamp overshoot includes order latency (~3f) by physics;
the aim knob minimizes the controllable part (owner target 0-1f).

DuelCommit hang saga (owner orders 2026-12-27, Crona traces):
three stacked mechanisms, all fixed and trace-audited
(GAME_28AA40E1: max bare DuelCommit span 4f, was 5360f):
(1) dead/departed duel target never revoked - Combat never
re-chooses while toAttack is Defined -> duelRevoked kernel
(dead / isolation-gone / ranged / outrun / unreachable terms,
unconditional dead-clear at perform entry);
(2) terrain-barrier sleep loop - geometric gates green through
cliffs/minerals while BW never arrived, re-issued attack orders
starved Combat -> travelling-distance claim gate + one claim
per weapon cooldown PER HULL (per-target keying let alternating
picks defeat it);
(3) act-label self-perpetuation - DuelCommit entry credit +
restoreAction froze the chain at bare DuelCommit through
legitimate station holds (TempUnitLog positions: hull at
station d=0, stuck 0/0) -> declined claims remove their entry
credit; claims re-act explicitly.
Detector expansion floor (owner order 2026-12-27): scout post,
spread, scout-tile tail AND Spot destinations never claim
inside 5 center tiles of an enemy that can hit the eye
(expansionAllowed kernel). Crona audits: 10/12 observers died
pre-floor (Flee<->Spot yo-yo) -> 2/4 post-floor, no yo-yo legs
before death; remaining deaths are caught-while-fleeing.

Batch protocol (owner order 2026-12-27): verification batches
run LEAN - at most 5 games per ums-batch invocation (speed 0 /
frameskip 1000 already default; per-game cost is Wine/JVM launch
overhead, 20-45 s real). Statistical n=5/map A/B only when a
promotion verdict truly needs it. Owner replay validation of v2
(PvT vultures, PvZ ling packs, PvP zealot duels) remains the
visual gate; gate deletion follows a confirming lean batch.

## Current state

Formation geometry is the ANCESTOR geometry plus the measured
changes that survived (full history in git log; the long
2026-12-21 saga record was pruned 2026-12-27):

- Anchor: vanguard centroid (ancestor weighted exemplar).
- Enemy anchor/face: mean of all enemy warriors within 20 tiles
  of the pack centroid, falling back to nearest target / ancestor
  path face.
- Apex: at the pack's current gap from that mean along the
  mean→pack-centroid bearing (centroid, not exemplar pixel).
- Engage slots are LIVE placements (frozen slots measured and
  removed); pack break is simultaneous via the latched contact
  streak (12 sustained engaged frames, both Combat hold and
  slot release read it).
- Slot assignment: tangent-order DEFAULT since 2026-12-27
  (A/B n=5: 7W-3L vs greedy 4W-6L; dressing metrics arrivals
  370 vs 103, median slot distance 58px vs 104px).
  `ERIDANWAVE_TANGENT_ASSIGN=0` restores greedy+loyalty.
- Slot guarantee: every hull has an anchor (nearest produced
  placement fallback, engage then disengage).
- Slotless hulls: whisker station at 0.7 edge tiles from the
  nearest living grounded squadmate; DTs exempt from formations
  entirely (intent terminus is their station).
- Charge/approach: attack orders gate on closability
  (Combat.approachAttackApplies) - same-speed fleeing targets
  are marched to instead of circled forever. Hold-to-shoot
  plant (default ON since 2026-12-27): a dragoon whose gun
  returns before the chaser reaches speed-scaled effective
  range stands its ground in Reposition.

## Open problems

1. **Owner visual verification pending.** Owner watches visible
   games; our metrics are headless logs. Formation angle looked
   correct in audits after the enemy-mean anchor, but the last
   visible check predates the rollback - recheck on current
   geometry. Terran vulture matchups (HoldShot plant, dragoon
   potshot case) are owner-replay territory by design.
2. **Detachment residue (measured 2026-12-27, no change
   shipped):** opening episode shrunk to ~15f (slot distance
   converges by f190); dominant residue is a mid-game retreat
   detachment of the audit-selected hull. Reopen only if
   detachment reads wrong visually or a multi-run audit shows
   the opening share back. Suspects if reopened: slot creep
   under target/threat forces.
3. **Approach dominance from frame 0** (close-spawn maps):
   units charge before the first formation exists; back-rank
   slots cannot be reached before contact on close-spawn maps.
   Pre-formation hold measured worse and reverted - do not
   retry without a distinguishing metric.

## Closed (do not reopen without new evidence)

- Frozen slots, dress legs, medoid anchor, closing apex,
  pre-formation hold, dressed-mean gate, quarter-pack latch,
  fraction-entry latch, settle target-force dampening, push
  override (measured not the mechanism), wounded-dragoon kite
  (env-gated OFF permanently, harmful in A/B), tangent
  assignment env gate (promoted to default).

## Measurement recipes

- Selected unit behavior sequence:
  `ERIDANWAVE_TEMP_UNIT_LOG=1 bash scripts/run.sh --map=... --speed=0`
  then read `bwapi-data/write/temp-unit.log`. On scbw/ladder
  paths the env may not reach the JVM - arm via file instead:
  write `all` (or `1`) to `bwapi-data/write/temp-log.txt`
  (scbw slot write dir) before launch.
- Whole-population distances: `ERIDANWAVE_TEMP_UNIT_LOG_ALL=1`
  (file arm: `all`).
- Detached audit: `ERIDANWAVE_DETACHED_AUDIT=1` + run.sh (local
  env reaches the JVM on the local path).
- Formation geometry audit: direct wine-run with
  `--formation-audit` + `scripts/formation-audit.py`.
- A/B: `bash scripts/ums-batch.sh --ab=<ENVNAME> --maps=... --times=N`
  (arm A env unset, arm B env=1, same jar; compare-ab.py prints
  the table). Count only games with fresh traces - transient
  (attach-refused) runs are retried by the batch itself now.
- Verification ritual: build-jar.sh, scripts/tests.sh,
  decision-writers gate, check-blank-lines on touched files.
  Agent runs: headless only, `--speed=0` (tools.md).

## Key files

- `src/Micro/Formation/FormationStandard.scala` - formation geometry.
- `src/Micro/Formation/UnassignedFormation.scala` - slot
  assignment (tangent default), whisker station.
- `src/Micro/Actions/Combat/Decisionmaking/Combat.scala` - duel
  dispatch (techniques, settle hold, hold-to-shoot seam).
- `src/Tactic/Squads/SquadAutomation.scala` - march terminus =
  formation slot.
- `src/Debugging/TempUnitLog.scala` - rule-41 instrument (keep
  the call site; arm by env or temp-log.txt file).
- `src/Information/Battles/Army.scala` - global strength reads.
- `scripts/ums-batch.sh` + `scripts/compare-ab.py` - A/B harness.
