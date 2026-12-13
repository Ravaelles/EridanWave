# Behavior contract (rule 3)

Every unit behavior inherits `Micro.Actions.BehaviorContract` and defines all four — kinds (`appliesToUnit`), races (`appliesToRaces`), entry (`enterCondition`), release (`exitCondition`). No defaults: forgetting one does not compile. The dispatch template consults all four before `execute`/`perform`, latching enter/exit per unit.

Migration: enter mirrors the PRIMARY head gate with pure unit reads (weaker-or-equal changes zero frames); exit starts as `!enterCondition` and widens into hysteresis only with a game showing the flap. No Probe notes inside enter/exit. New behaviors write all four from day one.

Exempt by design: pure movers (feet only) and pure kernels (suite-pinned deciders) — legs execute, kernels decide.

## Status (migrated 2026-12-01, registry green 2026-12-01)

- Stages (12 live of 32, core-cut 2026-12-12): 19 parked in src-unused/ (Hunt/Kite/Close extras/dodge family/Abuse/AlwaysAttack/Potshot/Rearguard/StaticKeepOff/SlotReturn/ZealotRetreat/ZealotLeash), CooldownToSlot dormant-unlisted; all Protoss; enter = appliesToUnit, exit = !enter.
- Actions (76): all four members; Terran/Zerg keep theirs, Protoss narrows, generic stays {P,T,Z}. TargetedSpell carries for its 11 heirs.
- Run-objects (Behaviors/ + Maneuvering): declared; the template reads each stage's own four. Shared cross-reads: huntLatched (Walk), outlierHold (drill spread, march legs, duel gate), Motion/RetreatVerdict buses. Per-leg latch wiring lands with the game that proves it (rule 4).
- Registry gate (`BehaviorContractRegistrySuite`): no raw controller in unit-control packages. Contracted: BehaviorContract/Action/Stage/Spell/Squad/Mission bases (Squad base carries 4 universal members for all squads and missions; Drop mixins extend without new members). Writers (26 + 3 buses) carry universal true/true/!enter. Readers (112) exempt with reason; pure kernels and verdict DTOs (72) exempt as pure. Stale entries fail. Combat folder closed per class; Decisioning follows Vertical Slice Architecture: root holds only `BehaviorStage`, slices own their concept (`Combat` duel + vocabulary, `Formation` line + approach/standoff/goons, `Kiting`, `Skirmish`, new `Pack`, `Actions`). No technical `Behaviors/` layer; gate keys follow file paths, moves need `mvn -o clean`.
- March legs (7 functions, no parent): entry/exit tabled inline above marchLegs in `MarchOrders.scala` (single source; this file keeps no copy).
