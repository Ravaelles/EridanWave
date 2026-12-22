#!/usr/bin/env bash
# Headless UMS micro gate: real duel games, then assertions that the bot
# actually fought them. Catches micro secession breakage (armies that march
# but never engage) without reading a single log by hand.
#
# Usage: bash scripts/ums-smoke.sh [--timeout SECS] [--verbose]
#   defaults: 6 micro maps (15Drag/1DragWounded/LingsUpg/1Drag/
#   ZealDrag/ZealDrag_v_LingsHydra), 600 s per map
#   (a timed-out map fails and retries like any other failure -
#   it no longer aborts the whole gate)
# Output: quiet by default - stdout carries only per-map verdicts
# and the GameSummary block; the full run output per map lands in
# out/ums-smoke-<timestamp>/<slug>--a<attempt>.full.log (plus
# .wine.log/.bot.log snapshots in the same folder). --verbose
# streams the raw game output to stdout as before.
# At a real interactive terminal the script waits for any keypress
# before exiting, so the console window stays open to read the
# result. Non-interactive runs (pipes, redirects, agent/tool
# execution - no tty on stdin/stdout) NEVER pause; set
# UMS_SMOKE_NO_PAUSE=1 to disable the pause even on a tty.
#
# Pass per map: attached, game ended with a VICTORY!/Defeat line,
# frames played, errors.json free of high-priority keys. A defeat still
# passes: duels can be lost, but they must be fought.
set -u

REPO="$(cd "$(dirname "$0")/.." && pwd)"
cd "$REPO"

# End pause for a human at a real terminal (owner order 2026-12-22):
# keeps the console window open after RESULT so the summary can be
# read. Never pauses non-interactive runs - stdin/stdout ttys are
# required, and UMS_SMOKE_NO_PAUSE=1 opts out even then. Agent/tool
# execution (pipes, /dev/null, capture) therefore never waits for a
# keypress that cannot come.
pause_at_end() {
  [ -z "${UMS_SMOKE_NO_PAUSE:-}" ] || return 0
  [ -t 0 ] && [ -t 1 ] || return 0
  printf '\n[ums-smoke] Press any key to close...'
  IFS= read -r -n 1 -s _pause_key || true
  printf '\n'
}

TIMEOUT=600
VERBOSE=0
for arg in "$@"; do
  case "$arg" in
    --timeout=*) TIMEOUT="${arg#--timeout=}" ;;
    --verbose) VERBOSE=1 ;;
    *) echo "unknown arg: $arg" >&2; pause_at_end; exit 2 ;;
  esac
done

# Full-output home (owner order 2026-12-22): one folder per smoke
# invocation; retries reuse it via UMS_SMOKE_OUTDIR so every attempt
# of a map is preserved side by side instead of overwritten.
OUTDIR="${UMS_SMOKE_OUTDIR:-$REPO/out/ums-smoke-$(date +%Y%m%d-%H%M%S)}"
mkdir -p "$OUTDIR"
# Compact end-of-run rollup (owner order 2026-12-22): one line per
# map appended as each attempt finishes; the final print keeps the
# LAST line per map slug (retry attempts overwrite earlier flakes).
RESULTS_FILE="$OUTDIR/results.txt"
print_summary() {
  [ -s "$RESULTS_FILE" ] || return 0
  echo "[ums-smoke] summary:"
  awk '{slug=$2; if (!(slug in seen)) { seen[slug]=1; order[++n]=slug } val[slug]=$0 } END { for (i=1; i<=n; i++) print val[order[i]] }' "$RESULTS_FILE"
}
ATTEMPT="${UMS_SMOKE_ATTEMPT:-1}"
echo "[ums-smoke] full logs: $OUTDIR$([ "$VERBOSE" = "1" ] && echo ' (verbose: also streaming to stdout)')"

MAPS=(
  "15Drag_v_16Drag.scm"
  "1DragWounded_v_1Zeal.scm"
  "maps/ums/rav/protoss/Drag_v_LingsUpg.scm"
  "1Drag_v_1Drag.scm"
  "ZealDrag_v_ZealDrag.scm"
  "ZealDrag_v_LingsHydra.scm"
)

