"""Post-game behavior forensics for traceless UMS maps.

While a game runs, every death already writes a DEATHWATCH block into
the log: who died, where, the full order history and the full behavior
chain history, all stamped with frames. This tool reads those blocks
back after the game and answers the two questions a human asks first:

* did the hull flap between two behaviors instead of picking one
  (alternating chains in its last 30 behaviors count as a cycle), and
* did a ranged hull stand under fire instead of walking (no move
  order in the 20 frames before it died).

Chains normalize past parens and alias attack names, so an Attack
action and an #AttackUnit order read as the single event they are -
"11-Attack" and "12-Attack" compare equal, never as two behaviors.
A frame prefix in any shape ("f654 ", "654 ", "11-", "89 74 ") never
splits a real alternation: only the message part counts.

Melee blades and workers are exempt from the stillness rule - holding
ground is their job. Cycles apply to everyone: the report names the
pair and the alternation count, a human judges the doctrine.

Usage: python3 scripts/behavior_audit.py <game.log|run.log>
  Prints ### Abnormal behavior cycles: ... and ### Abnormal stillness: ...
  lines (or "...: none"), shaped like the bot's own ### Hits taken line.
  Exit code is always 0 - this diagnoses, never fails a batch.
"""
import re
import sys
from collections import defaultdict

STILLNESS_FRAMES = 20
STILLNESS_PX = 16
CYCLE_WINDOW = 30
CYCLE_MIN_TRANSITIONS = 3

# Attack action and #AttackUnit order are one event under two names.
# ForceAttack stays distinct: it is a different leg answering a
# different question, and merging it would hide the forced-window flap.
# Order rows are legacy: current traces carry behavior classes only
# (noteOrders removed 2026-12-23), this alias still parses old traces.
ATTACK_ALIASES = {"attack", "attackunit"}

# Melee blades hold ground instead of kiting; workers are not army.
MELEE_SUBSTRINGS = ("zealot", "archon", "templar", "zergling", "ultralisk")
WORKER_SUBSTRINGS = ("probe", "scv", "drone")

FRAME_PREFIX = re.compile(r"^(?:f?(\d+)\s+)?(.+)$")
DASH_PREFIX = re.compile(r"^(\d+)\s*[-:]\s*(.+)$")
FOCUS_PREFIX = re.compile(r"^(\d+)\s+(\d+)\s+(.+)$")


def strip_frame_prefix(event):
    """Split "frame-prefixed" log text into (frame|None, message).

    "11-Attack" and "12-Attack" give (11, "Attack") and (12, "Attack"):
    the timestamp never makes two identical behaviors look different.
    """
    event = event.strip()
    m = FOCUS_PREFIX.match(event)
    if m:
        return int(m.group(1)), m.group(3).strip()

    m = DASH_PREFIX.match(event)
    if m:
        return int(m.group(1)), m.group(2).strip()

    m = FRAME_PREFIX.match(event)
    if m and m.group(1) is not None:
        return int(m.group(1)), m.group(2).strip()

    return None, event


def normalize_chain(chain):
    """Canonical chain text: strip per-event frame prefixes, alias
    attack names, keep everything else. "11-Attack" and "12-Attack"
    are one and the same Attack - the timestamp never splits a
    behavior, so strip before aliasing (both find_cycles and
    top_transitions share this)."""
    return "/".join(
        "attack" if token.strip().split("(")[0].lstrip("#").lower() in ATTACK_ALIASES else token.strip().split("(")[0]
        for token in (strip_frame_prefix(t)[1] for t in chain.split("/"))
    )


def compress(chains):
    """Collapse consecutive duplicates (change-only logs already do,
    but aliasing can create new ones)."""
    out = []
    for c in chains:
        if not out or out[-1] != c:
            out.append(c)

    return out


def find_cycles(chains):
    """Clean bidirectional runs: [(first, second, alternations)].

    Input is normalized first (idempotent), so callers may pass raw
    log chains. An alternation is one X->Y or Y->X step inside a
    maximal run over exactly two distinct values. Runs need
    CYCLE_MIN_TRANSITIONS steps with traffic both ways - a healthy
    one-sided drift stays quiet. Sorted by alternation count, most
    suspicious first. Only fires on unbroken alternation; interleaved
    rotations surface through top_transitions below.
    """
    seq = compress([normalize_chain(c) for c in chains])
    runs = []
    i = 0
    while i < len(seq):
        pair = {seq[i]}
        j = i + 1
        while j < len(seq) and len(pair | {seq[j]}) <= 2:
            pair.add(seq[j])
            j += 1
        if len(pair) == 2:
            window = seq[i:j]
            fwd = sum(1 for a, b in zip(window, window[1:])
                      if a == window[0] and b != window[0])
            bwd = sum(1 for a, b in zip(window, window[1:])
                      if a != window[0] and b == window[0])
            if fwd + bwd >= CYCLE_MIN_TRANSITIONS and min(fwd, bwd) >= 1:
                first = window[0]
                second = next(c for c in window if c != first)
                runs.append((first, second, fwd + bwd))
            i = j
        else:
            i += 1

    return sorted(runs, key=lambda r: -r[2])


