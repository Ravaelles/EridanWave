#!/usr/bin/env bash
# One command: attach EridanWave to real StarCraft under Wine and play.
#
# Verified mechanics (ported from the Atlantis Wine backend):
#   1. The bot JVM must run UNDER WINE with a WINDOWS JRE and
#      -Dos.name="Windows 10", so JBWAPI picks its ClientConnectionW32 backend.
#      A Linux JVM picks the POSIX backend, searches /dev/shm - which the
#      Wine-side BWAPI server never populates - and loops on
#      "Game table mapping not found" forever.
#   2. The CLIENT starts BEFORE the game. The BWAPI server registers a client
#      slot while the game starts; a client started after the match is running
#      attaches to a match that is already over.
#
# Usage: bash scripts/wine-run.sh [options]
#   --map=<name>        map file, e.g. "(3)TauCross.scx" (resolved under maps/)
#   --race=<race>       Protoss|Terran|Zerg|Random (written to bwapi.ini)
#   --enemy-race=<race> written to bwapi.ini
#   --game-type=<type>  MELEE|USE_MAP_SETTINGS (default: scenario content maps
#                         get USE_MAP_SETTINGS, everything else MELEE)
#   --speed=<0-1000>    default game speed (20 if absent; keyboard presets still work)
#   --frameskip=<N>     initial frame skip (headless default 1000; --visible keeps 0 unless given)
#   --override-box-lock kill stale lock holders and take the box
#   --cherryvis[=bool] write the CherryVis viewer trace, 1/true/yes or
#                       0/false/no (default: enabled). --no-cherryvis disables.
#   --formation-audit[=bool] write the behavior tally and formation-break
#                       distances to bwapi-data/write/formation-audit.txt,
#                       1/true/yes or 0/false/no (default: disabled).
#   --tuning-strategy=<name> tuning strategy from Tuning.Strategies
#                       (absent = default play, no tuning)
#   --tune-param=NAME=VALUE (repeatable) per-game param override
#   --jar=<path>        bot jar (default: <repo>/target/EridanWave-1.0.jar)
#   --headless          Xvfb on :99, nothing ever maps on :0 (default)
#   --visible           run on the current X display instead of Xvfb
#   --no-build          play the jar already on disk instead of rebuilding it
#   -h|--help           this text
# Env overrides: WINEPREFIX (default ~/.wine), GAME_ROOT, JAVA_EXE, JAR,
# REPO (default: script dir/..), LOG_DIR (default: $REPO/out/wine).
#
# Exit code 0 = HELLO_ERIDANWAVE seen (bot attached and playing).
set -u

say() { echo "[wine-run] $*"; }

close_lock_fd() { eval "exec ${WINE_GAME_LOCK_FD:-9}>&-" 2>/dev/null || true; }
bgs() { ( close_lock_fd; exec setsid "$@" ) & disown; }

REPO="${REPO:-$(cd "$(dirname "$0")/.." && pwd)}"
WINE_ROOT="${WINEPREFIX:-$HOME/.wine}"
GAME_ROOT="${GAME_ROOT:-$WINE_ROOT/drive_c/sc}"
JAVA_EXE="${JAVA_EXE:-$WINE_ROOT/drive_c/Java/bin/java.exe}"
JAR="${JAR:-$REPO/target/EridanWave-1.0.jar}"
LOG_DIR="${LOG_DIR:-$REPO/out/wine}"
WINE_RUNS_DIR="$REPO/out/wine_runs"
REPLAYS_DIR="${REPLAYS_DIR:-/sc-ai/REPLAYS}"

MAP=""; RACE=""; ENEMY_RACE=""; GAME_TYPE=""; SPEED=""; FRAMESKIP=""; BUILD=1; CHERRYVIS="true"; FAUDIT="false"
TUNE_STRATEGY=""; TUNE_PARAMS=()
parse_bool() {
  case "$(echo "$1" | tr '[:upper:]' '[:lower:]')" in
    1|true|yes) echo true ;;
    0|false|no) echo false ;;
    *) echo "[wine-run] ignoring invalid boolean for $2: $1 (want 1/true/yes or 0/false/no)" >&2; echo "$3" ;;
  esac
}
for arg in "$@"; do
  case "$arg" in
    --map=*) MAP="${arg#--map=}" ;;
    --race=*) RACE="${arg#--race=}" ;;
    --enemy-race=*) ENEMY_RACE="${arg#--enemy-race=}" ;;
    --game-type=*) GAME_TYPE="${arg#--game-type=}" ;;
    --speed=*) SPEED="${arg#--speed=}" ;;
    --frameskip=*) FRAMESKIP="${arg#--frameskip=}" ;;
    --cherryvis) CHERRYVIS="true" ;;
    --no-cherryvis) CHERRYVIS="false" ;;
    --cherryvis=*) CHERRYVIS="$(parse_bool "${arg#--cherryvis=}" "--cherryvis" "$CHERRYVIS")" ;;
    --formation-audit) FAUDIT="true" ;;
    --no-formation-audit) FAUDIT="false" ;;
    --formation-audit=*) FAUDIT="$(parse_bool "${arg#--formation-audit=}" "--formation-audit" "$FAUDIT")" ;;
    --tuning-strategy=*) TUNE_STRATEGY="${arg#--tuning-strategy=}" ;;
    --tune-param=*) TUNE_PARAMS+=("${arg#--tune-param=}") ;;
    --jar=*) JAR="${arg#--jar=}" ;;
    --headless) HIDDEN=1 ;;
    --visible) HIDDEN=0 ;;
    --override-box-lock) OVERRIDE_BOX_LOCK=1 ;;
    --no-build) BUILD=0 ;;
    -h|--help) sed -n '2,38p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "[wine-run] ignoring extra arg: $arg" >&2 ;;
  esac
