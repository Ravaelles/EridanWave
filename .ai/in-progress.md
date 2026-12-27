# In progress: formation holding (rewritten 2026-12-27)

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
