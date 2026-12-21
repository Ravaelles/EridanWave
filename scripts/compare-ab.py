#!/usr/bin/env python3
"""Side-by-side rollup for ums-batch.sh --ab=<ENVNAME> runs.

Usage: python3 scripts/compare-ab.py <A/summary.tsv> <B/summary.tsv> <ENVNAME>

Prints, per map and in total: W-L-T, average killed/lost/hits/waste for
arm A (flag unset) vs arm B (flag =1), plus deltas (B - A). Infra rows
(TIMEOUT/NOATTACH) count separately and never enter the averages.
Single reps never decide (conventions rule 27): read the per-game rows
in the summary files alongside these averages.
"""

import csv
import re
import sys
from collections import defaultdict


def load(path):
    rows = []
    try:
        with open(path, newline="") as fh:
            for row in csv.DictReader(fh, delimiter="\t"):
                rows.append(row)
    except FileNotFoundError:
        print(f"compare-ab: missing summary {path}", file=sys.stderr)
    return rows


def num(value):
    try:
        return float(value)
    except (TypeError, ValueError):
        return None


def aggregate(rows):
    per_map = defaultdict(lambda: {"W": 0, "L": 0, "T": 0, "infra": 0,
                                    "killed": [], "lost": [], "hits": [], "waste": []})
    total = {"W": 0, "L": 0, "T": 0, "infra": 0,
             "killed": [], "lost": [], "hits": [], "waste": []}
    for row in rows:
        bucket = per_map[row.get("map", "?")]
        result = row.get("result", "")
        for dest in (bucket, total):
            if result == "VICTORY":
                dest["W"] += 1
            elif result == "DEFEAT":
                dest["L"] += 1
            elif result in ("TIMEOUT", "NOATTACH"):
                dest["infra"] += 1
            else:
                dest["T"] += 1
            for key in ("killed", "lost", "hits", "waste"):
                value = num(row.get(key))
                if value is None and key == "waste":
                    # duel rows carry the whole VolleyWaste summary line
                    match = re.search(r"(\d+)f total", row.get(key) or "")
                    value = float(match.group(1)) if match else None
                if value is not None:
                    dest[key].append(value)
    return per_map, total


def avg(values):
    return sum(values) / len(values) if values else float("nan")


def fmt(bucket):
    return ("{W}W-{L}L-{T}T{infra} k{ak:.1f} l{al:.1f} h{ah:.1f} w{aw:.1f}".format(
        W=bucket["W"], L=bucket["L"], T=bucket["T"],
        infra=(f"/{bucket['infra']}x" if bucket["infra"] else ""),
        ak=avg(bucket["killed"]), al=avg(bucket["lost"]),
        ah=avg(bucket["hits"]), aw=avg(bucket["waste"])))


def main():
    if len(sys.argv) != 4:
        print(__doc__, file=sys.stderr)
        return 2
    path_a, path_b, env_name = sys.argv[1:4]
    maps_a, total_a = aggregate(load(path_a))
    maps_b, total_b = aggregate(load(path_b))

    print(f"A/B comparison ({env_name}: A=unset, B=1)")
    print(f"{'map':<44} {'A':<34} {'B':<34} delta B-A (k/l/w)")
    for name in sorted(set(maps_a) | set(maps_b)):
        a, b = maps_a.get(name), maps_b.get(name)
        if a is None or b is None:
            print(f"{name:<44} {'(one arm only)':<34} {fmt(b or a)}")
            continue
        delta = (avg(b["killed"]) - avg(a["killed"]),
                 avg(b["lost"]) - avg(a["lost"]),
                 avg(b["waste"]) - avg(a["waste"]))
        print(f"{name:<44} {fmt(a):<34} {fmt(b):<34} "
              f"{delta[0]:+.1f} / {delta[1]:+.1f} / {delta[2]:+.1f}")
    print(f"{'TOTAL':<44} {fmt(total_a):<34} {fmt(total_b):<34} "
          f"{avg(total_b['killed']) - avg(total_a['killed']):+.1f} / "
          f"{avg(total_b['lost']) - avg(total_a['lost']):+.1f} / "
          f"{avg(total_b['waste']) - avg(total_a['waste']):+.1f}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
