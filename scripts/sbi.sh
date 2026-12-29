#!/usr/bin/env bash
# S+B+I series: Iron bot + Steamhammer + BetaStar, one match
# each, launched CONCURRENTLY through scripts/ladder.sh - the
# recording path - with a minimum five-second gap between
# launches (owner order 2026-12-29: three matches in flight at
# once, staggered starts, exactly like the old RUN_MULTIPLE
# windows; ladder.sh's own parallel waves use the same numbers:
# --parallel 3 default, LADDER_STAGGER_SECS 5 default).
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
# Each leg runs as its own ladder.sh invocation timed against a
# single named opponent (--opponent is single-name by design),
# with a per-leg session file (LOCAL_LADDER_SESSION) so the
# three concurrent runs cannot clobber each other's --losing
# pool record; leg sessions merge into the shared session file
# after all legs finish. Dashboard appends are flock-serialized
# inside dashboard_append.py and need no coordination here.
#
# The launcher-dir wrapper S+B+I.sh execs this script, so the
# owner's one entry point and every other ladder run share the
# single recording launcher. Extra arguments are not forwarded
# (ladder.sh has no --sleep/--close equivalents; run ladder.sh
# directly for parallel waves or rematch pools).
set -u

REPO="$(cd "$(dirname "$0")/.." && pwd)"
PLAYAS_DIR="${PLAYAS_DIR:-$HOME/.scbw/bots/__PlayAsEridan}"
SESSION_FILE="${LOCAL_LADDER_SESSION:-$PLAYAS_DIR/local-ladder-last-session.log}"
STAGGER_SECS="${SBI_STAGGER_SECS:-5}"
case "$STAGGER_SECS" in
  ''|*[!0-9]*) STAGGER_SECS=5 ;;
esac

status=0
pids=()
leg_sessions=()
launch_leg() {
  local display="$1" slug="$2"
  local session_file="$PLAYAS_DIR/local-ladder-session-sbi-$slug.log"
  leg_sessions+=("$session_file")
  LOCAL_LADDER_SESSION="$session_file" \
    bash "$REPO/scripts/ladder.sh" --times 1 --parallel 1 --opponent "$display" &
  pids+=("$!")
}

# Forward INT/TERM to the three ladder legs (each kills its own
# match session group from its traps) instead of orphaning games.
# Installed before the first launch so a signal during the
# stagger sleeps still reaches every leg started so far.
trap 'kill "${pids[@]}" 2>/dev/null; wait; exit 130' INT
trap 'kill "${pids[@]}" 2>/dev/null; wait; exit 143' TERM

launch_leg "Iron bot" iron
sleep "$STAGGER_SECS"
launch_leg "Steamhammer" steamhammer
sleep "$STAGGER_SECS"
launch_leg "BetaStar" betastar

for pid in "${pids[@]}"; do
  wait "$pid" || status=1
done
trap - INT TERM

# Merge per-leg session records (this series' defeats become the
# next ladder run's --losing pool) when at least one leg wrote
# one; a leg killed mid-run writes nothing and contributes
# nothing, and a series where no leg completed leaves the
# previous session file untouched (ladder.sh's own contract).
merged=""
for f in "${leg_sessions[@]}"; do
  [ -f "$f" ] && merged="$merged $f"
done
if [ -n "$merged" ]; then
  tmp="$(mktemp "${SESSION_FILE}.tmp.XXXXXX" 2>/dev/null)" && {
    : >"$tmp"
    for f in $merged; do cat "$f" >>"$tmp"; done
    mv "$tmp" "$SESSION_FILE" 2>/dev/null || rm -f "$tmp"
  }
fi
exit "$status"
