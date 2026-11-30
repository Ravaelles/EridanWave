# COMBAT REFACTOR - one decision point per unit, one functionality at a time

Long-term plan, owned by Eridan. The standing problem it answers:
behaviors are fine, but they get overridden - kite loses to attack,
attack loses to formation - and no test can pin which behavior owns
a frame, because no single place decides it.

Working agreement - enforced, no exceptions:

- Every combat decision for a unit is made in exactly ONE place.
- That place answers WHAT - never HOW. Legs execute, never decide.
- If a decision is complex, delegate the HOW to a mission-like object
  (missions own multi-unit jobs with locks; traffic owns pushes;
  pathing owns routes; focus memory owns shared picks) - never to a
  second decider for the same question.
- One shared verdict per question (rule 11): a second implementation
  of an answered question merges into the existing holder, never beside it.
- New behavior arrives as a new leg plus one dispatch line (rule 8);
  the decider grows by data (table row / verdict case), never by
  editing a god method (OCP: open for legs, closed for surgery).
- Work proceeds one functionality at a time (order list at the bottom).
- A functionality is DONE only with: green suites (unit + StarEngine),
  live proof on UMS (acts in trace, kills/waste judged, W-L flat is
  not a win), clean style gate, synced jar, English commit.
- Mark DONE below, move to the next. Never two in flight.

Status words: `TODO` (untouched), `ACTIVE` (current focus), `DONE`
(shipped + proven live), `QUEUED` (needs a live game first, rule 4).

## Status log

- KiteAway decision split: DONE (verdict + seam + 21-test suite green,
  live A/B on ZealDrag_v_LingsHydra + ZealDrag_v_ZealDrag shows no
  regression - mechanism intact, W-L within known variance).
- DuelScope matchup verdict: DONE (one holder, suite + live proven).
- Rim hold entry gate: DONE (kernel + StarEngine + live acts).
- KiteDecision doctrine in the engine: DONE (KiteDecisionDoctrineSuite
  pins the shipped verdict driving a pilot - rim held from frame zero,
  same damage at a fifth of the drift vs always-kite).
- RetreatSplit tripwire: DONE (ledger + pure attribution kernel, 7-test
  suite green; 15 UMS games read none sustained - Flee occurs but
  scattered and verdict-owned, so the merge waits for a ladder game
  showing a sustained split).
- AdvanceSplit tripwire: DONE (ledger + phase kernel, 6-test suite
  green; 5 UMS games read none sustained - 55 scattered duel-without-tech
  frames, all short of the 12f streak, Dress-held release texture).
- Order shadow (kernel-vs-dispatch agreement meter): DONE (FightFlow.read
  production seam + OrderShadow ledger, 4-test suite green; seam
  kiteWanted now reads the shipped verdict (single holder), which
  collapsed Kite>Engage; remaining pairs drive migrations).
- Order-driven dispatch (Section A closed): DONE (hintStart kernel +
  pre-gates, suite-pinned; 8 UMS games post-switch read 2-1/2-0 on
  lings at 58:26 and 62:20, 2-1 mirror - no regression, mechanism
  intact; the walk starts at the predicted order and falls back
  downward, Walk-technique untouched).
- PvZ kite doctrine hardening (owner-ordered, after the dispatch):
  DONE (cooldown bar 18 -> 10, wounded 7 + hp<=80; healthy-hold
  exception with isFullyHealthy pinning fresh-but-not-pristine hulls;
  kiteGate beside outerGate so the gate never vetoes the verdict;
  walk-back floor with no edge cap on PvZ lone kites + firing-solution
  override, so a Kite verdict always moves. Base 1608 green,
  StarEngine 5/5 incl. the hydra-only and healthy-hold pins;
  2DragUpg 3-0 with zero losses, ZealDrag 3-0 twice - no regression).
- Zealots behind goons (owner-ordered): DONE (Formation kernel:
  press-free check, 70% blade share, 2x local skim, 2.5/2.0-tile
  bands; leg hooked after the leash holding two tiles behind the
  foremost Dragoon; kernel 3/3, StarEngine hold/majority/overmatch
  3/3; ZealDrag 2-1 at 92:27 with 74-85 holds/game, mirror untouched
  by construction - gate reads hydras: 0 acts).
- Everything else: TODO (inventory below is the map, not the verdict).

## A. Duel dispatch - one table, but the kernel is advisory, not executed

- `FightFlow.order` (`Decisioning/FightFlow.scala:85`): THE phase table.
  First claim wins across phases and inside them. Reorder by moving a line.
- `FightFlow.dispatch` (`:159`): THE loop. Opens/resolves the bid window
  once. March-owned feet run Dodge+March only.
- `FightFlow.phaseFor` (`:138`): pure phase kernel, suite-pinned
  (`FightFlowSuite`), StarEngine brain, trace vocabulary.
- GAP (verified by grep, not opinion): production never builds a
  `FightSnapshot` and never calls `phaseFor` - dispatch walks the table
  and asks each stage gate instead. Kernel and dispatch agree by
  construction, never by force. Any stage gate can silently outvote
  the kernel and no suite turns red. Closing this gap is the job:
  production must build the snapshot and drive off the kernel.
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
  advances measured benign by AdvanceSplit (scattered
  duel-without-tech only, never sustained) - kept as stage inputs,
  the order hint selects the walk start instead of merging blind
  (see order list item 3).
