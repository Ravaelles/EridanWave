#!/usr/bin/env bash
# Bot series runner: one match per named opponent, launched
# CONCURRENTLY through scripts/ladder.sh - the recording path -
# with a minimum five-second gap between launches (owner order
# 2026-12-29: matches in flight at once, staggered starts,
# exactly like the old RUN_MULTIPLE windows; ladder.sh's own
# parallel waves use the same numbers: --parallel 3 default,
# LADDER_STAGGER_SECS 5 default).
#
# Usage: bash scripts/sbi.sh [BOT ...]
#   BOT = opponent display names exactly as ladder.sh
#   --opponent expects them (spaces quoted, e.g. "Iron bot").
#   No arguments: the S+B+I trio (Iron bot, Steamhammer,
#   BetaStar - launched in that order).
#
# Replaces the old RUN_MULTIPLE.sh launch (S+B+I.sh in the scbw
# launcher dir, which bypassed every dashboard writer and left
# the matches invisible in dashboard/index.html). ladder.sh
# launches the same single-match launchers (__GENERIC-RUN-
# ERIDAN.sh backend) and additionally records: one kind=ladder
# dashboard row per match (crash/timeout counts as a defeat
# row), the defeats/session ledgers and the trend PNG. Order
# mirrors the old series: Iron bot launched first, BetaStar last.
#
# Each leg runs as its own ladder.sh invocation against a
# single named opponent (--opponent is single-name by design),
# with PER-LEG session AND defeats files tagged with this
# run's pid (review fix 2026-12-29: fixed names collided across
# concurrent sbi runs, and a killed leg left last run's session
# file on disk to be merged as if fresh). Leg records merge
# into the shared ledgers single-threaded after the wait
# (including on INT/TERM, where completed legs still count);
# dashboard appends are flock-serialized inside
# dashboard_append.py and need no coordination here.
#
# The launcher-dir wrappers (S+B+I.sh, S+B+I+M.sh, ...) exec
# this script - with their preset bot lists when called bare,
# or the caller's own bot names when arguments are given - so
# every series shares the single recording launcher. (The old
# RUN_MULTIPLE.sh --sleep/--close equivalents are ladder.sh's
# own flags; run ladder.sh directly for parallel waves or
# rematch pools.)
set -u

REPO="$(cd "$(dirname "$0")/.." && pwd)"
PLAYAS_DIR="${PLAYAS_DIR:-$HOME/.scbw/bots/__PlayAsEridan}"
SESSION_FILE="${LOCAL_LADDER_SESSION:-$PLAYAS_DIR/local-ladder-last-session.log}"
DEFEATS_FILE="${LOCAL_LADDER_DEFEATS:-$PLAYAS_DIR/local-ladder-defeats.log}"
RUN_TAG="sbi-$$"
STAGGER_SECS="${SBI_STAGGER_SECS:-5}"
case "$STAGGER_SECS" in
  ''|*[!0-9]*) STAGGER_SECS=5 ;;
esac
STAGGER_SECS=$((10#$STAGGER_SECS))
# Clamp (ladder.sh's own discipline): an unbounded stagger would
# defer the signal traps behind sleep indefinitely.
if [ "$STAGGER_SECS" -gt 60 ]; then STAGGER_SECS=60; fi

status=0
pids=()
leg_sessions=()
leg_defeats=()
launch_leg() {
  local display="$1" slug="$2" idx="$3"
  local session_file="$PLAYAS_DIR/local-ladder-session-$RUN_TAG-$slug-$idx.log"
  local defeats_file="$PLAYAS_DIR/local-ladder-defeats-$RUN_TAG-$slug-$idx.log"
  # Fresh-leg guarantee: this run's files start absent even if
  # a same-pid name somehow survives from an aborted launch.
  rm -f "$session_file" "$defeats_file"
  leg_sessions+=("$session_file")
  leg_defeats+=("$defeats_file")
  LOCAL_LADDER_SESSION="$session_file" LOCAL_LADDER_DEFEATS="$defeats_file" \
    bash "$REPO/scripts/ladder.sh" --times 1 --parallel 1 --opponent "$display" &
  pids+=("$!")
}

merge_leg_records() {
  # Session pool: this series' defeats become the next ladder
  # run's --losing pool. Only COMPLETED legs wrote a session
  # file (ladder.sh writes on completion only); a series where
  # no leg completed leaves the previous session untouched.
  local present=()
  local f
  for f in "${leg_sessions[@]}"; do
    [ -f "$f" ] && present+=("$f")
  done
  if [ "${#present[@]}" -gt 0 ]; then
    local tmp
    tmp="$(mktemp "${SESSION_FILE}.tmp.XXXXXX" 2>/dev/null)" && {
      : >"$tmp"
      for f in "${present[@]}"; do cat "$f" >>"$tmp"; done
      mv "$tmp" "$SESSION_FILE" 2>/dev/null || rm -f "$tmp"
    }
  fi
  # Defeats ledger: append this series' leg defeats single-
  # threaded (no concurrent read-modify-write), then trim to
  # the same last-50 window ladder.sh keeps.
  local any_defeats=0
  for f in "${leg_defeats[@]}"; do
    [ -s "$f" ] && any_defeats=1
  done
  if [ "$any_defeats" -eq 1 ]; then
    for f in "${leg_defeats[@]}"; do
      [ -s "$f" ] && cat "$f" >>"$DEFEATS_FILE"
    done
    local size
    size="$(wc -l <"$DEFEATS_FILE" 2>/dev/null || echo 0)"
    if [ "$size" -gt 50 ]; then
      local dtmp
      dtmp="$(mktemp "${DEFEATS_FILE}.XXXXXX" 2>/dev/null)" && {
        tail -n 50 "$DEFEATS_FILE" >"$dtmp" && mv "$dtmp" "$DEFEATS_FILE"
      }
    fi
  fi
}

on_signal() {
  local code="$1"
  if [ "${#pids[@]}" -gt 0 ]; then
    kill "${pids[@]}" 2>/dev/null
    wait 2>/dev/null
  fi
  merge_leg_records
  exit "$code"
}

# Forward INT/TERM to the ladder legs (each kills its own
# match session group from its traps) instead of orphaning
# games; completed legs' records still merge. Installed before
# the first launch so a signal during the stagger sleeps still
# reaches every leg started so far.
trap 'on_signal 130' INT
trap 'on_signal 143' TERM

if [ $# -gt 0 ]; then
  bots=("$@")
else
  bots=("Iron bot" "Steamhammer" "BetaStar")
fi

first=1
leg_index=0
for display in "${bots[@]}"; do
  if [ "$first" -eq 0 ]; then sleep "$STAGGER_SECS"; fi
  first=0
  slug="$(printf '%s' "$display" | tr '[:upper:]' '[:lower:]' | tr -cd 'a-z0-9')"
  if [ -z "$slug" ]; then slug="bot"; fi
  leg_index=$(( leg_index + 1 ))
  launch_leg "$display" "$slug" "$leg_index"
done

for pid in "${pids[@]}"; do
  wait "$pid" || status=1
done
trap - INT TERM

merge_leg_records
exit "$status"
