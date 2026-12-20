# CherryVis port plan (from f/step-a to this tree)

Status (2026-12-20): stages 1-2 and all board rows landed; remaining
open items are the extra decision() callers and the trace-flush
question, both in Open doubts below.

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

Deferred / deliberately skipped (updated 2026-12-20):
- Board rows ArmyStrength/ArmyStrengthUnits/MiddleChoke/Expansions:
  all PORTED since the inventory above (skim-total adaptation for
  ArmyStrengthUnits, ExpansionReasons seam, Bases/Chokes geography
  ported). Divergences live in the Open doubts below - this section
  no longer lists them as missing.
- Extra decision() callers (march reasons, monitor escort, tracker
  deaths): still deferred - port per call site only where the
  holding code exists here in the same shape; Agent.execute chain
  feed is the base.
- Trace flush-on-finish: by design on both branches (see doubts);
  periodic flush is an owner call, not a silent fix.

## Open doubts (owner to confirm when convenient)

- ArmyStrengthUnits board row: f/step-a reads `skimStrengthUnits`
  (mobile skim). This tree's teams expose only `skimStrengthTotal`,
  so the row counts battle hulls instead (`ArmyStrength.units`).
  Divergence is display-only; swap the input if skim units ever land.
- Expansions board row PORTED (owner order): `ExpansionReasons`
  ledger verbatim + seam in `MacroActions.expandNTimes`. Divergence:
  this tree's `get()` returns Unit, so the note fires on request
  issue, not on sim-queue entry as in f/step-a. Almost all
  allowances here currently record fallback labels ("Natural
  expansion"/"Expansion") - real reasons arrive only when call
  sites pass them (only site in f/step-a with a reason is
  Eridan/PvZ "Ahead at 75 supply", a gameplan absent here).
- decision() extra callers (march reasons, monitor escort, tracker
  deaths, setClient): only the Agent chain feed exists here. Port
  per call site where the holding code matches in shape; march
  architecture differs (this tree's Intention vs the old squadIntent
  shape), so march-reason feeding needs a design pass, not a copy.
- Frameskip ordering: ERIDANWAVE_FRAMESKIP applies once at frame <= 1
  after initialSpeed; nearestIndex collapses speedIndex back to the
  ladder, so any later setSpeedOnly (keyboard preset) re-applies a
  ladder skip. Intended (explicit user action wins), but a headless
  run that later calls setSpeedOnly programmatically would lose the
  1000 - none does today (map branches run before the apply).
- Trace flushes only at finish: a killed/crashed game loses the
  whole trace (both branches, by design). If traces ever need to
  survive kills, periodic flush is a format change - owner call.

## Verification ritual per stage

Blank-lines on touched files -> build-jar -> tests.sh -> one traced
non-UMS game via run.sh (trace.json written, tasks present, viewer
JSON parses) -> one UMS game (probe notes visible, no trace, exits
clean). Never trust claims the last run did not confirm.
