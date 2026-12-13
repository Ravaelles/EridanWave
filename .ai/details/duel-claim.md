# Latched duel-claim (design record, NOT implemented - waits on owner's mop-up logs)

## Frame (per rule 29)

DragZeal_v_Zeal 2026-12-13 (L k0/l5): DEATHWATCH order history alternates
Move<->AttackUnit every ~10f on dying dragoons (e.g. #116: f375
AttackUnit, f385 Move, f409 AttackUnit); the attack verdict never holds
across cooldown/margin flicker, so every frame re-derives the table and
the mill side (march label vs Attack/Volley/Travel acts) is unreadable.
The mop-up half needs the owner's behavior.log + game.log from the
winning game (asked 3x) - this file is the code shape, not the verdict.

## Invariants at stake

- I1: every frame ends in a deliberate order - today the flicker frames
  are deliberate but unconverged (alternation, not decision).
- I5: priority visible in one place - the latch must not become a second
  ladder; entry wins the existing table, the latch only holds the win.
- I8: latch with entry and release, unit-keyed through Latch, reset per
  game (PerGame like every other latch).
- I9: vote, permission and fallback stay co-located - no separate
  permission kernel with vetoes, no second writer.

## Shape (one unit when logs land)

Per-unit Latch in the dispatch seam (FightDispatcher or FightFlow):
entry = an attack verdict won the frame (first-claims unchanged);
while latched the same verdict re-issues instead of re-deriving -
no end-of-table attack fallback, no re-vote across cooldown/margin
flicker. Structural release only: target dead/gone/unseen, retreat
ordered, boarding, phase change, game reset. Open question for the
logs: a blown slowlot margin mid-latch - hold the shot (spend through,
like the finisher) or release to Away (like the veto gate)? The mill
game decides; the grind game decides nothing.

## Verdict

PROCEED on owner's winning-game logs, with its own A/B (rule 10:
mechanism first, then keep-best). Not before.
