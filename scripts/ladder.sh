#!/usr/bin/env bash
# ladder.sh — parallel matches vs random bots from the launcher directory.
#
# Usage: bash scripts/ladder.sh [--times N] [--parallel K] [--sequential] [--rematch | --losing | --opponent NAME]
#   Plays N matches (default 3), each against a uniformly random opponent
#   drawn from the single-match launchers in PLAYAS_DIR (default
#   ~/.scbw/bots/__PlayAsEridan): *.sh files that do not start with "__"
#   (single-underscore _<Bot>.sh launchers ARE single matches) and do
#   not contain "+", and that exec the shared
#   __GENERIC-RUN-ERIDAN.sh runner (multi-launchers such as
#   RUN_MULTIPLE.sh are not single matches and stay out). Matches
#   run in parallel waves of --parallel K (default 3;
#   LADDER_PARALLEL overrides; --sequential = 1): launches are
#   staggered by LADDER_STAGGER_SECS (default 5) - the last launch
#   timestamp is polled every 2s until the stagger window passes,
#   because back-to-back launches occasionally hit connection
#   setup races. Results still print per completed match with the
#   running tally (parent-serialized per poll batch; launch order
#   inside a batch).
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
  local result="$1" killed="$2" lost="$3" frames_v="$4" duration_s="$5" enemy_name="$6"
  DASH_ENEMY="$enemy_name" DASH_RESULT="$result" DASH_KILLED="$killed" DASH_LOST="$lost" \
  DASH_FRAMES="$frames_v" DASH_DURATION_S="$duration_s" DASHBOARD_DATA_DIR="$DASHBOARD_DATA_DIR" \
  python3 "$REPO/scripts/dashboard_append.py" append \
    || echo "ladder: dashboard row not recorded for $enemy_name" >&2
}

usage() {
  echo "Usage: bash scripts/ladder.sh [--times N] [--parallel K | --sequential] [--rematch | --losing | --opponent NAME]" >&2
}

TIMES=3
PARALLEL="${LADDER_PARALLEL:-3}"
STAGGER_SECS="${LADDER_STAGGER_SECS:-5}"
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
    --parallel)
      if [ $# -lt 2 ]; then echo "ladder: --parallel needs a value" >&2; usage; exit 2; fi
      PARALLEL="$2"; shift 2 ;;
    --parallel=*) PARALLEL="${1#--parallel=}"; shift ;;
    --sequential) PARALLEL=1; shift ;;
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
case "$PARALLEL" in
  ''|*[!0-9]*) echo "ladder: --parallel must be a positive integer" >&2; exit 2 ;;
