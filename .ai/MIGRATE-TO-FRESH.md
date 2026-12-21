# MIGRATE-TO-FRESH: decisions deferred from the conventions review

Owner order (2026-12-20): work happens on this branch/tree. The
previous solution (months of work, abandoned) lives in the EriWave2
folder (/sc-ai/EriWave2) on branch `f/dropped-messy-2026`. This file
collects the conventions questions that need a careful decision
before any porting - consult the old branch for how things looked,
never port blindly. Rule 30 was relaxed immediately (mechanical
causes allowed). Sections 1-2 were DECIDED 2026-12-20 and sections
3, 4, 6 on 2026-12-21 (below); section 5 is the encoded record
(rules 32-38), not an open decision. No section remains open.

## 1. BehaviorContract system (conventions rule 3) - DECIDED

DECISION (owner, 2026-12-20): the full contract system is NOT
ported. No abstract trait, no registry, no tree-wide declarations
(the old branch's 39-line trait needed a 494-line registry suite
and touched every behavior - 81 Action files here - for behavior
the ancestor already gets from `allowed()` per action, the
technique transition graph's built-in hysteresis, and rule 10's
entry/release pairs). Adopted instead, the light contract for
EPISODIC/STATEFUL behaviors only (missions, scouting tasks,
latch-holding behaviors - anything that owns a unit's frames
across frames): two named pure predicates, enter and exit, beside
the behavior, pinned by a suite per rule 40, plus a header line
naming unit kind and race. Stateless per-frame brains (the Fight
chain) are exempt by design: their contract already lives in
`allowed()` plus their position in the chain, and duplicating it
would create two sources of truth. Full port is revisited only if
dispatch misfires become a measured, recurring failure on this
tree. Conventions rule 3 is narrowed to this scope.

## 2. Fragmentation vs TDD (rules 2 + 8 + 23, and the header principle) - DECIDED

## 2. Fragmentation vs TDD (rules 2 + 8 + 23, and the header principle)

Owner direction (2026-12-20): avoid any refactoring until tests
exist. Strategy adopted: migrate suites class-by-class from the old
branch; each suite either greens against existing code here (free
verification the class survived the fork) or fails and names the
missing/changed production piece - that failure list is the port
queue, in dependency order. No extraction justified by the old
branch's SRP habits until its suite is green here.

DECISION (owner, 2026-12-20): this strategy is confirmed as
settled policy, not an open question - after the SquadDarkTemplar
readability refactor landed without a pinning suite and had to be
retroactively pinned with pure kernels + suite (which is exactly
how the missing-coverage problem surfaced). It is codified twice:
conventions rule 2 (TDD, pure kernels beside callers) and rule 40
(tests before refactoring: no extract/move/rename/split without a
green pinning suite first; the refactor commit changes structure
only). Rules 8/23 (extend, never rewrite / grow existing logic)
stand as written. The remaining work is execution only: the
migration queue, batch ritual and per-suite review discipline
live in next/test-migration.md.

Batch 1 landed (2026-12-20): HitCounterSuite, ArmyStrengthSuite,
WoundMarginSuite - all green against classes already present here.
Deferred from batch 1 (production class absent here, port class
first): DeathWatch, ErrorLedger, MacroSim, Separation.
Import-based tiering undercounts missing classes (same-package
references are invisible to it) - compile verdicts rule, so treat
the inventory as a lower bound. (An earlier draft of this section
also listed Separation among the landed batch-1 suites; it is
deferred - the queue in next/test-migration.md is the record.)

Inventory (2026-12-20): 386 suites there not yet here at count
time; this tree has since grown past 14 suites - 93 base tests
green including the new SquadDarkTemplarSuite (conventions rule
40). The live queue and counts are in next/test-migration.md.

## 3. Doctrine gate (rule 29) - DECIDED (light)

DECISION (owner, 2026-12-21): light version adopted, in the
smallest possible form - ONE sentence appended to rule 20 (the
verdict rides along for behavior changes: frame, invariant,
PROCEED/REDIRECT/REFUSE; veto names its fallback owner; threshold
tweak needs a game first; owner override after REFUSE marked in
the commit). Rule 29 slimmed to a pointer at that sentence; the
full pre-implementation ceremony is dropped. Rationale: §2's
evidence landed (test-first is settled policy, behavior changes
in this session already ran on frame+verdict informally), and
rules 1/20 plus the second overriding principle already carry the
skepticism half - the gate's only non-duplicated kernel was the
verdict line, so that is all that survives.

## 4. Duel organization (rule 26) - DECIDED (ancestor idiom)

