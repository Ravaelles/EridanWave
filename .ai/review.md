# Code review: branch `f/z` vs `f/u` (2027-01-01)

## Resolved (follow-up pass, 2027-01-01)

1. `absoluteNoRetreatApplies` measured-crush disjunct restored
   (`reliable >= 800`); suite pins the reachable crush pairs.
2. `RetreatExceptions.hardRetreatHold(unit)` is now the single
   hard-hold seam read by every transition/Stealth/worker gate.
3. `SquadAttack.scala` CRLF restored (diff vs f/u back to the
   real ~37 lines); `SquadScoutExpansions.scala` per-line
   endings restored from f/u.
4. Stale `.decision.set(to)` allowlist entry pruned.
5. `pvzBaseGuard`/`pvtNaturalTankGuard` memo stamps now land
   after their scans, mirroring `defenseStatics`.
6. Redundant `ScoutPressureDepot.reset()` call dropped (Latch
   auto-reset covers it); the zealot static-ban enter kernel
   gained its missing direct pin in TargetSuite.

See below for the original findings.


## Scope

- `git diff f/u...HEAD`: 93 commits, 123 files, ~+6840/-2045;
  ~107 source files (includes the work already reviewed on `f/v`,
  `f/w`, `f/x` and the new work up to `b4171a01c`).
- New/moved concepts since the last review:
  `Superiority` (single home for super-strong verdicts),
  `PvTWallIn` + `PvPWallIn` + shared `WallIn` helpers,
  `FormationExempt`, `RetreatExceptions` (never-retreat roster),
  `ScoutPressureDepot`, `AttackPosture` PvT engaging / situation,
  `Combat` main-choke keep-out + guard leashes + walk-advance,
  `Retreat` mineral keep-out and `AS/CE` labels,
  `CombatUnit` singularity / vulture formation ban,
  `Communication`-free combat-eval vintages (`combatEvalGlobal`),
  `MacroCounting` production caps and
  `EmergencyCannonExtender` air branch, wall-in targeting moves.

## Verification run (this review)

- `bash scripts/tests.sh`: BUILD SUCCESS, exit 0 (all suites green
  before the test added below; ~27 s).
- `python3 scripts/decision-writers.py`: exit 0, but prints
  `STALE allowlist entries (1) - prune with --update:
  src/Micro/Actions/Combat/Maneuvering/Retreat.scala :: .decision.set(to)`
  (see finding 4).
- `python3 scripts/check-blank-lines.py` on changed scala files:
  exit 1, 106 violations in 102 touched legacy files; the new files
  checked directly (`PvTWallIn.scala`, `PvPWallIn.scala`,
  `Superiority.scala`, `ScoutPressureDepot.scala`) are clean
  (`blank lines OK`). Informational under rule 17; no new-code
  violation found in the sampled new files.
- Added `Target.zealotStaticBanApplies` assertion in `TargetSuite`
  (see Tests); focused run passes (recorded below).
- No behaviour changes made in this review.

## Correctness findings

### 1. `Superiority.absoluteNoRetreatApplies` silently lost the measured-crush disjunct

`Superiority.absoluteNoRetreatApplies` implements only:

```
display >= 800 && reliable <= 110
```

while its own doc comment (and the commit that first introduced it)
says **display >= 800 AND (dark foe reliable <= 110 OR measured
reliable crush >= 700)**. Commit `ac6335ce2` ("review fixes")
removed the `reliable >= 700` disjunct with the reasoning that a
`display=1000, reliable=700..799` pair is unreachable, then updated
`SuperioritySuite` to pin that removal (`! never(1000, 700)` and
`! never(1000, 900)`). The reachability argument was applied to the
wrong pair: when the foe skim has at least two units, display and
reliable are the same score() value, so the reachable measured crush
is e.g. **display=900, reliable=900** (or 800/800), and it now
returns `false`. The suite pins only unreachable pairs (1000/700,
1000/900) and never tests the reachable crush.

Consequence: at 800+ ASU the absolute never-retreat gate now fires
only on dark-foe collapse. Normal measured crushes fall through to
`crushHold` (needs total strength >= 700, reliable ASU >= 700, 15+
combat units) or `absoluteSuperiority` (reliable ASU > 700, 35+
combat units). A small but crush-strong army (<15 units, e.g. a few
Archons/Carriers, or total army strength <700) has no hard hold at
800-1000 ASU and can still retreat, contradicting the documented
"literally no retreat path reads past it" contract.