FAIL=0
FAILED_MAPS=()
# Retry pass carries UMS_SMOKE_ONLY=<comma list> from the parent run.
if [ -n "${UMS_SMOKE_ONLY:-}" ]; then
  FILTERED=()
  for m in "${MAPS[@]}"; do
    case ",$UMS_SMOKE_ONLY," in *",$m,"*) FILTERED+=("$m");; esac
  done
  MAPS=("${FILTERED[@]}")
fi
for MAP in "${MAPS[@]}"; do
  MAP_FAIL=0
  echo "=== ums-smoke: $MAP ==="
  # Reap stale wineservers between games: a lingering table from the
  # previous run makes the next client attach to a corpse pipe
  # (EOF + reconnect loop - the recurring attach flake). The previous
  # run already finished (we waited for it), so --force is safe here;
  # then WAIT until the game processes are actually gone (max ~30s)
  # instead of racing a dying wineserver with a fixed sleep.
  bash scripts/kill-cleanup.sh --force >/dev/null 2>&1 || true
  for _ in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
    pgrep -x StarCraft.exe >/dev/null 2>&1 && { sleep 2; continue; }
    pgrep -f "[C]haoslauncher.exe" >/dev/null 2>&1 && { sleep 2; continue; }
    break
  done
  SLUG="$(basename "$MAP" .scm | tr -d '\n' | tr -c 'A-Za-z0-9_.-' '_')"
  FULL_LOG="$OUTDIR/$SLUG--a$ATTEMPT.full.log"
  START=$(date +%s)
  rm -f bwapi-data/write/errors.json
  if [ "$VERBOSE" = "1" ]; then
    HELLO_GRACE=180 bash scripts/run.sh --map="$MAP" --race=Protoss --headless --speed=0 --cherryvis &
  else
    HELLO_GRACE=180 bash scripts/run.sh --map="$MAP" --race=Protoss --headless --speed=0 --cherryvis >"$FULL_LOG" 2>&1 &
  fi
  RUN_PID=$!
  END=$(( START + TIMEOUT ))
  while kill -0 "$RUN_PID" 2>/dev/null; do
    [ "$(date +%s)" -ge "$END" ] && break
    sleep 5
  done
  if kill -0 "$RUN_PID" 2>/dev/null; then
    # A timeout fails THIS map only (retry pass reruns it like any
    # other failure); it must not abort the remaining maps.
    echo "[ums-smoke] TIMEOUT after ${TIMEOUT}s on $MAP - killing the run, continuing"
    kill "$RUN_PID" 2>/dev/null
    sleep 2
    pkill -9 -x StarCraft.exe 2>/dev/null
    pkill -9 -f "[C]haoslauncher.exe" 2>/dev/null
    pkill -9 -x java.exe 2>/dev/null
    wait "$RUN_PID" 2>/dev/null
    cp out/wine/WINE_LOG "$OUTDIR/$SLUG--a$ATTEMPT.wine.log" 2>/dev/null || true
    echo "FAIL timeout (see $FULL_LOG)"
    echo "- $SLUG - FAIL - K:? L:?" >> "$RESULTS_FILE"
    FAIL=1
    FAILED_MAPS+=("$MAP")
    continue
  fi
  wait "$RUN_PID" 2>/dev/null
  STATUS=$?
  # Snapshot this attempt's logs into the smoke folder before the
  # next game overwrites the shared homes.
  cp out/wine/WINE_LOG "$OUTDIR/$SLUG--a$ATTEMPT.wine.log" 2>/dev/null || true

  grep -aq "HELLO_ERIDANWAVE" out/wine/WINE_LOG 2>/dev/null \
    && echo "PASS attach" || { echo "FAIL attach"; FAIL=1; MAP_FAIL=1; }
  if grep -aq "VICTORY!" out/wine/WINE_LOG 2>/dev/null; then
    echo "PASS fought to VICTORY"
  elif grep -aq "Defeat" out/wine/WINE_LOG 2>/dev/null; then
    echo "PASS fought to defeat (fought, not seceded)"
  else
    echo "FAIL no game result (never fought to a conclusion)"; FAIL=1; MAP_FAIL=1
  fi
  # Logger lines land in the bot log file on this tree (not WINE_DEBUG),
  # and the frame table rides WINE_LOG: search all three homes, but only
  # the NEWEST bot log (older ones are previous games - a stale exit
  # line would fake the frame count for a stillborn run).
  BOTLOG="$(ls -t bwapi-data/write/*.normal.log.txt 2>/dev/null | head -1)"
  [ -n "${BOTLOG:-}" ] && cp "$BOTLOG" "$OUTDIR/$SLUG--a$ATTEMPT.bot.log" 2>/dev/null || true
  FRAME="$(grep -hao "Exiting after game end at frame [0-9]*" out/wine/WINE_DEBUG out/wine/WINE_LOG ${BOTLOG:-/dev/null} 2>/dev/null | grep -ao "[0-9]*$" | tail -1)"
  FRAME_SRC="exit line"
  if [ -z "${FRAME:-}" ]; then
    # Short games never log the exit line: SessionExit.afterGame only
    # exits (and logs) past frame 120, so a fought duel ending earlier
    # (1DragWounded ends ~65f: attach + Defeat, three runs 2026-12-13)
    # falls back to the last debug frame.
    FRAME="$(tr -d '\0' < out/wine/WINE_LOG 2>/dev/null | grep -aoE "^[0-9]+ \|" | grep -aoE "[0-9]+" | tail -1)"
    FRAME_SRC="last debug frame (no exit line: game ended before the 120f SessionExit gate)"
  fi
  # Floor 30 is the stillborn net only: a stale-screen onEnd fires at
  # frame ~0 (the reason SessionExit guards at 120) while the shortest
  # fought duel runs ~65f. Attach + a fought result above already prove
  # the game went somewhere.
  [ -n "${FRAME:-}" ] && [ "$FRAME" -gt 30 ] \
    && echo "PASS frames played: $FRAME ($FRAME_SRC)" || { echo "FAIL game never got going (frame ${FRAME:-?})"; FAIL=1; MAP_FAIL=1; }
  if [ -f bwapi-data/write/errors.json ]; then
    python3 scripts/summarize-errors.py bwapi-data/write/errors.json --min-priority high --limit 10
    HIGH="$(python3 -c "import json;print(sum(1 for k in json.load(open('bwapi-data/write/errors.json')) if k.get('priority')=='high'))")"
    [ "$HIGH" = "0" ] && echo "PASS no high-priority errors" || { echo "FAIL $HIGH high-priority error keys"; FAIL=1; MAP_FAIL=1; }
  else
    echo "PASS no errors file (nothing failed)"
  fi
  # By default stdout carries ONLY this (per-map verdicts above plus
  # the GameSummary block); everything else is in $FULL_LOG.
  grep -aE "^#{3,}|^###" out/wine/WINE_LOG 2>/dev/null | head -25 || true
  echo "(run exit $STATUS)"
  # Rollup line for the end-of-run list (K/L from the box banners).
  if grep -aq "VICTORY!" out/wine/WINE_LOG 2>/dev/null; then WORD=WIN
  elif grep -aq "Defeat" out/wine/WINE_LOG 2>/dev/null; then WORD=LOSS
  else WORD=FAIL; fi
  K="$(grep -aoE "Killed: [0-9]+" out/wine/WINE_LOG 2>/dev/null | grep -aoE "[0-9]+" | tail -1)"
  L="$(grep -aoE "Lost: [0-9]+" out/wine/WINE_LOG 2>/dev/null | grep -aoE "[0-9]+" | tail -1)"
  echo "- $SLUG - $WORD - K:${K:-?} L:${L:-?}" >> "$RESULTS_FILE"
  if [ "$MAP_FAIL" = "1" ]; then FAILED_MAPS+=("$MAP"); fi
done

if [ "$FAIL" = "0" ]; then
  print_summary
  echo "RESULT: PASS"
  pause_at_end
  exit 0
fi
# Attach races are infrastructure flake (~1 in 4 launches: client
# connects to a stale pipe, EOF, reconnect loop). Retry failed maps
# up to two more times; failing every attempt is a real result.
if [ "$ATTEMPT" -lt 3 ] && [ "${#FAILED_MAPS[@]}" -gt 0 ]; then
  ONLY="$(IFS=,; echo "${FAILED_MAPS[*]}")"
  echo "[ums-smoke] retrying failed maps (attempt $((ATTEMPT + 1))/3): $ONLY"
  UMS_SMOKE_ONLY="$ONLY" UMS_SMOKE_ATTEMPT=$((ATTEMPT + 1)) UMS_SMOKE_OUTDIR="$OUTDIR" exec bash "$0" "$@"
fi
print_summary
echo "RESULT: FAIL"
pause_at_end
exit 1
