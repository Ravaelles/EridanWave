# Minimal-core simplification (owner order 2026-12-18): freeze inventory

Goal: absolutely minimal combat-unit management. Keep only:
retreat, KiteAway, Engage (basic attacking + target picking),
army posture by strength, and ALL dedicated unit brains
(Reaver/Shuttle, Observer/detectors, Dark Templar, Corsair,
Carrier, Arbiter, HT storms). Everything else in the generic
combat/march stack is a deletion candidate, removed phase by
phase (each phase a green commit; games only on owner order).

Shape reference: EriWave2 (`/sc-ai/EriWave2/`, PurpleWave
lineage) - one Fight chain, one 9-technique machine
(Aim/Walk/Dodge/Excuse/Abuse/SuperKite/Scavenge/Fallback/Flee/
Fight), one FightOrFlee row table. We adopt the SHAPE inside
the current tree instead of transplanting files (API diverged:
intent vs squadIntent, Action chain vs BehaviorStage dispatch;
a transplant rewrites the whole micro test pyramid).

## Keep - core (the minimal spine)

| Piece | Home today | Role in minimal core |
|---|---|---|
| Posture gate | `Tactic/Squads/Decisions/ClusterPosture` (`armyStrengthPosture` 300/260, `mainChokeHold` PvZ 215/4) | The single posture seam. Fight above 300, hold anchor at/below 260, latch between; PvZ main-choke hold until 215 + 4 combat units. |
| Posture composition | `Tactic/Squads/attack/SquadAttack` (posture assignment, DT pin, PvZ pin, forceWithdraw) | Shrink to: gate -> pins -> forced withdraw. Force-vote zoo deleted in phase 4. |
| EngageCore | NEW `Micro/Actions/Combat/Decisioning/Combat/Shared/EngageCore` (phase 1) | One stage: pick (existing target ladder/`matchups` + `canAttack`) -> Shoot (in reach, loaded) / Chase (out of reach or fleeing) / Kite (cooling ranged ground, delegates KiteAway) / Pass. |
| Target picking | `Micro/Targeting/*` ladder (`Target`, `NearestShot`, suicide ladder via `SuicideMission.held`) | Kept as the pick seam; EngageCore reads nearest hittable today, ladder adoption in phase 2. |
| KiteAway | `Combat/Kite/KiteAway/*` (`KiteAwayBehavior`, `AsDragoon`, `Place`) | Untouched; EngageCore delegates cooling ranged hulls here. |
| Retreat | `Combat/Maneuvering/Retreat.scala`, `Withdraw.scala`, `RetreatHome` anchors | Personal flee + squad withdraw chain (home anchor). |
| Movement | `Tactic/Squads/MarchTerminus` (fallback walk to focus/anchor/home) | The only locomotion left after phase 3: walk the terminus. |
| Formation/Dress fallback | `Decisioning/Combat/Dress/*` gaits + march `dressLeg`/`drillSlot` (crescent slots via `ApproachEnemyFormation`), `ForceRallyToPackBehavior` (CoherePack) | KEPT as the final fallback (owner order 2026-12-18): when nothing else executes - no EngageCore victim, no march order, no retreat - the hull dresses to its formation slot instead of standing idle. Below EngageCore/KiteAway/Retreat in every phase; phase 3 deletes the OTHER march legs around it, never this layer. |
| TopPriority minimum | `AvoidStorm`, `DefendBaseFromDT` | Survival/home-defense reflexes above EngageCore. |

## Keep - dedicated brains (untouched, all races' unit gods)

- `Micro/Actions/Protoss/DarkTemplar/*` (BeDarkTemplar, Evade,
  Pursuit, Bravery, Escort, Raid/Leash, StaticPush/Standoff,
  `DTAvoidCannon`, SpiderMineSniping)
- `Micro/Actions/Protoss/ReaverShuttle/*` (BeReaver, BeShuttle,
  ferry/pair/board machinery)
- `Micro/Actions/Protoss/Detector/*` (BeDetector, spread,
  ObserverScout/TemplarFollow/Overmind)
- `Micro/Actions/Protoss/Carrier/*`, `Arbiter/BeArbiter`,
  `Air/BeFlier`, corsair hunt/flee behaviors
