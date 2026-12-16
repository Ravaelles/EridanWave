# Mighty refactor: working plan and direction

Execution plan for the mighty architecture. The doctrine is
`.ai/mighty-architecture.md`; the live request list is `.ai/queue.md`;
this file is the concrete route between them. When a decision here
conflicts with the doctrine, the doctrine wins. When a status here
conflicts with the queue or git log, the queue and git log win.

Purpose: keep the whole squad-level redesign in one place so every
session starts from the same shape, knows the next unit of work, and
does not re-litigate settled decisions.

## 1. The shape we are building

Squad decides; unit executes.

```
stored squad state (posture + anchor)
        |
        v
march / formation (where the squad walks and stands)
        |
        v
unit frame: survival reflexes -> kite-away -> duel execution
        |
        v
withdraw / regroup / feed-forward (when the squad leaves or returns)
```

Non-negotiable properties of the finished shape:

- **One stored strategic state per fighting cluster.** Posture plus
  anchor lives in state and is updated only through latched entry and
  exit bands. Frames execute the state; they never recompute it from
  scratch.
- **One movement owner per frame.** The march, a formation slot, or an
  explicit duel close writes feet. No second leg, stale map order, or
  pipeline position may move a hull behind the owner's back.
- **A unit's only free decisions are kite-away and survival reflexes.**
  Where to stand, when to advance, when to hold and when to leave are
  squad decisions. Holding somewhere the squad did not order is a bug.
- **Coherence across 2-5 frames beats a locally optimal single frame.**
  Every threshold has an entry band and a release band; no fresh
  one-sided threshold and no per-frame re-vote.
- **One verdict per question.** Retreat, motion, targeting and
  production each have one owner. New readers obey that owner instead
  of deriving a second answer.
- **Pure deciders, thin seams.** Two-or-more-threshold rules live in
  pure kernels beside their callers with red-first suites; game reads
  stay behind thin seams. Legs execute verdicts and never branch on
  game state.
- **Change discipline.** Behavior changes ship one unit per commit and
  are A/B-tested with the best version kept. Single reps decide
  nothing. Ladder batches run only on explicit owner order; StarEngine
  and UMS judge behavior first.

## 2. Postures and ownership

The finished posture menu is small and explicit:

- **ATTACK.** The cluster closes and kills. Targeting and kite-away
  are the only unit freedoms. Chases, dresses and rally poses stand
  down; slots stay only as firing positions.
- **HOLD-AT-ANCHOR.** Never hold-where-standing. The anchor is the
  middle focus choke or the ground before the enemy natural choke.
  The cluster deploys in formation seven tiles off the choke center,
  never on it. A tripwire orders any hull closer than 6.5 tiles to
  the choke center back. Every boundary is paired: 6.5/7 is the shape.
- **WITHDRAW.** Every hull walks the next anchor down the fallback
  chain: enemy base -> middle focus choke -> our natural choke ->
  main. An anchor holds until its next threshold fires. Slow units
  are the chain's design constraint, not its casualties: widen the
  band or skip the anchor when the withdraw would leave them behind.
- **EXPAND.** A stronger army neutralized by static defense is neither
  a won fight nor a lost one. Hold the ground, take the time and
  expand; the stall-expand profiles are the seed, not a second rule.

Scope: PvZ and PvP first. Terran is out of scope for the engage/retreat
prototype; tank-breaking stays on the existing `TankVerdict`, unwired
until its own direction.

## 3. Execution order

Status legend: DONE shipped on the tree; NEXT ordered and ready to
implement; THEN follows once the previous unit is green; SPEC doctrine
exists but implementation awaits its turn or owner go; WATCH needs
games or a decision.

### 3.1 Local measurement foundation

- **DONE - unified local strength.** `unit.combatEval()` is the single
  local eval in `RetreatHome.combatEval(unit)` and returns a ratio;
  100-scale consumers multiply by 100 at their seam. No duplicate
  strength caches in target filters or wall code.
- **DONE - formation advance scales with local eval.** Piecewise
  linear pace factors 50 -> 0.2, 100 -> 0.6, 250 -> 2.0; cadence is
  the rounded reciprocal; static defense always crawls every 8 frames;
  crushing lines may step half-formed. Wired in `FormationHold` and
  `CombatManeuvers.slidingInFormation`.
- **DONE - pack cohesion first collapse.** `PackCohesion` has two
  supreme rows: past five tiles of the anchor, or mateless past one
  tile below a 150-hot local, walks the anchor. Slot exemption (0.7
  tiles), tighter mate radius and the hot-local excuse are shipped.
  The 0.3 mate radius is deferred until march slots exist; 0.3 on a
  slotless march would pin the army in base.

### 3.2 DONE - march stutter fix: carrot ahead of the donkey

