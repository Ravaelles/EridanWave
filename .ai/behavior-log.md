# Focus-unit behavior log (living doc, owner order: analyze the order
chains after every UMS batch - the flap lives in the alternation)

## What it is

While a UMS game runs, `Debugging.UnitBehaviorLog` records ONE unit's
decision chain on every change (`89 74 Kite/KiteAway/Kite` = frame,
unit, chain) into `bwapi-data/write/unit-focus.log`. The batch copies
it next to the game log as `<slug>--<i>.focus.log`. Ladder-exempt
(long games, no mop-up duels to judge).

It answers the owner's question directly: which behaviors take control
of our hull, in which order, and which pairs alternate every frame.
A healthy duel reads as a slow cadence (Volley/KiteAway/Kite for tens
of frames, then Kite/Volley, then back). A flap reads as a tight
alternation (AdvanceGate/ForceAttack every 2-4 frames, or
Walk/Search/Hunt ping-pong).

## Which unit

Auto-pick, first frame that needs it, latched for the game:

1. `UnitBehaviorLog.focusOverride` (unit id) when set - targeted
   forensics on one hull.
2. Otherwise the oldest land dragoon (lowest id among alive own
   Dragoons) - the UMS duels belong to dragoons.
3. Otherwise the oldest land warrior - mirrors and mixes still follow
   one hull all game.

Fliers never qualify (scouts, observers and shuttles own no duels).

## Controls

- `bwapi-data/write/behavior.txt`: unit ids, one per line (or `*`).
  Non-empty file wins over everything: manual arming for ladder
  forensics or multi-unit watches, editable mid-game (re-read every
  24 frames). This is the old `BehaviorLog` full-trace switch - the
  focus log is its UMS auto-pilot, both write every game.
- `UnitBehaviorLog.focusOverride = Some(id)`: programmatic pin for a
  targeted hull. Sticky for the session (reset clears only the
  auto-pick).
- Empty manual arming + UMS = auto-pick. Non-UMS + empty arming =
  no focus log (ladder stays quiet).

## Reading it (ritual: after every UMS batch, before any new code)

1. Open `<slug>--<i>.focus.log` next to the game log.
2. Look for tight alternations (same two chains every few frames) -
   each is a flap pair voting against itself. Name both legs.
3. Look for march/attack interleaves (AdvanceGate vs ForceAttack,
   Walk vs Attack): the duel owns contact frames, so a march or a
   forced attack inside the duel's reach is the bug, not the dance.
4. Look for Search/Hunt appearing mid-fight (mop-up legs own blind
   frames only): a walk-down through live contact donates the duel.
5. No rule changes without a game first (rule 4): the log names the
   pair, a red-first suite pins the gate, the next batch judges it.
