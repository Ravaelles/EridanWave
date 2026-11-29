# COMBAT REFACTOR - one decision point per unit, one functionality at a time

Long-term plan, owned by Eridan. Rule of the game, enforced, no exceptions:

- Every combat decision for a unit is made in exactly ONE place.
- That place answers WHAT - never HOW. Legs execute, never decide.
- If a decision is complex, delegate it to a mission-like object
  (missions own multi-unit jobs with locks; traffic owns pushes;
  pathing owns routes) - never to a second decider for the same question.
- One shared verdict per question (rule 11): a second implementation
  of an answered question merges into the existing holder, never beside it.
- Work proceeds one functionality at a time (list below, in order).
- A functionality is DONE only with: green suites (unit + StarEngine),
  live proof on UMS (acts in trace, kills/waste judged, no W-L claims
  beyond numbers), clean style gate, synced jar, English commit.
- Mark DONE below, move to the next. Never two in flight.

Status words: `TODO` (untouched), `ACTIVE` (current focus), `DONE`
(shipped + proven live), `QUEUED` (needs a live game first, rule 4).

## Status log

- KiteAway decision split: ACTIVE (diagnosis complete, fix proposed, awaiting go).
- Everything else: TODO (inventory below is the map, not the verdict).

## A. Duel dispatch - the closest thing to one place (mostly DONE)

- `FightFlow.order` (`Decisioning/FightFlow.scala:85`): THE phase table.
  First claim wins across phases and inside them. Reorder by moving a line.
- `FightFlow.dispatch` (`:159`): THE loop. Opens/resolves the bid window
  once. March-owned feet run Dodge+March only.
- `FightFlow.phaseFor` (`:138`): pure phase kernel, suite-pinned
  (`FightFlowSuite`), StarEngine brain, trace vocabulary.