Shipped in `ecba5ab8e`. `MarchFormation` holds the carrot geometry:
four-tile forward slot lead, one-tile arc back, one-tile tile slack,
so the no-enemy apex step floor is six tiles through
`apexStepTiles(paceStepTiles, noFoeNearby)`; `carrotActive` restricts
it to march style. `FormationStandard.parameterize()` reads the
nearest visible enemy warrior through the same
`MarchDress.skipsFormation` fifteen-tile horizon as the march legs
(the same on ladder and UMS maps), floors `stepTilesPace` and
the final `stepTiles` after the engage cap, and leaves enemy-near
marches, engage, guard and disengage untouched. Red-first
`MarchFormationSuite`; base suite 2132, StarEngine 2422 green; jar
rebuilt and slot synced. Ladder confirmation stays on the owner order
queue.

### 3.3 NEXT - fight phase: non-fighting hulls push at max speed

Status 2026-12-16: the Close phase shipped (`ChargeVote.HoldEdge`
for a cooling gun with a live duel, `ChargeVote.Push` with
nothing hittable - designated victim at edge distance, else the
shared pack anchor; slot stays fallthrough; StarEngine
`ChargeEdgeHoldSuite` pins the mechanism). The Dress phase is
deliberately unchanged for now: the `packFighting` gate already
stands the dress down the moment a mate fights, and pre-contact
forming is positioning, not fight-phase slot-walking - it gets
revisited only with the stored-posture ownership below.

Frame: in the fight/engage phase a hull with no live fight must not
walk to a formation slot. Slot-walking is a hold/positioning behavior,
not a way to join a fight; it produces slow sideways steps and
slot/charge flapping while the enemy is closing or being pushed.

Direction:

- Define non-fighting as no live hittable duel and no survival or kite
  claim on the frame; loaded volleys keep the existing plant rule.
- In that state, skip slot-walking and go toward the enemy at maximum
  speed through the single movement owner. Audit the current claims:
  `FormationDuelStage` / `ApproachEnemyFormation.crescentStep`,
  `ChargeVote.Slot` -> `CombatManeuvers.moveToSlot`, `BreakFormation`
  and any march drill-slot path that can fire in the fight phase.
- Keep the invariant pair intact: every veto names its fallback and the
  fallback owns the feet from the same sight picture. Respect the
  existing move-order throttle for same-target reissues past two tiles.
- Acceptance: pure kernel for the phase decision plus red-first suite;
  slot walk cannot claim a non-fighting hull; kiting and survival
  remain ahead; loader and retreat rules untouched; full verification
  ritual green; ladder proof on owner order.

### 3.4 THEN - stored posture and anchor state

- Replace recomputed posture decisions with one stored state per main
  cluster: posture plus current anchor, mutated only by latched entry
  and exit bands. `ClusterPosture` is the seed; `HoldLine` currently
  holding wherever the cluster stands is a known conflict and must
  become hold-at-anchor.
- Move `AttackModeVote.shouldHoldMid` thresholds under the stored state
  instead of firing beside it. Audit gameplans for pushes that would
  override the posture; each override must be found, not assumed.
- Extend `WithdrawAnchor` plus the march return chain from "middle
  choke, then home" to the full fallback chain: enemy base -> middle
  focus choke -> our natural choke -> main. Each anchor has its own
  entry and exit bands.
- Add the anchor geometry and tripwire: deploy in formation seven
  tiles off the choke center; any hull closer than 6.5 tiles is ordered
  back; no boundary flicker.
- Move-order throttle belongs here: same target past two tiles is
  re-issued at most every three frames through `Commander`.
- Acceptance: pure state-transition suite with entry/release rows and
  no single-frame flicker; StarEngine scenarios for hold/withdraw;
  each posture unit committed separately with verification ritual.
- Status 2026-12-16: stored posture already lived on `SquadAttack`
  (latched by `ClusterPosture.next`); shipped slices - the withdraw
  fallback chain (middle -> natural -> home, first reachable holds,
  `WithdrawAnchor` kernel), hold-at-anchor deploy (7-tile deploy /
  6.5 tripwire geometry in the same kernel, anchor stored beside the
  posture, march holding leg walks it), and staging holds moved
  under the stored state (`shouldHoldMid`/`shouldHoldWeakZerg` never
  fire beside a Fight posture; the posture latch's 1.5-in/1.3-out
  band is the staging release). Move-order throttle already lived
  in `CommanderMove` (`OrderContinue.moveThrottleAllows`). Still
  open: per-gameplan push overrides audit, and the 3.5 retreat-mode
  and feed-forward items below (not wired yet).

### 3.5 THEN - engage and retreat prototype (PvZ + PvP)

Spec lives in `.ai/mighty-architecture.md` section 7; this is its
implementation order once the owner gives the go:

