#!/usr/bin/env python3
"""Backfill kind=ladder dashboard rows from the ladder detail log.

Parses local-ladder-detail.log sections (header line per match with
the enemy and local timestamp, then the runner output) and appends
one dashboard row per match that history.jsonl does not already
have, then rewrites the history.js snapshot. Idempotent: rows are
keyed by (date, enemy, result, frames).

Usage: python3 scripts/backfill-ladder-dashboard.py [detail-log]
Defaults follow ladder.sh: the detail log next to the launchers,
rows into dashboard/data/ under this repo.
"""
import datetime
import json
import os
import re
import sys

try:
    from zoneinfo import ZoneInfo
    LOCAL_TZ = ZoneInfo("Europe/Warsaw")
except Exception:
    LOCAL_TZ = datetime.timezone.utc

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DETAIL = sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser(
    "~/.scbw/bots/__PlayAsEridan/local-ladder-detail.log")
DATA_DIR = os.environ.get("DASHBOARD_DATA_DIR", os.path.join(REPO, "dashboard", "data"))

HEADER = re.compile(r"===== .*? vs (.+?) \((\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2})\) =====")
RESULT = re.compile(r"Match over: (VICTORY|DEFEAT(?: \([^)]*\))?) vs")
SCORE = re.compile(r"Killed: (\d+) / Lost: (\d+)")
FRAME = re.compile(r"\(frame (\d+)\)")


def parse_sections(text):
    parts = HEADER.split(text)
    # split yields [prefix, enemy, stamp, body, enemy, stamp, body, ...]
    rows = []
    it = iter(parts[1:])
    for enemy, stamp, body in zip(it, it, it):
        m = RESULT.search(body)
        if not m:
            continue
        result = "VICTORY" if m.group(1).startswith("VICTORY") else "DEFEAT"
        score = SCORE.search(body)
        frames = FRAME.findall(body)
        local = datetime.datetime.strptime(stamp, "%Y-%m-%d %H:%M:%S").replace(tzinfo=LOCAL_TZ)
        rows.append({
            "date": local.astimezone(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
            "kind": "ladder",
            "map": enemy.strip(),
            "enemy": enemy.strip(),
            "result": result,
            "frames": int(frames[-1]) if frames else None,
            "killed": int(score.group(1)) if score else None,
            "lost": int(score.group(2)) if score else None,
            "times_hit": None,
            "duration_s": int(frames[-1]) // 24 if frames else None,
            "errors": "?",
        })
    return rows


def main():
    with open(DETAIL, encoding="utf-8", errors="replace") as f:
        text = f.read()
    os.makedirs(DATA_DIR, exist_ok=True)
    history = os.path.join(DATA_DIR, "history.jsonl")
    rows = []
    try:
        with open(history, encoding="utf-8") as f:
            for line in f:
                line = line.strip()
                if line:
                    rows.append(json.loads(line))
    except FileNotFoundError:
        pass

    def key(r):
        return (r.get("date"), r.get("map"), r.get("result"), r.get("frames"))

    have = {key(r) for r in rows}
    added = 0
    with open(history, "a", encoding="utf-8") as f:
        for row in parse_sections(text):
            if key(row) in have:
                continue
            have.add(key(row))
            rows.append(row)
            f.write(json.dumps(row) + "\n")
            added += 1
    with open(os.path.join(DATA_DIR, "history.js"), "w", encoding="utf-8") as f:
        f.write("window.HISTORY_DATA = " + json.dumps(rows) + ";\n")
    print(f"backfill: {added} ladder rows appended ({len(rows)} total)")


if __name__ == "__main__":
    main()
