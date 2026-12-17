#!/usr/bin/env python3
"""Decision-writer audit (owner order): every typed UnitDecision
case lists its writers in src/, so a second writer of one
decision is findable by script instead of by reading. Also
counts the remaining string act("...") sites - the migration
debt of unmigrated legs. Destination writers are trend-gated:
the .forceTo( count in src/Micro + src/Tactic may only shrink
(a new destination writer must retire an old one or argue the
baseline up in the same commit). Run:
python3 scripts/decision-audit.py
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DECISION_FILE = ROOT / "src/Micro/Actions/UnitDecision.scala"
SRC = ROOT / "src"
DESTINATION_DIRS = [ROOT / "src/Micro", ROOT / "src/Tactic"]
# Baseline 2026-12-18 (P2): shrink-only trend gate, see docstring.
# Raised 66 -> 68 by the DTAvoidCannon unit: its step-out and
# ring-slide are the owning seam for cannon-ring movement.
FORCE_TO_BASELINE = 68


def cases():
    text = DECISION_FILE.read_text()
    return re.findall(r"case object (\w+)", text)


def main():
    names = cases()
    if not names:
        print("no cases parsed", file=sys.stderr)

        return 1

    scala_files = [p for p in SRC.rglob("*.scala")
                   if p != DECISION_FILE and "/test/" not in str(p)]
    hits = {name: [] for name in names}
    string_acts = 0
    force_tos = 0
    for path in scala_files:
        text = path.read_text(errors="ignore")
        rel = path.relative_to(ROOT)
        in_destination_dirs = any(path.is_relative_to(d) for d in DESTINATION_DIRS)
        for lineno, line in enumerate(text.splitlines(), 1):
            for name in names:
                if f"UnitDecision.{name}" in line:
                    hits[name].append(f"{rel}:{lineno}")
            if '.act("' in line:
                string_acts += 1
            if in_destination_dirs and ".forceTo(" in line:
                force_tos += 1
    for name in names:
        sites = hits[name]
        print(f"{name}: {len(sites)} writer(s)")
        for site in sites:
            print(f"  {site}")
    print(f"string act sites remaining (migration debt): {string_acts}")
    print(f"destination writers (.forceTo sites in Micro+Tactic): {force_tos} (baseline {FORCE_TO_BASELINE})")
    if force_tos > FORCE_TO_BASELINE:
        print(f"FAIL: destination writers grew past baseline {FORCE_TO_BASELINE}: "
              "retire an old forceTo site or argue the baseline up in this commit",
              file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
