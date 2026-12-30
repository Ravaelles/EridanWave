# Glossary (this tree)

One-line meanings for PurpleWave vocabulary a new reader (or model)
cannot guess. File pointers are to this tree.

- **intent (`Intention`)** — per-frame contract squad→unit
  (`src/Micro/Agency/Intention.scala`): terminus, station, redoubt,
  action, targets, canFight/canFlee. Written by squads via
  `unit.intend(client).set*` each tactic tick; read by the unit in
  the same frame's micro. A fresh object replaces a stale one.
- **client / owner** — identity that wrote the current intent
  (the squad or mission). Logged on the CherryVis manager channel.
- **terminus** — squad-assigned destination pixel (fallback inside
  the destination stack). **station** — formation slot pixel.
  **redoubt** — safe fallback pixel (squad's return point).
- **destination stack / destinationNext** — prioritized destinations
  (forced/duel destinations by level) with terminus as fallback;
  `Travel` moves to `destinationNext()`.
- **execution slot** — the ONE code point allowed to issue movement
  for a hull in a frame: `intent.action` execution in
  `Agent.execute`, then first-claims inside it (one technique, one
  `moveForcefully`). Not a formation slot (station) - same word,
  different thing; conventions rules 32-33 mean execution slot.
- **technique** — duel state in the Combat machine
  (`Decisionmaking/Techniques.scala`); transitions restricted by an
  explicit graph (`canTransition`), hysteresis by construction.
  - **Aim** — immobile only (`!canMove`): hold and shoot in-range
    targets; never moves.
  - **Walk** — march to destinationNext (or sneaky path); clears
    perch; forward formation.
  - **Dodge** — emergency sidestep along active pushes (storm,
    explosions); set by `tryDodge` pre-gate, bypassing the graph;
    does not fight (`shouldFight=false`).
  - **Excuse** — yield right-of-way: let others shove through;
    executes via the retreat path (soft).
  - **Abuse** — pick fights from range advantage: spacing buffer
    vs deepest threat; retreats inside the buffer, charges beyond.
  - **SuperKite** — air harassers only (Wraith/Mutalisk):
    hit-and-run, never stops to shoot.
  - **Scavenge** — target outlives us: potshots while lurking at
    the edge of safety ("Snipe"/"Lurk").
  - **Fallback** — potshot technique: opportunistic shots between
    movements while cooling/retreating through.
  - **Flee** — decision state: withdraw now (executes through the
    Retreat behavior, below).
  - **Fight** — engage ASAP; hub technique (most transitions in).
- **Retreat (behavior)** — `Maneuvering/Retreat.scala`: picks a
  concrete plan (safety pixel, base heart vs melee rush, hail to
  shuttle, race specials) and moves. Flee is WHEN, Retreat is
  WHERE/HOW. `shouldRetreat` = technique in {Fallback, Flee,
  Excuse}.
- **potshot** — single opportunistic shot at a legal target when
  ready (`Combat.potshot`), no movement of its own.
- **charge / engage / reposition** — sub-behaviors inside the
  Fight family: charge = attack-if-ready else close in; engage =
  formation-aware approach (push/assemble branches); reposition =
  cooldown-scaled drift between target and safety while cooling.
- **forces / Potential** — per-frame movement votes as vectors
  (`agent.forces` map: threat, regrouping, target, travel,
  spacing, pushing, leaving...), summed at one point by
  `MicroPathing.moveForcefully`. Pushes (traffic) can override
  the summed direction for a frame.
- **traffic priority** — right-of-way rank (Pardon < Nudge <
  Bump < Shove < Dodge...); higher priority pushes yield less.
- **perch** — chosen firing spot for the current target (cleared
  when not engaging yet).
- **duel** — the per-frame combat execution inside intent.action
  (Fight chain + Combat machine). **march** — Travel toward
  destinationNext when no duel claims the frame.
- **tactic tick vs micro frame** — squads rewrite intents on their
  tick; units execute every frame. Same-frame vintage matters:
  a decider read at tactic tick can be stale by micro time
  (the old branch's flap factory).
- **AttackPosture** — diagnostic label (Fight/Withdraw/HoldLine/
  Regroup) derived by `Tactic/AttackPosture.of` from squad mode,
  fight consensus and engaged fraction; steers nothing itself.
- **RetreatExceptions** — the single roster of never-retreat
  exceptions (`Decisionmaking/RetreatExceptions.scala`): its
  `holdsGround` aggregation (static commit, home last line,
  rich/crush/baseless holds, PvZ base guard, PvT natural tank
  guard, strong-advance hold, Reaver holds, worker/reaver
  guards, suicide, ordered
  stands) is what Combat's latch/propagation and FightOrFlee's
  hard `decide(true, ...)` entries both obey. New exceptions
  join there (kernel + seam + decide entry), never as one-off
  gates in movement legs. `FightOrFlee.holdsGround` delegates.
- **leg posture (`AgentActionLog.postureFor`)** — per-hull diagnostic
  grouping of the last act-chain leg into GO_TO_SLOT / HOLD_FIRE /
  ATTACK / REGROUP / RETREAT / MARCH / OTHER, printed as `posture=`
  in temp-log samples. Hull-leg level (which leg owned the frame),
  distinct from squad-level AttackPosture above; steers nothing.
- **PvZ fight gate** — macro-PvZ latch (`PvZFightGate`): under 7
  combat units at ASU ≤135 it forces squad `fightConsensus` off
  (no advance; terminus falls back to return) until ASU ≥145.
  Local forecast fights per hull are untouched (see its header).
- **building stickiness** — last frame's building target stands
  over re-picks while valid, hittable, within 15 tiles, and
  nothing that can hit this attacker is within 15 tiles
  (workers and the sticky target itself don't count;
  `Target.stickyBuilding`).
- **point-blank defense** — enemy defense building within 2 edge
  tiles outranks workers/combat in `Target.best`
  (`isPointBlankThreat` is altitude-relative: ground attackers
  fear anti-ground buildings incl. Creep Colonies, air attackers
  anti-air ones; Focus admits colonies only inside the same
  2 tiles).
- **HoldShot / hold-to-shoot** — dragoon plant in Combat's
  Reposition branch: when the HoldToShoot race (gun ready before
  the chaser reaches speed-scaled effective range) says stand,
  the hull holds its ground instead of kiting back. Kernels in
  `Maneuvering/HoldToShoot.scala`; promoted default 2026-12-27.
- **MacroLite** — StarEngine test harness (tests-starengine):
  wallet/clock/probe-pool driving shipped dispatch kernels on
  engine time for build-order scenarios.
- **BeDetector / BeCorsair** — dedicated drivers claimed in
  `Agent.execute` below `tryDodge`: detector survival/escort/scout
  legs (`Micro/Actions/Protoss/Detector/BeDetector`); corsair
  flee + overlord dance claims, with hunts as intent legs in
  `SquadAcePilots` (`Micro/Actions/Protoss/Corsair/BeCorsair`).
- **SquadAcePilots** — ace-pilot squads (corsairs): fleet/scout
  tasks at squad level plus per-hull hunt intents (C1 legs).