esac
PARALLEL=$((10#$PARALLEL))
if [ "$PARALLEL" -lt 1 ]; then
  echo "ladder: --parallel must be at least 1" >&2
  exit 2
fi
case "$STAGGER_SECS" in
  ''|*[!0-9]*) STAGGER_SECS=5 ;;
esac
STAGGER_SECS=$((10#$STAGGER_SECS))
# Clamp (review fix): an unbounded stagger would stall the
# scheduler's timeout enforcement indefinitely.
if [ "$STAGGER_SECS" -gt 60 ]; then STAGGER_SECS=60; fi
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
      # Every launcher carrying the name pools (review fix): the old
      # break-after-first-match under-pooled duplicate display names
      # vs --opponent, which adds every match.
      for idx in "${!NAMES[@]}"; do
        if [ "${NAMES[$idx]}" = "$lost_name" ]; then
          POOL+=("$idx")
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

# Per-match temp files must not leak on SIGINT mid-match (parallel
# waves: one outfile per running match, tracked in RUN_OUTS below).
RUN_OUTS=()
cleanup_out() {
  local f
  for f in "${RUN_OUTS[@]+"${RUN_OUTS[@]}"}"; do rm -f "$f"; done
}

# Session record: this run's defeats become the next run's --losing
# pool. Written on EXIT only for a COMPLETED run (SESSION_COMPLETED
# flips after the loop): validation failures and interrupts keep
# the previous session intact - a partial run must not redefine
# "last run" with only its classified prefix. Via mktemp + mv.
SESSION_COMPLETED=0
write_session_file() {
  [ "$SESSION_COMPLETED" -eq 1 ] || return 0
  mkdir -p "$(dirname "$SESSION_FILE")" 2>/dev/null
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

# Per-match timeout + signal forwarding (review fix M28, ums-batch
# pattern): matches launch in their own session (setsid) so a
# timeout or INT/TERM to ladder.sh kills the whole group instead of
# orphaning the bot/game. LADDER_MATCH_TIMEOUT seconds per match
# (default 2700 = 45m: the runner's own 40m cap is the inner guard,
# this is the outer backstop against a hung runner).
MATCH_TIMEOUT="${LADDER_MATCH_TIMEOUT:-2700}"
case "$MATCH_TIMEOUT" in ''|*[!0-9]*) MATCH_TIMEOUT=2700 ;; esac
RUN_PIDS=()
RUN_ENEMIES=()
RUN_STARTS=()
kill_one_group() {
  local pid="$1"
  kill -TERM -- "-$pid" 2>/dev/null || kill "$pid" 2>/dev/null
  sleep 2
  kill -KILL -- "-$pid" 2>/dev/null || true
}
kill_match_group() {
  local pid
  [ "${#RUN_PIDS[@]}" -gt 0 ] || return 0
  for pid in "${RUN_PIDS[@]}"; do
    kill -TERM -- "-$pid" 2>/dev/null || kill "$pid" 2>/dev/null
  done
  sleep 2
  for pid in "${RUN_PIDS[@]}"; do
    kill -KILL -- "-$pid" 2>/dev/null || true
  done
  RUN_PIDS=()
}
trap 'kill_match_group; cleanup_out; write_session_file; exit 130' INT
trap 'kill_match_group; cleanup_out; write_session_file; exit 143' TERM

# Parallel waves (owner order 2026-12-28): up to PARALLEL matches
# in flight at once (default 3), launches staggered by
# STAGGER_SECS from the last launch timestamp (polled every 2s -
# back-to-back launches occasionally hit connection setup races).
# Results are processed parent-side in completion order, so the
# stdout contract (result + running tally per match) is unchanged.
LAST_LAUNCH_TS=0

launch_one() {
  local i="$1"
  local idx=""
  draw_enemy() {
    if [ "$REMATCH" -eq 1 ] || [ "$LOSING" -eq 1 ] || [ "$OPPONENT_SET" -eq 1 ]; then
      idx="${POOL[$((RANDOM % ${#POOL[@]}))]}"
    else
      idx=$((RANDOM % ${#SCRIPTS[@]}))
    fi
  }
  draw_enemy
  # Same-enemy redraw (review fix): the generic runner identifies
  # its game in the shared games dir by newest-mtime + enemy-name
  # grep, so two concurrent matches vs the same enemy can cross-
  # attribute results/trend pairing. Defer the duplicate draw
  # (redraw up to 10x); single-name pools (--opponent) cannot
  # redraw and accept the race (runner-side fix is upstream).
  local tries=0 enemy="${NAMES[$idx]}" already=""
  while [ "$tries" -lt 10 ]; do
    already=0
    local running
    for running in "${RUN_ENEMIES[@]+"${RUN_ENEMIES[@]}"}"; do
      [ "$running" = "$enemy" ] && already=1
    done
    [ "$already" -eq 0 ] && break
    draw_enemy
    enemy="${NAMES[$idx]}"
    tries=$((tries + 1))
  done
  local script="${SCRIPTS[$idx]}"
  local out_i
  out_i="$(mktemp)"
  local start_ts
  start_ts=$(date +%s)
  # ERIDAN_SKIP_DASHBOARD_RECORD=1 (review fix M25): wine-run would
  # otherwise add its own melee dashboard row on top of ladder's
  # kind=ladder row for the same match (ums-batch sets it likewise).
  LADDER_MATCH_SCRIPT="$script" LADDER_MATCH_ENEMY="$enemy" \
  LADDER_MATCH_I="$i" LADDER_MATCH_TIMES="$TIMES" setsid bash -c '
    echo "===== ladder match $LADDER_MATCH_I/$LADDER_MATCH_TIMES vs $LADDER_MATCH_ENEMY ($(date "+%Y-%m-%d %H:%M:%S")) ====="
    ERIDAN_SKIP_DASHBOARD_RECORD=1 bash "$LADDER_MATCH_SCRIPT"
    echo "----- exit: $? -----"
  ' >"$out_i" 2>&1 &
  RUN_PIDS+=("$!")
  RUN_ENEMIES+=("$enemy")
  RUN_OUTS+=("$out_i")
  RUN_STARTS+=("$start_ts")
  LAST_LAUNCH_TS="$start_ts"
}

wait_stagger() {
  local remaining
  while [ "$LAST_LAUNCH_TS" -gt 0 ]; do
    remaining=$(( STAGGER_SECS - ($(date +%s) - LAST_LAUNCH_TS) ))
    [ "$remaining" -le 0 ] && break
    if [ "$remaining" -lt 2 ]; then sleep "$remaining"; else sleep 2; fi
  done
}

process_one() {
  local idx="$1"
  local enemy="${RUN_ENEMIES[$idx]}"
  local out="${RUN_OUTS[$idx]}"
  local verdict="" frames="" secs="" duration="" duration_s="" killed="" lost="" dash_result="" dir_count="" game_id="" paired_log="" trim_tmp="" game_time="" mins_secs=""
  wait "${RUN_PIDS[$idx]}" 2>/dev/null
  local real_secs=$(( $(date +%s) - RUN_STARTS[$idx] ))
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
  frames="$(grep -aoE '\(frame [0-9]+\)' "$out" | tail -n 1 | grep -oE '[0-9]+')"
  if [ -n "$frames" ]; then
    secs=$((frames / 24))
    duration="$((secs / 60))m $((secs % 60))s"
    duration_s=$secs
  else
    # Real runner format is "18m58s" (no space) - the spaced form
    # never matched a completed run; parse either and normalize
    # the display back to "Nm Ss".
    game_time="$(grep -aoE 'Game time: [0-9]+m[[:space:]]*[0-9]+s' "$out" | tail -n 1)"
    mins_secs="$(printf '%s' "$game_time" | sed -nE 's/.*Game time: ([0-9]+)m[[:space:]]*([0-9]+)s.*/\1 \2/p')"
    if [ -n "$mins_secs" ]; then
      duration="$(printf '%s' "$mins_secs" | awk '{print $1 "m " $2 "s"}')"
      duration_s="$(printf '%s' "$mins_secs" | awk '{print $1 * 60 + $2}')"
    else
      duration="0m 0s"
      duration_s=""
    fi
    case "$duration_s" in ''|*[!0-9]*) duration_s="" ;; esac
  fi

  killed="$(grep -aoE 'Killed: [0-9]+' "$out" | tail -n 1 | grep -oE '[0-9]+')"
  lost="$(grep -aoE 'Lost: [0-9]+' "$out" | tail -n 1 | grep -oE '[0-9]+')"
  if [ "$verdict" = "Victory" ]; then dash_result="VICTORY"; else dash_result="DEFEAT"; fi
  record_dashboard_row "$dash_result" "$killed" "$lost" "$frames" "$duration_s" "$enemy"

  # Trend PNG beside the paired replay/log (owner order 2026-12-26):
  # the runner copies E_<time> <enemy>.log into the games dir; put
  # trend.png next to it as E_<time> <enemy>.png. Best-effort only.
  # Paired by OCCURRENCE INDEX (review fix M29): the n-th Dir pairs
  # with the n-th copied .log (last-dir/first-log mismatched pairs
  # silently overwrote the destination with the wrong game's PNG).
  dir_count="$(grep -ac '### Dir:' "$out")"
  game_id=""
  paired_log=""
  if [ "$dir_count" -gt 0 ]; then
    game_id="$(grep -a '### Dir:' "$out" | sed -n "${dir_count}p" | grep -aoE 'GAME_[A-F0-9]+' | tail -n 1)"
    paired_log="$(grep -a "File copied to" "$out" | grep -a '\.log' | sed -n "${dir_count}p" | sed -n "s/.*'\(.*\.log\)'.*/\1/p")"
    [ -n "$paired_log" ] || paired_log="$(grep -a "File copied to" "$out" | grep -a '\.log' | head -n 1 | sed -n "s/.*'\(.*\.log\)'.*/\1/p")"
  fi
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
}

launched=0
while [ "$launched" -lt "$TIMES" ] || [ "${#RUN_PIDS[@]}" -gt 0 ]; do
  while [ "$launched" -lt "$TIMES" ] && [ "${#RUN_PIDS[@]}" -lt "$PARALLEL" ]; do
    wait_stagger
    launched=$((launched + 1))
    launch_one "$launched"
  done
  done_idx=()
  for ((idx = 0; idx < ${#RUN_PIDS[@]}; idx++)); do
    if ! kill -0 "${RUN_PIDS[$idx]}" 2>/dev/null; then
      done_idx+=("$idx")
    elif [ $(( $(date +%s) - RUN_STARTS[$idx] )) -ge "$MATCH_TIMEOUT" ]; then
      echo "ladder: match vs ${RUN_ENEMIES[$idx]} timed out after ${MATCH_TIMEOUT}s, killing group" >>"${RUN_OUTS[$idx]}"
      kill_one_group "${RUN_PIDS[$idx]}"
      done_idx+=("$idx")
    fi
  done
  if [ "${#done_idx[@]}" -eq 0 ]; then
    sleep 1
    continue
  fi
  for idx in "${done_idx[@]}"; do
    process_one "$idx"
  done
  keep_pids=(); keep_enemies=(); keep_outs=(); keep_starts=()
  for ((idx = 0; idx < ${#RUN_PIDS[@]}; idx++)); do
    skip=0
    for d in "${done_idx[@]}"; do [ "$idx" -eq "$d" ] && skip=1; done
    [ "$skip" -eq 0 ] || continue
    keep_pids+=("${RUN_PIDS[$idx]}"); keep_enemies+=("${RUN_ENEMIES[$idx]}")
    keep_outs+=("${RUN_OUTS[$idx]}"); keep_starts+=("${RUN_STARTS[$idx]}")
  done
  RUN_PIDS=(${keep_pids[@]+"${keep_pids[@]}"})
  RUN_ENEMIES=(${keep_enemies[@]+"${keep_enemies[@]}"})
  RUN_OUTS=(${keep_outs[@]+"${keep_outs[@]}"})
  RUN_STARTS=(${keep_starts[@]+"${keep_starts[@]}"})
done

# Run completed: its defeats become the next run's --losing pool
# (the EXIT trap writes the session file only from here on).
SESSION_COMPLETED=1
