#!/usr/bin/env python3
"""Shared dashboard history writer (one home for append + snapshot).

All dashboard producers (ladder.sh live rows, backfill, and the
snapshot refresh in dashboard-record.sh / ums-batch.sh) go through
here so the policies cannot drift apart:

- history.jsonl is append-only; corrupt lines are skipped with a
  stderr warning, never fatal (one bad line must not kill recording
  for every later match).
- history.js is rewritten atomically (unique temp in the same dir +
  os.replace) under an exclusive flock on .history.lock around the
  whole read-append-snapshot cycle, so concurrent writers cannot
  lose each other's rows or leave a truncated snapshot.

Usage:
  dashboard_append.py append          # row from DASH_* env vars (ladder.sh)
  dashboard_append.py snapshot        # rewrite history.js from jsonl

Data dir: DASHBOARD_DATA_DIR env or <repo>/dashboard/data.
"""
import fcntl
import json
import os
import sys
import tempfile

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DATA_DIR = os.environ.get("DASHBOARD_DATA_DIR", os.path.join(REPO, "dashboard", "data"))


def load_rows(history_path):
    """Tolerant jsonl load: dict rows only, corrupt lines counted."""
    rows = []
    bad = 0
    try:
        with open(history_path, encoding="utf-8") as f:
            for line in f:
                line = line.strip()
                if not line:
                    continue
                try:
                    row = json.loads(line)
                except json.JSONDecodeError:
                    bad += 1
                    continue
                if not isinstance(row, dict):
                    bad += 1
                    continue
                rows.append(row)
    except FileNotFoundError:
        pass
    if bad:
        print(f"dashboard: skipped {bad} corrupt history line(s)", file=sys.stderr)
    return rows


def write_snapshot(rows, data_dir):
    fd, tmp = tempfile.mkstemp(dir=data_dir, prefix=".history.js.tmp.")
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as f:
            f.write("window.HISTORY_DATA = " + json.dumps(rows) + ";\n")
        os.replace(tmp, os.path.join(data_dir, "history.js"))
    except BaseException:
        try:
            os.unlink(tmp)
        except OSError:
            pass
        raise


def append_rows(new_rows, data_dir=DATA_DIR, dedupe_key=None):
    """Locked read-append-snapshot cycle for a batch of new rows.

    dedupe_key (review fix M24): when given, dedupe is evaluated
    INSIDE the lock as a multiset over existing rows - each existing
    row cancels exactly one incoming row with the same key, so
    concurrent writers cannot both pass a stale check and duplicate
    a match (and repeated identical matches still import per
    occurrence). Returns (all_rows, appended_count)."""
    import collections
    os.makedirs(data_dir, exist_ok=True)
    history = os.path.join(data_dir, "history.jsonl")
    lock_path = os.path.join(data_dir, ".history.lock")
    with open(lock_path, "a", encoding="utf-8") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        rows = load_rows(history)
        appended = []

        def safe_key(r):
            # Unhashable keyed fields (hand-edited history with a
            # list/dict in map/date/frames...) must not crash the
            # locked write: they bucket to None = always append.
            try:
                k = dedupe_key(r)
                hash(k)
                return k
            except Exception:
                return None

        if dedupe_key is not None:
            available = collections.Counter(safe_key(r) for r in rows)
            for row in new_rows:
                k = safe_key(row)
                if k is not None and available[k] > 0:
                    available[k] -= 1
                    continue
                appended.append(row)
        else:
            appended = list(new_rows)
        with open(history, "a", encoding="utf-8") as f:
            for row in appended:
                f.write(json.dumps(row) + "\n")
        rows.extend(appended)
        write_snapshot(rows, data_dir)
    return rows, len(appended)


def snapshot_only(data_dir=DATA_DIR):
    os.makedirs(data_dir, exist_ok=True)
    lock_path = os.path.join(data_dir, ".history.lock")
    with open(lock_path, "a", encoding="utf-8") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        write_snapshot(load_rows(os.path.join(data_dir, "history.jsonl")), data_dir)


def _num(name):
    v = os.environ.get(name, "")
    return int(v) if v.isdigit() else None


def row_from_env():
    import datetime
    return {
        "date": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "kind": "ladder",
        "map": os.environ["DASH_ENEMY"],
        "enemy": os.environ["DASH_ENEMY"],
        "result": os.environ["DASH_RESULT"],
        "frames": _num("DASH_FRAMES"),
        "killed": _num("DASH_KILLED"),
        "lost": _num("DASH_LOST"),
        "times_hit": None,
        "duration_s": _num("DASH_DURATION_S"),
        "errors": "?",
    }


def main(argv):
    mode = argv[1] if len(argv) > 1 else "append"
    if mode == "append":
        append_rows([row_from_env()])  # live ladder rows: no dedupe key (one row per finished match)
    elif mode == "snapshot":
        snapshot_only()
    else:
        print(f"dashboard_append: unknown mode {mode!r}", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
