# Combat-steering test audit queue (owner order 2026-12-30)

Live inventory, not coverage theater: a method counts as covered
when a suite pins its *behavior* on a non-obvious case (boundaries,
bands, interactions), not when its name merely appears in a test
file. Thin adapters, env-gate vals and game-coupled seams behind
tested kernels are listed as such, not as gaps.

## Landed this round (2026-12-30)

- `Micro.Targeting.CannonDisciplineSuite` (new): wound-scaled
  keep-off edges (7.2/7.7/8.2 + clamps), shouldLeave band edges,
  +50% advantage owning leave AND pick, coveredChase dragoon-only,
  mayPickCannon free-shot exception. All matched documented
  semantics - no bug found.
- `Micro.Targeting.SunkenDisciplineSuite` (new): band edges
  (11.99 in / 12.0 out), near-bonus lift boundary (local 249
  keeps off, 250 grinds), weak-army bar (150 in / 151 out),
  cloaked bypass. All matched - no bug found.
- `BeArbiterSuite` extended: retreat/release hysteresis band
  (entry wound>4 && entangled>-16; release wound<=4 ||
  entangled<=-24; between -24..-16 neither fires - previous
  side holds). Matched - no bug found.

## Already covered (verified by name + spot reads, not gaps)

- Combat companion kernels almost all pinned
  (CombatFormationSettleSuite + FightOrFleeSuite): settle clock,
  slot-hold-to-contact, available-shot pick, chargeHold, bold
  hold, kite-forbid line, plant drift, pack leash, melee leash,
  walk stall, dressing window.
- FightOrFlee: holdsGround family, baseless hold, static
  standoff, line/parity stands, reaver guards - kernel-pinned.
- HoldToShoot: fully kernel-pinned (race v2, vulture, margins).
- JudgmentModifiers: retreat-bar scales (rich/vulture/dragoon/
  reaver/baseless), tank-line + static-defense taxes, choke.
- BeDarkTemplar: shelling ladder, worker swing, detector evade
  kernels (DarkTemplarEvadeSuite), cannon ring (StarEngine).
- BeCorsair: flee trigger/latch, dance, rehunt spacing, spore
  clearance (kernel suites + CorsairHunt/Dance StarEngine).
- Formation/Unassigned: tiered anchor, cap, tangent assignment,
  whisker/loyalty (FormationStandardSuite, UnassignedFormationSuite,
  FormationArcSuite StarEngine).
- PvZFightGate/BaseHug firesAndReleases + latches: pinned.

## Queue (seams without direct tests - StarEngine scenarios next)

1. `Combat.getIdealTargetDistance` - branchy ideal-distance calc
   (chase/excuse/abuse geometry). No direct test; DragoonKiteChase
   mirrors only approachAttackApplies. Candidate: extracted pure
   kernel or StarEngine kite-race scenario.
2. `Retreat` goal selection (`goalOrigin/goalHome/goalReturn/
   goalSidestep`, waypoint*) - instance lazy vals over safety-pixel
   reads. LocalRetreatSuite mirrors locallyOutmatched only.
   Candidate: StarEngine scenario with safety-pixel geometry.
3. `BattleJudgment.weigh/calculateConfidence11/shouldFightAir/
   Ground` - Battle construction is heavy; Simulation suites cover
   indirectly. Candidate: constructed-Battle kernel suite.
4. `Target.stickyBuilding` seam (intentWins branch) - kernel
   pinned, seam (loaded/no-fight/non-building intent) untested.
5. `BeDarkTemplar` seams: detectorPool/evadeDetector/
   coveredByDetector game reads (kernels pinned in
   DarkTemplarEvadeSuite; StarEngine DarkTemplar* suites cover
   arrive + cannon ring).
6. `DownhillPathfinder.decend` - tile-path seam over live tiles;
   candidate: StarEngine collision/pathing scenario.
7. `Combat.walkStallYield` state anchor (kernel pinned; the
   watchdog anchor/re-anchor state machine is instance state -
   candidate: StarEngine stall scenario).
8. Shuttle seams (ShuttlePark.exposedPassengers, pickup radius) -
   StarEngine shuttle suites cover behavior classes; seam-level
   pins only if a trace implicates them.

## Bugs found this round

None in the landed suites: every documented boundary matched
its kernel. (The audit's name-presence gaps were mostly thin
adapters and env vals - recorded here so nobody re-audits them
as missing behavior tests.)
