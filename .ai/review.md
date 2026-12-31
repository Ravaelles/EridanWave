# Code review: branch `f/w` vs `f/p` (2026-12-31)

## Resolved (follow-up pass, 2026-12-31)

1. Dead `PvPWallIn` inputs removed (`shouldKite`, `kiteShields`,
   `kiteCooldownFrames`, `belowSquadAverage`, `shields` /
   `belowMeanAttacked` decide parameters and the seam read); the suite
   now pins the live melee-close kite trigger directly.
2. `PvTWallIn.latchedFor` now carries the same `flying || loaded`
   (and enemy-Terran) guards as `check`.
3. `RetreatExceptions.strongAdvanceApplies` delegates to
   `ArmyStrength.strongAdvantage` (single home, inclusive `>= 300`
   boundary); local duplicate thresholds removed, suite updated.
4. `Unstick` uses a new `Utilities.FrameLatch` beside `Latch`
   (registered in `Latches.resetAll`); manual map and `reset`
   wiring removed, `FormationExempt.reset` dropped (redundant).
5. Shared wall helpers (`WallIn.stepOffPixel`, `stepBackPixel`,
   `stepTowardPixel`, `claimAttack`) now back both `PvPWallIn` and
   `PvTWallIn` executors.
6. `PvTWallIn.latchedChokeIndexes` is memoized per frame.

See below for the original findings.

## Scope

- `git diff f/p...HEAD`: 131 files, +7250/-1298; ~104 source files.
- Core new concepts: `PvTWallIn` (renamed from `TerranWallBreak`),
  `PvPWallIn` (renamed from `ProtossWallIn`), `FormationExempt`,
  `RetreatExceptions`, `ZealotKiteAway`, `LurkerCannonDefense`,
  `ScoutPressureDepot`, `EmergencyStandoff`, plus kernels in
  `ArmyStrength`, `Target`, `MacroCounting`, `Gathering`,
  `WorkerCombatSupport`, `FightOrFlee`, `Combat`, `AttackPosture`,
  `AvoidLurkers`, `Unstick`, `Cache`/`KeyedCache`.

## Verification run (this review)

- `bash scripts/tests.sh`: 192 suites, 670 tests, 0 failed (BUILD
  SUCCESS, exit 0).
- `python3 scripts/decision-writers.py`: 203 writers, all pinned in
  `scripts/decision-writers.allowlist` (exit 0).
- `python3 scripts/check-blank-lines.py` on all changed scala files:
  74 violations in 100 files, all in touched legacy files (new files
  are clean: 8/8 OK). Per rule 17 only new violations are gated, so
  this is informational - the violations pre-date or sit in untouched
  legacy bodies, not in the new legs.

## Correctness findings

### 1. `PvPWallIn.decide` ignores `belowMeanAttacked` (dead kernel in production)

`PvPWallIn.decide` takes `shields`, `cooldownLeft`, `wounded` and
`belowMeanAttacked`. The body reads `wounded` (creep branch) and
`cooldownLeft` (gunLoaded), but **never reads `belowMeanAttacked`
nor `shields`** (it uses `shieldsUpNow`). In `check()`,
`belowSquadAverage` is computed into `belowMeanAttacked` and passed
in, where it has no effect. `shouldKite` is defined and pinned by
`PvPWallInSuite` but has **no production caller** (`grep shouldKite`
shows only the definition and the suite).

Consequence: the suite comments say "wounded / below-mean /
cooling-low reads stand and shoot" and assert
`decide(warrior = true, belowMeanAttacked = true) == Shoot`, but the
assertion is vacuous: the verdict is `Shoot` because `hittable` is
true and `foeCloseNow` is false, regardless of
`belowMeanAttacked`/`shields`/`shouldKite`. Either wire the
wounded/low-shield/cooling kite trigger through `shouldKite`
(decide returns `KiteAway` there), or delete `shouldKite`,
`belowSquadAverage`'s seam read and the unused parameters. Do not
leave both in place: the documented contract and the code disagree.

