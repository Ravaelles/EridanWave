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
#  - real runner Game time format ("18m58s", no space) with and
#    without a (frame N) suffix; dashboard killed/lost/frames recorded
#  - backfill multiset dedupe: repeated identical sections import
#    per occurrence; bad-date sections skipped; no-summary = DEFEAT
set -u

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
PLAYAS="$TMP/bots"
mkdir -p "$PLAYAS"

make_launcher() { # file name display-name verdict [game-time-line]
  # Default game-time line uses the REAL runner format (no space:
  # "18m58s") with a frame suffix; a 4th arg overrides it (the
  # no-frame fallback case).
  local gt="${4:-### Game time: 18m58s (frame 27312)}"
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
echo "### Killed: 111 / Lost: 22"
echo "$gt"
EOF
  chmod +x "$PLAYAS/$1"
}
make_launcher _Alpha.sh "Alpha Bot" DEFEAT
make_launcher _Beta.sh "Beta Bot" VICTORY
# Double-underscore helper must stay excluded even though it execs the runner.
make_launcher __Helper.sh "Helper Bot" VICTORY

fail() { echo "test-ladder: FAIL: $1" >&2; exit 1; }

export PLAYAS_DIR="$PLAYAS"
# Stub launchers have no connection setup to stagger (parallel
# waves default on in ladder.sh since 2026-12-28): disable the
# 5s launch stagger so acceptance runs stay instant.
export LADDER_STAGGER_SECS=0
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
printf '%s\n' "$out" | grep -Eq '^(Victory|Defeat) vs (Alpha|Beta) Bot, game: 18m 58s, real: 0m [0-9]+s$' \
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
bash "$ROOT/scripts/ladder.sh" --rematch --opponent "Alpha Bot" >/dev/null 2>&1
[ $? -eq 2 ] || fail "--rematch --opponent together must exit 2"
bash "$ROOT/scripts/ladder.sh" --opponent " " >/dev/null 2>&1
[ $? -eq 2 ] || fail "whitespace-only --opponent must exit 2"

# No-frame fallback: a section whose Game time line carries no
# (frame N) suffix parses duration + duration_s from the real
# runner format "18m58s"; frames records null.
make_launcher Gamma.sh "Gamma Bot" DEFEAT "### Game time: 18m58s"
out="$(bash "$ROOT/scripts/ladder.sh" --opponent "Gamma Bot" --times=1 2>"$TMP/stderr6.log")" \
  || fail "no-frame fallback run failed: $(cat "$TMP/stderr6.log")"
printf '%s\n' "$out" | grep -q '^Defeat vs Gamma Bot, game: 18m 58s,' \
  || fail "no-frame Game time fallback did not normalize to 18m 58s: $out"
gamma_row="$(grep '"Gamma Bot"' "$TMP/dashboard-data/history.jsonl" | tail -n 1)"
printf '%s' "$gamma_row" | grep -q '"frames": null' \
  || fail "no-frame row must record frames null: $gamma_row"
printf '%s' "$gamma_row" | grep -q '"duration_s": 1138' \
  || fail "no-frame row must record duration_s 1138 (18m58s): $gamma_row"
printf '%s' "$gamma_row" | grep -q '"killed": 111' \
  || fail "no-frame row must record killed 111: $gamma_row"

# Backfill: fake detail log (incl. a CRASH section, two IDENTICAL
# crash-win sections, a bad-date header, and a section that ended
# without a Match over line), a pre-seeded LIVE row for the Alpha
# match (different date stamp), and one corrupt line.
# Dedupe is a date-free MULTISET: reruns must not duplicate the
# live-recorded match, but repeated identical matches each import
# once per occurrence; CRASH maps to DEFEAT like live recording,
# corrupt lines and bad-date sections are skipped without crashing,
# and a no-summary section (exit marker present) imports as DEFEAT.
BF_DIR="$TMP/backfill-data"
mkdir -p "$BF_DIR"
cat >"$BF_DIR/detail.log" <<'EOF'
===== ladder match 1/6 vs Alpha Bot (2026-01-01 10:00:00) =====
### Match over: DEFEAT vs Alpha Bot (10:05)
### Killed: 1 / Lost: 2
### Game time: 5m0s (frame 7200)
### Killed: 10 / Lost: 20
===== ladder match 2/6 vs Beta Bot (2026-01-01 10:10:00) =====
### Match over: CRASH vs Beta Bot (10:11)
### Killed: 0 / Lost: 0
### Game time: 1m0s (frame 1440)
===== ladder match 3/6 vs Crash Bot (2026-01-01 10:20:00) =====
### Match over: VICTORY vs Crash Bot (10:21)
### Killed: 0 / Lost: 0
### Game time: 1m0s (frame 1440)
===== ladder match 4/6 vs Crash Bot (2026-01-01 10:30:00) =====
### Match over: VICTORY vs Crash Bot (10:31)
### Killed: 0 / Lost: 0
### Game time: 1m0s (frame 1440)
===== ladder match 5/6 vs BadDate Bot (2026-99-01 10:40:00) =====
### Match over: VICTORY vs BadDate Bot (10:41)
### Killed: 5 / Lost: 5
### Game time: 2m0s (frame 2880)
===== ladder match 6/6 vs NoSummary Bot (2026-01-01 10:50:00) =====
runner died before its summary block
----- exit: 1 -----
### Game time: 3m0s (frame 4320)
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
# live Alpha + corrupt line + Beta + Crash x2 + NoSummary = 6;
# BadDate skipped, Alpha deduped against the live row.
[ "$bfrows" -eq 6 ] || fail "backfill dedupe broken: expected 6 lines (live + corrupt + Beta + Crash x2 + NoSummary), got $bfrows"
grep -q '"map": "Beta Bot", "enemy": "Beta Bot", "result": "DEFEAT"' "$BF_DIR/history.jsonl" \
  || fail "CRASH section was not mapped to a ladder DEFEAT row"
