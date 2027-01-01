# Tools (read me after context reset)

## Run games - only these two ways, never bare StarCraft

- Agent verification games ALWAYS run headless (no `--visible`)
  at maximum speed (`--speed=0`; headless frameskip 1000 is the
  wine-run default) - `ums-batch.sh` already defaults to speed 0.
  `--visible` is the owner's mode only, never the agent's (owner
  order 2026-12-20 after an agent-launched visible game). Verify
  visible-only features by the no-crash headless path plus unit
  suites; the owner eyeballs the pixels.
- `bash build-jar.sh && bash scripts/run.sh --map=<path> [--headless ...]`:
  THE way, always chained in one command - the foreground build
  guarantees the game plays the current tree. run.sh also rebuilds in
  the background, which is exactly how stale-jar confusion starts, so
  never run a game without the chained build first. No `HELLO` in the
  log means the build or the launch failed, not the bot.
  Headless+Xvfb is default; builds the jar if missing. Map via
  `bash scripts/list-maps.sh [filter]`.
- scbw path: `/sc-ai/BOTS/__PlayAsEridan/_<Enemy>.sh` (all route
  through `__GENERIC-RUN-ERIDAN.sh`). No seeds on the Wine path.
- Ladder batches: `bash scripts/ladder.sh --times N [--rematch|
  --losing|--opponent NAME]` - sequential random matches vs the
  scbw pool, stdout carries only result+tally lines, defeats
  persist for `--rematch`/`--losing`, dashboard rows + trend PNGs
  recorded per match. Long-running: launch in background.
- Agent match launches ALWAYS go through `scripts/sbi.sh [BOT ...]`
  (or `ladder.sh --opponent`) - never the per-bot wrappers
  (Steamhammer.sh/IronBot.sh/...) directly: the wrappers bypass
  ladder.sh recording entirely, so those matches never land in
  dashboard/data/history.jsonl and are invisible in the
  dashboard's Ladder mode (kind=ladder rows only; smoke matches
  are kind=ums and show in UMS mode). Owner view: dashboard
  "Ladder bots" toggle; trashed rows hide via localStorage
  (Restore button unhides).
- Series presets: `bash scripts/sbi.sh [BOT ...]` (launcher-dir
  wrappers S+B+I.sh / S+B+I+M.sh / S+B.sh / S+B+C.sh / C+B+H.sh /
  MONSTER_CRONA.sh / TERMINUS+DRAGON.sh delegate here; no-arg
  plays the wrapper's preset, arguments are opponent display
  names). Concurrent legs staggered 5s, dashboard-recorded via
  ladder.sh per leg - never the old RUN_MULTIPLE.sh windows.
- UMS micro maps self-start headless; UMS writes no CherryVis trace
  (`!umsMode`) - use `probe.py`, never traces.
- LEAN BATCHES (owner order 2026-12-27): keep ums-batch runs to
  at most 5 games total per invocation (e.g. 5 maps x1: 1v1
  minimaps plus a pack map like 8Drag_v_8Drag). Speed 0 +
  frameskip 1000 are already the defaults - the real per-game
  cost (20-45 s) is Wine/JVM launch+teardown overhead, so long
  20-game arms read as hangs. Statistical n=5/map/arm A/B only
  when a promotion verdict truly needs it.
- `bash scripts/ums-batch.sh --maps=3Drag_v_3Drag,4Drag_v_4Drag,8Drag_v_8Drag --times=3 [--timeout SECS] [--log-dir DIR]`:
  duel batches with verdicts. Each item is a unique-substring map match
  (ambiguity aborts with candidates - use exact `.scm` filenames for
  families like 1Drag_v_1Zeal*); `--times` repeats every map.
  Transient launches (attach refused during teardown) are
  relaunched automatically up to `UMS_BATCH_LAUNCH_ATTEMPTS`
  (default 3) and count honest NOATTACH only when exhausted -
  judge A/Bs on fresh-trace games only. A/B: `--ab=ENVNAME`
  runs arm A (unset) and B (`ENVNAME=1`) from one jar, then prints
  the comparison table. Promoted gates flip default instead
  (env=0 disables) - `--ab` no longer discriminates those.
  Every game lands in one folder (`out/ums-vs-<timestamp>/` by default):
  `<slug>--<i>.run.log` (transcript: result, kills/lost, flap, waste),
  `<slug>--<i>.game.log` (the debug trace), `<slug>--<i>.errors.json`.
  With `ERIDANWAVE_SHOT_LOG=1` exported, `<slug>--<i>.shots.csv`
  (dragoon shot distance/frame/hp rows) lands beside them; read
  with `python3 scripts/shot-report.py <batch-dir|A/B-base>`.
  Prints a per-map rollup (W-L-T, kills, lost, hits) and writes
  `summary.tsv` (one row per game). Duel mode defaults to 600 s per
  game (full games); survey mode (`--only SUB`, no `--maps`) keeps
  100 s. Conclusions only from batches, never single games.