1. **ENGAGE (Fight).** Targeting plus kite-away only. Slot hold and
   creep stay as firing positions. Chases, dresses and rally poses
   stand down. Tank-breaking stays on `TankVerdict`, unwired.
2. **RETREAT (Withdraw).** Every hull walks the fallback anchor.
   Regroup only when no enemy can reach any hull even with five tiles
   of extra reach; otherwise keep running. One latched regroup
   verdict, no per-unit vote.
   Status 2026-12-16: shipped as the `FeedForward.clearOfReach`
   guard on the Withdraw->Regroup exit in `ClusterPosture.next`
   (Fight and contact HoldLine exits untouched), seam-fed from
   `SquadAttack.updatePosture`; `RetreatRegroupGuardScenarioSuite`
   pins both phases. Feed-forward waves (item 4) remain open.
3. **Retreat modes.** Compute `hasSlowPrecious` (Reaver or High
   Templar aboard) once per squad per frame. Slow hulls aboard ->
   CAUTIOUS: anchor waits, pace capped to the escort, staged bands.
   Nobody precious -> FAST: full run. Fold today's per-unit
   exemptions into the mode, never beside it.
   Status 2026-12-16: shipped as `RetreatModes` kernel + stored
   squad mode beside the posture + chain-depth consumer in
   `MarchHome` (FAST leads the chain with home; CAUTIOUS waits at
   each anchor - the wait is the pace cap, there is no speed
   governor). StarEngine `RetreatModeScenarioSuite` pins both
   anchor choices. Feed-forward waves and the +5 regroup guard
   (items 2/4) remain open design questions: wave ranking basis
   and the regroup consumer are not settled yet.
4. **FEED-FORWARD.** Rear hulls return to the front in waves as local
   eval improves (for example 80 -> 100 -> 120), safest first, each
   wave under the same five-tile guard. No piecemeal donations.
5. **EXPAND.** Stronger army neutralized by static defense holds and
   expands instead of feeding; reuse existing stall-expand profiles.

Known prototype gaps stay visible until closed: slow units set the
chain's pace; regroup past chokes, never in them; keep-off owns
regroup points; ground only; cloaked units void regroup; Terran
excluded. Prime improvement dial remains `CrescentLine.closingRadius`
(12.5 start, 7-gun / 4-blade floors) plus the full-formation gate in
`FormationHold` and the 12-tile `BreakFormation` pursuit horizon.

### 3.6 THEN - retire the old questions

Per doctrine section 5, most march legs answer questions the posture
already answers. As each stored-posture unit ships, delete the
corresponding duplicate instead of adding a branch beside it:

- march legs that only re-ask rally/outlier/join/dress/assemble;
- `ClusterPosture.HoldLine` stand-where-stand behavior;
- independent `AttackModeVote.shouldHoldMid` thresholds;
- any second movement writer or second target ladder discovered by
  the gameplan audit.

Keep one march job: walk the posture's ground in formation. Keep one
question per decider; grow the existing object rather than adding a
second one. Delete a leg only when its replacement owns the same
frames and tests pin the handoff.

## 4. Validation and feedback loop

Behavior work follows this loop, in order:

1. State the frame, invariant and verdict in the commit or plan note.
2. Write the red-first pure-kernel suite; then implement the decider
   and the thin seam; then wire the one dispatch line.
3. Run the verification ritual on every touched unit: blank-lines gate,
   `bash scripts/tests.sh`, `bash scripts/starengine.sh`,
   `./build-jar.sh` with slot jar synced. Commit one green unit at a
   time; never commit red.
4. Before ladder, prove the mechanism in StarEngine/UMS and keep the
   evidence in the queue entry. Ladder batches run only on explicit
   owner order; compare batches with the best version kept; single
   reps decide nothing.
5. Record occurrence facts and counts; complex loss-cause analysis
   stays with the owner. New doctrine waits for its game; do not fix
   blind from a loss trace.

Watch items that gate the refactor:

- current tree has no ladder coverage since `CoherePack`, formation
  advance scaling and `combatEval`; these need ladder proof when the
  owner opens a batch;
- known watch ledgers: flap pairs, stillness deaths, terminal-declined
  share, volley waste, travel/attack alternation, march label churn;
- pending-spec triggers remain in `.ai/queue.md`; each needs its own
  game before wiring.

## 5. Working agreement for this plan

- This file is the high-level route; `.ai/queue.md` is the live
  request list and `.ai/mighty-architecture.md` is doctrine. Update
  this file when a unit ships or a concrete direction is accepted;
  do not rewrite untouched history or create a parallel task list.
- One unit of work at a time in the order above unless an explicit
  owner order jumps the queue. Keep diffs minimal, LF endings, no
  whitespace-only churn, English code/comments/commits, Polish only in
  conversation.
- Ask the owner when a direction changes materially; otherwise proceed
  through the next concrete unit and leave the tree green.