- `CombatTechniques` / `CombatDistances` / `CombatManeuvers`
  (`Decisioning/Combat/`): technique votes, gap math, feet movers.
  Maneuvers still decide mid-move (charge holds/approaches) - legwork
  leaking into verdicts, listed, not yet split.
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
  DragoonVsSlowlot.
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
- `Maneuvering/` movers (execution only): Retreat, Withdraw,
  RangedReach, DownhillPathfinder, FleeMineralClearance (+MineralClearance
  rings), CornerAntiStuckGuard, DOdge, AirFlee, FleeRelocation,
  StaticDefenseRepel, ArtilleryKeepOff, ReaverTankKeepOff,
  AirStaticStandoff, WorkerThreatFlee, WorkerDarkTemplarFlee,
  MineralLineHeat, AvoidDarkTemplar, AvoidStorm, AvoidLurkers,
  AvoidUnseenKillers, AvoidDangerousUnits, Stealth.

## E. Fight vote (should the squad fight)

- `FightOrFlee` (`Decisioning/Skirmish/`): gathers facts, asks FightRules,
  falls back to sim estimation. Container action, claims nothing.
- `FightRules` + `FightFacts`: the vote kernel (pacifist/cantFight/
  committed/tankHunt/irradiated/brave/homeStand/...).
- `NoRetreat` + dragoon/zealot/reaver bravery gates (DragoonBrave,
  DragoonPackStand, DragoonFallback, DragoonPvpRetreat,
  DragoonCarrierHunt, ZealotFallback, ReaverBrave, HomeStand,
  ProxyDefense): explicit commitments bypassing the sim.
- Verdict: single owner per question (rule 11) - RetreatVote merges to a
  single bus: FOLDED 2026-12-01 (BetaStar PvP ladder evidence: no
  sustained split; the bus owns the vote, legs/latches stay, ledgers
  stay as tripwires). No merge without a game showing the split.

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
- Scout/observer/corsair/HT/caster brains live beside their doctrines.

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

## Current focus: order list below (KITEAWAY DONE - design reference kept)

One question: does THIS dragoon yield THIS frame, and as what?
Intuitive verdict names (owner order, no jargon):

- Kite (was Yield): fighting withdrawal while cooling.
- HoldVolley (was Plant): plant the loaded volley first.
- HoldGround (was HoldRim): hold the firing position at the rim.
- HoldShot: hold to shoot the committed chaser (unchanged).
- StandDown: decline, next owner takes the frame (unchanged).

Act strings in traces stay as they are (`KiteAway`, `KiteHold`,
`HoldToShoot`, `RimHold`): history must keep comparing.

Where the answer lives NOW (shipped this session):

- `KiteSituation.read` (thin seam, `Kiting/KiteDecision.scala`): reads
  live game objects into one plain snapshot. Decides nothing.
- `KiteDecision.decide` (pure kernel, `KiteDecisionSuite` green):
  the whole old run() ladder moved verbatim, in order. The ONLY
  place that answers whether THIS hull kites THIS frame, and as
  what. Duel permission and the worth veto live in the stage gate,
  never here.
- `KiteAwayBehavior.run`: pre-gates only (kill switch, yolo, banked
  stock, can-move, static standoff, kitable) + one match that
  executes exactly one leg (kiteAway / plantVolley / holdGround /
  holdShot). No gates live here anymore.
- `outerGate` is duel permission only (reach/chase/arrival, no outlier/
  drill/screen); the worth veto moved verbatim into Close, which owns
  billing absolutely. pvzSwarm is gone, subsumed by the verdict.
- `KiteGate` tripwire kept its name and breakdown, now fed by the
  verdict path; `CloseGate` keeps the worth veto in its new home.
- Trace vocabulary unchanged (`KiteAway`, `KiteHold`, `RimHold`,
  `HoldToShoot` acts; `DuelBlank` still names unclaimed frames).

What the old shape was (why the split, for the record):

- Production never built a `FightSnapshot`, never called `phaseFor`.
  Only suites + StarEngine do. Dispatch walks the table instead.
- `KiteDuelStage.outerGate` gated Kite on reach/chase/arrival, no
  outlier/drill/screen, PLUS trade-worth with a pressed-PvZ bypass.
- `KiteAwayBehavior.run` laddered ~15 gates, then moved the hull
  itself (`hold`, `move`, `moveOverriding`, `pushAway`) - decider and
  implementer in one object, so no test pinned the arbitration
  outcome without a live game.
- The matchup scope read existed three times per frame (behavior,
  gate, tripwire note); merged into `DuelScope` first (commit
  before this one), the verdict reuses it.
- Leftovers of the same bug class, untouched on purpose (need a game
  showing the mis-fire, rule 4): line 138 PvP fresh-hold reads the
  lobby (`Enemy.protoss/terran/zerg`), CoolingSlide race gates read
  the lobby too.

## Order of attack (one at a time, mark DONE, next)

1. KiteAway decision split: DONE (above).
2. Retreat vote: FOLDED 2026-12-01, ladder-proven (BetaStar PvP full game: RetreatSplit none sustained, same as 15 UMS - Flee is verdict-owned or scattered; latch/permission legs stay, the bus owns the vote, ledgers stay as tripwires; no merge without a game showing a sustained non-verdict split - same disposition as the advance split below).
3. Technique-vs-duel advance: FOLDED (AdvanceSplit measured it benign -
   scattered duel-without-tech only, never 12 consecutive; both advances
   stay as stage inputs, the order hint selects the walk start instead
   of merging the computations blind).
4. Order vocabulary + order-driven dispatch (Section A closed): DONE
   (DuelOrder 6/6, OrderShadow meter 4/4, FightFlow.read seam with kite
   verdict as single holder, hintStart + pre-gates 10/10; 8 UMS games
   post-switch flat-or-better with quiet ledgers).
5. Next: per-order form kernels only where a shadow pair sustains one
   (Fight forms, Engage permission stays outerGate, Move stays
   feet-owned) - no kernel without a pair. CLOSED 2026-12-01: no pair
   has sustained one (UMS + ladder ledgers quiet) - do not build ceremony.