- `Micro/Actions/Protoss/Dragoon/*` (CarrierHunt, Brave,
  Fallback, PackStand, PvpRetreat - unit-specific, keep)
- `Micro/Actions/Combat/Spells/Protoss/*` (PsionicStorm,
  SuicidePsionic, Feedback, Maelstrom, Stasis, MindControl,
  DisruptionWeb) + `Decisioning/Actions/{Cast,Follow,Root}`
- `Micro/Actions/Combat/Maneuvering/Stealth.scala` (cloaked own
  units' safety - dedicated, keep)

## Delete candidates (by phase)

Phase 2 (Engage zoo -> EngageCore): `Engage/{FormationDuelStage,
CoolingSlideDuelStage, ContainFireStage, ForcedAttackDuelStage,
ClusterRejoinStage, PursuitLatch, DuelGate, AdvanceGate,
BreakFormation, EngagementAudit, EngagementTail}` stock logic;
`Close/{DragoonCarrierBehavior}` folds into dedicated keepers;
`Shared/{AlwaysAttackInRange, StandingSwing}` covered by
EngageCore Shoot/Chase.

Phase 3 (movement): `Tactic/Squads/MarchLegs` other legs (616
lines, ~15 legs incl. DT-follow, templar escort, assemble,
outlier, join, homing), `MarchLabels` leg census for deleted
legs, `Decisions/MarchDress` drill kernels beyond the dress
fallback itself. NOT deleted (owner order 2026-12-18): the
Formation/Dress fallback layer - `Dress/*` gaits, march
`dressLeg`/`drillSlot`, `ForceRallyToPackBehavior` (CoherePack)
and `PackCohesion` verdicts stay as the last resort when no
other leg executes. `ClusterRejoinBehavior`/`ZealotLeashBehavior`
judged per-phase against that fallback role.

Phase 4 (posture, executed scope): force-vote zoo in
SquadAttack deleted (NoTankAttack/StrongMarch/ToothlessMarch/
static-push/PvZPressure Fight votes + DragoonRoaming Regroup
vote - the gate and sim band in `next()` are the only Fight
writers left; forced withdraw + DT/PvZ pins compose above).
The sim-band body of `ClusterPosture.next` below the gate is
KEPT: it is the whole posture stack for gate-off matchups
(PvT per owner exemption, UMS, baseless). `MotionVerdict`/
`EngageAdvance` layers stay until their readers collapse in
phase 5 cleanup.

Phase 5 (executed scope): WallIn CLAIM removed from
TopPriorityStage (the verdict object and its `active()`
consultations in FightOrFlee/RetreatVote/march stay for a
possible graft-back; wall chew falls to EngageCore). The
seven unwired stage files (Aim/DragoonStand/Volley/KiteDuel/
Close/ForcedAttack/ContainFire) moved to `src-unused/`
(core-cut precedent) with their gate tests trimmed to the
survivors. KEPT against the first draft, deliberately:
`AlwaysAttackInRange` + `StandingSwing` (cross-phase in-range
shooters - EngageCore is phase-bound by the state-exclusive
dispatch and cannot cover Advancing/Idle frames) and
`AvoidLurkers` (no dodge step exists in EngageCore to fold
into). Remaining Decisioning files beyond the spine are
phase-6 cleanup, gated on the S+B+H validation series.

## Decision points flagged (defaults chosen, revisit at phase gate)

- WallIn: DELETE (phase 5 default). Re-add later only if ladder
  shows wall chew regressing - git history holds the verdict.
- Cohesion (CoherePack/medoid): KEEP as part of the
  Formation/Dress fallback (owner order 2026-12-18: when
  nothing else executes, the hull dresses/ralies instead of
  standing idle). Revisit only with ladder evidence.
- DT-follow/templar escort march legs: DELETE (dedicated DT
  brain stays; escort was posture polish).
- AvoidLurkers: fold, don't keep as own leg.

## Verification gates (every phase)

Kernel suite red-first for new seams; affected StarEngine
suites rewritten for survivors only; full base green; jar
rebuild + one commit per phase; S+B+C triples only on explicit
owner order at phase boundaries.
