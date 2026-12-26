#!/usr/bin/env bash
# Acceptance test for ladder.sh (review fix batch): fake single-match
# launchers in a temp PLAYAS_DIR, no real games. Asserts:
#  - single-underscore _<Bot>.sh launchers enter the pool (__ excluded)
#  - --times=08 parses as decimal eight, not an octal crash
#  - stdout is exactly the per-match result + tally lines
#  - --rematch reads a defeats file whose last line has no newline
#  - --rematch with an empty defeats file exits 2
#  - --losing draws only from the previous run's defeats (session file)
#  - --opponent NAME draws only from that one bot; unknown name exits 2
set -u

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
PLAYAS="$TMP/bots"
mkdir -p "$PLAYAS"

make_launcher() { # file name display-name verdict
  cat >"$PLAYAS/$1" <<EOF
#!/usr/bin/env bash
# __GENERIC-RUN-ERIDAN.sh" "$2"
echo "noise that must stay off stdout"
mkdir -p "\$SCBW_GAMES_DIR/GAME_ABC123/write_0"
printf 'PNGSTUB' > "\$SCBW_GAMES_DIR/GAME_ABC123/write_0/trend.png"
echo "INFO File copied to '\$SCBW_GAMES_DIR/E_stub.rep'"
echo "INFO File copied to '\$SCBW_GAMES_DIR/E_stub.log'"
echo "INFO game GAME_ABC123 recorded"
echo "### Dir: \$SCBW_GAMES_DIR/GAME_ABC123"
echo "### Match over: $3 vs $2 (1:00)"
echo "### Game time: 1m 0s (frame 1440)"
EOF
  chmod +x "$PLAYAS/$1"
}
make_launcher _Alpha.sh "Alpha Bot" DEFEAT
make_launcher _Beta.sh "Beta Bot" VICTORY
# Double-underscore helper must stay excluded even though it execs the runner.
make_launcher __Helper.sh "Helper Bot" VICTORY

fail() { echo "test-ladder: FAIL: $1" >&2; exit 1; }

export PLAYAS_DIR="$PLAYAS"
export LOCAL_LADDER_DETAIL="$TMP/detail.log"
export LOCAL_LADDER_DEFEATS="$TMP/defeats.log"
export LOCAL_LADDER_SESSION="$TMP/last-session.log"
export DASHBOARD_DATA_DIR="$TMP/dashboard-data"
export SCBW_GAMES_DIR="$TMP/games"
mkdir -p "$SCBW_GAMES_DIR"

# --times=08: eight instant stub matches, exact stdout contract.
out="$(bash "$ROOT/scripts/ladder.sh" --times=08 2>"$TMP/stderr.log")" \
  || fail "--times=08 run failed: $(cat "$TMP/stderr.log")"
lines="$(printf '%s\n' "$out" | wc -l)"
[ "$lines" -eq 32 ] || fail "expected 32 stdout lines for 8 matches, got $lines: $out"
printf '%s\n' "$out" | grep -q '^WINS: [0-9]*, LOSSES: [0-9]*$' || fail "tally line missing: $out"
last_tally="$(printf '%s\n' "$out" | grep '^WINS:' | tail -n 1)"
wins="${last_tally#WINS: }"; wins="${wins%%,*}"
losses="${last_tally##*LOSSES: }"
[ $((wins + losses)) -eq 8 ] || fail "tally does not sum to 8: $last_tally"
printf '%s\n' "$out" | grep -q 'Helper Bot' && fail "double-underscore helper entered the pool"
printf '%s\n' "$out" | grep -Eq '^(Victory|Defeat) vs (Alpha|Beta) Bot, game: 1m 0s, real: 0m [0-9]+s$' \
  || fail "result lines malformed: $out"

# --rematch: defeats file without trailing newline still pools Alpha.
printf 'Alpha Bot' >"$TMP/defeats.log"
out="$(bash "$ROOT/scripts/ladder.sh" --times=1 --rematch 2>"$TMP/stderr2.log")" \
  || fail "--rematch run failed: $(cat "$TMP/stderr2.log")"
printf '%s\n' "$out" | grep -q '^Defeat vs Alpha Bot,' \
  || fail "rematch did not draw the newline-less defeat: $out"

# --rematch with empty defeats file is an error (exit 2).
: >"$TMP/defeats.log"
bash "$ROOT/scripts/ladder.sh" --rematch >/dev/null 2>&1
[ $? -eq 2 ] || fail "empty-defeats --rematch must exit 2"

# --losing: a completed run records ITS defeats as the next run's pool.
# Solo-only directory first (two certain losses vs Solo Bot), then add
# a second bot: --losing must still draw only Solo Bot.
PLAYAS="$TMP/playas2"
mkdir -p "$PLAYAS"
make_launcher Solo.sh "Solo Bot" DEFEAT
PLAYAS_DIR="$PLAYAS" bash "$ROOT/scripts/ladder.sh" --times=2 >/dev/null 2>"$TMP/stderr3.log" \
  || fail "solo seeding run failed: $(cat "$TMP/stderr3.log")"
make_launcher Beta2.sh "Beta Two" VICTORY
out="$(PLAYAS_DIR="$PLAYAS" bash "$ROOT/scripts/ladder.sh" --losing --times=2 2>"$TMP/stderr4.log")" \
  || fail "--losing run failed: $(cat "$TMP/stderr4.log")"
