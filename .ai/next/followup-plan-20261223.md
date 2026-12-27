# Follow-up plan (written 2026-12-23, context reset point)

Resume order: read `.ai/conventions.md` (esp. rules 40/41/42/43/44),
`.ai/in-progress.md`, then this file. Work on the current branch
(`f/g` at writing time, HEAD `58841593d`). Verification ritual per
change: blank-lines on touched files -> `scripts/tests.sh` ->
relevant StarEngine suites -> live games headless `--speed=0` only.
One variable per experiment (rule 42); every bug gets a regression
test at the highest feasible level (rule 44).

## 1. Push override: measure before touching (detachment root cause?)

Context: `MicroPathing.setWaypointForcefully` replaces the whole
force-sum direction with the highest-priority traffic push's
radians whenever any push touches the unit - slot pull, spacing,
threat and target forces are ignored in that moment. That is the
prime suspect for residual detachment (front hull shoved forward
by packmates behind, unable to settle back), but detached-audit
samples so far sat at pushPri=Freedom, with a sampling-timing
caveat (priority resets between perform and audit).

Step 1 (instrument only): extend DetachedUnitAudit (or TempUnitLog
ALL) to log, for the selected hull, at perform time: received push
priority, push radians vs force-sum radians divergence, agent
priority. Run 8Drag_v_8Drag, quantify: % of detached samples where
a push was active AND its direction diverged >30deg from the sum.
Step 2 (only if measured): gate push-following by priority in
`getPushRadians(unit)` - follow pushes only above the unit's own
agent priority (settle escalates to Shove, so Bump/Nudge pushes
from behind stop overriding slot travel; Dodge-class pushes still
win). Re-measure detached episodes + batches 8Drag/15Drag before
keeping. Do not ship the gate on theory alone.

VERDICT 2026-12-23 (measured, gate REFUSED): force-vector
instrumentation landed in DetachedUnitAudit + TempUnitLog ALL;
8Drag_v_8Drag headless run: detached samples 17/164 (episodes
f0-30, f55-80, f100-130), pushPri=Freedom on 17/17 detached
samples, override=true on 0, pushingLen=0 on all detached
samples (10 of them act=Settle). Per-frame ALL log for the
detached hull inside the episode windows: 31/33 Freedom, zero
divergence >30deg. Code agrees: settle walks Combat.moveForcefully
(force sum), never MicroPathing.setWaypointForcefully (push
radians). Push override is not the detachment mechanism; the
remaining suspects are the opening-charge Approach window and
slot creep under target/threat forces. Do not reopen without a
new detached sample showing an active divergent push.

ADDENDUM 2026-12-23 (f/k, 8Drag_v_8Drag detached-audit +
TEMP_LOG_ALL, 2 runs/arm): the dominant residual is the
opening episode (selected hull detached f0-110 in every arm,
act=Settle, slot distance growing 99->221px while enemy edge
closes 504->237px - the hull charges past its slot line).
Experiment (one variable): scale Forces.target down by the
slot pull while settling (settleTargetWeight kernel) - REFUSED
on measurement: detached episodes 5-6 vs 4-6 for loyalty96
alone, rates interleaved (20-21% vs 18-25%), one defeat in the
dampener arm; the opening overshoot persists with Approach
acts in the chain. Next suspect: the charge()/Approach leg
(Commander.attack out of travelToStation's slot pull when
breakFormationToAttack) - measure Approach-act share during
the opening episode before touching it. Baseline references:
loyalty32 detached 29+54 samples/13+13 episodes, loyalty96
15+15/6+4, dampener 13+15/5+6 (mirror variance is large;
single runs decide nothing - rule 27).

MEASUREMENT 2026-12-27 (f/l, tangent default ON, closable-gate
landed, 8Drag detached-audit + TEMP_LOG_ALL, 1 run): detached
24/74 samples; opening episode shrunk to f0-15 (2 samples,
slot distance converges 79px@f75 -> 26px@f190) - the f0-110
overshoot of the earlier addendum does not reproduce as the
dominant residue. Dominant episode is mid-game f670+ with leaf
act Retreat (21/24 detached samples) on the audit-selected
nearest-enemy hull - a retreating scout hull away from the pack,
not the opening charge. No movement change shipped on one run
(rules 27/42); revisit only if detachment reads wrong visually
or a multi-run audit shows the opening share back.

