#!/usr/bin/env bash
# UMS batch survey: run a curated subset of micro maps headless, one after
# another, and tabulate how the bot fares on each. A survey, not a gate:
# defeats are data (which matchups need work), only infra failures fail.
#
# Usage: bash scripts/ums-batch.sh [--timeout SECS] [--speed N] [--only SUB]
#   defaults: 100 s real time per map (INCONCLUSIVE on expiry), speed 0,
#   all maps. --only runs the subset whose path contains SUB.
#   Results append to out/ums-batch-results.tsv (map, result, frames, errors).
#
# Duel mode (head-to-head before/after comparisons): pick maps and reps
# explicitly and keep every game log for later reading:
#   bash scripts/ums-batch.sh --maps=3Drag_v_3Drag,4Drag_v_4Drag,8Drag_v_8Drag --times=2 [--timeout SECS] [--log-dir DIR]
#   (--times=2 to przyklad A/B; do survey wystarczy 1)
#   --maps: comma-separated map names; each is a unique substring match
#     against maps/ (or a path), so "3Drag_v_3Drag" finds
#     maps/ums/rav/protoss/3Drag_v_3Drag.scm. Ambiguous names abort
#     with the candidate list instead of playing the wrong map.
#   --filter=SUB: duel mode over every protoss micro map whose path
#     contains SUB (case-insensitive search under maps/ums/rav/protoss,
#     e.g. --filter=goon plays all *Drag*/*Goon* maps, --times each). The curated MAPS list is
#     ignored; BROKEN marks do not apply to unlisted maps. Use it for
#     family sweeps ("do all dragoon maps pass?"), --maps for A/B duels.
#   --times: how many games per map (default 1 - survey once; pass 2+
#     only for A/B verdicts on the tuned map, never for a pass check).
#   --ab=<ENVNAME>: A/B comparison - run the batch twice from one jar,
#     arm A with ENVNAME unset and arm B with ENVNAME=1, then print the
#     side-by-side rollup (see the AB block below + compare-ab.py).
#   --log-dir: where per-game logs land (default out/ums-vs-<timestamp>):
#     <slug>--<i>.run.log (run.sh stdout: result, kills/lost, flap, waste),
#     <slug>--<i>.game.log (the debug trace), <slug>--<i>.errors.json.
#   Duel mode defaults to 600 s per game (full games, not samples);
#   survey mode keeps 100 s unless --timeout says otherwise.
#   Prints a per-map rollup (W-L-T, kills, lost, hits) and writes it to
#   <log-dir>/summary.tsv (one row per game).
#
# Map notes live in MAPS below: one line per map. Mark dead ones BROKEN with
# the reason instead of deleting them, so reruns stay reproducible. New UMS
# maps (carriers welcome) get a line here when they arrive.
set -u

REPO="$(cd "$(dirname "$0")/.." && pwd)"
cd "$REPO"

