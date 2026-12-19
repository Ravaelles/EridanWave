#!/usr/bin/env bash
# StarEngine scenarios, ad hoc only - never in the default suite.
# Usage: scripts/starengine.sh [--watch] [--filter tag[,tag...]] [Suite [Suite...]]
#   scripts/starengine.sh                         # every scenario (slow)
#   scripts/starengine.sh SunkensScenarioSuite     # one scenario (fast)
#   scripts/starengine.sh --filter reaver          # every scenario tagged reaver
#   scripts/starengine.sh --filter reaver,shuttle  # scenarios tagged either
#   scripts/starengine.sh --watch DragoonZealotKiteSuite  # live Swing viewer
#   scripts/starengine.sh --watch                  # checklist picker, then watch in order
# --watch opens the live viewer: every unit plus its order arrow, labels
# with kind, order and hit points (the run.sh --visible readout for
# scenarios). Scenarios run one after another in one JVM and the window
# retitles to the active game. Keys: space pauses, +/- steps the frame
# delay, 0 full speed, q quits the window. Needs an X display (the Wine
# Xvfb on :99 works); headless runs skip the window silently.
# Suite names take an optional starengine. prefix. Tags take an optional
# starengine. prefix too (reaver == starengine.reaver); matching is
# case-insensitive and an unknown tag is an error, never a silent
# zero-test pass. Topics live in
# tests-starengine/scala/starengine/StarEngineTags.scala. Suites and the
# filter intersect when both are given.
# Sources live in tests-starengine/scala; the default mvn test tree never sees them.
set -euo pipefail
cd "$(dirname "$0")/.."

export MAVEN_OPTS="--add-opens java.base/java.util=ALL-UNNAMED --add-opens java.base/java.lang=ALL-UNNAMED --add-opens java.base/java.text=ALL-UNNAMED --add-opens java.desktop/java.awt.font=ALL-UNNAMED -Xms2g -Xmx4g"

filter=""
filter_given=0
suites=()
watch=0
while [ "$#" -gt 0 ]; do
  case "$1" in
    --watch)
      watch=1
      shift
      ;;
    --filter=*)
      filter="${1#--filter=}"
      filter_given=1
      shift
      ;;
    --filter)
      filter="${2:?--filter needs a value}"
      filter_given=1
      shift 2
      ;;
    --*)
      echo "unknown flag: $1 (did you mean --filter?)" >&2
      exit 2
      ;;
    *)
      short="${1#starengine.}"
      suites+=("starengine.${short}")
      shift
      ;;
  esac
done

# Tags are lowercase by convention (see StarEngineTags); normalize the
# filter early so casing and stray whitespace can never silently match
# nothing. Empty segments are rejected for the same reason.
if [ "$filter_given" -eq 1 ]; then
  filter="$(printf '%s' "$filter" | tr '[:upper:]' '[:lower:]' | tr -d '[:space:]')"
  if [ -z "$filter" ]; then
    echo "--filter needs a non-empty value" >&2
    exit 2
  fi
  if [[ "$filter" == *",,"* || "$filter" == ","* || "$filter" == *"," ]]; then
    echo "--filter has an empty tag (check the commas): $filter" >&2
    exit 2
  fi
fi

qualify() {
  local out=""
  local item
  IFS=',' read -ra items <<< "$1"
  for item in "${items[@]}"; do
    case "$item" in
      *.*) ;;
      *) item="starengine.${item}" ;;
    esac
    if [ -n "$out" ]; then out="$out,"; fi
    out="${out}${item}"
  done
  printf '%s' "$out"
}

# Suites declaring any of the requested tags (union, like ScalaTest's
# -n with a comma list). Two declaration forms, both honored: the
# historical StarEngineTags.<Name> inside a test(...) call, and the
# `override def tags` map suites use now. Narrows discovery so
# the runner does not load all 213 suites; -DtagsToInclude below still
# decides which tests inside them run.
suites_for_tags() {
  local names="$1"
  local short
  short="$(printf '%s' "$names" | sed 's/starengine\.//g')"
  # Declaration form is StarEngineTags.<Name>; filter values are lowercase.
  local capped=""
  local item
  IFS=',' read -ra items <<< "$short"
  for item in "${items[@]}"; do
    item="$(tr '[:lower:]' '[:upper:]' <<< "${item:0:1}")${item:1}"
    if [ -n "$capped" ]; then capped="$capped|"; fi
    capped="${capped}${item}"
  done
  grep -rlE "StarEngineTags\.(${capped})" tests-starengine/scala/starengine/*Suite.scala 2>/dev/null \
    | sed 's#.*/##; s#\.scala$##' \
    | sed 's#^#starengine.#' \
    | paste -sd, - || true
}

args=()
if [ "${#suites[@]}" -gt 0 ]; then
  args+=("-Dsuites=$(IFS=,; echo "${suites[*]}")")
fi
if [ "$filter_given" -eq 1 ]; then
  if [ "${#suites[@]}" -eq 0 ]; then
    tagged="$(suites_for_tags "$filter")"
    if [ -z "$tagged" ]; then
      echo "no suites declare tag(s): $filter" >&2
      exit 2
    fi
    args+=("-Dsuites=$tagged")
  fi
  args+=("-DtagsToInclude=$(qualify "$filter")")
fi

# Live viewer: checklist picker when interactive with nothing to run,
# then one JVM for the whole order with the window retitling per game.
pick_suites() {
  local all=()
  while IFS= read -r f; do all+=("$(basename "$f" .scala)"); done < <(ls tests-starengine/scala/starengine/*Suite.scala | sort)
  echo "StarEngine scenarios (space-separated numbers, 'all', or empty to quit):" >&2
  local i=1
  for s in "${all[@]}"; do printf '  %2d) %s\n' "$i" "$s" >&2; i=$((i + 1)); done
  local picked=""
  read -rp "Watch> " picked
  if [ -z "$picked" ]; then exit 0; fi
  if [ "$picked" = "all" ]; then printf '%s\n' "${all[@]}"; return 0; fi

  local n
  for n in $picked; do
    if [[ "$n" =~ ^[0-9]+$ ]] && [ "$n" -ge 1 ] && [ "$n" -le "${#all[@]}" ]; then
      echo "starengine.${all[$((n - 1))]}"
    else
      echo "starengine: ignoring '$n' (1-${#all[@]} or 'all')" >&2
    fi
  done
}

if [ "$watch" -eq 1 ]; then
  export STARENGINE_VISUALIZE=1
  if [ -z "${DISPLAY:-}" ]; then
    echo "starengine: no DISPLAY set - suites run headless, the window is skipped." >&2
    echo "starengine: point DISPLAY at an X server (the Wine Xvfb listens on :99) to watch." >&2
  fi
  if [ "${#args[@]}" -eq 0 ] && [ -t 0 ]; then
    mapfile -t picked < <(pick_suites)
    if [ "${#picked[@]}" -eq 0 ]; then exit 0; fi
    args+=("-Dsuites=$(IFS=,; echo "${picked[*]}")")
  fi
fi

if [ "${#args[@]}" -eq 0 ]; then
  exec mvn -o -Pstarengine test
fi
exec mvn -o -Pstarengine test "${args[@]}"