- `bash scripts/starengine.sh --watch [Suite...]` / `[--filter tag]`: StarEngine
  scenarios with the live Swing viewer (building sprites centered on
  their buildings, order arrows, labels, frame counter). No suites plus
  a TTY opens a checklist picker, then scenarios run one after another
  in one JVM with the window retitling to the active game. Keys: space
  pauses, +/- steps the frame delay, 0 full speed, q quits the window,
  Esc or the window X quits the whole app. Needs an X display (the Wine
  Xvfb on :99 works); without one the suites run headless as usual.

## Read a game (cheapest first)

- `python3 scripts/summarize-cherryvis.py <trace.json|dir> [--unit ID] [--acts]`
- `python3 scripts/summarize-errors.py <errors.json> [--min-priority ...]`
- Dashboard: `dashboard/index.html` opens from disk (rows recorded
  per game; hide rows with the trash button, file untouched).
- `python3 scripts/probe.py <normal.log> [--unit ID] [--key KEY]`
  (per-unit chains on traceless UMS: `Act`, `Move`, `Sim`, `Form`,
  `Hold`, `Target`; `probe.txt` arm keys).
- Focus-flap forensics on UMS: `bwapi-data/write/unit-focus.log`
  (auto-picked oldest dragoon/warrior hull, change-only) and `behavior.log`
  (every frame for units armed via `behavior.txt` ids or `*`, read
  back with `python3 scripts/detect-cycles.py`).
- `bash scripts/run.sh --map=... --formation-audit` +
  `python3 scripts/formation-audit.py` (flag-gated pack/slot tally).
- After moving a class across packages: `mvn -o clean` (stale zinc
  kills the 2.12 backend).
- Traces: wine `bwapi-data/write/cherryvis_dir.rep.cvis/`; scbw
  `~/.scbw/games/GAME_*/write_0/...` (checker depth 3, not 2).
- Per-game logs: `out/wine/WINE_LOG`, `WINE_DEBUG`,
  `bwapi-data/write/*.normal.log.txt`, `errors.json` (absent = clean).

## Verify ritual (every change)

`python3 scripts/check-blank-lines.py <touched>` +
`scripts/tests.sh` (base; StarEngine excluded by tag) +
`./build-jar.sh` (auto-syncs the slot jar) +
`python3 scripts/decision-writers.py` (movement-writer inventory;
a NEW unlisted writer means review-then-pin, rule 9). Then commit
per unit.
StarEngine alone: `scripts/starengine.sh [<Suite>...]`
(sources in `tests-starengine/`, pilots decide, engine advances).

## Gotchas

- Never edit `scripts/wine-run.sh` mid-run (bash reparses, kills teardown).
- Line endings: preserve each file's existing endings, never convert
  on purpose (conventions rule 22). Blank line after `return`.
- Human-only UMS maps idle headless: `list-maps.sh` hides them,
  `run.sh` refuses them - do not force-launch.
- Box stuck in NOATTACH: kill leftovers, `wineserver -k`, retry;
  still dead, prove game vs table side once by hand, then resume.
  Recurring transient launches are usually the box-lock teardown
  race (previous session still releasing) - wine-run waits up to
  `WINE_LOCK_WAIT` (default 30s, holder pid logged); a REFUSED
  after the wait means a genuinely stuck holder - check the
  logged pid's cmdline before overriding the lock.
- Distances are tiles unless the name says pixels (rule 16).
- Full docs: `.ai/conventions.md`, `.ai/architecture.md`.