Fix: restore `|| reliableArmyStrengthUnits >=
absoluteNoRetreatMinArmyStrengthUnits` (use the constant, not a
literal 700), update the suite to assert the reachable crush
(`never(800, 800)`, `never(900, 900)`, `never(1000, 1000)`) and
keep the rebuilt-foe release case (`never(1000, 300)` false). This
is a behaviour change, so pin it in the same commit.

### 2. One-verdict architecture broken by a pasted hard-hold disjunction

`Superiority` and `RetreatExceptions` are documented as the single
home for never-retreat verdicts, and `FightOrFlee.holdsGround`
already delegates to `RetreatExceptions.holdsGround`. Yet the same
six-term expression:

```
Superiority.richArmyHold(unit) || Superiority.crushHold(unit) ||
Superiority.neverRetreat || Superiority.absoluteSuperiority ||
RetreatExceptions.crushingEvalHold(unit) ||
RetreatExceptions.pvtHealthyDragoonHold(unit)
```

is copy-pasted in **8 places** in `Combat.scala` (line ~589 Walk
branch; `Abuse`, `SuperKite`, `Scavenge`, both `Fallback` blocks,
and the Archon/Zealot Fallback), plus `Stealth.scala` line 37 and
`Fight.scala` line 30 (which omits the last two terms). Any new
exception added to the roster must now be added by hand to every
one of these sites; a missed site re-opens the exact "side door"
bug class commit `ac6335ce2` claimed to close (e.g. `pvtNoSiegeHold`
and `coverFireHold` are in `holdsGround`/decide but not in these
transition gates by design, so the distinction between "hard hold"
and "holdsGround" is now implicit in duplicated text).
Recommendation: add a single seam, e.g.
`RetreatExceptions.hardRetreatHold(unit)` (or make Combat use
`FightOrFlee.holdsGround(unit)` where that is semantically what the
gate wants), and replace all copies. This is exactly the kind of
"second reader of the same roster" rule 11 forbids.

### 3. Line-ending churn in `SquadAttack.scala` violates AGENTS.md / rule 22

`src/Tactic/Squads/SquadAttack.scala` changed from CRLF to LF for
the whole file: raw diff is +320/-287, while `--ignore-cr-at-eol`
is only +35/-2 (607 lines of no-op churn). `src/Tactic/Squads/
SquadScoutExpansions.scala` also has one line-level EOL change
(36/7 vs 35/6). AGENTS.md and rule 22 require preserving each
file's existing endings and minimal diffs. Restore CRLF on
`SquadAttack.scala` (rewrite the file with CRLF) so its diff drops
to the 35 real lines; check the one line in `SquadScoutExpansions`
too.

### 4. Stale `decision-writers.allowlist` entry for `Retreat`

`scripts/decision-writers.allowlist` still pins
`src/Micro/Actions/Combat/Maneuvering/Retreat.scala ::
.decision.set(to)`, but commit `470bf93ac` moved the writer to
`.decision.set(mineralSafe)`. Both entries now exist; the script
exits 0 but reports one stale entry. Remove the dead `.set(to)`
line in `scripts/decision-writers.allowlist` (the new
`.set(mineralSafe)` pin is correct and needed).

### 5. Minor: memo stamps before the scan in two `RetreatExceptions` seams

`defenseStatics()` carries a review-fix comment "Stamp AFTER the
scan: an exception mid-scan must not leave a half-computed memo
stamped fresh", but `pvzBaseGuard()` and `pvtNaturalTankGuard()`
still write `pvzMemoFrame = With.frame` / `pvtMemoFrame = With.frame`
**before** computing the result. If a scan throws, the next call in
the same frame returns the stale previous-frame result instead of
retrying. Low probability, but the three memos should use the same
stamp-after-scan order.

### 6. Minor: redundant per-game reset of `ScoutPressureDepot`

`CherryVis.initialize` now calls
`Micro.Actions.Scouting.ScoutPressureDepot.reset()`, but its
`pressureLatch` is a `Latch` and `Utilities.Latches.resetAll()` runs
a few lines later (line 343, already after this call). This is the
same redundant-reset pattern the previous review flagged for
`FormationExempt.reset`; either drop the explicit reset or document
why the latch is not registered. (Likewise `DarkTemplarEvade.reset`
is now only called from its suite, which is harmless.)