# --ab=<ENVNAME>: two-arm A/B comparison from ONE jar (owner order):
# arm A runs with ENVNAME unset, arm B with ENVNAME=1, same maps/times;
# the bot reads the env at startup, so arms differ only by the flag,
# never by a rebuild between them. Logs land in <base>/A and <base>/B
# (base = --log-dir or out/ab-<timestamp>); the side-by-side rollup
# prints at the end (scripts/compare-ab.py). Children recurse into
# this same script with the --ab arg stripped (ERIDANWAVE_AB_CHILD).
AB_NAME=""
for arg in "$@"; do case "$arg" in --ab=*) AB_NAME="${arg#--ab=}" ;; esac; done
if [ -n "$AB_NAME" ] && [ -z "${ERIDANWAVE_AB_CHILD:-}" ]; then
  if ! [[ "$AB_NAME" =~ ^[A-Za-z_][A-Za-z0-9_]*$ ]]; then
    echo "ums-batch: --ab needs a valid env name, got '$AB_NAME'" >&2; exit 2
  fi
  # Names wine-run overwrites per launch would make both arms identical.
  # Default-ON knobs (unset == "=1" arms) are equally invalid here:
  # tangent assignment and the dragoon plant gates ship on, with
  # "=0" as the off arm - run those as manual env arms instead.
  case "$AB_NAME" in
    ERIDANWAVE_SPEED|ERIDANWAVE_FRAMESKIP|ERIDANWAVE_CHERRYVIS|ERIDANWAVE_FORMATION_AUDIT|ERIDANWAVE_HEADLESS|ERIDANWAVE_AB_CHILD|PATH|HOME|DISPLAY|WINEDEBUG|WINEPREFIX)
      echo "ums-batch: --ab=$AB_NAME is overwritten by wine-run per launch; pick another name" >&2; exit 2 ;;
    ERIDANWAVE_TANGENT_ASSIGN|ERIDANWAVE_HOLD_TO_SHOOT_V2|ERIDANWAVE_HOLD_RENDEZVOUS)
      echo "ums-batch: --ab=$AB_NAME defaults ON (unset arm == =1 arm); run manual env arms instead" >&2; exit 2 ;;
  esac
  CHILD_ARGS=()
  AB_BASE=""
  for arg in "$@"; do
    case "$arg" in
      --ab=*) ;;
      --log-dir=*) AB_BASE="${arg#--log-dir=}" ;;
      *) CHILD_ARGS+=("$arg") ;;
    esac
  done
  [ -n "$AB_BASE" ] || AB_BASE="out/ab-$(date +%Y%m%d-%H%M%S)"
  echo "ums-batch --ab=$AB_NAME: arm A ($AB_NAME unset) -> $AB_BASE/A"
  env -u "$AB_NAME" ERIDANWAVE_AB_CHILD=1 bash scripts/ums-batch.sh ${CHILD_ARGS[@]+"${CHILD_ARGS[@]}"} --log-dir="$AB_BASE/A"
  ARM_A_EXIT=$?
  echo "ums-batch --ab=$AB_NAME: arm B ($AB_NAME=1) -> $AB_BASE/B"
  env "$AB_NAME=1" ERIDANWAVE_AB_CHILD=1 bash scripts/ums-batch.sh ${CHILD_ARGS[@]+"${CHILD_ARGS[@]}"} --log-dir="$AB_BASE/B"
  ARM_B_EXIT=$?
  python3 scripts/compare-ab.py "$AB_BASE/A/summary.tsv" "$AB_BASE/B/summary.tsv" "$AB_NAME"
  COMPARE_EXIT=$?
  if [ "$ARM_A_EXIT" -ne 0 ] || [ "$ARM_B_EXIT" -ne 0 ] || [ "$COMPARE_EXIT" -ne 0 ]; then exit 1; fi
  exit 0
fi

TIMEOUT=""
TIMEOUT_GIVEN=0
SPEED=0
ONLY=""
FILTER=""
MAPS_ARG=""
TIMES=1
LOGDIR=""
for arg in "$@"; do
  case "$arg" in
    --timeout=*) TIMEOUT="${arg#--timeout=}"; TIMEOUT_GIVEN=1 ;;
    --speed=*) SPEED="${arg#--speed=}" ;;
    --only=*) ONLY="${arg#--only=}" ;;
    --filter=*) FILTER="${arg#--filter=}" ;;
    --maps=*) MAPS_ARG="${arg#--maps=}" ;;
    --times=*) TIMES="${arg#--times=}" ;;
    --log-dir=*) LOGDIR="${arg#--log-dir=}" ;;
    *) echo "unknown arg: $arg" >&2; exit 2 ;;
  esac
done
if [ -n "$FILTER" ] && [ -n "$MAPS_ARG" ]; then echo "ums-batch: pick one of --filter or --maps" >&2; exit 2; fi
if [ -n "$FILTER" ] && [ -n "$ONLY" ]; then echo "ums-batch: pick one of --filter or --only" >&2; exit 2; fi
if [ -z "$TIMEOUT" ]; then
  if [ -n "$MAPS_ARG" ] || [ -n "$FILTER" ]; then TIMEOUT=600; else TIMEOUT=100; fi
fi
# Numeric env/arg hygiene (review fix): non-digits fall back to the
# mode default, leading zeros read decimal (10#), floor at 1.
case "$TIMEOUT" in
  ''|*[!0-9]*) if [ -n "$MAPS_ARG" ] || [ -n "$FILTER" ]; then TIMEOUT=600; else TIMEOUT=100; fi ;;
