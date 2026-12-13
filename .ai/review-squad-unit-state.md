# Code review: squad management + unit state (2026-12, owner order)

Scope: `Tactic/Squads/*` + unit-state dispatch (`UnitState`, `FightPhase(Kernel)`, `FightDispatcher`, `FightFlow`). Full read of the owning files; every finding fixed below or logged with the reason it was left alone. No behavior change in this unit beyond the two noted reverts.

## Test timing (profile-tests.sh)

2052 tests, green 2026-12-13. First-test JVM init dominates; whole suite stays in the default run. Re-check if total passes 10s.

## Fixed in this unit

- `MarchOrders.outlierStandsDown` doc lied post-revert: rewritten to the raw single-source truth.
- `MarchOrders.outlierLeg` doc-close formatting.

## Reverted with evidence (design kept for a scoped retry)

- `OutlierRally` unified+latched rally verdict: DragZeal statue gone + first win, but Drag kills halved twice and 1v1 hits up. Full revert; design recorded in `.ai/details/outlier-rally.md` for a scoped retry (compactness gate + fresh A/B). Retry shipped 2026-12-13 as `rallyHeld` + `packCompact` 8.0; remainder in queue item 9.

## Logged (item 1 fixed 2026-12-13, rest need a game or a design call)

1. FIXED 2026-12-13 (rallyHeld arrival handover): rally legs held on arrival while the slide they fell back to was kill-switched - an arrived hull now falls through to the duel instead of posing.
2. Degenerate 0-0 standoff games (Drag_v_Zeal 4820f k0/l0): passive foe + dress holds + march Move/Hold treadmill to timeout. Exclude no-contact games from A/B verdicts; hunt the dress-vs-passive-foe standoff as its own unit.
3. AttackMove>Hold 82x flap (DragZeal v3 game1, our Zealot #2): needs a pre-change baseline before calling it new - do not chase blind.
4. `SquadTargeting.rankForArmy` weighs two distances (centroidKey + vicinity) - possible double count. Needs a game showing a wrong pick; do not touch on reading alone.
5. `MarchGates` commented LoneMarch block: intentional owner parking ("re-enable by uncommenting").
6. `FightDispatcher` backstop builds `FightFlow.order.toMap` per frame, rare path (Closing unclaimed no-contact): left.
7. NoRetreat.reaverBrave frame-2 IndexOutOfBounds (single sighting): needs a second sighting with repro - do not fix blind (rule 4).
8. Corner cooldown-window trap (1v1 (13,50)): plant timing vs corners is a separate unit from destination stability. Owner call.
9. Rally arrival band: legs still arrive on the absolute 3 tiles while the (reverted) latch measured pack units - if the latch returns, the legs must read the same band.