### 2. `PvTWallIn.latchedFor` can read a stale latch on early-returned hulls

`PvTWallIn.check` returns early (before `active()` votes the latch)
when the unit is flying/loaded/not a dragoon or the enemy is not
Terran. `PvTWallIn.latchedFor` only re-checks `Protoss.Dragoon(unit)`
and then calls `latchedPieces()` (a `peek`). For a loaded or flying
dragoon, `check` skipped the vote this frame, yet `latchedFor` can
still read yesterday's latch and return `true`, making `WallIn.act`
return `Declined` instead of falling through to
`BreakTerranWallIn`. Low impact (dragoons rarely fly, shuttles can
load them) but the two seams must use the same guard. Add
`if (unit.flying || unit.loaded) false` at the top of `latchedFor`
(or vote inside it).

### 3. Duplicate "strong army" thresholds with a boundary mismatch

`RetreatExceptions.strongAdvanceMinCombatUnits = 15` and
`strongAdvanceMinArmyStrengthUnits = 300.0` duplicate
`ArmyStrength.strongAdvanceMinCombatUnits` /
`strongAdvantageMinArmyStrengthUnits` (same values) with an
off-by-one difference: `ArmyStrength.strongAdvantage` uses
`armyStrengthUnits >= 300.0`, while
`RetreatExceptions.strongAdvanceApplies` uses `> 300.0`. Both are
suite-pinned, so the mismatch is now locked in by two tests. One
concept ("15+ units, ASU 300+ is a strong army"), two thresholds in
two files. Make `strongAdvanceApplies` call
`ArmyStrength.strongAdvantage(...)` and keep only the static-band
constant locally.

### 4. `Unstick` uses a raw `HashMap` instead of `Latch`/`Latches`

`Unstick.lastUnstickFrameByUnit` is a private
`scala.collection.mutable.HashMap[Int, Int]` with its own `reset()`
wired into `CherryVis.initialize`. Conventions rule 10 says
unit-keyed state goes through `Latch` (auto-registered in
`Latches.resetAll`), never a fresh map. `FormationExempt.reset` is
redundant for the same reason: its `vultureLatch` is a `Latch` and is
already cleared by `Latches.resetAll()` (called a few lines later in
`CherryVis.initialize`), so the extra reset is harmless but
misleading. Either add a timestamp-latch variant beside `Latch` (one
home, auto-reset) or document why this is not a hysteresis hold.

### 5. `PvTWallIn` mirrors `PvPWallIn` instead of sharing the wall leg

`PvTWallIn` copies the `Verdict` enum, the `decide` table shape, the
`StepBack/StepOut/Kite/Shoot/Creep/Advance` executors, the
`missionLatch` and the `hasAdvancePick` fallback from `PvPWallIn`.
The shared pure kernels (`stepOutDelta`, `shieldsHold`, `creepReady`,
`creepStepTiles`, `attackedStepBackTiles`) are reused, which is
good, but the verdict ladder and the executor bodies are duplicated
and already diverging (PvT has `calmFresh`, bunker floor and melee
kite gating; PvP has `weakNearStatic`, `atParity`, `kiteZone` and
idle fallback). Rule 23 prefers growing one concept over a second
twin; the two files will drift silently under the next wall fix. At
minimum extract the identical step-out project/move and shoot ladder
helpers into a shared object; keep the differing inputs in the two
`decide` kernels.

### 6. Minor: `PvTWallIn.active()` rescans per hull per frame

`WallIn.act` calls `PvTWallIn.check(unit)` for every hull, and
`check` calls `active()` -> `latchedChokeIndexes()` -> `piecesAt` for
both chokes (enemy view filter over all enemies), plus `tankNear`
scan. With a dragoon ball this repeats the same scans for every
hull every frame. `latchedChokeIndexes` only depends on game state,
not the unit; a per-frame memo (frame stamp) like
`RetreatExceptions` pvz/pvt memo would remove the repeated scans.
No correctness impact.

