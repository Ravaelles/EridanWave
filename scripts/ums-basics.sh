#!/usr/bin/env bash
# Basic UMS scenario set (owner order 2026-12-28): the fundamental
# army-composition matchups - Dragoons, Zealots, Dragoon+Zealot
# against Zealots / Dragoons / Hydralisks / Zerglings - as one
# named, rerunnable suite on top of ums-batch.sh.
#
# 15 maps in three lean batches of five (owner lean-batch rule:
# at most 5 games per ums-batch invocation - per-game Wine/JVM
# launch overhead dominates). Map names carry a leading slash so
# ums-batch substring resolution is unambiguous (full relative
# paths: "ums/rav/protoss/Drag_v_Zeal.scm" cannot match the
# 4Drag/ZealDrag siblings).
#
# Usage: bash scripts/ums-basics.sh [--log-dir DIR]
# Extra args pass through to ums-batch.sh (e.g. --timeout SECS).
set -u
cd "$(dirname "$0")/.."

MAPS=(
  # Dragoons vs each foe race (plus even mirror at scale)
  "ums/rav/protoss/Drag_v_Zeal.scm"
  "ums/rav/protoss/Drag_v_Hydra.scm"
  "ums/rav/protoss/Drag_v_Lings.scm"
  "ums/rav/protoss/8Drag_v_8Drag.scm"
  "ums/rav/protoss/1Drag_v_1Zeal.scm"
  # Zealots vs each foe race reachable with existing maps
  "ums/rav/protoss/Zeal_v_Zeal.scm"
  "ums/rav/protoss/Zeal_v_Lings.scm"
  "ums/rav/protoss/3Zeal_v_3Zeal.scm"
  "ums/rav/protoss/2Zeal_v_LingUp.scm"
  "ums/rav/protoss/1Drag_v_2Hydra.scm"
  # Dragoon+Zealot ball vs each foe race
  "ums/rav/protoss/ZealDrag_v_Zeal.scm"
  "ums/rav/protoss/ZealDrag_v_ZealDrag.scm"
  "ums/rav/protoss/ZealDrag_v_Lings.scm"
  "ums/rav/protoss/ZealDrag_v_LingsHydra.scm"
  "ums/rav/protoss/4Drag_v_4Drag.scm"
)

batch=0
i=0
total=${#MAPS[@]}
while [ $i -lt $total ]; do
  batch=$((batch + 1))
  joined=""
  for j in 0 1 2 3 4; do
    idx=$((i + j))
    [ $idx -ge $total ] && break
    joined="${joined:+$joined,}${MAPS[$idx]}"
  done
  echo "ums-basics: batch $batch: $joined"
  bash scripts/ums-batch.sh --maps="$joined" --times=1 "$@" || exit 1
  i=$((i + 5))
done
echo "ums-basics: done ($total maps)"
