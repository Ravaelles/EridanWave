# Pending orders queue (refreshed 2026-12-31)

Only open work lives here. Landed batches are removed as they
land - git log is the record (last removals: everything through
the 2026-12-31 review-fix series, commits ac6335ce2..f850fbf72).

## Live checks still owed

1. **Observer overwatch in a ladder game** - no observers were
   fielded in the recent ladder games in which it was checked.
2. **Forced corsair relocate firing live** under the restricted
   five-base pool + sticky destination (7bb490909; evidence so
   far is kernel pins, StarEngine and the Cors_v_HydraBase UMS
   spot-check).
3. **First ladder DT-vs-cannon-ring game** - the DT ring/evade
   fix stands on the StarEngine repro plus the UMS
   DT_v_Protoss spot-check (kills 0-1 -> 8); no ladder game has
   exercised it since.

## Architecture proposals (recorded, not implemented)

4. **SquadCombatSnapshot** - one memoized per-squad-per-frame
   read (medoid+eval, centroid band, local sums from centroid)
   replacing per-hull recomputation. Full rationale + migration
   steps in `combat-audit.md`. Second fruit there: unified
   destination-arrival semantics across legs.
5. **MacroLite observatory scenario** - supply/threat timeline
   through the harness (see combat-audit.md queue).
6. **Forge-vs-Observatory economics** - when a DT is confirmed
   early and Observatory is already warping,
   EmergencyCannonExtender stands down at started Observatory;
   whether the Forge-first path should ever be skipped when
   Robotics is already up is a measurement question, not yet
   implemented.
