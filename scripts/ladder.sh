#!/usr/bin/env bash
# ladder.sh — sequential matches vs random bots from the launcher directory.
#
# Usage: bash scripts/ladder.sh [--times N] [--rematch | --losing | --opponent NAME]
#   Plays N matches (default 1), each against a uniformly random opponent
#   drawn from the single-match launchers in PLAYAS_DIR (default
#   ~/.scbw/bots/__PlayAsEridan): *.sh files that do not start with "__"
#   (single-underscore _<Bot>.sh launchers ARE single matches) and do
#   not contain "+", and that exec the shared
#   __GENERIC-RUN-ERIDAN.sh runner (multi-launchers such as
#   RUN_MULTIPLE.sh are not single matches and stay out). Matches run
#   sequentially, one at a time.
#
# Every defeat is appended to the defeats file (default
# local-ladder-defeats.log in PLAYAS_DIR; LOCAL_LADDER_DEFEATS
# overrides), kept to the last 50 entries, display-name per line in
# match order (repeats kept). Every finished match also appends one
# kind=ladder row to dashboard/data/history.jsonl (DASHBOARD_DATA_DIR
# overrides) and refreshes the history.js snapshot, so the dashboard's
# ladder view tracks per-bot win rates; the game's trend.png is copied
# next to its paired replay/log as E_<time> <enemy>.png. Every run also
# records ITS OWN defeats to the session file (local-ladder-last-session.log;
# LOCAL_LADDER_SESSION overrides): --losing draws only from those names -
# the opponents who beat us in the most recent ladder run. --opponent NAME
# draws only from launchers whose display name equals NAME (e.g. repeated
# regression runs against one bot). With --rematch the opponent is drawn
# from that file instead of the full list - previously lost matchups
# only; an empty/absent defeats file is an error (exit 2).
#
# Stdout carries ONLY, per match:
#   Victory vs <name>, game: <game duration>, real: <wall duration>
#                                               (or Defeat vs ...)
#   WINS: <n>, LOSSES: <m>
#   Defeats: (<name>, ...)
#   Victories: (<name>, ...)
# i.e. after every match its result line plus the running tally, names
# in match order (repeats included). A crash or timeout counts as a
# defeat. Wall/game noise from the runners goes to the detail log
# (local-ladder-detail.log in PLAYAS_DIR; LOCAL_LADDER_DETAIL
# overrides the path). PLAYAS_DIR overrides the launcher directory.
set -u

PLAYAS_DIR="${PLAYAS_DIR:-$HOME/.scbw/bots/__PlayAsEridan}"
DETAIL_LOG="${LOCAL_LADDER_DETAIL:-$PLAYAS_DIR/local-ladder-detail.log}"
REPO="$(cd "$(dirname "$0")/.." && pwd)"
# Dashboard rows (kind=ladder) land here; DASHBOARD_DATA_DIR overrides
# (tests point it at a temp dir so acceptance runs never pollute data).
DASHBOARD_DATA_DIR="${DASHBOARD_DATA_DIR:-$REPO/dashboard/data}"
# scbw games archive (paired E_<time> <enemy>.rep/.log live here;
# /sc-ai/REPLAYS is a symlink to it). SCBW_GAMES_DIR overrides (tests).
SCBW_GAMES_DIR="${SCBW_GAMES_DIR:-$HOME/.scbw/games}"

