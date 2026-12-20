# Next: open workstreams (living list)

Things deliberately queued for later, with the care they need.
Decisions already taken live in ../conventions.md and
../MIGRATE-TO-FRESH.md; this folder is only the work queue.

- test-migration.md - porting suites class-by-class from the old
  branch (f/dropped-messy-2026 in /sc-ai/EriWave2). Tests first,
  no refactoring without a green suite pinning the behavior.
- CherryVis remaining stages - see ../cherryvis-port.md and the
  doubts section in ../MIGRATE-TO-FRESH.md (board-row inputs,
  extra decision() callers, trace flush-on-finish pitfall).
- Attach flake residue: BWAPI pipe attach still intermittently
  loops on a corpse pipe despite the session-state sweep in
  kill-cleanup.sh (UMS smoke gate tolerates it via retry x3;
  root cause is JBWAPI/ChaosLauncher timing, not yet diagnosed
  beyond "stale wineserver session state").