done

# The live bwapi.ini path (Unix side). Known before the client starts so the
# bot JVM gets it verbatim via -Deridanwave.bwapiIni (see client launch below)
# instead of guessing Wine home layouts at runtime.
INI="$GAME_ROOT/bwapi-data/bwapi.ini"
WIN_INI="$(winepath -w "$INI" 2>/dev/null || true)"
[ -n "$WIN_INI" ] || WIN_INI="Z:$(echo "$INI" | tr '/' '\\')"

# Headless by default: unattended runs never touch the desktop, and a visible
# StarCraft would steal focus and switch the resolution. Pass --visible to
# watch the game on the current X display instead, exactly like the Atlantis
# original (no extra checks there - a missing display fails loudly in Wine).
HIDDEN="${HIDDEN:-1}"

# Hidden session on a reused Xvfb (never killed at teardown).
if [ "$HIDDEN" = "1" ]; then
  export DISPLAY=":99"
  if [ -e /tmp/.X11-unix/X99 ] && ! pgrep -f "[X]vfb :99" >/dev/null; then
    rm -f /tmp/.X11-unix/X99 /tmp/.X99-lock
  fi
  if ! pgrep -f "[X]vfb :99" >/dev/null; then
    say "Hidden Wine desktop on :99 (Xvfb, invisible)"
    bgs Xvfb :99 -screen 0 1280x1024x24 >"$LOG_DIR/xvfb.log" 2>&1 < /dev/null
  fi
  for _ in $(seq 1 100); do [ -e /tmp/.X11-unix/X99 ] && break; sleep 0.1; done
  [ -e /tmp/.X11-unix/X99 ] || { echo "[wine-run] Xvfb :99 did not come up" >&2; exit 1; }
fi