crashrows="$(grep -c '"map": "Crash Bot"' "$BF_DIR/history.jsonl")"
[ "$crashrows" -eq 2 ] || fail "repeated identical crash-wins must import twice (multiset), got $crashrows"
grep -q '"map": "NoSummary Bot", "enemy": "NoSummary Bot", "result": "DEFEAT"' "$BF_DIR/history.jsonl" \
  || fail "no-summary section (exit marker) was not mapped to a ladder DEFEAT row"
grep -q 'BadDate Bot' "$BF_DIR/history.jsonl" && fail "bad-date section must be skipped, not imported"
grep -q 'window.HISTORY_DATA' "$BF_DIR/history.js" || fail "backfill history.js snapshot missing"

# Dashboard rows: one kind=ladder row per finished match (8 + 1 rematch
# + 2 solo seeding + 2 losing + 2 opponent + 1 Gamma no-frame = 16),
# enemy named in both map and enemy, snapshot written for file:// use.
hist="$TMP/dashboard-data/history.jsonl"
[ -f "$hist" ] || fail "dashboard history.jsonl was not written"
rows="$(wc -l <"$hist")"
[ "$rows" -eq 16 ] || fail "expected 16 dashboard rows (8 + rematch + 2 solo + 2 losing + 2 opponent + Gamma), got $rows"
grep -q '"kind": "ladder"' "$hist" || fail "dashboard rows are not kind=ladder"
grep -q '"enemy": "Alpha Bot"' "$hist" || fail "dashboard row missing the matched enemy"
alpha_row="$(grep '"Alpha Bot"' "$hist" | tail -n 1)"
printf '%s' "$alpha_row" | grep -q '"frames": 27312' \
  || fail "dashboard row must record frames 27312: $alpha_row"
printf '%s' "$alpha_row" | grep -q '"killed": 111' \
  || fail "dashboard row must record killed 111: $alpha_row"
printf '%s' "$alpha_row" | grep -q '"lost": 22' \
  || fail "dashboard row must record lost 22: $alpha_row"
printf '%s' "$alpha_row" | grep -q '"duration_s": 1138' \
  || fail "dashboard row must record duration_s 1138 (27312/24): $alpha_row"
grep -q 'window.HISTORY_DATA' "$TMP/dashboard-data/history.js" || fail "history.js snapshot missing"

# Trend PNG copied beside the paired log (E_stub.png next to E_stub.log).
[ -f "$TMP/games/E_stub.png" ] || fail "trend.png was not copied beside the paired log"
[ "$(cat "$TMP/games/E_stub.png")" = "PNGSTUB" ] || fail "copied trend.png content mismatch"

# PNG pairing by occurrence index (review fix M29): a launcher that
# reports TWO games must pair the SECOND Dir with the SECOND copied
# log (last-dir/first-log mismatched the png silently).
cat >"$PLAYAS/_Delta.sh" <<'EOF'
#!/usr/bin/env bash
# __GENERIC-RUN-ERIDAN.sh" "Delta Bot"
mkdir -p "$SCBW_GAMES_DIR/GAME_AAAA01/write_0" "$SCBW_GAMES_DIR/GAME_BBBB02/write_0"
printf 'PNGONE' > "$SCBW_GAMES_DIR/GAME_AAAA01/write_0/trend.png"
printf 'PNGTWO' > "$SCBW_GAMES_DIR/GAME_BBBB02/write_0/trend.png"
echo "INFO File copied to '$SCBW_GAMES_DIR/E_first.log'"
echo "INFO File copied to '$SCBW_GAMES_DIR/E_second.log'"
echo "### Dir: $SCBW_GAMES_DIR/GAME_AAAA01"
echo "### Dir: $SCBW_GAMES_DIR/GAME_BBBB02"
echo "### Match over: VICTORY vs Delta Bot (1:00)"
echo "### Killed: 5 / Lost: 1"
echo "### Game time: 18m58s (frame 27312)"
EOF
chmod +x "$PLAYAS/_Delta.sh"
out="$(bash "$ROOT/scripts/ladder.sh" --opponent "Delta Bot" --times=1 2>"$TMP/stderr7.log")" \
  || fail "delta pairing run failed: $(cat "$TMP/stderr7.log")"
