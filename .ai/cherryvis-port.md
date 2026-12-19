# CherryVis port plan (from f/step-a to this tree)

Goal (owner order): bring the working CherryVis trace system from the
f/step-a tree (EriWave2 folder) into this ancestor tree, reusing the
occasion to clean up the logging approach instead of copying habits
blindly. CherryVis has been a recurring source of problems when added
to bot projects; the rules below are learned from those failures.

## How the tool actually works (both trees)

- Bot-side facade `Debugging.CherryVis.CherryVis` translates game
  objects to primitives (ids, frames, short class names) and writes
  exactly once at game end (`finish`): `<bwapi-data/write>/
  cherryvis_dir.rep.cvis/{trace.json, trace_raw.json,
  game_summary.json}`. A crashed/killed game loses its trace - by
  design on both branches; do not "fix" silently.
- Channels (change-only everywhere, so per-frame callers are free):
  manager (who drives), task (viewer Task tab = manager class),
  tooltip (top-level behavior), unit-line (decision reasons - the
  "why"), orders (#Move@time legacy narrative), board state rows.
- `enabled = cherryVis config && !umsMode`: UMS games emit NO trace.
  Owner/behavior probe notes (Probe "Owner"/"Action") exist precisely
  so UMS still shows who/where in probe logs. Keep that split.
- First-seen matching is the fragile part: the viewer matches units
  by type+position at the recorded frame. Mobiles defer seven frames
  past completion (producer position matches nothing -> "i???");
  completion re-arms the deferral (`rearmedUnits`). Statics record
  once, immediately.
- Java library `3rdparty/cherryvis` (GameTrace etc.) owns the format;
  facade and library must move together or traces silently lose
  channels (tasks were missing here while the facade assumed them).

## Inventory: this tree vs f/step-a (2026-12-19)

Already here: trace init/finish, noteOwner (manager), noteBehavior
(tooltip), board, decision (unit-line), noteOrders (legacy orders
channel f/step-a dropped in favor of decision+task), managerRows,
GameSummary score box, first-seen immediate record.

Ported in stage 1-2 (this commit series):
- Java GameTrace: TaskEntry/logTask/buildTasks + tasks in the row
  union (pure addition over ours; wholesale file port).
- Facade: Probe notes in noteOwner/noteBehavior (before the enabled
  gate, UMS-visible), trace.logTask in noteOwner, first-seen deferral
  with rearmedUnits re-arm.

Deferred / deliberately skipped:
- Board rows ArmyStrength/ArmyStrengthUnits: f/step-a reads skim
  fields this tree's battles do not have. Adapt only with available
  strength sums, documented as divergent - or skip.
- Board row Expansions: needs ExpansionReasons (f/step-a doctrine,
  absent here). Skip until/unless expansion ledger is ported.
- Board row MiddleChoke: needs Chokes.middleChoke over the
  Bases/BaseLocations geography layer this tree lacks (its Chokes
  accessors differ). Port geography first or skip.
- Extra decision() callers (march reasons, monitor escort, tracker
  deaths): port per call site only where the holding code exists
  here in the same shape; Agent.execute chain feed is the base.

## Verification ritual per stage

Blank-lines on touched files -> build-jar -> tests.sh -> one traced
non-UMS game via run.sh (trace.json written, tasks present, viewer
JSON parses) -> one UMS game (probe notes visible, no trace, exits
clean). Never trust claims the last run did not confirm.