esac
TIMEOUT=$((10#$TIMEOUT))
[ "$TIMEOUT" -lt 1 ] && TIMEOUT=100
if [ -z "$LOGDIR" ]; then
  LOGDIR="out/ums-vs-$(date +%Y%m%d-%H%M%S)"
fi

# path | note (BROKEN = skip with reason; empty = untested, will be graded)
MAPS=(
  "ums/rav/protoss/1Drag_v_1Drag.scm|symmetric warmup"
  "ums/rav/protoss/1Drag_v_1Zeal.scm|"
  "ums/rav/protoss/1Drag_v_1Ling.scm|"
  "ums/rav/protoss/1Zeal_v_2Ling.scm|"
#  "ums/rav/protoss/1Drag_v_2Ling.scm|"
#  "ums/rav/protoss/2Drag_v_2Drag.scm|"
  "ums/rav/protoss/3Drag_v_3Drag.scm|"
  "ums/rav/protoss/4Drag_v_4Drag.scm|even mirror, double the guns"
  "ums/rav/protoss/8Drag_v_8Drag.scm|even mirror at scale"
  "ums/rav/protoss/3Zeal_v_3Zeal.scm|"
  "ums/rav/protoss/1Drag_v_2Hydra.scm|"
#  "ums/rav/protoss/1Drag_v_1Hydra.scm|"
  "ums/rav/protoss/14Drag_v_16Drag.scm|down-a-dragoon duel"
  "ums/rav/protoss/15Drag_v_16Drag.scm|down-a-dragoon duel"
  "ums/rav/protoss/16Drag_v_16Drag.scm|even duel"
  "ums/rav/protoss/10Zeal_v_Lings.scm|"
#  "ums/rav/protoss/2Drag_v_3Zeal.scm|"
#  "ums/rav/protoss/3Drag_v_Zealots.scm|"
#  "ums/rav/protoss/1Drag_v_4Zeal.scm|"
  "ums/rav/protoss/1DragWounded_v_1Zeal.scm|wounded start"
#  "ums/rav/protoss/1Zeal_v_LingUp.scm|upgraded lings"
  "ums/rav/protoss/2Zeal_v_LingUp.scm|"
#  "ums/rav/protoss/1DragUpg_v_2HydraUpg.scm|upgraded both sides"
  "ums/rav/protoss/2DragUpg_v_3HydraUpg.scm|"
  "ums/rav/protoss/3Drag_v_HydraUpg.scm|"
  "ums/rav/protoss/ZealDrag_v_ZealDrag.scm|"
  "ums/rav/protoss/ZealDrag_v_LingsHydra.scm|"
  "ums/rav/protoss/Reaver_v_Sunkens.scm|"
  "ums/rav/protoss/Reav&Shut_v_Sunkens.scm|pair raid, no leash"
  "ums/rav/protoss/Reav&Shut_v_Sunkens2.scm|"
  "ums/rav/protoss/Reav&Shut_v_Sunkens3.scx|"
  "ums/rav/protoss/Reav&Shut_v_Sunkens4.scx|"
  "ums/rav/protoss/Reav_v_Drag.scm|pair vs dragoons, RaidBase path"
  "ums/rav/protoss/Goon_v_DT.scx|goon escort vs cloaked DTs, no detection",
  "ums/rav/protoss/DT_v_Protoss.scx|DT plus dragoon plus obs vs Protoss"
#  "|"
)

RESULTS="$REPO/out/ums-batch-results.tsv"
HISTORY="$REPO/dashboard/data/history.jsonl"
SUMMARY="$LOGDIR/summary.tsv"
mkdir -p "$(dirname "$RESULTS")" "$(dirname "$HISTORY")" "$LOGDIR"
printf 'map\tgame\tresult\tkilled\tlost\thits\tflap\twaste\tframes\tseconds\n' > "$SUMMARY"

# Resolve one --maps item to a single map file: an explicit path wins,
# otherwise it must uniquely substring-match one file under the game
# root's maps/ (same pool scripts/list-maps.sh searches).
# Ambiguity aborts with candidates instead of playing the wrong map.
resolve_map() {
  local q="$1" hits n gamedir result
  gamedir="${GAME_ROOT:-$HOME/.wine/drive_c/sc}/maps"
  result=""
  if [[ "$q" == *"/"* ]]; then
    if [ -f "$q" ]; then
      result="$q"
    elif [ -f "$gamedir/${q#maps/}" ]; then
      result="maps/${q#maps/}"
    else
      echo "ums-batch: unknown map path '$q'" >&2
    fi
  else
    hits="$(find -L "$gamedir" -type f \( -iname "*.scx" -o -iname "*.scm" \) -iname "*${q}*" 2>/dev/null | sed "s|^$gamedir/||" | sort)"
    if [ -z "$hits" ]; then
      echo "ums-batch: no map matches '$q'" >&2
    else
      n="$(printf '%s\n' "$hits" | grep -c .)"
      if [ "$n" -ne 1 ]; then
        echo "ums-batch: '$q' matches $n maps, be more specific:" >&2
        printf '%s\n' "$hits" | sed 's|^|maps/|' >&2
      else
        result="$(printf '%s\n' "$hits" | sed 's|^|maps/|' | head -n 1)"
      fi
    fi
  fi
  [ -n "$result" ] || return 1
  printf '%s\n' "$result"
}

# Filesystem-safe stem: maps/ums/rav/protoss/4Drag_v_4Drag.scm -> 4Drag_v_4Drag.
map_slug() {
  local base
  base="$(basename "$1")"
  base="${base%.*}"
  printf '%s' "$base" | tr -c 'A-Za-z0-9_.-' '_'
}

# Parse one finished game's run log into a summary row (TSV fields).
# Prints: result killed lost hits flap waste (raw flap/waste lines kept).
parse_game() {
  python3 - "$1" <<'PYEOF'
import re, sys
txt = open(sys.argv[1], encoding="utf-8", errors="replace").read()
if re.search(r"VICTORY!", txt): result = "VICTORY"
elif re.search(r"Match over:\s*DEFEAT", txt): result = "DEFEAT"
else: result = "UNKNOWN"
m = re.search(r"killed/lost:\s*(\d+)/(\d+)", txt)
killed, lost = (m.group(1), m.group(2)) if m else ("?", "?")
m = re.search(r"### Hits taken:\s*(.*)", txt)
if m:
    hits = sum(int(x.group(3)) for x in re.finditer(r"(\S+) #(\d+) (\d+)", m.group(1)))
    hits = str(hits) if hits or re.search(r"\d", m.group(1)) else "-"
else:
    hits = "-"
m = re.search(r"### Order flap:[^\n]*", txt)
flap = m.group(0).split(":", 1)[1].strip() if m else "-"
m = re.search(r"### Volley waste:[^\n]*", txt)
waste = m.group(0).split(":", 1)[1].strip() if m else "-"
print("\t".join([result, killed, lost, hits, flap, waste]))
PYEOF
}

# One JSON row per finished map, appended for the dashboard. Killed/lost/
# times-hit come from the game summary box (UMS prints it too); melee rows
# later use the same schema with kind "melee" and an enemy name.
record_history() {
  MAP="$1" RESULT="$2" FRAME="$3" ERRORS="$4" SECONDS_RUN="$5" \
  python3 - "$REPO" <<'PYEOF'
import json, os, sys, datetime
repo = sys.argv[1]
row = {
  "date": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
  "kind": "ums",
  "map": os.environ["MAP"],
  "enemy": "UMS",
  "result": os.environ["RESULT"],
  "frames": int(os.environ["FRAME"]) if os.environ["FRAME"].isdigit() else None,
  "duration_s": int(os.environ["SECONDS_RUN"]),
  "errors": os.environ["ERRORS"],
}
wl = os.path.join(repo, "out/wine/WINE_LOG")
try:
  log = open(wl, encoding="utf-8", errors="replace").read()
except OSError:
  log = ""
import re
m = re.search(r"Killed:\s*(\d+)", log)
row["killed"] = int(m.group(1)) if m else None
m = re.search(r"Lost:\s*(\d+)", log)
row["lost"] = int(m.group(1)) if m else None
m = re.search(r"Times hit:\s*(\d+)", log)
row["times_hit"] = int(m.group(1)) if m else None
# Shared writer (review fix): locked append + atomic snapshot,
# corrupt history lines tolerated instead of aborting the batch.
sys.path.insert(0, os.path.join(repo, "scripts"))
import dashboard_append
dashboard_append.append_rows([row], os.environ.get("DASHBOARD_DATA_DIR", os.path.join(repo, "dashboard/data")))
print(f"history: {row['result']} k{row['killed']}/l{row['lost']} hits{row['times_hit']} in {row['duration_s']}s")
PYEOF
}

WINS=0; LOSSES=0; SKIPPED=0; INCONCLUSIVE=0; NOATTACH=0

# Signal forwarding (review fix, ladder.sh pattern): INT/TERM kills
# the setsid run group instead of orphaning the session on the box.
RUN_PID=""
kill_run_group() {
  [ -n "$RUN_PID" ] || return 0
  kill -TERM -- "-$RUN_PID" 2>/dev/null || kill "$RUN_PID" 2>/dev/null
  sleep 2
  kill -KILL -- "-$RUN_PID" 2>/dev/null || true
  RUN_PID=""
}
trap 'kill_run_group; exit 130' INT
trap 'kill_run_group; exit 143' TERM

run_one() {
  local map="$1"
  local iter="${2:-1}"
  local slug runlog
  slug="$(map_slug "$map")"
  runlog="$LOGDIR/${slug}--${iter}.run.log"
  echo "=== ums-batch: $map (game $iter) ==="
  START=$(date +%s)
  rm -f bwapi-data/write/errors.json bwapi-data/write/shot-log.csv
  # Launch with transient retry (attach-flake fix 2026-12-27): a
  # refused/failed attach leaves no fresh trace - relaunch up to
  # UMS_BATCH_LAUNCH_ATTEMPTS times instead of counting the stale
  # previous game's log. Exhausted attempts count honest NOATTACH.
  local attempt=1 max_attempts="${UMS_BATCH_LAUNCH_ATTEMPTS:-3}" fresh=0
  case "$max_attempts" in ''|*[!0-9]*) max_attempts=3 ;; esac
  max_attempts=$((10#$max_attempts))
  [ "$max_attempts" -lt 1 ] && max_attempts=1
  [ "$max_attempts" -gt 9 ] && max_attempts=9
  local before_trace before_mtime after_trace after_mtime
  while [ "$attempt" -le "$max_attempts" ]; do
  # Per-attempt truncation: the attach/result greps below read this
  # file, so a previous attempt's HELLO/VICTORY must not leak into
  # this attempt's accounting (retry isolation).
  : > "$runlog"
  # Snapshot the newest game trace so a transient run (no new game) never
  # gets credited with the previous game's log.
  before_trace="$(ls -t bwapi-data/write/*.normal.log.txt 2>/dev/null | head -n 1)"
  before_mtime="$(stat -c %Y "$before_trace" 2>/dev/null || echo none)"
  # Truncate the shared client log per attempt (wine-run only truncates
  # it after the lock/build steps): a refused launch must not leave the
  # previous game's HELLO/stats readable as this attempt's evidence.
  mkdir -p out/wine; : > out/wine/WINE_LOG
  # This script records its own richer dashboard rows below; keep wine-run
  # from adding a second row for the same game.
  ERIDAN_SKIP_DASHBOARD_RECORD=1 setsid \
    bash scripts/run.sh --map="$map" --race=Protoss --headless --speed="$SPEED" --cherryvis >>"$runlog" 2>&1 &
  RUN_PID=$!
  # Per-attempt budget: a hung game consumes one TIMEOUT then counts
  # INCONCLUSIVE without retrying; fast-fail attempts retry, so the
  # worst case is max_attempts x TIMEOUT only via repeated hangs -
  # bounded by the deterministic-break above for launch failures.
  END=$(( $(date +%s) + TIMEOUT ))
  while kill -0 "$RUN_PID" 2>/dev/null; do
    [ "$(date +%s)" -ge "$END" ] && break
    sleep 1
  done
  if kill -0 "$RUN_PID" 2>/dev/null; then
    echo "[ums-batch] TIMEOUT after ${TIMEOUT}s, killing (INCONCLUSIVE)"
    # Kill the whole session group (setsid above): TERM to the run.sh
    # shell alone leaves wine-run/StarCraft playing and wait() below hangs.
    kill -TERM -- "-$RUN_PID" 2>/dev/null || kill "$RUN_PID" 2>/dev/null
    sleep 2
    kill -KILL -- "-$RUN_PID" 2>/dev/null || true
    # Name-based fallback only on a dedicated box (review fix M26):
    # on a shared box these pkills can kill strangers' same-name
    # processes - the group kill above is the scoped path.
    if [ "${WINE_BOX_SHARED:-0}" != "1" ]; then
      pkill -9 -x StarCraft.exe 2>/dev/null
      pkill -9 -f "[C]haoslauncher.exe" 2>/dev/null
      pkill -9 -x java.exe 2>/dev/null
    else
      echo "[ums-batch] WINE_BOX_SHARED=1: skipping name-based pkill fallback"
    fi
    wait "$RUN_PID" 2>/dev/null
    echo -e "$map\tTIMEOUT\t?\t?" >> "$RESULTS"
    record_history "$map" "TIMEOUT" "" "?" "$(( $(date +%s) - START ))"
    printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$map" "$iter" "TIMEOUT" "?" "?" "-" "-" "-" "?" "$(( $(date +%s) - START ))" >> "$SUMMARY"
    INCONCLUSIVE=$((INCONCLUSIVE + 1))
    RUN_PID=""
    return 0
  fi
  wait "$RUN_PID" 2>/dev/null
  RUN_PID=""
  after_trace="$(ls -t bwapi-data/write/*.normal.log.txt 2>/dev/null | head -n 1)"
  after_mtime="$(stat -c %Y "$after_trace" 2>/dev/null || echo none)"
  # Fresh = new trace AND this attempt actually attached (HELLO in
  # the per-attempt log). Deterministic launch failures (bad map,
  # missing jar/java, leftover-fatal) break immediately - retrying
  # them only burns time.
  attached=0
  grep -aqE "HELLO_ERIDANWAVE|SUCCESS: BWAPI attached" "$runlog" 2>/dev/null && attached=1
  deterministic=0
  grep -aqE "FAILED to build the jar|Windows Java not found|Bot jar not found|FATAL: a leftover game survived|did not come up|REFUSED: another Wine game holds the box lock" "$runlog" 2>/dev/null && deterministic=1
  trace_fresh=0
  [ -n "$after_trace" ] && { [ "$after_trace" != "$before_trace" ] || [ "$after_mtime" != "$before_mtime" ]; } && trace_fresh=1
  if [ "$trace_fresh" -eq 1 ] && [ "$attached" -eq 1 ]; then
    fresh=1
    break
  fi
  [ "$deterministic" -eq 1 ] && break
  if [ "$attempt" -lt "$max_attempts" ]; then
    echo "[ums-batch] transient (trace_fresh=$trace_fresh attached=$attached), relaunching (attempt $((attempt + 1))/$max_attempts)"
    sleep 2
  fi
  attempt=$((attempt + 1))
  done
  if [ "$fresh" -ne 1 ]; then
    echo "FAIL attach (no fresh game after $max_attempts attempts)"
    echo -e "$map\tNOATTACH\t?\t?" >> "$RESULTS"
    record_history "$map" "NOATTACH" "" "?" "$(( $(date +%s) - START ))"
    printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$map" "$iter" "NOATTACH" "?" "?" "-" "-" "-" "?" "$(( $(date +%s) - START ))" >> "$SUMMARY"
    NOATTACH=$((NOATTACH + 1))
    return 0
  fi
  local result="NOATTACH"
  grep -aq "HELLO_ERIDANWAVE" out/wine/WINE_LOG 2>/dev/null || {
    echo "FAIL attach (no game)"; echo -e "$map\tNOATTACH\t?\t?" >> "$RESULTS"
    record_history "$map" "NOATTACH" "" "?" "$(( $(date +%s) - START ))"
    printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$map" "$iter" "NOATTACH" "?" "?" "-" "-" "-" "?" "$(( $(date +%s) - START ))" >> "$SUMMARY"
    NOATTACH=$((NOATTACH + 1)); return 0
  }
  if grep -aq "VICTORY!" "$runlog" 2>/dev/null; then result="VICTORY"
  elif grep -aq "Match over: DEFEAT" "$runlog" 2>/dev/null; then result="DEFEAT"
  elif grep -aq "VICTORY!" out/wine/WINE_LOG 2>/dev/null; then result="VICTORY"
  elif grep -aq "Defeat" out/wine/WINE_LOG 2>/dev/null; then result="DEFEAT"
  else result="UNKNOWN"; fi
  case "$result" in
    VICTORY) WINS=$((WINS + 1)) ;;
    *) LOSSES=$((LOSSES + 1)) ;;
  esac
  local frame
  frame="$(grep -ao "Exiting after game end at frame [0-9]*" out/wine/WINE_LOG out/wine/WINE_DEBUG 2>/dev/null | grep -ao "[0-9]*$" | tail -1)"
  if [ -z "${frame:-}" ]; then
    # Same short-game gap as ums-smoke.sh: no exit line before the
    # 120f SessionExit gate, so report the last debug frame.
    frame="$(tr -d '\0' < out/wine/WINE_DEBUG 2>/dev/null | grep -aoE "^[0-9]+ \|" | grep -aoE "[0-9]+" | tail -1)"
  fi
  local high="?"
  if [ -f bwapi-data/write/errors.json ]; then
    high="$(python3 -c "import json;print(sum(1 for k in json.load(open('bwapi-data/write/errors.json')) if k.get('priority')=='high'))")"
  fi
  # Per-game artefacts for later reading: the run transcript always,
  # the debug trace and the error ledger only when this game wrote them.
  # after_trace/after_mtime come from the successful attempt's loop
  # iteration above (fresh guaranteed there) - no re-derivation.
  if [ -n "$after_trace" ]; then
    cp "$after_trace" "$LOGDIR/${slug}--${iter}.game.log"
  fi
  if [ -f bwapi-data/write/errors.json ]; then
    cp bwapi-data/write/errors.json "$LOGDIR/${slug}--${iter}.errors.json"
  fi
  # UMS focus-unit behavior log (owner order: analyze the order chains
  # after every batch): the oldest land dragoon (or warrior) writes its
  # decision chain on every change, so order flaps read as alternations.
  if [ -f bwapi-data/write/unit-focus.log ]; then
    cp bwapi-data/write/unit-focus.log "$LOGDIR/${slug}--${iter}.focus.log"
  fi
  # Dragoon shot measurement (ERIDANWAVE_SHOT_LOG=1): distance/frame/hp
  # per shot - read with scripts/shot-report.py.
  if [ -f bwapi-data/write/shot-log.csv ]; then
    cp bwapi-data/write/shot-log.csv "$LOGDIR/${slug}--${iter}.shots.csv"
  fi
  # Post-game behavior forensics (owner order): dead-hull cycles and
  # standing deaths read off the trace, printed like ### Hits taken.
  # The game log if this game wrote one, else the run transcript (it
  # carries the same PROBE rows). Diagnostic only, never fails a game.
  auditlog="$LOGDIR/${slug}--${iter}.game.log"
  [ -f "$auditlog" ] || auditlog="$runlog"
  if [ -f "$auditlog" ]; then
    audit="$(python3 scripts/behavior_audit.py "$auditlog" 2>/dev/null)"
    if [ -n "$audit" ]; then
      printf '%s\n' "$audit" | tee -a "$runlog"
    fi
  fi
  local parsed killed lost hits flap waste
  parsed="$(parse_game "$runlog")"
  killed="$(printf '%s' "$parsed" | cut -f2)"
  lost="$(printf '%s' "$parsed" | cut -f3)"
  hits="$(printf '%s' "$parsed" | cut -f4)"
  flap="$(printf '%s' "$parsed" | cut -f5)"
  waste="$(printf '%s' "$parsed" | cut -f6)"
  echo "fought to $result (frame ${frame:-?}, high-priority errors $high)"
  echo -e "$map\t$result\t${frame:-?}\t$high" >> "$RESULTS"
  record_history "$map" "$result" "${frame:-}" "$high" "$(( $(date +%s) - START ))"
  printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$map" "$iter" "$result" "$killed" "$lost" "$hits" "$flap" "$waste" "${frame:-?}" "$(( $(date +%s) - START ))" >> "$SUMMARY"
}

if [ -n "$MAPS_ARG" ]; then
  RUNLIST=()
  OLDIFS="$IFS"; IFS=','
  # shellcheck disable=SC2206
  WANT=($MAPS_ARG)
  IFS="$OLDIFS"
  for q in "${WANT[@]}"; do
    # Trim whitespace around the comma-separated item.
    q="$(printf '%s' "$q" | sed 's/^ *//;s/ *$//')"
    [ -z "$q" ] && continue
    RUNLIST+=("$(resolve_map "$q")") || exit 1
  done
  if [ "${#RUNLIST[@]}" -eq 0 ]; then echo "ums-batch: --maps is empty" >&2; exit 2; fi
elif [ -n "$FILTER" ]; then
  RUNLIST=()
  # Family sweeps stay on protoss micro maps (owner order): loose ums/
  # maps and other races' missions are not ours to win - --maps plays
  # those one by one when a game needs them.
  gamedir="${GAME_ROOT:-$HOME/.wine/drive_c/sc}/maps/ums/rav/protoss"
  while IFS= read -r hit; do
    [ -n "$hit" ] && RUNLIST+=("maps/ums/rav/protoss/$hit")
  done < <(find -L "$gamedir" -type f \( -iname "*.scx" -o -iname "*.scm" \) 2>/dev/null | sed "s|^$gamedir/||" | grep -i "$FILTER" | sort)
  if [ "${#RUNLIST[@]}" -eq 0 ]; then echo "ums-batch: --filter '$FILTER' matches no maps" >&2; exit 2; fi
  echo "ums-batch: --filter '$FILTER' matches ${#RUNLIST[@]} maps, $TIMES game(s) each"
else
  RUNLIST=()
  for entry in "${MAPS[@]}"; do
    map="${entry%%|*}"
    note="${entry#*|}"
    [ -n "$ONLY" ] && [[ "$map" != *"$ONLY"* ]] && continue
    case "$note" in BROKEN*) echo "=== ums-batch: $map (SKIP: $note) ==="; SKIPPED=$((SKIPPED + 1)); continue ;; esac
    RUNLIST+=("$map")
  done
