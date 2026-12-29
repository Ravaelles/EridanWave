#!/usr/bin/env bash
# S+B+I series: Iron bot + Steamhammer + BetaStar, one match each,
# sequentially through scripts/ladder.sh - the recording path.
#
# Replaces the old RUN_MULTIPLE.sh launch (S+B+I.sh in the scbw
# launcher dir, which bypassed every dashboard writer and left
# the three matches invisible in dashboard/index.html). ladder.sh
# launches the same single-match launchers (__GENERIC-RUN-
# ERIDAN.sh backend) and additionally records: one kind=ladder
# dashboard row per match (crash/timeout counts as a defeat row),
# the defeats/session ledgers and the trend PNG. Order mirrors
# the old series: Iron bot first, BetaStar last.
#
# The launcher-dir wrapper S+B+I.sh execs this script, so the
# owner's one entry point and every other ladder run share the
# single recording launcher. Extra arguments are not forwarded
# (ladder.sh has no --sleep/--close equivalents; run ladder.sh
# directly for parallel waves or rematch pools).
set -u

REPO="$(cd "$(dirname "$0")/.." && pwd)"

status=0
for enemy in "Iron bot" "Steamhammer" "BetaStar"; do
  bash "$REPO/scripts/ladder.sh" --sequential --times 1 --opponent "$enemy" || status=1
done
exit "$status"