Owner question: is advanced play impossible without splitting
behaviors by enemy race and specific enemy unit? Evidence from
this tree: PurpleWave compresses that complexity into (a) one
generic duel machine (techniques in Combat), (b) per-OUR-unit
brains (BeDragoonVsSlowlot, BeZealotVsZealot, BeReaver...),
(c) target filters keyed on the VICTIM class (VsTank, Vulture,
AntiAir, Reaver...), (d) threat-class conditions inside techniques
(potshot Fallback vs IsSpeedling, aerial SuperKite for
Wraith/Mutalisk), (e) the FightOrFlee sim verdict per hull, and
(f) per-matchup STRATEGIES for macro only (Playbook profiles).
Matchup-specific micro exists, but keyed on victim class inside
shared seams - never on race trees with duplicated posture/
production logic (that was the old branch's over-split).

DECISION (owner, 2026-12-21): ancestor idiom adopted. Duel micro
splits by (our unit, victim class) inside shared seams - brains
in the Fight chain, victim-class filters, threat conditions in
techniques (rules 25, 36; one sentence appended to rule 36 names
this explicitly). Rule 26 narrowed to macro only: PvP()/PvZ()/
PvT() dispatch lives in gameplans/Playbook profiles where it
already exists. Per-race duel trees only on a repeating, measured
failure the idiom cannot express - none observed on this tree.

## 5. Architecture difference: execution funnel vs decision objects

Status: record, not an open decision - the watch-outs below are
encoded as conventions rules 32-38.

PurpleWave (here): decisions are many but execution is funneled.
Per hull per frame: `Agent.execute` runs ONE intent action (after
the tryDodge pre-gate); inside the duel ONE technique executes and
returns (`Combat` technique machine, transitions restricted by the
Techniques graph - hysteresis by construction); movement leaves
through ONE summation point (`MicroPathing.moveForcefully` over the
summed forces, traffic pushes mediated by priority). Cohesion is
emergent (spacing/regroup/target forces + squad terminus). Failure
mode is local: a wrong technique for a few frames, never two
writers issuing contradictory orders in the same frame.

f/step-a (old branch): decisions were centralized as stored data
(`ClusterPosture` latch, `RetreatVerdict`/`MotionVerdict` buses,
`PackCohesion` sealed verdict cached per frame, `MarchTerminus`
single destination writer) - but execution stayed split across the
tactic phase (terminus/intent) and the micro phase (duel phases,
dress, technique ladder) at different vintages. Each decider was
internally consistent; interactions oscillated (queue evidence:
Move>Attack flaps traced to marchHome re-derivation, drill feet
with three owners, three rejoin radii bands; the CoherePack
collapse shipped because multi-row cohesion paralyzed). The
paradox: "one decider per question" centralized answers, not
writes - and paralysis lives in the writes.

Watch-outs for this tree (owner order, from the failure above):
- Never add a second movement writer; new behavior takes an
  existing execution slot (intent action / technique / force) and
  names what it demotes.
- A new decider must name its execution slot AND its vintage
  (computed when, read when) before it may exist.
- Cohesion via forces/terminus first; an explicit walk-home
  verdict only if it owns the terminus slot exclusively.
- Stored state (latches) only where flicker is measured, not as
  the default architecture.
- Arbitration changes are verified by flap counts (focus log /
  probe / detect-cycles), never by single games.

## 6. One writer per movement (rule 9) - DECIDED (funnel vocabulary + gate)

PurpleWave approximates it differently: many contributors, one
summation. Combat techniques return on first claim per frame;
the intent action chain is first-claim via unready; traffic
pushes (Commander pushThrough/pushAway) and force summation
(MicroPathing.moveForcefully over summed forces) are designed
multi-writer points, mediated rather than exclusive. So the
letter of rule 9 is violated in spirit (pushes overlay movement
decisions), the discipline is different (first-claim + summation
+ sleep/unready), and it demonstrably works.

DECISION (owner, 2026-12-21): keep the principle, rewritten in
funnel vocabulary (rule 9: contributors vote forces/technique/
intent; one execution slot issues the move; second direct writer
refused unless it replaces the first), AND keep the gate with a
fresh allowlist. Evidence at decision time: the gate enumerated
26 unlisted writers, every one a legitimate ancestor writer
inside an existing slot (duel machine safety/chase, Retreat
survival, shuttle/drop pair logistics, scouting construction
tasks, squad defense, Fight-chain brains) - no rogue parallel
writer exists on this tree. All 26 were reviewed and pinned
(2026-12-21, gate now exits 0), and the gate joined the verify
ritual in tools.md: a NEW unlisted writer is the tripwire for
exactly the failure that killed the old branch. Revisit only if
movement bugs recur outside the slots.