## Architecture fit (good fits)

- `Superiority` is the right shape for the formation/hold verdicts
  (rich ban, crush formation, absolute lines, forced-fight seams)
  and the doc header clearly distinguishes the three rich rungs.
- `RetreatExceptions` owns the roster and `FightOrFlee.holdsGround`
  delegates to it; `Target`/`ArmyStrength` math stays single-homed
  (e.g. `strongAdvanceApplies` now calls `ArmyStrength.strongAdvantage`).
- The mineral keep-out kernel moved to `FormationStandard` (shared
  by `Retreat` and slot generation), avoiding a `Retreat` ->
  `Commander` -> `FormationStandard` -> `Retreat` cycle and
  replacing post-placement slot clamping with pre-registration
  rejection in `arcSlots` - this is the right fix from the prior
  review.
- Main-choke keep-out has both kernel pins and a live StarEngine
  invariant (`tests-starengine/scala/starengine/MainChokeKeepOutSuite.scala`),
  and the plain-move/attack-line split is documented.
- `PvTWallIn`/`PvPWallIn` share `WallIn` helpers and are ordered
  PvP -> PvT -> latched -> BreakTerranWallIn; the prior review's
  dead-parameter and `latchedFor` findings are addressed.
- Production caps live in `MacroCounting` with pure cap kernels and
  the pump seam; `EmergencyCannonExtender` air branch reuses the
  same cannon target concept; no second demand decider.
- Scout-pressure, DT scanner flee and Walk-advance labels each add
  concrete leg labels (rule 45) and keep state in `Latch`es
  (auto-reset).

## Tests

- Added one assertion set in `TargetSuite` for
  `Target.zealotStaticBanApplies` (the enter kernel had no direct
  test reference; only its constants, exit and interrupt kernels
  were pinned). Focused suite run after the edit: see final note.
- Still untested directly (noted, not added because the seams are
  game-coupled or the kernels are covered indirectly):
  - `JudgmentModifiers.reaverBonusesApplies` has no test reference
    (`reaverPristineApplies`, constants and `reaverRetreatBonusApplies`
    are covered in `JudgmentModifiersSuite`; the combined gate is not).
  - `MacroCounting.productionCappedQuantity` seam is not referenced
    directly; its component kernels (`carrierPumpCapMaximum`,
    `workerPumpCapMaximum`, `observerPumpCapMaximum`) are pinned in
    `MacroCountingSuite`.
  - `BeDarkTemplar.pollScannerFlee` / `fleeScannerSweep` have no
    StarEngine test; `.ai/next/combat-audit.md` / queue files note
    the live verification gap (no sweep met a living DT in checked
    games). `DarkTemplarEvadeSuite` covers the evade kernels.
  - `Superiority.neverRetreat` / `absoluteNoRetreatApplies` test
    needs the reachable-crush arm from finding 1 once the code is
    fixed; do not leave the inverted unreachable pins in place.
- Existing acceptance/StarEngine coverage is good for the features
  that matter most: `MainChokeKeepOutSuite`, `PvTWallInSuite`,
  `DarkTemplarCannonLoopSuite`, `ZealotKiteSuite`, `CorsairStallSuite`,
  `SlotlessStationSuite`, plus kernel suites for every new pure seam.

## Suggested order of follow-up

1. Fix finding 1 (`absoluteNoRetreatApplies` disjunct) with the
   reachable-crush suite arms - behaviour change, run `SuperioritySuite`
   and one lean combat regression batch if available.
2. Replace the duplicated hard-hold disjunctions (finding 2) with one
   `RetreatExceptions`/`FightOrFlee` seam; behaviour-neutral, suites
   should stay green unchanged.
3. Restore CRLF on `SquadAttack.scala` (finding 3) and prune the
   stale allowlist entry (finding 4) - pure hygiene, no suite change.
4. Stamp the two memos after their scans and drop the redundant
   `ScoutPressureDepot.reset()` (findings 5-6).
5. Optional follow-up: pin `reaverBonusesApplies` and the
   `productionCappedQuantity` seam with one assertion each if those
   combinations become a source of regression.