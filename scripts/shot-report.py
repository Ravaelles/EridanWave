#!/usr/bin/env python3
"""Hold-to-shoot shot report for ums-batch output dirs.

Usage: python3 scripts/shot-report.py <batch-dir|A/B-base-dir> [...]

Reads per-game *.shots.csv (ERIDANWAVE_SHOT_LOG=1 dragoon shot rows)
plus summary.tsv (result/frames/hits) and prints, per map and arm:
W-L, avg frames, avg hits taken (summary), and from the shot rows:
first-shot frame (median), first-shot edge distance in tiles
(median), median distance over all shots, average dragoon hp lost
before the first shot, and avg shots per game. A regression flag
marks an arm-B map that is worse on first-shot frame, hits taken or
duration - the overfitting alarm from the owner order 2026-12-27.
"""

import csv
import glob
import os
import re
import statistics
import sys
from collections import defaultdict

def median(values):
    return statistics.median(values) if values else float("nan")


def fmt(value, ndigits=1):
    return f"{value:.{ndigits}f}" if value == value else "-"


def load_summary(batch_dir):
    path = os.path.join(batch_dir, "summary.tsv")
    rows = {}
    if not os.path.exists(path):
        return rows

    with open(path, newline="") as fh:
        for row in csv.DictReader(fh, delimiter="\t"):
            rows[(row.get("map", ""), row.get("game", ""))] = row
    return rows


def game_stats(shots_path, summary):
    slug_iter = re.search(r"(.+)--(\d+)\.shots\.csv$", os.path.basename(shots_path))
    slug, iteration = (slug_iter.group(1), slug_iter.group(2)) if slug_iter else (shots_path, "?")
    per_shooter = defaultdict(list)
    with open(shots_path, newline="") as fh:
        for row in csv.DictReader(fh):
            try:
                # Validate the numeric fields up front: one malformed
                # row must not crash the whole report at int()/float()
                # conversion below.
                int(row["frame"]); float(row["distTiles"]); int(row["shooterHp"])
                per_shooter[row["shooterId"]].append(row)
            except (KeyError, TypeError, ValueError):
                continue
    first_frames, first_dists, hp_lost, hp_total, all_dists, n_shots = [], [], [], [], [], 0
    last_frame = 0
    for rows in per_shooter.values():
        rows.sort(key=lambda r: int(r["frame"]))
        first = rows[0]
        first_frames.append(int(first["frame"]))
        first_dists.append(float(first["distTiles"]))
        # Map-upgraded hulls exceed the base bar; the pre-first-shot
        # loss reads against the best observed hp of this shooter.
        best_hp = max(int(r["shooterHp"]) for r in rows)
        hp_lost.append(max(0, best_hp - int(first["shooterHp"])))
        # Total hp lost across the duel, from the shot rows alone
        # (the summary hits column is empty on duel maps): best
        # observed bar minus the bar at the last shot. Damage after
        # the final volley (in-flight time) is not in the rows.
        hp_total.append(max(0, best_hp - int(rows[-1]["shooterHp"])))
        n_shots += len(rows)
        last_frame = max(last_frame, int(rows[-1]["frame"]))
        all_dists.extend(float(r["distTiles"]) for r in rows)
    summary_row = None
    for (m, g), row in summary.items():
        # Exact basename match: substring matching pairs slugs that
        # are prefixes of longer map names (1Drag_v_1Zeal inside
        # 11Drag_v_1Zeal) with the wrong summary row.
        if g == iteration and os.path.splitext(os.path.basename(m))[0] == slug:
            summary_row = row
            break

    stats = {
        "slug": slug,
        "first_frame": median(first_frames),
        "first_dist": median(first_dists),
        "all_dist": median(all_dists),
        "hp_lost": (sum(hp_lost) / len(hp_lost)) if hp_lost else float("nan"),
        "hp_total": (sum(hp_total) / len(hp_total)) if hp_total else float("nan"),
        "shots": n_shots,
        "last_frame": last_frame,
        "summary": summary_row,
    }

    return stats


