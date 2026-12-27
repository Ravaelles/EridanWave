# Test migration from f/dropped-messy-2026 (class by class)

Owner direction (2026-12-20): before any refactoring, migrate the
old branch's suites here class by class, so behavior is pinned by
tests before we touch it. No extraction justified by the old
branch's habits until the suite is green here.

## Why care is needed

Suites that pass on the old branch may pass because they encode
that branch's (possibly wrong) logic. Porting blindly would import
the mistakes with the tests. For every suite, before trusting it:

1. Does the production class exist here with the same semantics?
   (compile is the first filter - import analysis undercounts:
   same-package references are invisible to it.)
2. Do the assertions describe behavior this tree INTENDS
   (PurpleWave ancestor semantics + explicit owner orders), or
   old-branch doctrine this tree deliberately dropped? Adapt the
   suite to the intended behavior and say so in the commit, or
   drop the suite with the reason recorded here.
3. Trivial suites (pure arithmetic/formatting) still get the
   read-through: a wrong constant or an off-by-one copied
   verbatim is a wrong specification, not a test.

## Inventory (2026-12-20)

- There: 386 suites not yet here. 304 show zero missing imports
  (upper bound only - same-package references hide missing classes;
  compilation after copying is the real verdict).
- Landed: AgentActionLogSuite, GameSummarySuite, ChokesSuite,
  CombatEvalLabelSuite, ExpansionReasonsSuite +
  batch 1: HitCounterSuite, ArmyStrengthSuite, WoundMarginSuite
  (all green).
- Also landed: SquadDarkTemplarSuite (new pure kernels beside
  SquadDarkTemplar, pinned after the fact - see conventions
  rule 40). Full base suite: 93 tests green (2026-12-20).

## Queue (production class first, then its suite)

- DeathWatch, ErrorLedger: LANDED 2026-12-23 (f/i-f/j) with
  suites adapted at the reset seam (CherryVis.initialize);
  ErrorLedger wired into Logger.quietlyOnException + onEnd
  finish, DeathWatch into Agent.recordAct/onFrame/onUnitDestroy.
- Separation: LANDED 2026-12-23 pure (Mathematics/Separation).
- MacroSim: ASSESSED 2026-12-23, not a suite port. The old
  branch's MacroSimSuite pins its own fork's kernels -
  `insertAt` pacing/starved insertion, `suppressZealots`,
  `Steals*($blocker)` denial payloads, and a `BuildLatency`
  denial-episode latch - none of which exist in this tree's
  PurpleWave MacroSim (different insertion architecture;
  only minInsert behavior is pinned, by the legacy
  MacroMinInsertTest). Porting the suite means adopting the
  old 648-line sim fork wholesale plus BuildLatency wiring:
  a scheduler-core replacement needing an owner decision and
  macro A/B batches (PvP/PvT/PvZ) before adoption, not a
  test migration. The standalone kernels (starved-after-720f,
  suppress-zealots-vs-known-cannon) are the cheap separable
  candidates if wanted individually.
- UnitBehaviorLog, BehaviorLog: LANDED 2026-12-23 (f/k) with
  suites adapted at the reset seam (CherryVis.initialize);
  wired into Agent.execute's chain flush (by-name chain, zero
  cost unarmed / on ladder). Focus-log ritual restored in
  tools.md.
- Then the long tail by ascending missing-import count, one
  class at a time, compile-verdict before and after each batch.
- Batch 2026-12-27 (smallest-first triage): ObserverScoutSuite
  LANDED adapted to this tree's BeDetector.scoutPost kernels
  (same geometry doctrine, this tree's names). DROPPED with
  reasons (old-branch-only kernels; the analogous local kernels
  are already pinned where they exist): ArbiterFleeSuite
  (fleeMarginTiles - ours is the shieldWound/entangled gate,
  pinned in BeArbiterSuite), ZealotFallbackSuite (object absent;
  zealotFallbackApplies pinned in CombatFormationSettleSuite),
  ZealotPumpSuite (object absent; stopsZealotProduction pinned
  in MacroCountingSuite), PumpWorkersSuite (capTotal semantics
  differ from pumpWorkers' formula - porting would pin a wrong
  spec), ResearchBankedSuite / RecoveryGasSuite / GasMiningSuite
  / NoKiteBuildingsSuite / TechCooldownsSuite / CloakPolicySuite
  / GroupCentroidSuite / SuicidePsionicSuite /
  AvoidDangerousUnitsSuite (subjects absent in this tree).
  Inventory at triage: 470 suites in EriWave2 not present here;
  the tail stays long - pick by subject-existence, not size.
- Batch 2026-12-27 (second): RevealExpansionSuite LANDED
  verbatim-adapted (RevealExpansionBlockedWithHiddenUnit kernels
  identical here); PlacementQuerySuite LANDED trimmed (choke
  clearance + far-accumulation pins; clearPylonCaseFilters/
  dropFarAnchor helpers absent here, pylon radius already pinned
  in PylonPlacementSuite); SpiderMineSnipingSuite DROPPED
  (sidestep/crowdedMine doctrine absent - local DT mine leg is
  seam code in BeDarkTemplar, pinned by BeDarkTemplarSuite).
- Batch 2026-12-27 (third/fourth): ReaverShuttleStaticAttackSuite
  + TargetFilterFocusSuite + ConvertBWAPISuite (adapted to
  ancestor angle semantics) + OverlordSnipeSuite (adapted to the
  8-tile combat-presence boolean) + ReaverShuttleGatesSuite
  (StaticAttack rows only; Ferry/Pair/Reboard absent here)
  LANDED. WorkerThreatFleeSuite DROPPED (subject absent; DT
  kernels already pinned by WorkerAvoidDTSuite).

## Pace decision 2026-12-27

Owner call: STOP the long-tail migration here. Coverage of
kernels that exist in this tree is pinned where subjects match;
the remaining ~460 suites mostly pin old-branch-only kernels
(dropped with reasons per batch above). Resume only if a
touched area needs a pin.

## Per-batch ritual

Copy suite -> targeted run -> triage failures (missing class /
semantic drift / wrong assertion) -> commit batch with the
triage outcome per suite in the message. Never bulk-copy.