[ -f "$TMP/games/E_second.png" ] || fail "second log got no paired png"
[ "$(cat "$TMP/games/E_second.png")" = "PNGTWO" ] \
  || fail "second png must come from the SECOND game dir, got: $(cat "$TMP/games/E_second.png")"
[ ! -f "$TMP/games/E_first.png" ] || fail "first log must not receive the second game's png"

# Parallel flags + stagger (owner order 2026-12-28): invalid
# --parallel values exit 2; with a 3s stagger two instant stub
# matches take at least ~3s of wall time between launches (the
# scheduler polls the last-launch timestamp every 2s), while the
# stdout contract still holds under the parallel waves.
bash "$ROOT/scripts/ladder.sh" --parallel=0 >/dev/null 2>&1
[ $? -eq 2 ] || fail "--parallel=0 must exit 2"
bash "$ROOT/scripts/ladder.sh" --parallel=abc >/dev/null 2>&1
[ $? -eq 2 ] || fail "--parallel=abc must exit 2"
stagger_start=$(date +%s)
out="$(LADDER_STAGGER_SECS=3 bash "$ROOT/scripts/ladder.sh" --opponent "Alpha Bot" --times=2 --parallel=2 2>"$TMP/stderr8.log")" \
  || fail "stagger run failed: $(cat "$TMP/stderr8.log")"
stagger_wall=$(( $(date +%s) - stagger_start ))
[ "$stagger_wall" -ge 3 ] || fail "stagger 3s not honored: wall ${stagger_wall}s"
printf '%s\n' "$out" | grep -q '^WINS: [0-9]*, LOSSES: [0-9]*$' || fail "stagger run tally missing: $out"

# sbi.sh series hygiene (review fix 2026-12-29): stub ladder.sh
# in a temp repo layout - Iron leg completes (session+defeats),
# Steamhammer leg completes defeats-only, BetaStar leg dies
# mid-run writing NEITHER. A stale betastar leg file from a
# previous run (different pid tag) pre-seeds the playas dir.
# Asserts: stagger honored, merged session = completed legs
# only (no stale merge), merged defeats = this series only,
# exit code aggregates the failed leg.
SBI_REPO="$TMP/sbi-repo"
mkdir -p "$SBI_REPO/scripts" "$TMP/sbi-playas"
cp "$ROOT/scripts/sbi.sh" "$SBI_REPO/scripts/sbi.sh"
cat >"$SBI_REPO/scripts/ladder.sh" <<'STUB'
#!/usr/bin/env bash
opp="" prev=""
for a in "$@"; do [ "$prev" = "--opponent" ] && opp="$a"; prev="$a"; done
case "$opp" in
  "Iron bot") echo "Iron bot" >"$LOCAL_LADDER_SESSION"; echo "Iron bot" >"$LOCAL_LADDER_DEFEATS"; exit 0 ;;
  "Steamhammer") : >"$LOCAL_LADDER_SESSION"; echo "Steamhammer" >"$LOCAL_LADDER_DEFEATS"; exit 0 ;;
  "BetaStar") exit 1 ;;
esac
exit 0
STUB
chmod +x "$SBI_REPO/scripts/ladder.sh"
printf 'STALE\n' >"$TMP/sbi-playas/local-ladder-session-sbi-999999-betastar.log"
printf 'STALE\n' >"$TMP/sbi-playas/local-ladder-defeats-sbi-999999-betastar.log"
env -u LOCAL_LADDER_SESSION -u LOCAL_LADDER_DEFEATS PLAYAS_DIR="$TMP/sbi-playas" SBI_STAGGER_SECS=1 bash "$SBI_REPO/scripts/sbi.sh" >/dev/null 2>&1
[ $? -eq 1 ] || fail "sbi must aggregate the failed BetaStar leg as exit 1"
[ "$(cat "$TMP/sbi-playas/local-ladder-last-session.log")" = "Iron bot" ] \
  || fail "sbi merged session must hold completed legs only, got: $(cat "$TMP/sbi-playas/local-ladder-last-session.log")"
[ "$(cat "$TMP/sbi-playas/local-ladder-defeats.log")" = "Iron bot
Steamhammer" ] \
  || fail "sbi merged defeats must hold this series only, got: $(cat "$TMP/sbi-playas/local-ladder-defeats.log")"

echo "test-ladder: all assertions passed"
