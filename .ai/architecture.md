# Architecture consensus

New code follows this file; it outranks local habits. (Pruned from the
f/step-a knowledge base on transfer: the long decision-audit map of
the abandoned architecture lives on branch `f/dropped-messy-2026` in
the EriWave2 folder - consult it for how the old solution looked,
never port it blindly.)

## 1. Squad WHERE, unit HOW

- Squad: destination, continuity, roles - vicinity, latch, centroid,
  scouts, bombs (missions).
- Unit: execution in contact - duels, cooldowns, holds, boarding.
- Cluster concepts (centroid, latch, shared targets) live only at
  squad level.

## 2. Arbitration: first-claims chain

Ordered behaviors, first claim wins (`Fight.perform` order is the
table). One narrow seam per phase over pure suite-pinned kernels. No
second ladder re-orders the table.

## 3. Override contract (unit over squad)

The unit brain may redirect iff it takes targets (preferring the
squad's own), makes a bounded local adjustment (holds, dances,
offsets), or runs an explicit time-boxed scout task with a staleness
gate. Never widen the search to a farther/staler target. Best case:
the unit never touches destination at all.

## 4. Testability

Branch with 2+ thresholds -> pure function with a suite. Game-coupled
reads go through thin seams. (Plain-data views like PairArbiter and
MacroLite are old-branch Tier 1/2 - not in this tree; here kernels
live beside their callers, e.g. the SquadDarkTemplar object.)
StarEngine suites mirror seams - when a seam moves, its pilot moves
in the same commit, or the scenario is deleted with the behavior.

## 5. Layer guide

Gameplan (tech/army) -> squad activity (where) -> unit behavior
(how) -> missions (multi-unit jobs with locks, drops only).
`Be*` = dispatched Actions, `*Behavior` = engage helpers.

## 6. New behavior = verdict first, then object + dispatch line

Ancestor idiom on this tree: one brain/technique per decision inside
an existing execution slot (Fight chain keyed by victim class), the
`UnitBehavior` marker where it issues orders. Every addition passes
the doctrine gate first (conventions rule 29): frame, invariants,
PROCEED/REDIRECT/REFUSE.

## Load-bearing invariants (owner order: the rules PurpleWave never
wrote down, so refactors preserved the parts and broke the whole)

1. **Every frame ends in a deliberate order.** No unclaimed frames:
   a declined frame is a verdict, and a verdict names feet + gun.
   The dispatch default for "nobody claimed" is a fight posture
   (hold/shoot/close), never a march, dress, or stale-order drift.
2. **A veto is a pair: condition plus fallback.** Every gate that
   says "no" names who owns the stolen frames, decided from the same
   sight picture, in the same place. A bare `Declined` with no owner
   is a hole, not a decision.
3. **Shooting permission lives with the shot.** A loaded gun with a
   hittable victim gets an order on the same frame from the same
   leg - never from a separate permission kernel with vetoes, never
   two frames later, never from a march leg that happens to pass by.
4. **Designation and firing solution share one vintage.** "Hittable"
   and "designated" never disagree: no geometric epsilon, margin, or
   crowd veto between seeing a victim in range and being allowed to
   shoot it, unless the veto's fallback spends the volley itself.
5. **Priority is visible in one place.** The dispatch table reads top
   to bottom, first claim wins, fallthrough default explicit. No
   second ladder, bus, or latch re-orders the table behind its back.
6. **One verdict per question.** Retreat, motion, targeting: a
   single object owns it and every reader obeys. A new vote-holder
   merges into the existing one instead.
7. **No movement without a movement owner.** Feet are written by the
   march (terminus), a formation slot, or an explicit duel close -
   never by pipeline position, never by a stale order nobody
   refreshed.
8. **Hysteresis lives in `Latch`.** Every threshold ships entry and
   release; unit-keyed holds go through `Latch`, never a fresh map.
9. **Kernels stay pure, decisions stay co-located.** Split
   computation freely (pure kernels with suites); never split one
   decision across layers - the vote, its permission, and its
   fallback live together, or the frame falls between them.
10. **Best kept wins; single reps decide nothing.** Behavior changes
    ship A/B-tested on batches, keepers decided on W-L plus kills
    plus mechanism - never on one game, never on a void-by-mechanism
    batch.