# One Wine game per box: cleanup kills by process name, so a second game
# alongside a running one murders the first mid-play (and vice versa).
# WINE_BOX_SHARED=1 skips the lock for coexistence experiments (headless on
# :99 + visible on the real display): teardown still kills by process name,
# so whichever run ends first takes the other one down with it.
WINE_GAME_LOCK="/tmp/eridanwave-wine-game.lock"
OVERRIDE_BOX_LOCK="${OVERRIDE_BOX_LOCK:-${ERIDANWAVE_OVERRIDE_BOX_LOCK:-0}}"
if [ "${WINE_BOX_SHARED:-0}" != "1" ]; then
exec {WINE_GAME_LOCK_FD}>"$WINE_GAME_LOCK" || { echo "[wine-run] cannot open lock $WINE_GAME_LOCK" >&2; exit 2; }
# Lock holders other than this process (one scan home shared by the
# override-kill and wait-diagnosis branches).
lock_holders() {
  local fd p
  for fd in /proc/[0-9]*/fd/*; do
    [ "$(readlink "$fd" 2>/dev/null)" = "$WINE_GAME_LOCK" ] || continue
    p="$(echo "$fd" | cut -d/ -f3)"
    [ "$p" != "$$" ] && echo "$p"
  done
}
if ! flock -n "$WINE_GAME_LOCK_FD" 2>/dev/null; then
  if [ "$OVERRIDE_BOX_LOCK" = "1" ]; then
    say "  WARNING: --override-box-lock: killing stale lock holders and taking the box"
    for holder in $(lock_holders); do
      kill -9 "$holder" 2>/dev/null || true
    done
    sleep 1
    # Never unlink-and-proceed: a fresh inode would let a third
    # process "acquire" a different lock while we run unlocked.
    # Poll briefly for the killed holder's fd to release; still
    # held means refuse (the caller retries with a fresh launch).
    _tries=0
    while [ "$_tries" -lt 50 ]; do
      flock -n "$WINE_GAME_LOCK_FD" 2>/dev/null && break
      sleep 0.1; _tries=$((_tries + 1))
    done
    if ! flock -n "$WINE_GAME_LOCK_FD" 2>/dev/null; then
      echo "[wine-run] REFUSED: box lock still held after override kill; refusing to run unlocked" >&2
      exit 2
    fi
  else
    # Bounded lock wait (attach-flake fix 2026-12-27): the previous
    # session's SC/ChaosLauncher outlive its run.sh exit by seconds
    # (teardown race), and refusing here made batch launchers count
    # the refused launch as a stale transient game. Wait for the
    # holder to release (holder pid logged once for diagnosis);
    # only a holder that outlives the whole window is a refusal.
    LOCK_WAIT="${WINE_LOCK_WAIT:-30}"
    case "$LOCK_WAIT" in ''|*[!0-9]*) LOCK_WAIT=30 ;; esac
    # Length-clamp before arithmetic: huge digit strings overflow
    # bash integers instead of clamping cleanly above.
    [ "${#LOCK_WAIT}" -gt 3 ] && LOCK_WAIT=999
    LOCK_WAIT=$((10#$LOCK_WAIT))
    [ "$LOCK_WAIT" -gt 300 ] && LOCK_WAIT=300
    holder="$(lock_holders | head -n 1)"
    holder_cmd=""
    [ -n "$holder" ] && [ -r "/proc/$holder/cmdline" ] && holder_cmd="$(tr '\0' ' ' < "/proc/$holder/cmdline" 2>/dev/null | cut -c1-80)"
    say "  box lock held by pid ${holder:-?}${holder_cmd:+ ($holder_cmd)}; waiting up to ${LOCK_WAIT}s for release"
    acquired=0; waited=0
    while [ "$waited" -lt $((LOCK_WAIT * 10)) ]; do
      sleep 0.1; waited=$((waited + 1))
      if flock -n "$WINE_GAME_LOCK_FD" 2>/dev/null; then acquired=1; break; fi
    done
    if [ "$acquired" -ne 1 ]; then
      echo "[wine-run] REFUSED: another Wine game holds the box lock; one game at a time" >&2
      echo "[wine-run] (re-run with --override-box-lock if that game is gone)" >&2
      exit 2
    fi
    say "  box lock acquired after $((waited / 10)).$((waited % 10))s wait (previous session teardown)"
  fi
fi
else
  say "  WARNING: box lock skipped (WINE_BOX_SHARED=1); teardowns will cross-kill"
fi
# Persistent wineserver starts AFTER the leftover sweep below
# (review fix M27): starting it here let reap_leftovers() kill this
# run's own fresh server on every launch.

mkdir -p "$LOG_DIR" "$(dirname "$JAR")"
CLIENT_LOG="$LOG_DIR/WINE_LOG"

# Standard BWAPI data folders, relative to the repo root (the client's cwd).
# Without bwapi-data/AI the bot runs on defaults; without read/write the
# logger flush and write-files fail. Seed a dev config (local metal: debugging
# + logstd) when AI/ is empty, but never clobber the owner's files.
mkdir -p "$REPO/bwapi-data/AI" "$REPO/bwapi-data/read" "$REPO/bwapi-data/write"
if [ -z "$(ls -A "$REPO/bwapi-data/AI" 2>/dev/null)" ] && [ -f "$REPO/configs/EridanWaveLocalMetal.config.json" ]; then
  cp -f "$REPO/configs/EridanWaveLocalMetal.config.json" "$REPO/bwapi-data/AI/"
  say "  Seeded bwapi-data/AI with EridanWaveLocalMetal.config.json"
fi

T0=$(date +%s)
since() { echo "[wine-run]   +$(( $(date +%s) - T0 ))s  $1"; }

cleanup() {
  disown -a 2>/dev/null
  if [ -n "$SC_PID$CHAOS_PID$CLIENT_PID" ]; then
    kill_pid "$SC_PID"
    kill_pid "$CHAOS_PID"
    kill_pid "$CLIENT_PID"
    # Synchronous teardown (speed): wait (bounded, fine-grained)
    # until the killed pids are actually gone so the box lock
    # frees before this process exits - the next launch then
    # never waits on our corpse.
    for _ in $(seq 1 50); do
      alive=""
      for p in "$SC_PID" "$CHAOS_PID" "$CLIENT_PID"; do
        [ -n "$p" ] && kill -0 "$p" 2>/dev/null && alive=1
      done
      [ -z "$alive" ] && break
      sleep 0.1
    done
  else
    # Nothing of ours ever started (early exit): nothing to kill.
    # Name-based pkill lives only in reap_leftovers(), never here, so a
    # failing run can never murder a concurrent game on its way out.
    :
  fi
  rm -f "$RUN_PIDFILE"
}
trap cleanup EXIT

# PID-scoped teardown: every run records its own PIDs so concurrent runs
# never murder each other. Name-based killing lives only in
# reap_leftovers() below (crashed runs with no pidfile), never in cleanup().
RUN_PIDFILE="/tmp/eridanwave-wine-run.$$.pid"
SC_PID=""; CHAOS_PID=""; CLIENT_PID=""
record_pids() {
  { echo "SC=$SC_PID"; echo "CHAOS=$CHAOS_PID"; echo "CLIENT=$CLIENT_PID"; } > "$RUN_PIDFILE" 2>/dev/null
}
kill_pid() {
  [ -n "${1:-}" ] && kill -0 "$1" 2>/dev/null && kill -9 "$1" 2>/dev/null
  return 0
}
# Reap pidfiles of dead runs; adopt-and-kill live leftovers of crashed runs,
# but never when sharing the box (live PIDs then belong to a concurrent game).
reap_leftovers() {
  for other in /tmp/eridanwave-wine-run.*.pid; do
    [ -f "$other" ] || continue
    [ "$other" = "$RUN_PIDFILE" ] && continue
    # shellcheck disable=SC1090
    SC=""; CHAOS=""; CLIENT=""; . "$other"
    if kill -0 "${SC:-x}" 2>/dev/null || kill -0 "${CHAOS:-x}" 2>/dev/null || kill -0 "${CLIENT:-x}" 2>/dev/null; then
      if [ "${WINE_BOX_SHARED:-0}" = "1" ]; then
        say "  WARNING: $other holds live PIDs (concurrent game?) - leaving them alone"
      else
        say "  Killing leftovers from crashed run $other"
        kill_pid "$SC"; kill_pid "$CHAOS"; kill_pid "$CLIENT"
        rm -f "$other"
      fi
    else
      rm -f "$other"
    fi
  done
  if [ "${WINE_BOX_SHARED:-0}" != "1" ]; then
    pkill -9 -x StarCraft.exe 2>/dev/null
    pkill -9 -f "[C]haoslauncher.exe" 2>/dev/null
    pkill -9 -x java.exe 2>/dev/null
    # Session-state sweep (kill-cleanup parity): hard-killed sessions leak
    # server dirs/shm segments; later launches split across wineserver
    # instances and the client attaches to a corpse pipe (EOF loop,
    # measured 2026-12-20). Direct run.sh launches had no sweep at all.
    (WINEPREFIX="${WINEPREFIX:-$HOME/.wine}" wineserver -k 2>/dev/null) || true
    # Condition waits, not fixed sleeps (speed): poll until the
    # server is actually gone (usually well under a second).
    for _ in $(seq 1 30); do pgrep -f "[w]ineserver" >/dev/null 2>&1 || break; sleep 0.1; done
    if pgrep -f "[w]ineserver" >/dev/null 2>&1; then
      pkill -9 -f "[w]ineserver" 2>/dev/null || true
      for _ in $(seq 1 20); do pgrep -f "[w]ineserver" >/dev/null 2>&1 || break; sleep 0.1; done
    fi
    if ! pgrep -f "[w]ineserver" >/dev/null 2>&1; then
      # Scoped to THIS user (review fix M27): the old glob removed
      # every user's stale server dirs.
      rm -rf "/tmp/.wine-$(id -un)/server-"* "/dev/shm/u$(id -u)-Shm_"* 2>/dev/null || true
    fi
  fi
}

# Rebuild the jar from source in the background: StarCraft takes seconds to
# come up anyway, so the compile hides inside that instead of adding to it.
if [ "$BUILD" = "1" ]; then
  say "Building the bot jar from source in the background (BUILD=0 to skip)"
  rm -f /tmp/eridanwave-build-jar.done /tmp/eridanwave-build-jar.failed
  # Close the lock fd in the build child (review fix): bash {fd}
  # descriptors are not close-on-exec, so the build tree would keep
  # the flock alive past this process's exit on early-exit paths.
  ( close_lock_fd
    if timeout 600 bash "$REPO/build-jar.sh" >/tmp/eridanwave-build-jar.log 2>&1; then
      : > /tmp/eridanwave-build-jar.done
    else
      echo "failed" > /tmp/eridanwave-build-jar.failed
    fi
  ) &
fi

say "Killing leftovers"
reap_leftovers
# Stale relay keys from a killed session would all fire at game start
# (e.g. a Pause or an Escape) - the client drains the file blindly.
# Drop them; fresh keys arrive live. Both the current rendezvous and the
# legacy repo-local path (pre-rendezvous builds may have left one behind).
rm -f "$GAME_ROOT/bwapi-data/write/keys.txt" "$REPO/out/wine/keys.txt"
# Stale error ledgers mislead post-game reads (frames from the last game).
rm -f "$GAME_ROOT/bwapi-data/write/errors.json" "$REPO/bwapi-data/write/errors.json"
for _ in $(seq 1 30); do
  if ! pgrep -x StarCraft.exe >/dev/null 2>&1 \
      && ! pgrep -f "[C]haoslauncher.exe" >/dev/null 2>&1; then break; fi
  sleep 0.1
done
if pgrep -x StarCraft.exe >/dev/null 2>&1 || pgrep -f "[C]haoslauncher.exe" >/dev/null 2>&1; then
  if [ "${WINE_BOX_SHARED:-0}" = "1" ]; then
    say "  WARNING: another game is up - assuming concurrent run, attaching anyway"
  else
    say "FATAL: a leftover game survived the kill - refusing to attach to a stale map."
    exit 1
  fi
fi

[ -f "$JAVA_EXE" ] || { say "Windows Java not found at $JAVA_EXE"; exit 1; }
[ -f "$JAR" ] || { say "Bot jar not found at $JAR (BUILD=0 with no jar on disk?)"; exit 1; }

if [ "$BUILD" = "1" ]; then
  waited=0
  while [ ! -f /tmp/eridanwave-build-jar.done ] && [ ! -f /tmp/eridanwave-build-jar.failed ]; do
    sleep 0.2; waited=$((waited + 1)); [ "$waited" -gt 1500 ] && break
  done
  if [ -f /tmp/eridanwave-build-jar.failed ]; then
    say "  FAILED to build the jar - see /tmp/eridanwave-build-jar.log"
    tail -20 /tmp/eridanwave-build-jar.log | sed 's/^/    /'
    exit 1
  fi
  since "jar rebuilt (parallel with game start)"
fi
[ -f "$JAR" ] || { say "Bot jar missing at $JAR"; exit 1; }
say "Step 1/3: jar: $JAR"

# The unix->windows jar translation is cached: winepath spawns a whole Wine
# process to print it (~0.4 s each run).
WINEPATH_CACHE="/tmp/eridanwave-winepath-cache"
WIN_JAR=""
if [ -f "$WINEPATH_CACHE" ] && [ "$(head -1 "$WINEPATH_CACHE" 2>/dev/null)" = "$JAR" ]; then
  WIN_JAR="$(tail -1 "$WINEPATH_CACHE" 2>/dev/null)"
fi
if [ -z "$WIN_JAR" ]; then
  WIN_JAR="$(winepath -w "$JAR" 2>/dev/null || true)"
  if [ -n "$WIN_JAR" ]; then { echo "$JAR"; echo "$WIN_JAR"; } > "$WINEPATH_CACHE" 2>/dev/null || true; fi
fi
[ -n "$WIN_JAR" ] || WIN_JAR="Z:$(echo "$JAR" | tr '/' '\\')"
say "  Windows path: $WIN_JAR"

# Key relay file shared by the supervisor (repo CWD) and the client
# (game-root CWD): the rendezvous is the live game root, valid in both
# filename namespaces without drive-mapping assumptions (no Z: needed).
# The client gets the absolute Windows path via -D (mirrors bwapiIni above).
mkdir -p "$GAME_ROOT/bwapi-data/write"
KEYS_WIN="$(winepath -w "$GAME_ROOT/bwapi-data/write/keys.txt" 2>/dev/null || true)"
[ -n "$KEYS_WIN" ] || KEYS_WIN="C:\\sc\\bwapi-data\\write\\keys.txt"
say "  Key relay: $GAME_ROOT/bwapi-data/write/keys.txt"

CLIENT_CWD="$(pwd)"
rm -f "$LOG_DIR/WINE_LOG" "$LOG_DIR/WINE_DEBUG" "$LOG_DIR/chaoslauncher.log"
LIVE_OUTPUT="${LIVE_OUTPUT:-1}"

# Client first: it loops on "Game table mapping not found" until the game is
# up, which is its normal idle state. -Dos.name="Windows 10" is what makes
# JBWAPI pick the W32 shared-memory backend under Wine.
# An explicit --speed= travels as ERIDANWAVE_SPEED (see GameCommands.initialSpeed).
# --cherryvis= travels as ERIDANWAVE_CHERRYVIS=1/0 (see ConfigurationLoader).
# Property/env names are the bot's canonical eridanwave.* (legacy
# purplewave.* still accepted as fallback by the readers): the -D flags
# below must match GameLauncherFactory/KeyRelay exactly, or the
# wine-client gate (exit on game end) silently stays off. bwapiIni
# IS passed ($WIN_INI above) but only as path resolution for
# post-launch readers (UmsMode's next-game patch): the supervisor
# owns the live ini and patches it after the client starts but
# before StarCraft launches - a
# client-side launch patch from its empty config would clobber the
# supervisor's map/race mid-launch (measured), so the client never
# patches (WineClientGameLauncher).
# --formation-audit= travels as ERIDANWAVE_FORMATION_AUDIT=1/0 (same channel).
# Explicit tuning travels as -D flags on the client JVM (same channel as
# --speed/--cherryvis; no scattered env files - one flag per override).
TUNE_DEFS=()
[ -n "${TUNE_STRATEGY:-}" ] && TUNE_DEFS+=("-Deridanwave.tuningStrategy=$TUNE_STRATEGY")
for kv in ${TUNE_PARAMS[@]+"${TUNE_PARAMS[@]}"}; do TUNE_DEFS+=("-Deridanwave.tune.$kv"); done
SPEED_ENV=()
[ -n "${SPEED:-}" ] && SPEED_ENV=(ERIDANWAVE_SPEED="$SPEED")
# Headless default frameskip 1000 (owner order): logic rate unchanged,
# rendering skipped. --visible runs keep skip 0 unless --frameskip= given.
FRAMESKIP_ENV=()
if [ -n "${FRAMESKIP:-}" ]; then FRAMESKIP_ENV=(ERIDANWAVE_FRAMESKIP="$FRAMESKIP")
elif [ "$HIDDEN" = "1" ] && [ -z "${ERIDANWAVE_FRAMESKIP:-}" ]; then FRAMESKIP_ENV=(ERIDANWAVE_FRAMESKIP=1000); fi
CVIS_ENV=()
if [ "$CHERRYVIS" = "true" ]; then CVIS_ENV=(ERIDANWAVE_CHERRYVIS=1); else CVIS_ENV=(ERIDANWAVE_CHERRYVIS=0); fi
FAUDIT_ENV=()
if [ "$FAUDIT" = "true" ]; then FAUDIT_ENV=(ERIDANWAVE_FORMATION_AUDIT=1); else FAUDIT_ENV=(ERIDANWAVE_FORMATION_AUDIT=0); fi
# Headless runs ignore the keyboard entirely (see GameLauncherFactory):
# no hook, no relay drain, so typing space anywhere never pauses the bot.
HEADLESS_ENV=(ERIDANWAVE_HEADLESS="$HIDDEN")
if [ "$LIVE_OUTPUT" = "1" ]; then
  bgs env WINEDEBUG=-all DISPLAY="${DISPLAY:-:0}" ${SPEED_ENV[@]+"${SPEED_ENV[@]}"} ${FRAMESKIP_ENV[@]+"${FRAMESKIP_ENV[@]}"} "${CVIS_ENV[@]}" "${FAUDIT_ENV[@]}" "${HEADLESS_ENV[@]}" \
    wine "$JAVA_EXE" "-Dos.name=Windows 10" \
      -XX:MaxGCPauseMillis=15 -Xms1536m -Xmx2048m \
      "-Deridanwave.keyRelay=$KEYS_WIN" \
      "-Deridanwave.wineClient=true" \
      "-Deridanwave.bwapiIni=$WIN_INI" \
      ${TUNE_DEFS[@]+"${TUNE_DEFS[@]}"} \
      -jar "$WIN_JAR" \
      > >(close_lock_fd; exec tee "$CLIENT_LOG") 2> >(close_lock_fd; exec tee "$LOG_DIR/WINE_DEBUG" >&2) < /dev/null
  CLIENT_PID=$!
else
  bgs env WINEDEBUG=-all DISPLAY="${DISPLAY:-:0}" ${SPEED_ENV[@]+"${SPEED_ENV[@]}"} ${FRAMESKIP_ENV[@]+"${FRAMESKIP_ENV[@]}"} "${CVIS_ENV[@]}" "${FAUDIT_ENV[@]}" "${HEADLESS_ENV[@]}" \
    wine "$JAVA_EXE" "-Dos.name=Windows 10" \
      -XX:MaxGCPauseMillis=15 -Xms1536m -Xmx2048m \
      "-Deridanwave.keyRelay=$KEYS_WIN" \
      "-Deridanwave.wineClient=true" \
      "-Deridanwave.bwapiIni=$WIN_INI" \
      ${TUNE_DEFS[@]+"${TUNE_DEFS[@]}"} \
      -jar "$WIN_JAR" \
      > >(close_lock_fd; exec tee "$CLIENT_LOG" > /dev/null) 2> >(close_lock_fd; exec tee "$LOG_DIR/WINE_DEBUG" > /dev/null) < /dev/null
  CLIENT_PID=$!
fi
say "  Client PID $CLIENT_PID, log: $CLIENT_LOG"
record_pids
CLIENT_ALIVE=0
for _ in $(seq 1 15); do
  if kill -0 "$CLIENT_PID" 2>/dev/null; then CLIENT_ALIVE=1; break; fi
  sleep 0.2
done
if [ "$CLIENT_ALIVE" -eq 1 ]; then
  say "  Client is running (it will reach the table once the game starts)"
else
  say "  FAILED: client JVM died immediately. Log tail:"; tail -15 "$CLIENT_LOG" | sed 's/^/    /'; exit 1
fi

say "Step 2/3: GAME"
since "client started, launching the game"

# Resolve the map and patch the live bwapi.ini (read once at game start).
# Both spellings are matched: "map = X" and "map=X".
if [ -n "$MAP" ]; then
  RESOLVED_MAP=$(cd "$GAME_ROOT" && find -L maps -type f -iname "$(basename "$MAP")" 2>/dev/null | head -1)
  if [ -n "$RESOLVED_MAP" ]; then
    say "  Setting map in bwapi.ini to $RESOLVED_MAP"
    # Escape sed replacement metacharacters: a bare & in a map name
    # (Reav&Shut_...) would otherwise expand to the matched text and
    # corrupt bwapi.ini, leaving the game on a dead map with no HELLO.
    ESCAPED_MAP=$(printf '%s' "$RESOLVED_MAP" | sed 's/[&\|]/\\&/g')
    sed -i -E "s|^map *=.*|map=$ESCAPED_MAP|" "$INI"
    if [ -z "$GAME_TYPE" ]; then
      # Keep in sync with MapCatalog.scala umsMarkers: scenario content plays
      # USE_MAP_SETTINGS, everything else defaults to MELEE. Explicit
      # --game-type always wins.
      MAP_LOWER=$(echo "$RESOLVED_MAP" | tr '[:upper:]' '[:lower:]')
      GAME_TYPE="MELEE"
      for marker in ums micro minimap defense defence scenario bullet _v_ vsgosu exp_skilltest dragoon_v zeal_v goon_v wraith_v lings_v marines_v jim_v_ mar_v_ rebas hydraling m\&m sunken reav_v probe_run drag_run zealdrag wounded incorner tanks_v gosu 7th; do
        case "$MAP_LOWER" in *"$marker"*) GAME_TYPE="USE_MAP_SETTINGS" ;; esac
      done
    fi
  else
    say "  ERROR: map '$MAP' not found under $GAME_ROOT/maps."
    say "  Run 'bash scripts/list-maps.sh' for the exact paths. Refusing to play the previous map."
    cleanup; exit 1
  fi
fi
[ -n "${GAME_TYPE:-}" ] && sed -i -E "s|^game_type *=.*|game_type=$GAME_TYPE|" "$INI" \
  && say "  Setting game_type to $GAME_TYPE"
[ -n "${RACE:-}" ] && sed -i -E "s|^race *=.*|race=$RACE|" "$INI" && say "  Setting race to $RACE"
[ -n "${ENEMY_RACE:-}" ] && sed -i -E "s|^enemy_race *=.*|enemy_race=$ENEMY_RACE|" "$INI" \
  && say "  Setting enemy_race to $ENEMY_RACE"
sed -i -E "s|^windowed *=.*|windowed=OFF|" "$INI"
PRE_REP="$(ls -t "$REPLAYS_DIR"/*.rep 2>/dev/null | head -1 || true)"

# StarCraft always runs silent: the Xvfb desktop is invisible but the sound
# card is real, and scbw containers have no audio either. Muting Wine's
# audio drivers for the game process only; the client JVM never needs
# this (Java is mute).
AUDIO_ENV=(WINEDLLOVERRIDES="winealsa.drv=d;wineoss.drv=d;winepulse.drv=d;winecoreaudio.drv=d;winemm.drv=d")
# Persistent wineserver for this session, started after the sweep
# (review fix M27 - see the note at the box-lock block).
bgs wineserver -p >/dev/null 2>&1 || true
cd "$GAME_ROOT"
bgs env WINEDEBUG=-all "${AUDIO_ENV[@]}" DISPLAY="${DISPLAY:-:0}" \
  wine chaoslauncher/Chaoslauncher.exe \
  > "$LOG_DIR/chaoslauncher.log" 2>&1 < /dev/null
CHAOS_PID=$!
record_pids

SC_UP=0
for _ in $(seq 1 90); do
  if pgrep -x StarCraft.exe >/dev/null; then SC_UP=1; break; fi
  sleep 0.5
done
if [ "$SC_UP" -eq 1 ]; then say "  StarCraft is running"; since "StarCraft is up";
else say "  WARNING: StarCraft not running within 45 s (see $LOG_DIR/chaoslauncher.log)"; fi
SC_PID=$(pgrep -x StarCraft.exe --newest 2>/dev/null || true)
record_pids

HELLO_GRACE="${HELLO_GRACE:-60}"
say "Step 3/3: watching for HELLO_ERIDANWAVE (grace ${HELLO_GRACE}s)..."
END=$(( $(date +%s) + HELLO_GRACE )); ATTACHED=0; KEYS=0; LASTKEY=0
while [ "$(date +%s)" -lt "$END" ]; do
  if grep -qE "HELLO_(ERIDAN|PURPLE)WAVE" "$CLIENT_LOG" 2>/dev/null; then
    say "SUCCESS: BWAPI attached, EridanWave is playing!"; ATTACHED=1; break
  fi
  # UMS maps idle in the briefing room: dismiss it so headless runs self-start (max 5 presses).
  # The key must reach the game window: with no focused window on the Xvfb
  # desktop an unfocused press goes nowhere, so focus Brood War first and
  # address the key at its window explicitly.
  if [ "$KEYS" -lt 5 ] && [ "${GAME_TYPE:-}" = "USE_MAP_SETTINGS" ] && [ "${HIDDEN:-1}" = "1" ] \
    && [ $(( $(date +%s) - LASTKEY )) -ge 8 ] && command -v xdotool >/dev/null; then
    SC_WIN=$(DISPLAY=":99" xdotool search --name "^Brood War$" 2>/dev/null | head -1)
    if [ -n "$SC_WIN" ]; then
      DISPLAY=":99" xdotool windowfocus --sync "$SC_WIN" >/dev/null 2>&1
      DISPLAY=":99" xdotool key --window "$SC_WIN" Return 2>/dev/null
    else
      DISPLAY=":99" xdotool key Return 2>/dev/null
    fi
    LASTKEY=$(date +%s); KEYS=$((KEYS+1))
  fi
  if ! kill -0 "$CLIENT_PID" 2>/dev/null; then
    say "FAILED: client JVM died. Log tail:"; tail -15 "$CLIENT_LOG" | sed 's/^/    /'
    cleanup; exit 1
  fi
  sleep 1
done
if [ "$ATTACHED" -eq 0 ]; then
  say "FAILED: no HELLO_ERIDANWAVE within the grace period. Client log tail:"
  tail -15 "$CLIENT_LOG" | sed 's/^/    /'
  cleanup; exit 1
fi

# The game ends when the client JVM exits (win or lose): tear the session down.
# Bounded wait (owner order, end-of-game hang): a client that outlives a fresh
# replay never exits on its own - no onEnd delivery, stale table, or a guard
# that said no - and this loop used to sit forever (bare run.sh has no
# timeout of its own). Once StarCraft has written the end-of-game replay the
# match is over, so a client still alive past the grace gets torn down with
# the rest instead of wedging the box. No fresh replay yet means the game
# may still be running: keep waiting.
CLIENT_END_GRACE="${CLIENT_END_GRACE:-60}"
END_REPLAY_SEEN_AT=0
while kill -0 "$CLIENT_PID" 2>/dev/null; do
  CUR_REP="$(ls -t "$REPLAYS_DIR"/*.rep 2>/dev/null | head -1 || true)"
  if [ -n "${CUR_REP:-}" ] && [ "$CUR_REP" != "${PRE_REP:-}" ]; then
    if [ "$END_REPLAY_SEEN_AT" -eq 0 ]; then END_REPLAY_SEEN_AT=$(date +%s); fi
    if [ "$(( $(date +%s) - END_REPLAY_SEEN_AT ))" -ge "$CLIENT_END_GRACE" ]; then
      say "TIMEOUT: fresh replay present but client JVM still alive after ${CLIENT_END_GRACE}s - forcing teardown (client never exited on game end)"
      break
    fi
  fi
  sleep 0.5
done
# Replay flush grace: StarCraft writes the .rep on game end, but on a
# manual exit there may be nothing new coming - waiting the full window
# then just burns wall-clock (Escape took ~15s). Break early once the
# game processes are gone and a short grace passes with no new replay;
# a live game still gets the full window for a slow flush.
# Dead-process polls before giving up on the replay flush (15 x 0.2s = 3s).
REPLAY_WAIT_GRACE=15
REPLAY_DEAD_COUNT=0
for _ in $(seq 1 100); do
  CUR_REP="$(ls -t "$REPLAYS_DIR"/*.rep 2>/dev/null | head -1 || true)"
  if [ -n "${CUR_REP:-}" ] && [ "$CUR_REP" != "${PRE_REP:-}" ]; then break; fi
  if ! kill -0 "${SC_PID:-x}" 2>/dev/null && ! kill -0 "${CHAOS_PID:-x}" 2>/dev/null; then
    REPLAY_DEAD_COUNT=$((REPLAY_DEAD_COUNT + 1))
    if [ "$REPLAY_DEAD_COUNT" -ge "$REPLAY_WAIT_GRACE" ]; then
      break
    fi
  else
    REPLAY_DEAD_COUNT=0
  fi
  sleep 0.2
done
ls -lt "$REPLAYS_DIR"/ 2>/dev/null | head -3
say "Client JVM exit, killing SC & ChaosLauncher."
cleanup
{
  RUN_STAMP="$(date +%Y%m%d_%H%M%S)"
  MAP_SLUG="$(basename "${MAP:-game}" | tr -c 'A-Za-z0-9._-' '_')"
  RUN_DIR="$WINE_RUNS_DIR/${RUN_STAMP}_${MAP_SLUG}"
  mkdir -p "$RUN_DIR" || exit 0
  for f in WINE_LOG WINE_DEBUG chaoslauncher.log; do
    [ -f "$LOG_DIR/$f" ] && cp -f "$LOG_DIR/$f" "$RUN_DIR/$f" 2>/dev/null || true
  done
  POST_REP="$(ls -t "$REPLAYS_DIR"/*.rep 2>/dev/null | head -1 || true)"
  if [ -n "${POST_REP:-}" ] && [ "$POST_REP" != "${PRE_REP:-}" ]; then
    cp -f "$POST_REP" "$RUN_DIR/" 2>/dev/null || true
    say "replay archived: $RUN_DIR/$(basename "$POST_REP")"
  fi
  ln -sfn "$RUN_DIR" "$WINE_RUNS_DIR/latest"
  say "run archived: $RUN_DIR"
  # Dashboard row + file:// snapshot for every game. Batch runs opt out:
  # ums-batch.sh records its own richer rows.
  if [ -z "${ERIDAN_SKIP_DASHBOARD_RECORD:-}" ]; then
    bash "$REPO/scripts/dashboard-record.sh" "$RUN_DIR" "${MAP:-?}" "${ENEMY_RACE:-?}" || true
  fi
} || true
exit 0