printf '%s\n' "$out" | grep -q '^Defeat vs Solo Bot,' || fail "--losing did not draw the session loser: $out"
printf '%s\n' "$out" | grep -q 'Beta Two' && fail "--losing drew outside the last-session pool: $out"
: >"$TMP/last-session.log"
bash "$ROOT/scripts/ladder.sh" --losing >/dev/null 2>&1
[ $? -eq 2 ] || fail "empty-session --losing must exit 2"
PLAYAS="$TMP/bots"

# --opponent: every match against the named bot only.
out="$(bash "$ROOT/scripts/ladder.sh" --opponent "Alpha Bot" --times=2 2>"$TMP/stderr5.log")" \
  || fail "--opponent run failed: $(cat "$TMP/stderr5.log")"
printf '%s\n' "$out" | grep -q '^Defeat vs Alpha Bot,' || fail "--opponent did not draw Alpha Bot: $out"
printf '%s\n' "$out" | grep -q 'Beta Bot' && fail "--opponent drew outside the named bot: $out"
bash "$ROOT/scripts/ladder.sh" --opponent "Nope Bot" >/dev/null 2>&1
[ $? -eq 2 ] || fail "unknown --opponent must exit 2"
bash "$ROOT/scripts/ladder.sh" --opponent >/dev/null 2>&1
[ $? -eq 2 ] || fail "--opponent without a name must exit 2"
bash "$ROOT/scripts/ladder.sh" --opponent= >/dev/null 2>&1
[ $? -eq 2 ] || fail "empty --opponent= must exit 2"
bash "$ROOT/scripts/ladder.sh" --rematch --losing >/dev/null 2>&1
[ $? -eq 2 ] || fail "--rematch --losing together must exit 2"
bash "$ROOT/scripts/ladder.sh" --opponent "Alpha Bot" --losing >/dev/null 2>&1
[ $? -eq 2 ] || fail "--opponent with --losing must exit 2"

# Backfill: fake detail log (incl. a CRASH section), a pre-seeded LIVE
# row for the Alpha match (different date stamp), and one corrupt line.
# Dedupe is date-free: reruns must not duplicate the live-recorded match,
# CRASH maps to DEFEAT like live recording, corrupt lines are skipped.
BF_DIR="$TMP/backfill-data"
mkdir -p "$BF_DIR"
cat >"$BF_DIR/detail.log" <<'EOF'
===== ladder match 1/2 vs Alpha Bot (2026-01-01 10:00:00) =====
### Match over: DEFEAT vs Alpha Bot (10:05)
### Killed: 10 / Lost: 20
### Game time: 5m 0s (frame 7200)
===== ladder match 2/2 vs Beta Bot (2026-01-01 10:10:00) =====
### Match over: CRASH vs Beta Bot (10:11)
### Killed: 0 / Lost: 0
### Game time: 1m 0s (frame 1440)
EOF
cat >"$BF_DIR/history.jsonl" <<'EOF'
{"date": "2026-01-01T09:05:00Z", "kind": "ladder", "map": "Alpha Bot", "enemy": "Alpha Bot", "result": "DEFEAT", "frames": 7200, "killed": 10, "lost": 20, "times_hit": null, "duration_s": 300, "errors": "?"}
this line is corrupt json
EOF
DASHBOARD_DATA_DIR="$BF_DIR" python3 "$ROOT/scripts/backfill-ladder-dashboard.py" "$BF_DIR/detail.log" >/dev/null \
  || fail "backfill run 1 failed"
DASHBOARD_DATA_DIR="$BF_DIR" python3 "$ROOT/scripts/backfill-ladder-dashboard.py" "$BF_DIR/detail.log" >/dev/null \
  || fail "backfill run 2 failed"
bfrows="$(wc -l <"$BF_DIR/history.jsonl")"
[ "$bfrows" -eq 3 ] || fail "backfill dedupe broken: expected 3 lines (live + corrupt + Beta), got $bfrows"
grep -q '"map": "Beta Bot", "enemy": "Beta Bot", "result": "DEFEAT"' "$BF_DIR/history.jsonl" \
  || fail "CRASH section was not mapped to a ladder DEFEAT row"
grep -q 'window.HISTORY_DATA' "$BF_DIR/history.js" || fail "backfill history.js snapshot missing"

# Dashboard rows: one kind=ladder row per finished match (8 + 1 rematch
# + 2 solo seeding + 2 losing + 2 opponent = 15),
# enemy named in both map and enemy, snapshot written for file:// use.
hist="$TMP/dashboard-data/history.jsonl"
[ -f "$hist" ] || fail "dashboard history.jsonl was not written"
rows="$(wc -l <"$hist")"
[ "$rows" -eq 15 ] || fail "expected 15 dashboard rows (8 + rematch + 2 solo + 2 losing + 2 opponent), got $rows"
grep -q '"kind": "ladder"' "$hist" || fail "dashboard rows are not kind=ladder"
grep -q '"enemy": "Alpha Bot"' "$hist" || fail "dashboard row missing the matched enemy"
grep -q 'window.HISTORY_DATA' "$TMP/dashboard-data/history.js" || fail "history.js snapshot missing"

# Trend PNG copied beside the paired log (E_stub.png next to E_stub.log).
[ -f "$TMP/games/E_stub.png" ] || fail "trend.png was not copied beside the paired log"
[ "$(cat "$TMP/games/E_stub.png")" = "PNGSTUB" ] || fail "copied trend.png content mismatch"

echo "test-ladder: all assertions passed"
