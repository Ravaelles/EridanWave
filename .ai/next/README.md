# Next: open workstreams (living list)

Things deliberately queued for later, with the care they need.
Decisions already taken live in ../conventions.md; this folder is
only the work queue. Closed items are deleted from here - git log
is the record (the 2026-12-23 followup plan was fully verdict-
ed and removed 2026-12-27; test-migration.md keeps its own
status).

- Owner visual verification: formation dressing on ancestor
  geometry (last visible check predates the rollback stack) and
  the Terran vulture matchups (HoldShot plant + dragoon vulture
  potshot + DuelCommit revocation) - owner watches replays; our
  metrics are headless logs. See ../in-progress.md handoff.
- Tangent env-gate deletion: after one confirming batch on the
  promoted default, delete the ERIDANWAVE_TANGENT_ASSIGN read +
  greedy branch (same cleanup as the HoldToShoot promotion).
- HoldToShoot generalization analysis (owner order 2026-12-27):
  the potshot case is currently dragoon-vs-vulture only, while
  the HoldShot plant already races ANY closing ground chaser.
  Analyze widening the potshot to other fast closers (speedlings,
  zealots) on minimaps (1Drag_v_1Ling, 1Drag_v_2LingUpg,
  1Drag_v_1Zeal, Drag_v_LingsUpg families): the kernel is pure
  numbers (gap/reach/cooldown/facing), so the widening is seam
  filters + calibration, not new math. Core property to verify:
  relative closing speed + our braking/turn time vs the chaser's
  arrival at weapon reach - plant only when the volley lands on
  arrival, never donate a free approach. Measure shots landed
  before contact + hp lost pre-first-volley, A/B gated first.
- Trace periodic flush: trace.json writes only at finish by
  design (both branches); periodic flush is a format change and
  an owner call (cherryvis-port.md open doubts).
- StarEngine residues (../starengine.md missing list): MacroLite
  supply blocking + placement grids (v1 documented out);
  EMP/feedback unmodeled; acceleration blocked on the broken
  upstream data table (revisit if upstream fixes it).
- Test migration: STOPPED by owner decision 2026-12-27 - see
  test-migration.md status.