## 2. Observer + Corsair dedicated behaviors (independent dispatch)

Owner direction: these units get solutions independent of every
other behavior except spell-effect avoidance, and ABOVE retreat
behaviors. Target hierarchy in `Agent.execute` / Fight entry:

1. `Combat.tryDodge` (storm/spell push pre-gate) - stays highest.
2. NEW: dedicated Observer/Corsair dispatch (replaces generic
   Fight/Combat ownership for these subsets, like old BeDetector
   "eyes never belonged in Fight").
3. Avoid unseen killers (AvoidLurkers/AvoidDarkTemplar/WorkerAvoidDT).
4. AlwaysAttackInRange, brains, Combat (incl. Retreat/Flee).

Before porting, do the careful comparison the owner asked for:
current generic paths (Observer via Scout intent + generic Fight;
Corsair via Combat anti-air + Target filters + AlwaysAttack prey
ladder) vs old dedicated packages (`Micro.Actions.Protoss.Detector`:
BeDetector duties = scourge dodge, Spot, Recharge, spread,
squad-intent execution; `Tactic/Corsair`: hunt overlords/mutas,
dance, ranged flee, relocate, scout expansions). Keep the best
parts of BOTH: e.g. current anti-air targeting purity vs old
dance/flee geometry. All logic lives in one home per unit kind
(`Micro/Actions/Protoss/Detector/` and `Micro/Actions/Protoss/Corsair/`
or `Tactic/Corsair/` missions) - no scattering into Combat.
Dependencies of old BeDetector that do not exist here (PerGame,
UnitControl/UnitSubset, Separation, AirFlee, CornerAntiStuckGuard,
MonitorEscort) must be adapted to current equivalents or dropped
with a note, never stubbed silently. Kernels first (red suites),
then wiring, then live maps: Goon_v_DT, DT_v_Protoss, plus any
corsair-first map found via `scripts/list-maps.sh Corsair`.

STATUS 2026-12-23 (first slice landed on f/i, rest open):
dedicated dispatch wired in Agent.execute (tryDodge ->
BeDetector/BeCorsair -> UmsSearch -> intent). BeDetector legs:
static-gun keep-off (Latch 8in/12out), fast-hunter flee to the
pack, army escort centroid, forward scout post (10 past foremost,
Zerg leash 7). BeCorsair legs: ranged-threat flee (turn 10t
dying / 3t fresh, focus = centroid of 3 nearest threats), then
hunt mutalisk/scourge, then overlords, at >=50% hull. Suites
pin every kernel. Deliberately NOT ported yet: Detector spread,
Spot/Recharge claims (stay in the Fight chain fall-through for
now), overmind UMS roam (UmsSearch covers warriors; observers
fall through), Corsair dance/spread/relocate/scout-expansions
legs. Live maps named above not yet run for these units (no
local map name matches Corsair/Observer; macro smoke only).

