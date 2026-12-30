# Pending orders queue (saved 2026-12-30, context-end protection)

Everything agreed but not yet landed, in the order it was asked.
Tick off in place as each lands; do not let items evaporate.

## NEXT

0. ~~**Reaver pristine + tank hug + vulture ban + Fight logging + cannon spacing/air response**~~ DONE 2026-12-30 (commits 926eb15ae..d06394be8; 667 tests + smoke PASS).
0b. ~~**ScoutPressureDepot + PvTWallIn rename/re-gate + StarEngine repro**~~ DONE 2026-12-30 (2c7116ab7; diagnosis: completed-bunker + 50-tile + natural-choke gates stacked shut).
0c. ~~**FormationExempt single home; DT out of Retreat/WalkToSlot/WalkYield/Stealth**~~ DONE 2026-12-30 (2604ed58e; StarEngine DarkTemplarCannonLoopSuite; root cause was Stealth's generic Retreat overwriting the cannon-ring slide).
0d. ~~**S+B+I verification run**~~ DONE 2026-12-30: 0W/3L, zero errors; HugTank fired 391x (Iron), ScoutPressureDepot fired, cannons 1-2/base; no DTs were fielded in any of the three games, so the DT fix stands on the StarEngine repro only - first live DT-vs-cannons game is still owed.

1. ~~**Scout/BlockConstruction HP gate**~~ DONE 2026-12-30 (Scout.scoutAllowedApplies, worker totalHp>15) — do not perform Scout or
   BlockConstruction when `worker.totalHp <= 15`. Kernel +
   seams in `Micro/Actions/Scouting/Scout.scala` (allowed) and
   `BlockConstruction.scala` (allowed). Combat scouts unaffected
   (gate is worker-scoped).
2. ~~**Natural-base cannon cap (anti-vulture)**~~ DONE 2026-12-30 (MacroCounting.naturalCannonTargetCap in buildDefensesAtBase, <=1 below 120 supply) — at the natural
   base, do not build more than 1 Photon Cannon for vulture
   defense unless `supplyUsed >= 120` (HaoPan match built 2 early).
   Find the cannon builder (`buildCannonsAt*` / cannon target
   counting in MacroCounting.cannonTargetForBase) and cap the
   natural-base target at 1 below 120 supply. Kernel-test the cap.

## Verification pending

3. ~~**S+B+I run**~~ DONE 2026-12-30 (2W/1L earlier series; latest series 0W/3L, no errors, no mechanism link found in traces - single-game variance).
4. **Live checks still open:** observer overwatch (no observers
   fielded in recent ladder games), DT-vs-turret priority
   (fired 3x in the Iron win), forced corsair relocate (fired
   in kernel/StarEngine only - no corsairs fielded lately).

## Architecture proposals (recorded, not implemented)

5. **SquadCombatSnapshot** — one memoized per-squad-per-frame
   read (medoid+eval, centroid band, local sums from centroid)
   replacing per-hull recomputation. Full rationale + migration
   steps in `combat-audit.md`. Second fruit there: unified
   destination-arrival semantics across legs.
6. **MacroLite observatory scenario** — supply/threat timeline
   through the harness (see combat-audit.md queue).
7. **Forge-vs-Observatory economics** — when a DT is confirmed
   early and Observatory is already warping, EmergencyCannonExtender
   now stands down at started Observatory; whether the Forge-first
   path should ever be skipped when Robotics is already up is a
   measurement question, not yet implemented.
