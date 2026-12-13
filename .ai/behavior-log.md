# Focus-unit behavior log (owner order: read the order chains after every UMS batch - the flap lives in the alternation)

While a UMS game runs, `Debugging.UnitBehaviorLog` records ONE unit's decision chain on every change (`89 74 Kite/KiteAway/Kite` = frame, unit, chain) into `bwapi-data/write/unit-focus.log`. The batch copies it next to the game log as `<slug>--<i>.focus.log`. Ladder-exempt (long games, no mop-up duels to judge).

## Which unit (latched for the game)

`UnitBehaviorLog.focusOverride` (unit id) when set; otherwise the oldest land dragoon, else the oldest land warrior. Fliers never qualify.

## Controls

- `bwapi-data/write/behavior.txt`: unit ids, one per line (or `*`) - manual arming for ladder forensics or multi-unit watches, re-read every 24 frames.
- `UnitBehaviorLog.focusOverride = Some(id)`: programmatic pin for a targeted hull. Empty manual arming + UMS = auto-pick; non-UMS + empty arming = no focus log.

## Reading it (ritual: after every UMS batch, before any new code)

1. Open `<slug>--<i>.focus.log`. Tight alternations (same two chains every few frames) are flap pairs voting against each other. Name both legs.
2. March/attack interleaves (AdvanceGate vs ForceAttack, Walk vs Attack): the duel owns contact frames, so a march or a forced attack inside the duel's reach is the bug, not the dance.
3. Search/Hunt appearing mid-fight means mop-up legs own blind frames only: a walk-down through live contact donates the duel.
4. Full behavior sequences (cycle hunting): arm `bwapi-data/write/behavior.txt`, run the map, then `python3 scripts/detect-cycles.py bwapi-data/write/behavior.log [--unit ID]` - ranks which behavior pairs actually alternate per unit. No rule changes without a game first (rule 4).