## Architecture fit (good fits)

- `FormationExempt` is the right shape: one verdict (`formationExempt`
  vs `brainOwned`), consumers read it instead of per-leg unit checks;
  the split between "no slot" and "driver owns survival" is clean.
- `RetreatExceptions` centralises the never-retreat roster and
  `FightOrFlee.holdsGround` delegates to it - one home, as rule 11
  wants.
- `LurkerCannonDefense` folds demand into `MacroCounting` (no second
  demand decider) and keeps only release/ordering in the seam.
- `EmergencyStandoff` is one home for the wound bonus, reused by
  staging, dropoff and hop consumers.
- `ScoutPressureDepot` reuses `PvTWallIn.enemyMainPieces` and
  `TerranWallIn` instead of a fourth wall definition.
- `EmergencyCannonExtender` + `LurkerCannonDefense` share the
  `MacroCounting` cannon target; no double-order.
- `AttackPosture.reasonFor` mirrors `of()` exactly (checked
  branch-by-branch) and the vocabulary constants are single-homed.
- `Target` additions reuse the stratified ladder (dragoon air band
  ahead of `targetInRange`, zealot static band after intent/engaged);
  no second scoring ladder.
- `WallBreachTarget` is explicitly marked UNWIRED in its header, so
  its suite is not mistaken for live coverage. Good.

## Tests

- Every non-trivial new kernel has at least one pinning suite:
  `PvTWallInSuite`, `PvPWallInSuite`, `FormationExemptSuite`,
  `RetreatExceptionsSuite`, `ZealotKiteAwaySuite`,
  `LurkerCannonDefenseSuite`, `ScoutPressureDepotSuite`,
  `EmergencyStandoffSuite`, `UnstickSuite`, `TargetSuite`,
  `ArmyStrengthSuite`, `MacroCountingSuite`, `AttackPostureSuite`,
  `FightOrFleeSuite`, `AvoidLurkersSuite`, `WorkerCombatSupportSuite`,
  `CacheSuite`, plus StarEngine `PvTWallInSuite`, `ZealotKiteSuite`,
  `DarkTemplarCannonLoopSuite`, `CorsairStallSuite`, `PackLeashSuite`,
  `ReaverHoldSuite`, `DragoonOrbitSuite`.
- No extra unit test added in this review: the gap is not a missing
  kernel pin but the vacuous arms described in finding 1. After fixing
  finding 1, add one discriminating assertion for `shouldKite` (e.g.
  `shields <= 30 && cooldownLeft >= 6` flips the verdict to
  `KiteAway` only when `foeTooCloseNow`), otherwise a regression can
  pass the current suite.
- Acceptance gaps already recorded in `.ai/next/pending-orders.md`
  and `.ai/next/combat-audit.md` (refreshed 2026-12-31): live
  DT-vs-cannons ladder game still owed (DT fix stands on StarEngine
  repro + UMS DT_v_Protoss spot-check), forced corsair relocate
  (pool+sticky since 7bb490909; UMS evidence only), observer
  overwatch (no observers fielded in checked ladder games). Those
  remain owed live checks, not missing unit tests.

## Suggested order of follow-up

1. Fix finding 1 (wire or delete `shouldKite`/`belowMeanAttacked`) -
   changes behavior, so run the wall suite plus one lean PvP wall
   batch before/after.
2. Add the `flying || loaded` guard in `PvTWallIn.latchedFor`
   (behavior-neutral, one-line, suite unaffected).
3. Consolidate `RetreatExceptions.strongAdvanceApplies` onto
   `ArmyStrength.strongAdvantage` and pick one boundary (>= or >);
   update the two suite arms in the same commit.
4. Move `Unstick`'s per-hull stamp onto a shared reset mechanism
   (and drop the redundant `FormationExempt.reset`).
5. Later (no measured failure yet): share the PvT/PvP wall executor
   helpers and memoize `PvTWallIn.active()` per frame.