# One finished ladder match -> one dashboard row (kind=ladder, map and
# enemy both the bot display name, so the per-map summary reads as the
# per-bot win rate). Never fatal: a dashboard IO failure warns on
# stderr and the tally contract on stdout is untouched.
record_dashboard_row() {
  local result="$1" killed="$2" lost="$3" frames_v="$4" duration_s="$5"
  DASH_ENEMY="$enemy" DASH_RESULT="$result" DASH_KILLED="$killed" DASH_LOST="$lost" \
  DASH_FRAMES="$frames_v" DASH_DURATION_S="$duration_s" DASHBOARD_DATA_DIR="$DASHBOARD_DATA_DIR" \
  python3 - <<'PY' || echo "ladder: dashboard row not recorded for $enemy" >&2
import datetime, json, os, sys
data_dir = os.environ["DASHBOARD_DATA_DIR"]
os.makedirs(data_dir, exist_ok=True)
def num(name):
    v = os.environ.get(name, "")
    return int(v) if v.isdigit() else None
row = {
    "date": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
    "kind": "ladder",
    "map": os.environ["DASH_ENEMY"],
    "enemy": os.environ["DASH_ENEMY"],
    "result": os.environ["DASH_RESULT"],
    "frames": num("DASH_FRAMES"),
    "killed": num("DASH_KILLED"),
    "lost": num("DASH_LOST"),
    "times_hit": None,
    "duration_s": num("DASH_DURATION_S"),
    "errors": "?",
}
history = os.path.join(data_dir, "history.jsonl")
rows = []
bad = 0
try:
    with open(history, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line:
                continue
            try:
                rows.append(json.loads(line))
            except json.JSONDecodeError:
                bad += 1
except FileNotFoundError:
    pass
if bad:
    print(f"ladder: skipped {bad} corrupt dashboard line(s)", file=sys.stderr)
rows.append(row)
with open(history, "a", encoding="utf-8") as f:
    f.write(json.dumps(row) + "\n")
# Atomic snapshot: temp file in the same dir + os.replace, so a crash
# mid-write can never leave a truncated history.js behind.
tmp_js = os.path.join(data_dir, ".history.js.tmp")
with open(tmp_js, "w", encoding="utf-8") as f:
    f.write("window.HISTORY_DATA = " + json.dumps(rows) + ";\n")
os.replace(tmp_js, os.path.join(data_dir, "history.js"))
PY
}

usage() {
  echo "Usage: bash scripts/ladder.sh [--times N] [--rematch | --losing | --opponent NAME]" >&2
}

TIMES=1
REMATCH=0
LOSING=0
OPPONENT=""
OPPONENT_SET=0
while [ $# -gt 0 ]; do
  case "$1" in
    --times)
      if [ $# -lt 2 ]; then echo "ladder: --times needs a value" >&2; usage; exit 2; fi
      TIMES="$2"; shift 2 ;;
    --times=*) TIMES="${1#--times=}"; shift ;;
    --rematch|--rematches) REMATCH=1; shift ;;
    --losing)   LOSING=1; shift ;;
    --opponent)
      if [ $# -lt 2 ]; then echo "ladder: --opponent needs a name" >&2; usage; exit 2; fi
      OPPONENT="$2"; OPPONENT_SET=1; shift 2 ;;
    --opponent=*) OPPONENT="${1#--opponent=}"; OPPONENT_SET=1; shift ;;
    -h|--help) usage; exit 0 ;;
    *) echo "ladder: unknown argument: $1" >&2; usage; exit 2 ;;
  esac
done
case "$TIMES" in
  ''|*[!0-9]*) echo "ladder: --times must be a positive integer" >&2; exit 2 ;;
