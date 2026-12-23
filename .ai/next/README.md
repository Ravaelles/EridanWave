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
  beyond "stale wineserver session state").
- Formation detachment residue (2026-12-22): the front hull
  still overshoots its slot line after the opening charge and
  crawls back against spacing/push forces; slot pull and the
  slot guarantee bound it, but MicroPathing's push override
  (strongest push radians replace the force sum) is the next
  root cause to attack - measure with detached-unit.log
  (ERIDANWAVE_DETACHED_AUDIT=1) before changing it. The
  fraction-entry + sustained-exit latch combination is the
  recorded unlanded experiment (see ../in-progress.md).
- Assignment stability: greedy outermost-first slot assignment
  churns between rebuilds (station jumps); a loyalty pass
  (prefer previous assignment) is the candidate stabilizer -
  measure station-jump rate before/after.
- Acceptance-test coverage: scripts/test-ums-smoke.py (terminal
  behavior) and scripts/test-compare-ab.py (rollup math) now run
  inside scripts/tests.sh; batch/smoke game-path acceptance
  remains live-run verified only (attach flake makes CI-style
  runs flaky by nature).
- Push override: force-vector logging done 2026-12-23
  (followup-plan point 1 verdict) - detached hull shows no
  active divergent push per-frame; gate refused. Closed unless
  a detached sample with an active divergent push appears.
- AliveEnemyTargets.get() currently has no production caller
  (funnel + pools use isValidTarget); keep as the registry API
  or prune when a caller actually needs the list.
