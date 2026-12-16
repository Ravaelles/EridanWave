#!/usr/bin/env python3
"""Decision-writer audit (owner order): every typed UnitDecision
case lists its writers in src/, so a second writer of one
decision is findable by script instead of by reading. Also
counts the remaining string act("...") sites - the migration
debt of unmigrated legs. Run: python3 scripts/decision-audit.py
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DECISION_FILE = ROOT / "src/Micro/Actions/UnitDecision.scala"
SRC = ROOT / "src"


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
    for path in scala_files:
        text = path.read_text(errors="ignore")
        rel = path.relative_to(ROOT)
        for lineno, line in enumerate(text.splitlines(), 1):
            for name in names:
                if f"UnitDecision.{name}" in line:
                    hits[name].append(f"{rel}:{lineno}")
            if '.act("' in line:
                string_acts += 1
    for name in names:
        sites = hits[name]
        print(f"{name}: {len(sites)} writer(s)")
        for site in sites:
            print(f"  {site}")
    print(f"string act sites remaining (migration debt): {string_acts}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
