#!/usr/bin/env python3
"""Backfill kind=ladder dashboard rows from the ladder detail log.

Parses local-ladder-detail.log sections (header line per match with
the enemy and local timestamp, then the runner output) and appends
one dashboard row per match that history.jsonl does not already
have, via the shared dashboard_append writer (locked append +
atomic snapshot). Dedupe is a MULTISET over the date-free key
(map, result, frames, killed, lost): live rows stamp match END
time while backfill stamps the header START time, so dates can
never key the match - but repeated identical matches (crash-wins
at frame 1440, 0/0) must each import once per occurrence already
present. Non-VICTORY results (DEFEAT/CRASH/UNKNOWN/timeout, and
sections that ended without a Match over line) map to DEFEAT,
matching live recording parity in ladder.sh.

Usage: python3 scripts/backfill-ladder-dashboard.py [detail-log]
Defaults follow ladder.sh env: LOCAL_LADDER_DETAIL or
$PLAYAS_DIR/local-ladder-detail.log (PLAYAS_DIR default
~/.scbw/bots/__PlayAsEridan); rows into DASHBOARD_DATA_DIR or
dashboard/data/ under this repo.
"""
import collections
import datetime
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import dashboard_append

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PLAYAS_DIR = os.environ.get("PLAYAS_DIR", os.path.expanduser("~/.scbw/bots/__PlayAsEridan"))
DETAIL = sys.argv[1] if len(sys.argv) > 1 else os.environ.get(
    "LOCAL_LADDER_DETAIL", os.path.join(PLAYAS_DIR, "local-ladder-detail.log"))
DATA_DIR = os.environ.get("DASHBOARD_DATA_DIR", os.path.join(REPO, "dashboard", "data"))

HEADER = re.compile(r"===== .*? vs (.+?) \((\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2})\) =====")
RESULT = re.compile(r"Match over: (VICTORY|DEFEAT(?: \([^)]*\))?|CRASH|UNKNOWN) vs")
SCORE = re.compile(r"Killed: (\d+) / Lost: (\d+)")
FRAME = re.compile(r"\(frame (\d+)\)")
EXIT_MARKER = "----- exit:"


def parse_sections(text):
    parts = HEADER.split(text)
    # split yields [prefix, enemy, stamp, body, enemy, stamp, body, ...]
    rows = []
    it = iter(parts[1:])
    for enemy, stamp, body in zip(it, it, it):
        m = RESULT.search(body)
        if m:
            result = "VICTORY" if m.group(1).startswith("VICTORY") else "DEFEAT"
        elif EXIT_MARKER in body:
            # Runner died before its summary block: live ladder
            # counts the same section DEFEAT - keep parity.
            result = "DEFEAT"
        else:
            continue
        try:
            # Header stamps are system-local naive time: astimezone()
            # interprets them in the host zone (no hardcoded zone).
            local = datetime.datetime.strptime(stamp, "%Y-%m-%d %H:%M:%S").astimezone()
        except ValueError:
            print(f"backfill: skipping section with bad header stamp {stamp!r}", file=sys.stderr)
            continue
        score = SCORE.search(body)
        frames = FRAME.findall(body)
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


def dedupe_key(r):
    # Date-free identity (see module docstring): a live-recorded
    # row for the same match differing only in date must dedupe.
    return (r.get("map"), r.get("result"), r.get("frames"), r.get("killed"), r.get("lost"))


def main():
    with open(DETAIL, encoding="utf-8", errors="replace") as f:
        text = f.read()
    os.makedirs(DATA_DIR, exist_ok=True)
    history = os.path.join(DATA_DIR, "history.jsonl")
    existing = dashboard_append.load_rows(history)

    # Multiset consumption: each existing ladder row cancels exactly
    # one parsed occurrence (repeated identical crash-wins import
    # once per occurrence beyond those already recorded).
    available = collections.Counter(
        dedupe_key(r) for r in existing if r.get("kind") == "ladder")
    new_rows = []
    for row in parse_sections(text):
        k = dedupe_key(row)
        if available[k] > 0:
            available[k] -= 1
            continue
        new_rows.append(row)

    if new_rows:
        dashboard_append.append_rows(new_rows, DATA_DIR)
    print(f"backfill: {len(new_rows)} ladder rows appended ({len(existing) + len(new_rows)} total)")


if __name__ == "__main__":
    main()
