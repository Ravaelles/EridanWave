#!/usr/bin/env python3
"""Side-by-side rollup for ums-batch.sh --ab=<ENVNAME> runs.

Usage: python3 scripts/compare-ab.py <A/summary.tsv> <B/summary.tsv> <ENVNAME>

Prints, per map and in total: W-L-T, average killed/lost/hits/waste for
arm A (flag unset) vs arm B (flag =1), plus deltas (B - A). Infra rows
(TIMEOUT/NOATTACH/UNKNOWN and any unrecognized result - attached but
never decided games) count separately and never enter the averages.
Single reps never decide (conventions rule 27): read the per-game rows
in the summary files alongside these averages.
"""

import csv
import math
import re
import sys
from collections import defaultdict


def load(path):
    # A missing/unreadable summary is a hard error (exit 2), never a
    # silently nan-averaged arm - the caller checks the exit code.
    try:
        with open(path, newline="") as fh:
            return list(csv.DictReader(fh, delimiter="\t"))
    except OSError as exc:
        print(f"compare-ab: cannot read {path}: {exc}", file=sys.stderr)
        sys.exit(2)


def num(value):
    try:
        result = float(value)
    except (TypeError, ValueError):
        return None
    return result if math.isfinite(result) else None


def aggregate(rows):
    per_map = defaultdict(lambda: {"W": 0, "L": 0, "T": 0, "infra": 0,
                                    "killed": [], "lost": [], "hits": [], "waste": []})
    total = {"W": 0, "L": 0, "T": 0, "infra": 0,
             "killed": [], "lost": [], "hits": [], "waste": []}
    for row in rows:
        bucket = per_map[row.get("map", "?")]
        result = row.get("result", "")
        # Only decided games (and explicit ties) carry stats; anything
        # else - TIMEOUT/NOATTACH/UNKNOWN/unrecognized - is infra.
        infra = result not in ("VICTORY", "DEFEAT", "TIE", "DRAW")
        for dest in (bucket, total):
            if result == "VICTORY":
                dest["W"] += 1
            elif result == "DEFEAT":
                dest["L"] += 1
            elif result in ("TIE", "DRAW"):
                dest["T"] += 1
            else:
                dest["infra"] += 1
            if infra:
                continue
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


def avg_text(values):
    return f"{avg(values):.1f}" if values else "-"


def fmt(bucket):
    return ("{W}W-{L}L-{T}T{infra} k{ak} l{al} h{ah} w{aw}".format(
        W=bucket["W"], L=bucket["L"], T=bucket["T"],
        infra=(f"/{bucket['infra']}x" if bucket["infra"] else ""),
        ak=avg_text(bucket["killed"]), al=avg_text(bucket["lost"]),
        ah=avg_text(bucket["hits"]), aw=avg_text(bucket["waste"])))


def delta_text(bucket_a, bucket_b, key):
    if bucket_a[key] and bucket_b[key]:
        return f"{avg(bucket_b[key]) - avg(bucket_a[key]):+.1f}"
    return "-"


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
        if a is None:
            print(f"{name:<44} {'-':<34} {fmt(b)}")
            continue
        if b is None:
            print(f"{name:<44} {fmt(a):<34} -")
            continue
        print(f"{name:<44} {fmt(a):<34} {fmt(b):<34} "
              f"{delta_text(a, b, 'killed')} / {delta_text(a, b, 'lost')} / {delta_text(a, b, 'waste')}")
    print(f"{'TOTAL':<44} {fmt(total_a):<34} {fmt(total_b):<34} "
          f"{delta_text(total_a, total_b, 'killed')} / "
          f"{delta_text(total_a, total_b, 'lost')} / "
          f"{delta_text(total_a, total_b, 'waste')}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
