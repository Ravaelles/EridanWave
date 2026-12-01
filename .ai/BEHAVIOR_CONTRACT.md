# BEHAVIOR CONTRACT — every unit behavior states kinds, races, enter, exit

Owner order (conventions rule 3): absolutely every unit behavior inherits
`Micro.Actions.BehaviorContract` and defines all four members - kinds
(`appliesToUnit`), races (`appliesToRaces`), entry (`enterCondition`)
and release (`exitCondition`). No defaults; a behavior that forgets one
does not compile. The dispatch template consults all four before
`execute`/`perform` runs, latching enter/exit per unit.

Migration rule (owner order): enter mirrors the behavior's PRIMARY
head gate with pure unit reads (matchups OK) and NOTHING stronger -
the template consults it in addition to the old gates, so an enter
that is weaker-or-equal changes zero frames (the old gate still
decides inside; the latch only adds the release hook).
Verbatim-enter wins over unit-pure reconstruction (zero-change beats
elegance; double evaluation is free reads). Exit starts as
`! enterCondition` (identical frames by construction - the latch fires
and releases on the same predicate, so nothing flaps that did not
flap before); bands widen into hysteresis per leg only with a game
showing the flap. Dispatch context (advance, consensus, combat
verdicts) stays in execute/allowed/perform. No Probe notes inside
enter/exit - notes stay where the decision lands. New behaviors write
all four from day one; old ones port the gate verbatim, never
reinterpreted.

Out of scope by design (no contract, documented once here):
- Pure movers (feet only): Retreat, Withdraw, RangedReach, DownhillPathfinder,
  FleeRelocation, CornerAntiStuckGuard, StaticDefenseRepel, Stealth, DOdge,
  AirFlee, Commander movers. Legs execute, never decide.
- Pure kernels (suite-pinned deciders): KiteEngine, FightRules, DuelScope,
  VolleyDiscipline, MarchDress, SlotDiscipline, MotionVerdict, CatchUpMarch,
  TargetPick, DarkTemplarHunt, Volatile latches. Suites pin them instead.
- March legs (functions, not objects): rallyLeg/joinLeg/dressLeg/umsHoldLeg
  etc. - the table below tracks their entry/exit inline (no parent to inherit).
- Target ladder + FocusMemory (pick ownership lives in Etap 3 spec, deleted
  with COMBAT_REFACTOR_2.md - game-gated in queue.md).

## Wave 1 — stages (template consults enter/exit; owner: Eridan)

| Stage | Kinds | Races | Enter | Exit | Status |
|---|---|---|---|---|---|
| ContainFire | any hull | Protoss | appliesToUnit | !enter | DONE |
| Hunt | warriors, mobile, non-Reaver, unloaded | Protoss | HuntBehavior.appliesToUnit | !enter | DONE |
| AdvanceGate | all hulls | Protoss | appliesToUnit | !enter | DONE |
| ZealotLeash | blades | Protoss | appliesToUnit | !enter | DONE |
| ClusterRejoin | warriors | Protoss | appliesToUnit | !enter | DONE |
| Push | grounded hulls (non-fliers) | Protoss | appliesToUnit | !enter | DONE |
| Scavenge | any hull | Protoss | appliesToUnit | !enter | DONE |
| Formation | any hull | Protoss | appliesToUnit | !enter | DONE |
| Volley | any hull except dancers | Protoss | appliesToUnit | !enter | DONE |
| Kite | any hull | Protoss | appliesToUnit | !enter | DONE |
| Close | any hull | Protoss | appliesToUnit | !enter | DONE |
| CoolingSlide | any hull | Protoss | appliesToUnit | !enter | DONE |
| AvoidEffects | mobile | Protoss | appliesToUnit | !enter | DONE |
| Avoid (Combat) | grounded mobile non-Reaver | Protoss | appliesToUnit | !enter | DONE |
| StaticKeepOff | grounded mobile non-Reaver | Protoss | appliesToUnit | !enter | DONE |
| Walk | mobile | Protoss | appliesToUnit | !enter | DONE |
| Aim | immobile | Protoss | appliesToUnit | !enter | DONE |
| Dodge | mobile, unloaded | Protoss | appliesToUnit | !enter | DONE |
| Potshot | any hull | Protoss | appliesToUnit | !enter | DONE |
| AlwaysAttack | grounded warriors | Protoss | appliesToUnit | !enter | DONE |
| DarkTemplarHunt | grounded warriors, attacksGround, non-Reaver/DT | Protoss | appliesToUnit | !enter | DONE |
| DragoonStand | dragoons | Protoss | appliesToUnit | !enter | DONE |
| DragoonCarrier | dragoons | Protoss | appliesToUnit | !enter | DONE |
| DragoonMineDefuse | dragoons | Protoss | appliesToUnit | !enter | DONE |
| Rearguard | any hull (covered retreat) | Protoss | appliesToUnit | !enter | DONE |
| Retreat | mobile | Protoss | appliesToUnit | !enter | DONE |
| Brawl | melee or lings, mobile | Protoss | appliesToUnit | !enter | DONE |
| Abuse | abuseAllowed hulls | Protoss | appliesToUnit | !enter | DONE |
| SuperKite | Wraith/Mutalisk dancers | Protoss | appliesToUnit | !enter | DONE |
| shells (HandleEnemyCombatBuildings) | grounded mobile non-Reaver | Protoss | appliesToUnit | !enter | DONE |
| keep-off (HandleEnemyCombatBuildings) | scouts | Protoss | appliesToUnit | !enter | DONE |
| stand (HandleEnemyCombatBuildings) | ranged ground warriors non-Reaver | Protoss | appliesToUnit | !enter | DONE |

