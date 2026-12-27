# Next: open workstreams (living list)

Things deliberately queued for later, with the care they need.
Decisions already taken live in ../conventions.md; this folder is
only the work queue.

- followup-plan-20261223.md - ordered next steps written at the
  2026-12-23 context reset: push-override measurement first,
  then independent Observer/Corsair dispatch (below storm-dodge,
  above retreat/avoid legs), fraction-latch A/B, assignment
  stability, CherryVis decision callers, test migration.

- test-migration.md - porting suites class-by-class from the old
  branch (f/dropped-messy-2026 in /sc-ai/EriWave2). Tests first,
  no refactoring without a green suite pinning the behavior.
- CherryVis remaining stages - see ../cherryvis-port.md (board-row
  inputs already landed; extra decision() callers and the
  trace flush-on-finish pitfall remain open there).
- Attach flake residue: BWAPI pipe attach still intermittently
  loops on a corpse pipe despite the session-state sweep in
  kill-cleanup.sh (UMS smoke gate tolerates it via retry x3;
  root cause is JBWAPI/ChaosLauncher timing, not yet diagnosed
  beyond "stale wineserver session state"). Decision
  2026-12-27: diagnose only if the NOATTACH rate rises -
  mitigations stand until then.
- Formation detachment residue (2026-12-22): the front hull
  still overshoots its slot line after the opening charge and
  crawls back against spacing/push forces; slot pull and the
  slot guarantee bound it. Push override measured NOT the
  mechanism (followup-plan point 1 verdict) - remaining
  suspects are the opening-charge Approach window and slot
  creep under target/threat forces; measure with
  detached-unit.log (ERIDANWAVE_DETACHED_AUDIT=1) before
  changing movement. The fraction-latch combination was
  measured and reverted (followup-plan point 3 verdict).
  Settle target-force dampening measured and refused
  2026-12-23 (followup-plan point 1 addendum); next suspect
  is the charge()/Approach leg at the opening.
- Assignment stability: tangent assignment PROMOTED to default
  2026-12-27 (followup-plan point 4 promotion verdict: n=5 A/B
  batch tangent 7W-3L vs greedy 4W-6L, fewer losses; env=0
  restores greedy). Loyalty eligibility widened to the measured
  anchor drift (96px; bonus magnitude unchanged) after the f/i
  dead-wiring fix.
- Acceptance-test coverage: script terminal behavior, rollup
  math and batch pre-flight (arg/ab/map-resolution aborts) are
  pinned in scripts/tests.sh (test-ums-smoke.py,
  test-compare-ab.py, test-ums-batch.py); actual game launches
  remain live-run verified only (attach flake makes CI-style
  runs flaky by nature).
- Push override: force-vector logging done 2026-12-23
  (followup-plan point 1 verdict) - detached hull shows no
  active divergent push per-frame; gate refused. Closed unless
  a detached sample with an active divergent push appears.
- AliveEnemyTargets.get(): pruned 2026-12-23 (zero callers in
  src/tests/scripts; pools and funnel use the predicates). Closed.
