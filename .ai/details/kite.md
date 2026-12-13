# Kite doctrine (evidence + live read guide)

LIVE 2026-12-13 (restored after the core-cut comparison game): KiteDuelStage dispatches again - kernels + stage stay tested as the spec; the pre-cut doctrine lives in git history.

- UMS endgame (`NoRetreat.umsEndgame`): past ten seconds a unit with
  nothing in range holds instead of withdrawing - duels keep the skim
  vote.
- Death log (`DeathWatch.watches`): micro maps dump frame, unit and
  last orders on every warrior death; first-dragoon-dead frame judges
  kite and dress on 14v16.
- 1DragWounded regressed post-audit (was ~50/50, now losing with k0):
  open item with evidence in the queue; the kite kernel itself still
  pins the doctrine in `WoundedDuelSuite`.

## Vetoed-holds-yield (REVERTED 2026-12-13, void A/B - design record for a scoped retry)

Mechanism (DragZeal_v_Zeal L k0/l5): 143 blocked dragoon episodes,
deaths standing with loaded guns, KiteHold<->KiteAway flap. Fix:
KitePosture.hold StandDown branches (holdsFire/holdsVolley/rim) and
the holdsCoolingFormation call site yield vetoed frames to Away (I2:
the veto names Away as fallback); dying spend-first untouched, fresh
plant/duel maps untouched. Suite red-first (3 failed pre-fix), full
suite green post-fix. A/B void: WITH DragZeal 0-2 k1/l10 + ZealDrag
0-3 k15/l27 vs WITHOUT DragZeal 0-3 k4/l15 + ZealDrag 0-3 k9/l27 -
both variants lose everything on a map won 2-0 that afternoon on the
same WITHOUT tree; NOATTACH mid-WITH sick-boxed the comparison.
Stand-die deaths leaned 1 (WITH) vs 5 (WITHOUT), unjudged. Retry on a
healthy box 2026-12-13, DragZeal 3+3: WITH 0-3 k1/l15 stand-dies 5 vs
WITHOUT 0-3 k4/l15 stand-dies 5 - lean evaporated, kills favor WITHOUT.
WITHOUT kept (best-kept-wins); gate closed, design stays for the
record only.