esac
# 10# forces decimal: bare $((08)) is an octal error in the loop below.
TIMES=$((10#$TIMES))
if [ "$TIMES" -lt 1 ]; then
  echo "ladder: --times must be at least 1" >&2
  exit 2
fi
modes_selected=0
[ "$REMATCH" -eq 1 ] && modes_selected=$((modes_selected + 1))
[ "$LOSING" -eq 1 ] && modes_selected=$((modes_selected + 1))
[ "$OPPONENT_SET" -eq 1 ] && modes_selected=$((modes_selected + 1))
if [ "$modes_selected" -gt 1 ]; then
  echo "ladder: --rematch, --losing and --opponent are mutually exclusive" >&2
  usage
  exit 2
fi
if [ "$OPPONENT_SET" -eq 1 ] && [ -z "${OPPONENT//[[:space:]]/}" ]; then
  echo "ladder: --opponent needs a non-empty name" >&2
  exit 2
fi

# Opponent discovery: single-match launchers (see header), display name
# read from the runner exec line ("Hao Pan" from HaoPan.sh).
SCRIPTS=()
NAMES=()
for script in "$PLAYAS_DIR"/*.sh; do
  [ -f "$script" ] || continue
  base="$(basename "$script")"
  case "$base" in
    __*|*+*) continue ;;
  esac
  grep -q '__GENERIC-RUN-ERIDAN.sh"' "$script" || continue
  name="$(sed -n 's/.*__GENERIC-RUN-ERIDAN\.sh" "\([^"]*\)".*/\1/p' "$script" | head -n 1)"
  [ -n "$name" ] || continue
  SCRIPTS+=("$script")
  NAMES+=("$name")
done

if [ "${#SCRIPTS[@]}" -eq 0 ]; then
  echo "ladder: no opponent launchers found in $PLAYAS_DIR" >&2
  exit 2
fi

DEFEATS_FILE="${LOCAL_LADDER_DEFEATS:-$PLAYAS_DIR/local-ladder-defeats.log}"
DEFEATS_KEEP=50
# Last run's own defeats (rewritten at the end of every completed
# run): the --losing pool. A run with no losses leaves it empty, and
# --losing then refuses like an empty defeats file does.
SESSION_FILE="${LOCAL_LADDER_SESSION:-$PLAYAS_DIR/local-ladder-last-session.log}"

# --rematch / --losing pool: indices into SCRIPTS/NAMES for bots named
# in the source file (unknown names - bot removed from the directory -
# are skipped with their entries; repeats keep their weight).
POOL=()
POOL_SOURCE=""
POOL_LABEL=""
if [ "$REMATCH" -eq 1 ]; then
  POOL_SOURCE="$DEFEATS_FILE"
  POOL_LABEL="--rematch"
elif [ "$LOSING" -eq 1 ]; then
  POOL_SOURCE="$SESSION_FILE"
  POOL_LABEL="--losing"
fi
if [ -n "$POOL_SOURCE" ]; then
  if [ -s "$POOL_SOURCE" ]; then
    while IFS= read -r lost_name || [ -n "$lost_name" ]; do
      [ -n "$lost_name" ] || continue
      for idx in "${!NAMES[@]}"; do
        if [ "${NAMES[$idx]}" = "$lost_name" ]; then
          POOL+=("$idx")
          break
        fi
      done
    done <"$POOL_SOURCE"
  fi
  if [ "${#POOL[@]}" -eq 0 ]; then
    echo "ladder: $POOL_LABEL but no usable recorded defeats in $POOL_SOURCE" >&2
    exit 2
  fi
fi

# --opponent pool: every launcher whose display name matches exactly.
if [ "$OPPONENT_SET" -eq 1 ]; then
  for idx in "${!NAMES[@]}"; do
    if [ "${NAMES[$idx]}" = "$OPPONENT" ]; then
      POOL+=("$idx")
    fi
  done
  if [ "${#POOL[@]}" -eq 0 ]; then
    echo "ladder: no launcher for opponent '$OPPONENT' in $PLAYAS_DIR" >&2
    exit 2
  fi
fi

join_names() {
  local out="" name
  for name in "$@"; do
    [ -n "$out" ] && out+=", "
    out+="$name"
  done
  printf '%s' "$out"
}

WINS=0
LOSSES=0
VICTORY_NAMES=()
DEFEAT_NAMES=()

# The per-match temp file must not leak on SIGINT mid-match.
out=""
cleanup_out() { [ -n "$out" ] && rm -f "$out"; }

# Session record: this run's defeats become the next run's --losing
# pool. Written on EXIT only once a match verdict was classified
# (SESSION_STARTED flips inside the loop after the first verdict):
# validation failures and interrupts during the first match keep
# the previous session intact. Via mktemp in the same dir + mv.
SESSION_STARTED=0
write_session_file() {
  [ "$SESSION_STARTED" -eq 1 ] || return 0
  local tmp
  tmp="$(mktemp "${SESSION_FILE}.tmp.XXXXXX" 2>/dev/null)" || {
    echo "ladder: cannot create session temp file for $SESSION_FILE" >&2
    return 0
  }
  if [ "${#DEFEAT_NAMES[@]}" -gt 0 ]; then
    if ! printf '%s\n' "${DEFEAT_NAMES[@]}" >"$tmp"; then
      echo "ladder: cannot write session file $SESSION_FILE" >&2
      rm -f "$tmp"
      return 0
    fi
  else
    if ! : >"$tmp"; then
      echo "ladder: cannot write session file $SESSION_FILE" >&2
      rm -f "$tmp"
      return 0
    fi
  fi
  if ! mv "$tmp" "$SESSION_FILE" 2>/dev/null; then
    echo "ladder: cannot install session file $SESSION_FILE" >&2
    rm -f "$tmp"
  fi
}
trap 'cleanup_out; write_session_file' EXIT

for ((i = 1; i <= TIMES; i++)); do
  if [ "$REMATCH" -eq 1 ] || [ "$LOSING" -eq 1 ] || [ "$OPPONENT_SET" -eq 1 ]; then
    idx="${POOL[$((RANDOM % ${#POOL[@]}))]}"
  else
    idx=$((RANDOM % ${#SCRIPTS[@]}))
  fi
  script="${SCRIPTS[$idx]}"
  enemy="${NAMES[$idx]}"

  out="$(mktemp)"
  real_start=$(date +%s)
  {
    echo "===== ladder match $i/$TIMES vs $enemy ($(date '+%Y-%m-%d %H:%M:%S')) ====="
    bash "$script"
    echo "----- exit: $? -----"
  } >"$out" 2>&1
  real_secs=$(( $(date +%s) - real_start ))
  cat "$out" >>"$DETAIL_LOG"

  if grep -aq 'Match over: VICTORY' "$out"; then
    verdict="Victory"
    WINS=$((WINS + 1))
    VICTORY_NAMES+=("$enemy")
  else
    verdict="Defeat"
    LOSSES=$((LOSSES + 1))
    DEFEAT_NAMES+=("$enemy")
    # Record for --rematch: append, then keep only the last DEFEATS_KEEP.
    # A failed append is loud on stderr (stdout stays the tally contract)
    # and must not trim an untouched history either.
    if echo "$enemy" >>"$DEFEATS_FILE"; then
      trim_tmp="$(mktemp "$DEFEATS_FILE.XXXXXX" 2>/dev/null)" || trim_tmp=""
      if [ -n "$trim_tmp" ]; then
        tail -n "$DEFEATS_KEEP" "$DEFEATS_FILE" >"$trim_tmp" && mv "$trim_tmp" "$DEFEATS_FILE"
        rm -f "$trim_tmp"
      fi
    else
      echo "ladder: cannot record defeat in $DEFEATS_FILE" >&2
    fi
  fi
  # First verdict classified: the session record may now overwrite
  # the previous run's pool (interrupts before this keep it intact).
  SESSION_STARTED=1

  frames="$(grep -aoE '\(frame [0-9]+\)' "$out" | tail -n 1 | grep -oE '[0-9]+')"
  if [ -n "$frames" ]; then
    secs=$((frames / 24))
    duration="$((secs / 60))m $((secs % 60))s"
    duration_s=$secs
  else
    duration="$(grep -aoE 'Game time: [0-9]+m [0-9]+s' "$out" | tail -n 1 | sed 's/Game time: //')"
    [ -n "$duration" ] || duration="0m 0s"
    # duration_s is GAME time (dashboard parity with backfill rows):
    # parse the Game time string, never fall back to wall-clock.
    duration_s="$(printf '%s' "$duration" | sed -nE 's/([0-9]+)m ([0-9]+)s/\1 \2/p' | awk '{print $1 * 60 + $2}')"
    case "$duration_s" in ''|*[!0-9]*) duration_s="" ;; esac
  fi

  killed="$(grep -aoE 'Killed: [0-9]+' "$out" | tail -n 1 | grep -oE '[0-9]+')"
  lost="$(grep -aoE 'Lost: [0-9]+' "$out" | tail -n 1 | grep -oE '[0-9]+')"
  if [ "$verdict" = "Victory" ]; then dash_result="VICTORY"; else dash_result="DEFEAT"; fi
  record_dashboard_row "$dash_result" "$killed" "$lost" "$frames" "$duration_s"

  # Trend PNG beside the paired replay/log (owner order 2026-12-26):
  # the runner copies E_<time> <enemy>.log into the games dir; put
  # trend.png next to it as E_<time> <enemy>.png. Best-effort only.
  game_id="$(grep -a '### Dir:' "$out" | tail -n 1 | grep -aoE 'GAME_[A-F0-9]+' | tail -n 1)"
  paired_log="$(grep -a "File copied to" "$out" | grep -a '\.log' | head -n 1 | sed -n "s/.*'\(.*\.log\)'.*/\1/p")"
  if [ -n "$game_id" ] && [ -n "$paired_log" ]; then
    png_src="$SCBW_GAMES_DIR/$game_id/write_0/trend.png"
    if [ -f "$png_src" ]; then
      cp "$png_src" "${paired_log%.log}.png" 2>/dev/null \
        || echo "ladder: trend.png copy failed for $enemy" >&2
    fi
  fi

  echo "$verdict vs $enemy, game: $duration, real: $((real_secs / 60))m $((real_secs % 60))s"
  echo "WINS: $WINS, LOSSES: $LOSSES"
  echo "Defeats: ($(join_names ${DEFEAT_NAMES[@]+"${DEFEAT_NAMES[@]}"}))"
  echo "Victories: ($(join_names ${VICTORY_NAMES[@]+"${VICTORY_NAMES[@]}"}))"

  rm -f "$out"
done