- GAP (known, accepted): production never builds a `FightSnapshot and
  never calls `phaseFor` - dispatch walks the table and asks each stage
  gate instead. Kernel and dispatch agree by construction, not by force.
  Closing this gap is the KiteAway job below; the pattern repeats.
- `BehaviorStage.shouldRun` (`Decisioning/BehaviorStage.scala:49`):
  template gate (unit context + subset), then execute, then act credit.
  New behaviors without the gate do not compile.
- `BehaviorCoverageSuite` + `StatePermissionsSuite` + `FightFlowOrderSuite`:
  every stage names its unit contract; the table order is pinned.
- `CombatEngagement.engage` (in `CombatEngagement.scala`): unit brain -
  AdjustLine first claim while forming, latched advance, break-formation
  resolution, pursuit latch, formation hold. Thin orchestration, no duels.
- `Combat.dispatchByTechnique` (`Decisioning/Combat.scala:511`): technique
  select/transition/consensus, advance computation, then engage. Two
  advances still disagree (technique vs duel origin) - queued, needs a game.
- Tripwires naming owners, not behavior: `DuelBlank`, `KiteGate`,
  `CloseGate`, `DuelStarvation`, `MotionMismatch`, `VolleyWaste`,
  `HitsTaken`, `FlapLedger`, `ErrorLedger`, `Probe`.

## B. Technique phases (WHAT the frame is for - each answers one question)

All in `Decisioning/Combat.scala` (`TechniquePipeline`), dispatched
through the FightFlow table above:

- AvoidEffects / Avoid / StaticKeepOff: dodge survival (storms, unseen
  killers, siege/static guns). Dodge outranks everything.
- AlwaysAttack: unconditional kills (Scourge on guarded hulls etc.).
- DarkTemplarHunt: main-base DT hunt, not a duel.
- Potshot / Rearguard / Retreat: leaving with a gun, covering line, walk home.
- Aim: immobile hulls shoot through the aim leg.
- Dodge: technique-ordered dodge (maneuver owns feet after).
- DragoonStand / DragoonCarrier / DragoonMineDefuse: dragoon specials
  (stand vs Terran, answer carriers, defuse mines).
- Brawl: melee-only allowed brawls.
- Abuse: outranging kits poke instead of trading.
- SuperKite: Wraith/Mutalisk air dance.
- Walk: march gait (mop-up latch, search spots, plain walk).

## C. Duel legs (HOW the fight is fought - keep untouched)

`EngagePipeline` stages in `CombatEngagement.scala`, each one behavior:

- ContainFire / Hunt / AdvanceGate / ZealotLeash / ClusterRejoin /
  Push / Scavenge / Formation / Volley / Kite / Close / CoolingSlide.
- Behaviors in `Decisioning/Combat/Behaviors/` (26): KiteAway, Volley
  (AttackIfReady), HoldToShoot, PlantVolley (inside KiteAway), RimHold
  (inside KiteAway), ApproachEnemyFormation (+AdjustLine), Hunt (+latch),
  Search (+SearchSpots), Push, Scavenge (+Snipe/Lurk), Brawl,
  Abuse, TankHug, TankHold, DragoonStand, DragoonCarrier,
  DragoonMineDefuse, ContainFire, AlwaysAttackInRange, Potshot,
  Rearguard, SuicideEngage, IdleEngage, CoolingSlide, ClusterRejoin,
  ZealotLeash, DarkTemplarHunt, NearestShot, Aim, StaticStandoff
  (+ScoutStaticKeepOff), HoldAgainstBuildings (inside KiteAway).
- Kite kernels in `Decisioning/Kiting/` (pure, suite-pinned):
  KiteEngine, KiteProfiles (+DragoonDuel/ZealotDuel), DuelScope,
  VolleyDiscipline, HoldToShoot, SteadyGround, FacingAway, KiteTo,
  KiteYield, MaintainRangeFromYourTarget, CorsairSafety, ClusterSafety,
  KiteTo, DragoonVsSlowlot.
- Formation kernels in `Decisioning/Formation/`: FormationHold,
  AdjustLine, OverwhelminglyStronger.

## D. Maneuvers and order issuing (feet and doors, never doctrine)

- `CombatManeuvers` (`Decisioning/Combat/`): move/walk/dodge/chase/
  charge/slide/dogfight/breakToAttack/moveToSlot/regroup/pack-regroup.
- `Commander` + `CommanderEngage` (`Agency/`): attack/closeIn/issueAttack
  (deliberate orders only), hold, move, forceTo, pushAway.
- `CommanderCore`: bid window resolve, sleeps, escalation, defaultEscalation.
- `OrderIssuer` doors + `IssuedOrderFuse`: every issuance is a door;
  the fuse counts double-orders instead of preventing them.
- `AttackDelay`, `ArrivalFlow`, `DestinationStack`, traffic/pushing
  (`TrafficPriorities`, `Potential`, `MicroPathing`): execution only.

## E. Fight vote (should the squad fight)

- `FightOrFlee` (`Decisioning/Skirmish/`): gathers facts, asks FightRules,
  falls back to sim estimation. Container action, claims nothing.
- `FightRules` + `FightFacts`: the vote kernel (pacifist/cantFight/
  committed/tankHunt/irradiated/brave/homeStand/...).
- `NoRetreat` + dragoon/zealot/reaver bravery gates (DragoonBrave,
  DragoonPackStand, DragoonFallback, DragoonPvpRetreat,
  DragoonCarrierHunt, ZealotFallback, ReaverBrave, HomeStand,
  ProxyDefense): explicit commitments bypassing the sim.
- Verdict: NO single owner yet (rule 11 open item - see
  `architectural-challenges.md`: single RetreatVote). Candidates to
  merge: RetreatVerdict (held bus), ClusterPosture, ReengageLatch,
  NoRetreat, technique ladder, march legs voting by hand.

## F. Retreat and march (feet owners - one verdict per question)

- `RetreatVerdict` (held army bus + overrules + latches) + RetreatBus:
  THE held retreat; march and duel read the latch, never the raw vote.
- `RetreatAllowed` / `RetreatForbidden` / `RetreatHold` /
  `RetreatExtraPenalties` / `NaturalChokeRetreat` / `ReengageLatch`:
  permission and release bands. Second decision place - merge target.
- `ClusterPosture` (Fight/HoldLine/Withdraw/Regroup) + `SquadState`
  (Chaotic/Pending/Ready/Fighting/Withdrawing + allowed-stage lists):
  squad posture; the drill owns pre-contact frames.
- `MotionVerdict` (held feet-owner bus): held Duel rides, Withdraw never
  duels. One latched advance shared by march and duel gates.
- `MarchOrders` + march legs (`MarchDress`, `UmsHold`, `CatchUpMarch`,
  `LoneMarch`, `ToothlessMarch`, `ArmedCordon`, `StrongMarch`,
  `MainMarch`, `MarchGates`, `MarchFacts`, `MarchLabels`, `MarchUnit`,
  `SquadMarch`, `SquadRally`, `DragoonRoaming`, `WithdrawAnchor`,
  `SuicideMission`, `SuicideAssault`): where the squad walks; outlier
  rally, screens, leashes shared with the duel gate verbatim.
- Missions own multi-unit jobs (see K): the march never choreographs.

## G. Formation and pack (geometry + cohesion, never duels)

- `SquadState.update`: median-gap handover, any-fight release, forced
  drill window, rear gap. One transition table, suite-pinned.
- `ApproachEnemyFormation.run/eligible/seenNearFoe`: dress/slot/creep/
  stall-nudge only with nothing hittable and no contact; vanguard
  verdict shared with the leash and the drill ledger.
- `FormationHold` (hold the line vs longer reach), `AdjustLine`
  (ahead hulls fall back to squad-average-minus-0.2), `SlotDiscipline`.
- Pack cohesion: `ZealotPack`, `ClusterCohesion`, `ClusterRoles`,
  `SquadForming`, `ZealotLeash` (behavior + Protoss brain).
- `SquadTargeting` / `SquadForming`: pack victim and pack shape.

## H. Targets (which victim - one ladder, shared)

- `Target.choose` (ladder) + `TargetPick` (scored rows + stickiness,
  `bestInStratum` delegates): THE pick; doctrines arrive as filters
  (rule 19), never a second ladder.
- Pack victim: `FocusMemory` (+StickyAnchor latch), `SharedFocus`,
  `MeleeFocus`, `FocusFire`, `SquadConsensus`, `DemiseGate`.
- Memory: `TargetRecall` (+fuzzy recall), hunt latch, search spots.
- Wall-ins: `HandleEnemyCombatBuildings` home + `TerranWallIn` /
  `ProtossWallIn` / `EnemyWallInDetected` / `BreakTerranWallIn` /
  `WallBreach(Target)` / `WallInBan`, `ReaverContainTarget`.
- Special picks: `CarrierTargets` (+TankHunt seam, Brawl),
  `DarkTemplarTargets` (+Hunt), `ReaverTargets`, `RepairerSnipe`,
  `OverlordSnipe`, `WorkerSpread`, `TargetScoring`, `ThreatPriority`,
  filters (`FiltersRequired/*`, `FiltersSituational/*`).

## I. Dodges and safety (survival outranks everything)

- Avoidance legs (`Decisioning` phases + `Maneuvering/`): storm,
  unseen killers (DT/Lurker), dangerous units, lurkers, static guns,
  artillery shells, tank keep-off, air statics, Vulture mines, DT flesh
  (workers flee, mineral line heat), cloak/scourge/overlord rules.
- `CornerAntiStuckGuard`, stuck/unstick, `DOdge.shouldDodge` gate.

## J. Unit brains by class (Protoss-only scope; Terran maps parked)

- `BeZealotVsZealot` + `DuelDecision` (PURE precedent: facts in,
  verdict out, game reads stay in the brain) + Zealot rush family
  (`BeRushingZealot`, scoring, assessment, targets) + `ZealotFallback`
  + `ZealotShieldBattery` + `ZealotLeash` + leash behavior.
- Dragoon family: `DragoonPvpRetreat`, `DragoonFallback`,
  `DragoonPackStand`, `DragoonBrave`, `DragoonCarrierHunt`.
- `BeDarkTemplar` + raid/pursuit/evade/bravery/static-standoff/
  static-push/leash/mine-sniping (+ `DarkTemplarRaid` mission).
- `BeCarrier` + `CarrierEngagement` + CarrierKite + recharge/warmup.
- `BeReaver` + shuttle family (ferry/reboard/ditch/fetch/anchor/
  static-hold/static-stand/lurker-hold/cool-walk/pair/glue/status).
- `BeShuttle` + ferry missions; `BeDetector` + spread/templar-follow;
  `BeFlier`; `BeMutalisk`; `BeVulture`; `BeCombatSCV`; `BeArbiter`;
  carrier/reaver/detector support (reload scarabs/interceptors, meld).
- Scout/observer/corair/HT/caster brains live beside their doctrines.

## K. Missions (delegated complexity - the sanctioned exception)

- Core: `Mission` + `MissionDrop` + drop lifecycle/routing/manifest/
  phases/transport/passenger actions + evaluation (verdict,
  effectiveness, harass, bounty, credits, history, repeat gate).
- Drops: DT drop/ferry, assault ferry, storm drop (+energy),
  speedlot drop, Reaver drop (+air safety), ferry idle draft +
  target scoring.
- Ground: `MissionKillExpansion`; all-ins: `SuicideMission`,
  `SuicideAssault`. Raids: `DarkTemplarRaid`.

## L. Observability (names owners, never decides)

- Dispatch vocabulary: `DuelBlank`, `KiteGate`, `CloseGate`, phase notes.
- Ledgers: `VolleyWaste` (forgone shots), `HitsTaken`, `DuelStarvation`,
  `MotionMismatch`, `FormationAudit`, `FlapLedger`, `DeathWatch`,
  `ErrorLedger` (greppable area.Cause.at:line).

## Current focus: KITEAWAY (ACTIVE)

One question: does THIS dragoon yield THIS frame, and as what
(Yield / Plant / HoldShot / HoldRim / StandDown)?

Where the answer lives today (this is the bug, not the design):

- Phase kernel `FightFlow.phaseFor` ranks Kite - but production never
  calls it (only suites + StarEngine). Dispatch walks the table and
  asks each stage gate instead.
- `KiteDuelStage.outerGate` re-checks reach/chase + arrival + outlier/
  forced/screen + worth-bypass (pressed PvZ dragoons only).
- `KiteAwayBehavior.run` ladders ~15 private gates, THEN moves the
  hull itself (`hold`/`move`/`moveOverriding`/`pushAway` inside).
- Verdict and execution share one object - no test can pin the
  arbitration outcome without a live game.
- Same matchup read existed 3x per frame (behavior + gate + tripwire);
  merged into `DuelScope` (DONE, live-verified, mirror untouched).
- Worth veto bypass, lobby-vs-field reads, rim hold: fixed live
  (acts in trace, UMS batches judged).

Proposed end-state (agreed direction, awaiting implementation go):

- `KiteDecision`: pure verdict from an explicit situation snapshot -
  `Yield | Plant | HoldShot | HoldRim | StandDown`. Kernel + suite.
  Thin game seam feeds it; NOTHING else answers whether-to-kite.
- Legs stay exactly as they are (KiteAwayBehavior movement math,
  plant/hold/escape clearance, leash, headings): HOW only, behind one
  dispatcher in the Kite stage. No leg decides.
- `outerGate` keeps duel permission only (arrival/outlier/forced/
  screened/noVolley/ready); worth stays Close-only; pvzSwarm dies,
  subsumed by the verdict.
- StarEngine pins the mechanism; UMS A/B proves no regression
  (kills/waste judged, mirror + PvT controls green).

## Order of attack (one at a time, mark DONE, next)

1. KiteAway decision split (ACTIVE) - above.
2. Next: owner picks from the inventory (retreat vote and
   Technique-vs-duel advance are the known split decisions).