fi

i=1
while [ "$i" -le "$TIMES" ]; do
  for map in "${RUNLIST[@]}"; do
    run_one "$map" "$i"
  done
  i=$((i + 1))
done

echo "=== ums-batch RESULT: $WINS W / $LOSSES L, $SKIPPED skipped, $INCONCLUSIVE inconclusive, $NOATTACH no-attach ==="
echo "(appended to out/ums-batch-results.tsv)"
echo "--- per-map rollup (from $SUMMARY):"
awk -F'\t' '
  NR > 1 {
    m=$1; r=$3; k=$4; l=$5; h=$6;
    games[m]++;
    if (r=="VICTORY") w[m]++;
    else if (r=="DEFEAT") t[m]++;
    else u[m]++;
    if (k ~ /^[0-9]+$/) kills[m]+=k;
    if (l ~ /^[0-9]+$/) lost[m]+=l;
    if (h ~ /^[0-9]+$/) hits[m]+=h;
  }
  END {
    printf "%-40s %3s %3s %3s %6s %6s %6s\n", "map", "W", "L", "T", "kills", "lost", "hits";
    for (m in games)
      printf "%-40s %3d %3d %3d %6d %6d %6d\n", m, w[m]+0, t[m]+0, u[m]+0, kills[m]+0, lost[m]+0, hits[m]+0;
  }' "$SUMMARY"
echo "(per-game rows in $SUMMARY; game logs next to it)"
# Shared snapshot writer (review fix): locked, atomic, tolerant of
# corrupt history lines (the inline copy crashed on either).
DASHBOARD_DATA_DIR="$REPO/dashboard/data" python3 "$REPO/scripts/dashboard_append.py" snapshot
echo "dashboard snapshot refreshed -> dashboard/data/history.js"
