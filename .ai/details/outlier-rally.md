# Outlier rally, unified + latched (RETRY SHIPPED 2026-12-13 as rallyHeld + packCompact 8.0; remainder in queue item 9)

Status: first revert recorded below; the retry shipped 2026-12-13 (compactness gate + arrival handover live in SquadRally). What remains is queue item 9b-d (attack consensus, zealot-dragoon split, old-code audit).

## Problem (DragZeal_v_Zeal, owner observation)

`RallyingToPack` (march leg `rallyOutlier`) and `CoolingSlide` (terminal
`CoolingSlideDuelStage`) voted the rally home under different guards and
the hull stood down between them - arriving, holding, never attacking.
Repro: unit chain `GuardBreak/RallyingToPack/CoolingSlide`, then silence
until a standing death.

## Design (one verdict + one latch)

- One predicate for all readers (march leg, kite verdict, safety,
  brawl, terminal): templar/observer/mateless/withdrawn never rally,
  otherwise the march outlier vote.
- One latch on the commitment: fires on the vote, holds through the
  contact-edge flicker, releases on arrival (3 tiles), withdraw, or
  spread-aware arrival (inside the mates' median spread).
- Arrival hands back: an arrived hull falls through to the duel
  instead of holding (no latch needed for this half).

## A/B history

- v1 (absolute 3-tile arrival): DragZeal statue gone + first win, but
  Drag kills halved twice (long walks home veto the kite on spread
  packs) and 1v1 hits up. Reverted.
- v2 (spread-aware arrival): Drag kills recovered to 22 (top band),
  then 1 on the identical code the next batch (foe variance dominates).
  Reverted with v1 (same commit).

## Retry recipe

Scope the commitment to packed packs (compactness gate), keep the
arrival handover (proven: no statues in 3 batches since), fresh A/B
x2 on DragZeal + Drag + 1v1.
