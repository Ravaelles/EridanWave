# Code review: squad management + unit state (2026-12, owner order)

Scope: `Tactic/Squads/*` (Squad, MarchOrders, MarchGates, SquadTargeting,
SquadForming, Decisions/*) + unit-state dispatch (`UnitState`,
`FightPhase(Kernel)`, `FightDispatcher`, `FightFlow`). Method: full read
of the owning files, every finding either fixed below or logged with
the reason it was left alone. No behavior change ships in this unit
beyond the two noted reverts.

## Test timing (profile-tests.sh)

1844 tests, total 1.8s, average 1.0ms. One test above the 5x/0.5s bar:
`TechniqueStageGatesSuite.live storms...` 728ms - first-test
TestKit/JVM init, not the test (siblings calling the same
`seedWorld()` read 5-13ms). Whole suite stays in the default run; no
moves to a demand-only folder. Re-check if total passes 10s.

## Fixed in this unit

- `MarchOrders.outlierStandsDown` doc lied post-revert (named a
  latched duel reader that no longer exists): rewritten to the raw
  single-source truth.
- `MarchOrders.outlierLeg` doc-close formatting (`*/  private`).
- No other code touched: every candidate below stays deliberately.

## Reverted with evidence (design kept for a scoped retry)

- `OutlierRally` unified+latched rally verdict (one predicate + latch
  + spread-aware arrival): DragZeal statue gone + first win, but Drag
  kills halved twice (7, then 1 vs 11-22) and 1v1 hits up (11+6, 11+7
  vs 4+0). v2 batch tainted (0-0 degenerate game + REFUSED), v3 clean
  but inconclusive on foe-driven variance. Full revert to the raw
  single source; the design (one verdict, latch, pack-unit arrival)
  is recorded in `.ai/queue.md` for a scoped retry, not retyped here.

## Logged, not fixed (each needs a game or a design call)

1. Arrival-hold statue class: rally legs hold on arrival while the
   slide they fall back to is kill-switched - a silent hold with no
   attack. The latch release was the handover; without it the shape
   is open. Next: arrival must hand back, never pose.
2. Degenerate 0-0 standoff games (Drag_v_Zeal 4820f k0/l0, 1v1 4820f
   k0/l0): passive foe + dress holds + march Move/Hold treadmill to
   timeout, full armies starving with loaded guns. They bias every
   A/B average they land in. Next: exclude no-contact games from
   verdicts, or hunt the dress-vs-passive-foe standoff as its own unit.
3. AttackMove>Hold 82x flap (DragZeal v3 game1, our Zealot #2):
   sustained attack-move vs hold alternation. Needs a pre-change
   baseline to call it new - do not chase blind.
4. `SquadTargeting.rankForArmy` weighs two distances (centroidKey +
   vicinity) - possible double count. Needs a game showing a wrong
   pick; do not touch on reading alone.
5. `MarchGates` commented LoneMarch block: intentional owner parking
   ("re-enable by uncommenting"), git keeps it. Left.
6. `FightDispatcher` backstop builds `FightFlow.order.toMap` per frame:
   rare path (Closing unclaimed no-contact), O(9) - left.
7. `NoRetreat.reaverBrave` frame-2 IndexOutOfBounds (first sighting,
   DragZeal top-up): single sighting, other same-build games clean.
   Needs a second sighting with repro - do not fix blind (rule 4).
8. Corner cooldown-window trap (1v1 (13,50): planted volley mauled 7
   hits over 70f while Kite/Volley owned): plant timing vs corners is
   a separate unit from destination stability. Owner call.
9. Rally arrival band: legs still arrive on the absolute 3 tiles while
   the (reverted) latch measured pack units - if the latch returns,
   the legs must read the same band or arrival disagrees with release.
