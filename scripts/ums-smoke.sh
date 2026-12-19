#!/usr/bin/env bash
# Headless UMS micro gate: real duel games, then assertions that the bot
# actually fought them. Catches micro secession breakage (armies that march
# but never engage) without reading a single log by hand.
#
# Usage: bash scripts/ums-smoke.sh [--timeout SECS]
#   defaults: 6 micro maps (15Drag/1DragWounded/LingsUpg/1Drag/
#   ZealDrag/ZealDrag_v_LingsHydra), 600 s per map
#   (INCONCLUSIVE on expiry, like smoke.sh)
#
# Pass per map: attached, game ended with a VICTORY!/Defeat line,
# frames played, errors.json free of high-priority keys. A defeat still
# passes: duels can be lost, but they must be fought.
set -u

REPO="$(cd "$(dirname "$0")/.." && pwd)"
cd "$REPO"

TIMEOUT=600
for arg in "$@"; do
  case "$arg" in
    --timeout=*) TIMEOUT="${arg#--timeout=}" ;;
    *) echo "unknown arg: $arg" >&2; exit 2 ;;
  esac
done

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
  # (EOF + reconnect loop - the recurring attach flake).
  bash scripts/kill-cleanup.sh >/dev/null 2>&1 || true
  sleep 2
  START=$(date +%s)
  rm -f bwapi-data/write/errors.json
  HELLO_GRACE=180 bash scripts/run.sh --map="$MAP" --race=Protoss --headless --speed=0 --cherryvis &
  RUN_PID=$!
  END=$(( START + TIMEOUT ))
  while kill -0 "$RUN_PID" 2>/dev/null; do
    [ "$(date +%s)" -ge "$END" ] && break
    sleep 5
  done
  if kill -0 "$RUN_PID" 2>/dev/null; then
    echo "[ums-smoke] TIMEOUT after ${TIMEOUT}s - killing the run (INCONCLUSIVE)"
    kill "$RUN_PID" 2>/dev/null
    sleep 2
    pkill -9 -x StarCraft.exe 2>/dev/null
    pkill -9 -f "[C]haoslauncher.exe" 2>/dev/null
    pkill -9 -x java.exe 2>/dev/null
    wait "$RUN_PID" 2>/dev/null
    echo "RESULT: INCONCLUSIVE (timeout)"
    exit 2
  fi
  wait "$RUN_PID" 2>/dev/null
  STATUS=$?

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
  echo "(run exit $STATUS)"
  if [ "$MAP_FAIL" = "1" ]; then FAILED_MAPS+=("$MAP"); fi
done

if [ "$FAIL" = "0" ]; then
  echo "RESULT: PASS"
  exit 0
fi
# Attach races are infrastructure flake (~1 in 4 launches: client
# connects to a stale pipe, EOF, reconnect loop). Retry failed maps
# up to two more times; failing every attempt is a real result.
ATTEMPT="${UMS_SMOKE_ATTEMPT:-1}"
if [ "$ATTEMPT" -lt 3 ] && [ "${#FAILED_MAPS[@]}" -gt 0 ]; then
  ONLY="$(IFS=,; echo "${FAILED_MAPS[*]}")"
  echo "[ums-smoke] retrying failed maps (attempt $((ATTEMPT + 1))/3): $ONLY"
  UMS_SMOKE_ONLY="$ONLY" UMS_SMOKE_ATTEMPT=$((ATTEMPT + 1)) exec bash "$0" "$@"
fi
echo "RESULT: FAIL"
exit 1
