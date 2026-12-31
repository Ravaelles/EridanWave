# Pending orders queue (refreshed 2026-12-31)

Only open work lives here. Landed batches are removed as they
land - git log is the record (last removals: everything through
the 2026-12-31 review-fix series, commits ac6335ce2..f850fbf72).

## Live checks still owed

1. **Carrier must-attack / widened vuln trigger live** - no
   carriers were fielded in the verification games run since
   the fix (kernel pins + code path only); first carrier game
   (owner trace f17748 pattern) closes it.

Closed 2026-12-31 on trace evidence: observer overwatch
(ObserverOverwatch acts in Iron games), forced corsair
relocate under the pool+sticky jar (Steamhammer trace),
DT-vs-cannons (DTBuildingShell 1183 acts in the BetaStar
trace; ring latch itself still StarEngine-only).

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