STATUS2 2026-12-23 (comparison vs old BeDetector, migration plan):
Old leg order: AirStaticStandoff (static guns, latch 8/12 - ours
matches) -> fleeAttackers (scored AirFlee, wound margin 6-12
reach-aware vs longest gun) -> fleeFastHunters (dual: enemy
detector <=11t AND hunter <=20t) -> fleeDetected (seen eye steps
out of attacker centroid) -> followTemplar (senior eye only, DT
within 20 ground tiles of any our base, latched) -> escortCentroid
(MonitorEscort senior pick, lurkers-shown gated) -> overmind (UMS
endgame roam) -> keepOffVessels (11t) -> spread (Separation,
older holds, 15t) -> keepOffDetectors (mobile detector
sight+2 latch) -> scoutForward (ours copied post+leash) ->
Spot/Recharge/Combat fall-through.
Ours better: no PerGame/UnitControl/Separation/AirFlee/
CornerAntiStuckGuard/MonitorEscort dependencies; house Latch +
single Commander writer; fall-through preserves existing duties.
Ours worse/missing: (1) no fleeAttackers - escort can pull the
eye inside mobile-gun reach (goliaths); (2) no followTemplar -
PvP DT base cover is the observer's core job and ours escorts
the pack instead; (3) no spread/seniority - all eyes stack on
the centroid and die together; (4) no keepOffDetectors - eye
drifts into overlord sight; (5) escort claims far more broadly
than the old lurker-gated senior pick (less forward vision,
Spot/Recharge starved whenever escort/scout claims).
Migration phases (kernels red-first, one leg per commit):
P1 survival completeness: fleeAttackers-lite (reach-aware
margin vs longest gun, wound-scaled 6-12) + keepOffDetectors
(sight+2 latch, mobile detectors only).
P2 seniority+spread: pure Separation kernels (partner/
shouldSpread) + DetectorSpread 15t older-holds + escort
senior-only pick; decide escort gating (lurker/DT-shown only
vs current broad claim) from Goon_v_DT / DT_v_Protoss runs.
P3 templar watch: senior eye sticks to blade nearest any base
within 20 ground tiles (Latch), junior eyes keep spread/scout.
P4 duties: Spot/Recharge claim order vs escort (check double-run
semantics in this tree first), overmind UMS roam for observers
via SearchSpots rank/roam like UmsSearch.
P5 corsair rest: dance (range-edge steering vs muta flock),
spread reuse from P2; relocate/scout legs only if a map demands.
Live checks per phase on the named UMS maps; macro Destination
is regression-only for observer legs (no DT/lurker pressure).
P2/P3 LANDED 2026-12-23 (f/j): Separation ported pure, spread leg,
senior-only escort pick, templar watch (senior eye, 20/26 latch),
mobile-detector standoff (sight+2 latch). Named maps DT_v_Protoss
and Goon_v_DT conclude normally with the new legs (defeats are
those maps' baselines - conclude/no-crash evidence only).
P4 LANDED 2026-12-23 (f/j): overmind roam leg (kernels oversees/
arrived/lastSeenSpot/roamTile pinned, latched spot reset via
CherryVis.initialize) + Spot/Recharge tail duties in BeDetector
run() fall-through (readiness gate prevents double-run).
C3/C4 LANDED 2026-12-23 (f/j): corsair spread (Separation partner
rule, holdForAttack guard) + anti-idle relocate (deterministic
bucket offset, overlord-keep veto) as claimed legs in
BeCorsair.run after flee/dance. ScoutExpansions/ExploreEnemyMain
NOT ported: SquadAcePilots already covers stale-base monitoring
at squad level (AceMonitor/AceExplore) - revisit only if traces
show idle corsairs. Remaining from point 2: nothing coded;
live named-map evidence beyond conclude-only (Goon_v_DT,
DT_v_Protoss both conclude; no Hurrahennen-style metric yet).

STATUS3 2026-12-23 (Corsair comparison + hybrid decision):
Old CorsairBrain chain (squad-level, intent-writing):
RangedFlee -> spreadOut -> RelocateWhenIdle -> HuntMutas ->
DanceToOverlord -> Hunt -> HuntKnownOverlords ->
ScoutExpansions -> ExploreEnemyMain. Ours (BeCorsair slice):
ranged flee (simplified steer, turn 10t dying/3t fresh) ->
hunt muta/scourge -> hunt overlord, claimed in Agent.execute
with direct attackMove. Ours is better in: house Latch-free
simplicity, AliveEnemyTargets validity, no PerGame state.
Old is better in: (1) legs write INTENT (setTargets/setTerminus)
so Combat still executes its own micro (Dogfight/chase/reposition)
- our attackMove claim bypasses Dogfight geometry entirely;
(2) spore/AA-cover awareness: hunt stands down vs covered
overlords (sporeClear 4t, AaCover 7.1t), dance holds standoff
while cooling under spore cover (Latch, cooldown>=11,
dist>=3+wound*2); ours hunts the nearest overlord into spore
range and dies; (3) ranged flee has corner/edge blends, latched
trap corners, min-run->main fallback (ours: clamp(32) only -
edge milling measured on old branch); (4) overlord-keep veto:
flee stands down for an uncovered overlord within 18t so the
kill is not stranded; (5) anti-idle relocation (deterministic
per id/6s bucket) and expansion scouting - ours falls through
to squad terminus which can park corsairs idle.
Hybrid decision: YES, intent-writing legs in SquadAcePilots.run
(this tree's ace squad already exists and canFight-marches via
Combat) replace the Agent-level attackMove claim; the flee leg
clears targets + sets away-terminus so Combat walks the escape.
Overlord/muta hunting targets feed Combat's own micro instead
of bypassing it. Detector keeps the Agent-claim shape (no
weapon micro to preserve; decision+move is equivalent there).
Shared extractions to introduce (pure kernels first, suites):
- Mathematics.Separation (partner/shouldSpread/awayFrom/
  holdForAttack) - used by detector spread AND corsair spread.
- AirFlee margins only (marginTiles wound-scaled,
  reachMarginTiles vs longest gun) - shared by detector
  fleeAttackers and corsair flee; scored fleeScored search NOT
  ported (centroid steer suffices until measured failure).
- CornerAntiStuckGuard pure parts (nearestCorner/zone/blend) +
  latched trap corner via Utilities.Latch - prevents edge-mill
  deaths measured on old branch (Steamhammer edge mill, f414).
- MonitorEscort pick/anchor pure kernels (senior-eye escort).
Missing notations - verdicts: PerGame NO (CherryVis.initialize
resets + Latches.resetAll are the house seams); UnitControl/
claimedIf NO (Action Boolean + Agent pre-gate return is the
idiom); agent.forceTo/forceAway NO (decision.set is ours);
squadIntend YES usage (Intention.setTargets/setTerminus exist
here); Separation YES (above); AirFlee margins YES partial;
FleeRelocation/corners-guard transit NO until P1 measures need.
Corsair phases: C1 intent legs flee+hunt (spore/AA cover checks,
hp>42 muta gate, recent-damage veto on hunt) replacing the
attackMove claim, in SquadAcePilots.run; C2 dance latch;
C3 spread; C4 relocate/scout-expansions only if traces show
idle corsairs. Detector phases P1-P4 as STATUS2, sharing the
extractions above (both migrations land the shared kernels first).

STATUS4 2026-12-23 (terminus/intent value audit, owner question):
What the intent channel actually buys corsairs in THIS tree:
Combat micro on intent targets (Dogfight intercept for flying
targets, Reposition range-hold during cooldown - the overlord
dance for free), required-filter safety on every pick, and
squad coherence (stations/terminus tasks from ace pilots).
What it does NOT buy: flee reliability - Combat re-acquires
targets via Target.choose and forecast shouldFight can override
a flee terminus (the F5 split shape), so flee/dance legs keep
the Agent-claim direct movement (guaranteed precedence, like
tryDodge/UmsSearch). Observers: terminus buys nothing measurable
(no weapon micro past Walk; decision+move is equivalent) - port
old legs into the existing BeDetector claim, phase by phase.
Refined hybrid: fled/dance = claimed direct movement; hunts =
intent-writing in SquadAcePilots.run (Combat executes); no pure
attackMove hunt claim. This is a leg-by-leg migration of the
old behavior with suites+live maps per leg, not a rewrite -
the working old logic ports over, only the plumbing differs.

## 3. Fraction-entry latch experiment (recorded, not landed)

Entry on engaged fraction >= 0.25 + exit after 48f sustained
disengagement (true latch). Entry alone broke 15Drag (1W-4L:
held under fire too long); exit alone (12/48) broke 8Drag
approach dressing. Combined form is untested. Gate behind an
env flag for ums-batch --ab, measure detached episodes + batches
on 8Drag and 15Drag_v_16Drag. See ../in-progress.md for the
variant history (streak 12f shipped; dressed-mean and
pre-formation holds measured and reverted).

VERDICT 2026-12-23 (measured, experiment reverted): combined
form built env-gated (92e632ef4), A/B x5 on 8Drag +
15Drag_v_16Drag (out/ab-fraclatch-20261223). Decided games:
8Drag A 2W-1L (k22 l9) vs B 1W-3L (k21 l27) - the approach
disaster pattern, entry fires on spawn-proximity contact;
15Drag A 2W-1L (k40 l24) vs B 3W-1L (k62 l42) - inside mirror
variance at n=3-4 decided. Detached samples dropped under B
only because holding stayed false (formation abandoned), not
cohesion gained. Reverted; do not retry fraction entry without
an approach-phase guard the data can distinguish.

## 4. Assignment stability (only if still visible)

Loyalty pass landed (station jumps 897->482 changes, big jumps
38%->30% on 8Drag). If churn still reads wrong visually, the
next candidate is angle-order (tangent) assignment from the old
CrescentLine - measure station-jump stats from TEMP_UNIT_LOG_ALL
before/after; do not stack it with the latch experiment.

VERDICT 2026-12-23 (measured, NOT promoted - stays env-gated
ERIDANWAVE_TANGENT_ASSIGN, default off): tangent kernel landed
30908199e; single-game ALL-log A/B on 8Drag, early <300f pairs:
control changes 22.6% / big 9.4% / median slot distance 104px /
arrivals<=48px 103, tangent 19.2% / 7.6% / 58px / 370 - dressing
clearly better, jumps modestly better (an earlier control run
read 17.0% changes, so jump delta is inside inter-game
variance; detached episodes read worse in the tangent game,
18 vs 7 samples). Batch --ab x5 both maps
(out/ab-tangent-20261223): decided 6W-2L both arms; B kills
90 lost 43 vs A kills 102 lost 56; waste higher under B but
driven by a few outlier games. No clean promotion case under
the predefined criteria and no disaster either - revisit only
if slot churn reads wrong visually or with a larger n.

PROMOTION VERDICT 2026-12-27 (f/l, ums-batch --ab x5 both maps,
out/ab-20261227-111314): tangent 7W-3L (k10.3/l7.2, waste 230.7)
vs greedy+loyalty 4W-6L (k11.7/l9.2, waste 259.5) - per map:
15Drag B 4W-1L k14.4/l8.6 vs A 2W-3L k12.4/l10.4; 8Drag B 3W-2L
k5.2/l5.5 vs A 2W-3L k8.0/l3.0 (win-rate up, trade ratio down -
inside mirror variance at n=5 but consistent with the dressing
metrics). Tangent assignment is now DEFAULT ON
(ERIDANWAVE_TANGENT_ASSIGN=0 restores greedy for A/B arms).

ADDENDUM 2026-12-23 (f/k session, detached-audit + TEMP_LOG_ALL
on 8Drag_v_8Drag): tangent re-run reads jumps 19.4/100f vs
greedy+loyalty 10.0 same-session baseline and detached samples
16/7episodes vs 29/13 - no promotion, consistent with the batch
verdict above. Loyalty itself was measured mis-sized: squad
previous-slot snapshots age one rebuild (~72px of pack advance
per tick on 8Drag; median station jump measured 42px), so the
old 32px eligibility radius almost never fired during marches.
Eligibility widened to 96px with the bonus magnitude unchanged
(32^2, bounded-steal suite rows still pin it). Two live runs
per arm: detached-sample rate 21% (96px) vs 40% (32px), losses
inside mirror variance (96px: 3,2; 32px: 1,8 - reruns of the
same arm swing station jumps 10->33/100f, so W-L at this n
decides nothing). Kept on the mechanism + directional
detachment; revisit with batch n>=5 if churn reads wrong.

## 5. CherryVis decision() extra callers (low priority)

March reasons now ride the chain feed (Walk act). Remaining from
cherryvis-port.md deferred list: monitor escort, tracker deaths,
setClient - port per call site only where the holding code exists
in the same shape here.

VERDICT 2026-12-27 (verified in code, nothing to port): monitor
escort (MonitorEscort.act logs "Escorting attack squad"), tracker
deaths (UnitTracker.noteDeathBalance logs "Died (...)") and
setClient (CherryVis.noteOwner manager/task channels) all exist
in this tree already. Closed.

## 6. Test migration (background queue)

Continue class-by-class per test-migration.md (production class
first, then suite; review every ported assertion). Prefer
acceptance-level tests per rule 44 where a seam exists.

## Explicitly not next

- Broad Target.best score retuning beyond the measured
  point-blank/overlord rules without a named failing map.
- Reintroducing frozen slots, dress legs, or walk-phase settle
  (all measured dead ends; see ../in-progress.md post-mortem).
- Trace flush-on-finish periodic writes (owner call, format change).
