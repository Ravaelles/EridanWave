#!/usr/bin/env python3
"""Target-split audit: how many distinct victims our squad shoots per frame.

Reads PROBE Target lines (frame, unit, target) from UMS game logs and
reports, per game, in how many sampled frames our hulls aimed at more
than one victim at once. One victim every frame is the doctrine; two
or more is split fire.

Usage: scripts/target-split.py out/ums-vs-<stamp>/4Drag_v_4Drag--*.game.log
"""
import glob
import re
import sys

files = []
for arg in sys.argv[1:]:
    files.extend(sorted(glob.glob(arg)))
if not files:
    print("no game logs matched")
    sys.exit(1)

for path in files:
    txt = open(path, encoding="utf-8", errors="replace").read()
    per_frame = {}
    for m in re.finditer(r"PROBE Target (\d+) (\d+) ([^\r\n]*)", txt):
        frame, unit, text = int(m.group(1)), m.group(2), m.group(3).strip()
        if text == "-" or text == "":
            continue
        h = re.search(r"#(\d+)", text)
        target = h.group(1) if h else text.split()[0]
        per_frame.setdefault(frame, {})[unit] = target
    frames = [fr for fr in per_frame if len(per_frame[fr]) >= 2]
    # Orders actually issued: attack #id per hull per frame (intent vs trigger).
    orders = {}
    for m in re.finditer(r"PROBE Order (\d+) (\d+) attack #(\d+)", txt):
        frame, unit, target = int(m.group(1)), m.group(2), m.group(3)
        orders.setdefault(frame, {})[unit] = target
    oframes = sorted(fr for fr in orders if len(orders[fr]) >= 2)
    osplit = sum(1 for fr in oframes if len(set(orders[fr].values())) > 1)
    omax = max((len(set(orders[fr].values())) for fr in oframes), default=0)
    split = [fr for fr in frames if len(set(per_frame[fr].values())) > 1]
    distinct_max = max((len(set(per_frame[fr].values())) for fr in frames), default=0)
    game = path.split("/")[-1]
    print(f"{game}: frames={len(frames)} split={len(split)} maxDistinct={distinct_max} | orders: frames={len(oframes)} split={osplit} maxDistinct={omax}")
    for fr in split[:8]:
        votes = per_frame[fr]
        print(f"  f{fr}: " + ", ".join(f"{u}->{t}" for u, t in sorted(votes.items())))