def collect(batch_dir):
    summary = load_summary(batch_dir)
    by_map = defaultdict(list)
    for path in sorted(glob.glob(os.path.join(batch_dir, "*.shots.csv"))):
        stats = game_stats(path, summary)
        by_map[stats["slug"]].append(stats)
    return by_map


def arm_table(label, by_map):
    print(f"== arm {label} ==")
    for slug in sorted(by_map):
        games = by_map[slug]
        wins = sum(1 for g in games if g["summary"] and g["summary"].get("result") == "VICTORY")
        losses = sum(1 for g in games if g["summary"] and g["summary"].get("result") == "DEFEAT")
        frames = [float(g["summary"]["frames"]) for g in games
                  if g["summary"] and g["summary"].get("frames", "").isdigit()]
        if not frames:
            frames = [float(g["last_frame"]) for g in games if g["last_frame"]]
        hits = [float(g["summary"]["hits"]) for g in games
                if g["summary"] and re.fullmatch(r"[0-9.]+", g["summary"].get("hits", ""))]
        print(
            f"{slug}: {wins}W-{losses}L n={len(games)} "
            f"frames={fmt(statistics.mean(frames)) if frames else '-'} "
            f"hitsTaken={fmt(statistics.mean(hits)) if hits else '-'} "
            f"firstShotF={fmt(median([g['first_frame'] for g in games]))} "
            f"firstShotTiles={fmt(median([g['first_dist'] for g in games]), 2)} "
            f"allShotsTiles={fmt(median([g['all_dist'] for g in games]), 2)} "
            f"hpLostPreFirst={fmt(statistics.mean([g['hp_lost'] for g in games if g['hp_lost'] == g['hp_lost']]))} "
            f"hpLostTotal={fmt(statistics.mean([g['hp_total'] for g in games if g['hp_total'] == g['hp_total']]))} "
            f"shots/g={fmt(statistics.mean([g['shots'] for g in games]))}")
    return by_map


def regression_flags(a_by_map, b_by_map):
    print("== regressions (B worse than A on any owner metric) ==")
    flagged = False
    for slug in sorted(set(a_by_map) & set(b_by_map)):
        a, b = a_by_map[slug], b_by_map[slug]

        def agg(games, key):
            vals = [g[key] for g in games if g[key] == g[key]]
            return median(vals)

        def summary_agg(games, key):
            vals = []
            for g in games:
                if g["summary"] and re.fullmatch(r"[0-9.]+", g["summary"].get(key, "")):
                    vals.append(float(g["summary"][key]))
            return statistics.mean(vals) if vals else float("nan")

        checks = [
            ("first-shot frame", agg(a, "first_frame"), agg(b, "first_frame"), lambda x, y: y > x),
            ("first-shot tiles", agg(a, "first_dist"), agg(b, "first_dist"), lambda x, y: y < x),
            ("hits taken", summary_agg(a, "hits"), summary_agg(b, "hits"), lambda x, y: y > x),
            ("frames", summary_agg(a, "frames"), summary_agg(b, "frames"), lambda x, y: y > x),
            ("hp lost pre-first", agg(a, "hp_lost"), agg(b, "hp_lost"), lambda x, y: y > x),
            ("hp lost total (net best-to-last-shot)", agg(a, "hp_total"), agg(b, "hp_total"), lambda x, y: y > x),
        ]
        for name, va, vb, worse in checks:
            if va == va and vb == vb and worse(va, vb):
                print(f"REGRESSION {slug}: {name} A={va:.1f} B={vb:.1f}")
                flagged = True
    if not flagged:
        print("(none)")


def main(argv):
    if len(argv) < 2:
        print(__doc__)

        return 2

    root = argv[1]
    arm_a = os.path.join(root, "A")
    arm_b = os.path.join(root, "B")
    if os.path.isdir(arm_a) and os.path.isdir(arm_b):
        a_by_map = arm_table("A", collect(arm_a))
        b_by_map = arm_table("B", collect(arm_b))
        regression_flags(a_by_map, b_by_map)
    else:
        arm_table(os.path.basename(root.rstrip("/")), collect(root))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