## Wave 2 — actions (template consults enter/exit)

Migrated 2026-12-01, all three race sets where the gate proves it
(Terran/Zerg brains keep theirs; Protoss brains narrow; generic brains
stay {P,T,Z} - narrowing a race-agnostic gate would drop live frames).
enter mirrors the primary head gate verbatim (never reconstrued);
exit is !enter. appliesToUnit split kind-vs-situation in a follow-up.
Decisions: verbatim-enter wins over unit-pure reconstruction (zero-change
beats elegance; double evaluation is free reads). Stealth widened to
{P,T,Z} (narrowing was the only behavior-changing choice). Combat
(context holder, not a behavior) declares universal members. TargetedSpell
abstract carries the contract; its 11 subclasses inherit (no redeclare).
Gated-out: none - every Action answers.

See team reports in git log. Every `extends Action` class gets all four members.

## Wave 3 — run-objects (declare now; runtime consult in phase 2)

Behaviors/ + Maneuvering gated runners extend BehaviorContract (declaration
enforced by the compiler); their stage callers keep today's gating until
phase 2 wires consultation per leg with a game proving each handover.
Phase-2 status 2026-12-01: the template consults each stage's OWN four
members; cross-object reads already live where shared (huntLatched read
by Walk, outlierHold read by drill spread + march legs + duel gate,
MotionVerdict/RetreatVerdict buses read by both phases). Full per-leg
wiring (a stage consulting its behavior's own latch before run())
lands leg by leg, each with the game that proves its handover (rule 4).
Migrated 2026-12-01 (exit = !enter everywhere; enter mirrors the primary
head gate, no Probe notes inside):

Behaviors/ (all Protoss): AbuseBehavior, AimBehavior, AlwaysAttackInRange,
ApproachEnemyFormation, AttackIfReadyBehavior, ClusterRejoinBehavior,
ContainFireBehavior, CoolingSlideBehavior, DarkTemplarHuntBehavior,
DragoonCarrierBehavior, DragoonStandBehavior, HuntBehavior,
IdleEngageBehavior, KiteAwayBehavior, PotshotBehavior, PushBehavior,
ScavengeBehavior, ScoutStaticKeepOff, SearchBehavior,
StaticStandoffBehavior, SuicideEngageBehavior, SuperkiteBehavior,
TankHoldBehavior, TankHugBehavior, ZealotLeashBehavior,
ZealotsBehindGoonsBehavior (NearestShot exempt: pure pick, no frames).
Judgment-call enters (unit gate where run() never gates, or narrowed to
unit-scoped prefix): Abuse, Aim, AttackIfReady, ContainFire, CoolingSlide,
Potshot, Push, Scavenge, Superkite, KiteAway (profile/game gates excluded),
ClusterRejoin/ZealotLeash (agent/squad latches excluded), Search/Approach/
StaticStandoff/SuicideEngage (game/squad reads excluded), DarkTemplarHunt/
DragoonCarrier/DragoonStand/TankHold/TankHug/ScoutStaticKeepOff/IdleEngage
(combat/target/profile reads excluded).
Maneuvering (all Protoss): AvoidDarkTemplar, AvoidLurkers, AvoidStorm,
AvoidDangerousUnits, ReaverTankKeepOff, ArtilleryKeepOff,
WorkerDarkTemplarFlee, AirStaticStandoff. Exempt (no frames owned):
AirFlee, AvoidUnseenKillers, CornerAntiStuckGuard, DOdge,
DownhillPathfinder, FleeMineralClearance, FleeRelocation, MineralLineHeat,
RangedReach, Retreat, Withdraw, StaticDefenseRepel, Stealth,
WorkerThreatFlee. Verdict gates stay in act() (dispatch context), never
in enter.

## Wave 4 — march legs (no parent; table only)

Documented inline where they live (MarchOrders legs, above marchLegs);
entry = gate that claims, exit = release band. No code change in this wave.

| leg        | entry (claims) | exit (releases) |
|------------|----------------|-----------------|
| rallyLeg   | !suicide && slotOpen && fightConsensus && mayRally && isRallyingLatched(dist > rallyRadius, Reaver-long leash) | !entry (latch releases inside the leash) |
| templarLeg | ladder only && HighTemplar && canMove && !suicide && (spellIntent spot \|\| shouldPush spearhead \|\| centroid standoff anchor) | !entry (UMS / non-templar / suicide / immobile; cast keeps its pixel) |
| outlierLeg | !flying && !DarkTemplar && !suicide && slotOpen && fightConsensus && mayRally && outlierYields(outlierHold(outlierAhead), mobile ownContact, medianContact) | !entry (pack rejoined / mobile contact cleared) |
| joinLeg    | !suicide && slotOpen && fightConsensus && mayRally && shouldJoinAlly(nearest ally past the join band) | !entry (nearest ally inside the join band) |
| dressLeg   | !suicide && slotOpen && shouldHoldForPack(consensus, enemyNear, !skipCompactStrong, staticNear/massed, holdDress leash, !targetsInRange, !threatInReach); Reaver branch walks home | !entry (pack formed / enemy in reach / firing) |
| umsHoldLeg | umsMode && warrior && (no known warriors -> hold; else settled 4/5 still && strideNow) | !entry (non-UMS / non-warrior) |
| assembleFor | warrior && canMove && !scout && !flying && !DT && !holdsAny-retreat && !suicide && !flanking && FormationPending && !targetsInRange && !threatsInRange && mates >= 2 && ahead >= -rearBand | !entry (drill stood / contact arrived) |
