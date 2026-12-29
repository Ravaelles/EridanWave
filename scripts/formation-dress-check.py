#!/usr/bin/env python3
"""Formation dressing acceptance check (owner order 2026-12-29).

Reads a TempUnitLog logAll sample file (bwapi-data/write/temp-unit.log,
armed via ERIDANWAVE_TEMP_UNIT_LOG=1 ERIDANWAVE_TEMP_UNIT_LOG_ALL=1)
and reports pack dressing over the opening: median distance to the
assigned station and the dressed fractions (<16px / <32px / <64px)
per sampled frame window, the posture histogram (which high-level
states owned the hulls), and the median at the f200 contact window.

Verdict: PASS when the median station distance at contact (f200) is
within the 64px walk deadband - the pack actually sat on its slots
before fighting. Run one UMS game with the temp log armed, then:

  python3 scripts/formation-dress-check.py [path-to-temp-unit.log]
"""
import collections
import re
import statistics
import sys

SAMPLE = re.compile(r"(\d+) (\d+) @\[(\d+), (\d+)\].* d=(\d+) (\S+) stuck=")


def main() -> int:
    path = sys.argv[1] if len(sys.argv) > 1 else "bwapi-data/write/temp-unit.log"
    try:
        lines = open(path).read().splitlines()
    except OSError:
        print(f"dress-check: no temp log at {path} (arm ERIDANWAVE_TEMP_UNIT_LOG_ALL=1)")
        return 2
    by_unit = collections.defaultdict(list)
    for ln in lines:
        m = SAMPLE.match(ln)
        if m:
            posture_m = re.search(r"posture=(\S+)", ln)
            by_unit[int(m.group(2))].append(
                (int(m.group(1)), int(m.group(3)), int(m.group(4)), int(m.group(5)), m.group(6),
                 posture_m.group(1) if posture_m else ""))
    if not by_unit:
        print(f"dress-check: no samples in {path}")
        return 2

    # Posture histogram over the opening (owner order 2026-12-29):
    # which high-level states owned the hulls before contact -
    # GO_TO_SLOT / HOLD_FIRE / ATTACK / REGROUP / RETREAT / MARCH.
    posture_counts = collections.Counter()
    for us in by_unit.values():
        for s in us:
            if s[0] <= 400 and s[5]:
                posture_counts[s[5]] += 1
    if posture_counts:
        print("postures<=400f:", dict(posture_counts.most_common()))

    # NOTE: no first-attack metric - Push (GO_TO_SLOT posture)
    # already fires in range via attackIfReady, and spawn-frame
    # Chase acts make any act-based contact definition moot.
    # The f200 window below stays the cross-variant contact read
    # for the fixed 15v16/16v16 spawn geometries.

    print("frame  medianD  frac<16px  frac<32px  frac<=64px  n")
    for frame in (50, 100, 150, 200, 250, 300, 400):
        ds = []
        for us in by_unit.values():
            near = min(us, key=lambda s: abs(s[0] - frame))
            if abs(near[0] - frame) < 40:
                ds.append(near[3])
        if ds:
            print(f"f{frame:<5} {statistics.median(ds):7.0f}px "
                  f"{sum(1 for d in ds if d < 16) / len(ds):.2f}      "
                  f"{sum(1 for d in ds if d < 32) / len(ds):.2f}      "
                  f"{sum(1 for d in ds if d <= 64) / len(ds):.2f}      {len(ds)}")

    # Contact window: median station distance around f200 (the
    # 15v16 spawn geometry reaches weapon range there; sample
    # acts rarely name Attack literally).
    at_contact = []
    for us in by_unit.values():
        near = min(us, key=lambda s: abs(s[0] - 200))
        if abs(near[0] - 200) < 40:
            at_contact.append(near[3])
    if not at_contact:
        print("dress-check: no samples near the contact window")
        return 2
    median = statistics.median(at_contact)
    verdict = "PASS" if median <= 64 else "FAIL"
    print(f"dress-check: median station distance at contact (f200) = {median:.0f}px "
          f"over {len(at_contact)} hulls -> {verdict} (>64px = pack fought undressed)")
    return 0 if median <= 64 else 1


if __name__ == "__main__":
    sys.exit(main())
