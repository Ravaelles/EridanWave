# Decision inventory: who decides the feet

Owner order (2026-12-17/18 audit): one decision per question, one
writer per decision, typed verdicts with a registry guard. This is
the map of the movement/cohesion decisions as of the P0-P3 unit.

## The cohesion verdict (one question: walk home now?)

- Seam: `PackCohesion.verdict(unit, squad, retreating, hasTargetInRange)`
  returns sealed `Verdict`: `StandDown` or `WalkHome(row, destination)`.
  `Row` is sealed too: `Centroid` / `Mate` / `Latched` (hysteresis-held)
  / `SoftClear`. Latch `rejoinHold` lives here; destination =
  `recallDestination` (own formation station when formed, fighting-front
  anchor when slotless). Below two living warriors in the squad every
  cohesion read stands down (`hasPack`): no pack, no CoherePack. Inside
  six ground tiles of the main every read stands down too - near home
  the army poses/defends instead of recall-walking in circles.
- Computed once per hull per frame (frame-stamped cache): the tactic
  phase ticks, micro readers (ForceRally, rush gate) read the same
  answer. StandingSwing asks the would-be question through
  `wouldWalkHome` - a pure read (row + latch peek), never a tick.
- Readers (match on the enum, never isInstanceOf - registry-guarded):
  MarchLegs (hard recall + soft row), MarchTerminus (rejoin-first),
  ForceRallyToPackBehavior, BeRushingZealot gate.
- Guard: `BehaviorContractRegistrySuite` fails on direct
  `holdRejoin/shouldRejoin/row` calls or `isInstanceOf[Verdict` outside
  the kernel. Destination writers are trend-gated in
  `scripts/decision-audit.py` (forceTo baseline, shrink-only).

## Adjacent deciders (distinct questions, own seams)

- Soft clear-ground rally: `Row.SoftClear` above (`softLatched` latch
  inside PackCohesion; pure gates stay in SquadRally). Ticked only by
  MarchLegs, with its eligibility gates ahead of the tick.
- Cluster rejoin (duel Dress gait): `ClusterRejoinBehavior` /
  `ClusterCohesion` (own latch, centroid destination). Candidate for a
  future verdict row; today it owns only Dress-phase frames.
- Zealot leash: `ZealotLeashBehavior` (escort-to-dragoons question).
- Cooldown-to-slot: DELETED 2026-12-18 (owner order; dormant code is
  debt, not an option).
- Cooling slide: DELETED 2026-12-18 after UMS A/B inconclusive;
  `CoolingSlideDuelStage` remains as outlier-rally + Suicide/Idle tail.
- Photon cannon keep-out: completed enemy cannons are never attacked
  and never approached inside 7.3 tiles (`StaticDefenseRepel`
  cannon rule, outranks consensus/commit; under fire it retreats) -
  one exception: a dragoon at combatEval >= 2.0 on 80+ HP. The
  standing swing and the repel volley exclude completed cannons on
  the same bar; unfinished cannons stay hittable.
- DT cannon avoidance: `DTAvoidCannon` owns completed Photon Cannon
  ground alone (7.3-tile keep-out incl. fog memories, cluster-aware
  step-out/slide; unfinished cannons stay snipe prey above it).
- DT squad rejoin: `DarkTemplarPursuit.shouldRejoinSquad` (DT brain only).
- FixRetreat: isolation override on retreat walks - one seam
  (`FixRetreat.holdReturn` latch + nearest warrior friend) read by
  both the march terminus and the micro retreat planner, so a
  fleeing hull runs to its nearest combat unit before any
  homeward answer and the two writers never trade destinations.

## March arbitration (one destination writer in tactic phase)

- `MarchLegs.marchLegs` computes candidate legs (soft/hard recall,
  templar escort, drill slots, assemble, outlier, join, homing,
  preset hold) as data; `MarchTerminus` picks the terminus in one
  match. Micro never recomputes tactic destinations: WalkStage
  executes `destinationFinal`; duel stages claim feet only through
  the FightFlow phase table (first claim wins).
- Retreat is the ONE sanctioned map-kind split (owner order): the
  retreat family still reads `With.umsMode` (opening suppression,
  natural-choke retreat, endgame no-retreat, solo duel fallback,
  cluster withdraw posture, far-home recall). Everything else is
  situation-based (`RetreatHome.baselessMap` = no bases of ours) or
  map-kind-free. Debugging overlays and history recording keeping
  umsMode gates are tooling, not behavior.

## Wall-in kite (ProtossWallIn)

- Escape step-offs (attacked below the squad mean, foe on top)
  swap their radial destination for the main heart when the hull
  stands inside five tiles of the wall choke and past fifteen
  ground tiles from our main (`ProtossWallIn.kitesHome`, pinned in
  `ProtossWallInSuite`, mirrored in `ProtossWallInScenarioSuite`).
  The cannon-ring floor (7.3 tiles) and the chew standoffs are
  positioning, not escape, and keep their ring points - the hull
  stays on the wall there.

## Rules for the next decider

1. New walk-home-ish rule = a new `Row` in the existing verdict with
   kernel-first suite pins; never a new latch in a caller.
2. Hypothetical reads ("would X fire?") go through pure
   `row()`/`wouldWalkHome`-style reads - asking must not tick.
3. Readers match sealed verdicts exhaustively; boolean projections
   of an enum lose the reason and are registry-banned.
4. New destination writer = retire an old `forceTo` site or argue
   the audit baseline up in the same commit.
5. Scenarios mirror seams - when a seam moves, its pilot moves in
   the same commit, or the scenario is deleted with the behavior.