def top_transitions(chains, limit=3, min_count=3):
    """Most frequent directed edges: [(src, dst, count)].

    Catches interleaved rotations a clean two-state run cannot name -
    Kite/attack -> attack -> attack/KiteAway/Kite -> ... still shows
    which two behaviors fought over the frame, most fire first. A
    healthy shoot-and-scoot cadence shows up here too; on a dead hull
    that is information, not noise.
    """
    seq = compress([normalize_chain(c) for c in chains])
    counts = defaultdict(int)
    for a, b in zip(seq, seq[1:]):
        if a != b:
            counts[(a, b)] += 1
    ranked = sorted(counts.items(), key=lambda kv: (-kv[1], kv[0][0], kv[0][1]))

    return [(a, b, n) for (a, b), n in ranked[:limit] if n >= min_count]


def is_ranged(unit_name):
    name = unit_name.lower()
    if any(w in name for w in WORKER_SUBSTRINGS):
        return False

    return not any(w in name for w in MELEE_SUBSTRINGS)


def check_stillness(unit_name, unit_id, death_frame, death_xy, trail):
    """Ranged death without moving: displacement over the last
    STILLNESS_FRAMES is below STILLNESS_PX - standing under fire,
    not dying on the run. Melee hulls and workers are exempt (holding
    ground is their job); a life too short to judge stays quiet.
    """
    if not is_ranged(unit_name):
        return None

    old = [(f, x, y) for f, x, y in trail if f <= death_frame - STILLNESS_FRAMES]
    if not old:
        return None

    f, x, y = max(old)
    import math
    moved = math.hypot(death_xy[0] - x, death_xy[1] - y)
    if moved >= STILLNESS_PX:
        return None

    return (f"{unit_name} #{unit_id} died f{death_frame}, "
            f"moved {moved:.0f}px in last {death_frame - f}f (f{f})")


class Death:
    def __init__(self, unit_name, unit_id, frame):
        self.unit_name = unit_name
        self.unit_id = unit_id
        self.frame = frame
        self.xy = None
        self.orders = []
        self.behaved = []
        self.trail = []


def parse_deaths(text):
    """Parse DEATHWATCH blocks: death, orders, behaved chains and the
    position trail.

    Blocks repeat (plain plus DEBUG-prefixed copy) - the first block
    per unit wins, repeats are identical. Returns [Death] in log order.
    """
    deaths = {}
    order = []
    for line in text.splitlines():
        at = line.find("DEATHWATCH")
        if at < 0:
            continue
        body = line[at + len("DEATHWATCH"):].strip()
        m = re.match(r"Our (\S+) #(\d+).*?\bdied f(\d+) at \[(\d+), (\d+)\]", body)
        if m:
            key = (m.group(1), int(m.group(2)))
            if key not in deaths:
                d = Death(m.group(1), int(m.group(2)), int(m.group(3)))
                d.xy = (int(m.group(4)), int(m.group(5)))
                deaths[key] = d
                order.append(key)
            current = deaths[key]
            continue
        m = re.match(r"orders:(.*)$", body)
        if m and order and not deaths[order[-1]].orders:
            deaths[order[-1]].orders = [
                (int(f), o.strip())
                for f, o in re.findall(r"f(\d+)\s+([^\s;]+)", m.group(1))
            ]
            continue
        m = re.match(r"behaved:(.*)$", body)
        if m and order and not deaths[order[-1]].behaved:
            deaths[order[-1]].behaved = [
                (int(f), c.strip())
                for f, c in re.findall(r"f(\d+)\s+([^;]+)", m.group(1))
            ]
            continue
        m = re.match(r"trail:(.*)$", body)
        if m and order and not deaths[order[-1]].trail:
            deaths[order[-1]].trail = [
                (int(f), int(x), int(y))
                for f, x, y in re.findall(r"f(\d+)\s+\[(\d+), (\d+)\]", m.group(1))
            ]

    return [deaths[k] for k in order]


def audit_text(text):
    """Full report: ### lines shaped like the bot's own end-of-game box."""
    deaths = parse_deaths(text)
    cycle_bits = []
    still_bits = []
    no_trail = bool(deaths) and all(not d.trail for d in deaths)
    for d in deaths:
        chains = [c for _, c in d.behaved[-CYCLE_WINDOW:]]
        cycled = find_cycles(chains)[:1]
        if cycled:
            first, second, n = cycled[0]
            cycle_bits.append(f"{d.unit_name} #{d.unit_id} {first}<->{second} x{n}")
        else:
            trans = top_transitions(chains)
            if trans:
                edges = ", ".join(f"{a}->{b} x{n}" for a, b, n in trans)
                cycle_bits.append(f"{d.unit_name} #{d.unit_id} [{edges}]")
        if d.xy is not None:
            still = check_stillness(d.unit_name, d.unit_id, d.frame, d.xy, d.trail)
            if still:
                still_bits.append(still)
    cycles = ("### Abnormal behavior cycles: " +
              (" | ".join(cycle_bits) if cycle_bits else "none"))
    if no_trail:
        stillness = "### Abnormal stillness: none (no position trails logged)"
    else:
        stillness = ("### Abnormal stillness: " +
                     (" | ".join(still_bits) if still_bits else "none"))

    return cycles + "\n" + stillness + "\n"


def main(path):
    with open(path, encoding="utf-8", errors="replace") as f:
        sys.stdout.write(audit_text(f.read()))


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.stderr.write("usage: python3 scripts/behavior_audit.py <game.log|run.log>\n")
        sys.exit(2)
    main(sys.argv[1])
