# Pending orders queue (saved 2026-12-30, context-end protection)

Everything agreed but not yet landed, in the order it was asked.
Tick off in place as each lands; do not let items evaporate.

## NEXT (asked last, implement first when resuming)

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

3. **S+B+I run** after the two items above land (standing
   instruction: run `S+B+I.sh` at the end of a work batch,
   analyze act counts, fix only obvious issues).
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
