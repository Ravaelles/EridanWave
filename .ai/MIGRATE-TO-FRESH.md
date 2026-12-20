# MIGRATE-TO-FRESH: decisions deferred from the conventions review

Owner order (2026-12-20): work happens on this branch/tree. The
previous solution (months of work, abandoned) lives in the EriWave2
folder (/sc-ai/EriWave2) on branch `f/dropped-messy-2026`. This file
collects the conventions questions that need a careful decision
before any porting - consult the old branch for how things looked,
never port blindly. Rule 30 was relaxed immediately (mechanical
causes allowed); everything else below is deliberately undecided.

## 1. BehaviorContract system (conventions rule 3)

The old branch made every behavior declare appliesToUnit/Races/
enter/exit under a registry guard. This tree has no BehaviorContract
at all. Open question: port the contract system (and its registry
suite), declare it aspirational for new code only, or drop the rule?
Porting touches every Action subclass - evaluate against the
test-migration batches below first; do not decide on faith.

## 2. Fragmentation vs TDD (rules 2 + 8 + 23, and the header principle)

Owner direction (2026-12-20): avoid any refactoring until tests
exist. Strategy adopted: migrate suites class-by-class from the old
branch; each suite either greens against existing code here (free
verification the class survived the fork) or fails and names the
missing/changed production piece - that failure list is the port
queue, in dependency order. No extraction justified by the old
branch's SRP habits until its suite is green here.

Batch 1 landed (2026-12-20): HitCounterSuite, ArmyStrengthSuite,
WoundMarginSuite - all green against classes already present here
(full base suite 82 tests). Deferred from batch 1 (production
class absent here, port class first): DeathWatch, ErrorLedger,
MacroSim, Separation. Import-based tiering undercounts missing
classes (same-package references are invisible to it) - compile
verdicts rule, so treat the inventory as a lower bound.

Inventory (2026-12-20): 386 suites there not yet here (14 exist).
Import-based tiering undercounts (same-package references are
invisible), so compile verdicts rule. Batch 1 (suites for classes
already present here): HitCounter, ArmyStrength, WoundMargin,
Separation. Deferred from batch 1 because the production class
does not exist here yet - port class first, then suite:
DeathWatch, ErrorLedger, MacroSim (scheduling sim), plus
UnitBehaviorLog/BehaviorLog (file forensics loggers).

## 3. Doctrine gate (rule 29)

PROCEED/REDIRECT/REFUSE before every behavior change fit the old
branch's decider architecture; on this ancestor tree it mostly
duplicates rule 1 (skepticism) and rule 20 (disagree + pause).
Candidate: light version (frame + invariants named in the commit
message only, no REFUSE). Decide with §2's evidence: if test-first
migration makes behavior changes rarer and sharper, the light
version is enough.

## 4. Duel organization (rule 26) - how PurpleWave actually copes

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
production logic (that was the old branch's over-split). Open
decision: keep the ancestor idiom (split by victim class where
behavior truly differs, rule 25) vs reintroduce per-race trees.
Recommendation recorded for the decision: ancestor idiom first;
per-race splits only with a repeating, measured failure the
idiom cannot express.

## 6. Architecture difference: execution funnel vs decision objects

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

## 5. One writer per movement (rule 9) - does PurpleWave break it?

PurpleWave approximates it differently: many contributors, one
summation. Combat techniques return on first claim per frame;
the intent action chain is first-claim via unready; traffic
pushes (Commander pushThrough/pushAway) and force summation
(MicroPathing.moveForcefully over summed forces) are designed
multi-writer points, mediated rather than exclusive. So the
letter of rule 9 is violated in spirit (pushes overlay movement
decisions), the discipline is different (first-claim + summation
+ sleep/unready), and it demonstrably works. Open decision: keep
principle without the blocking gate (current leaning), keep gate
with a fresh allowlist, or drop both. Decide after §2's batches
show where movement bugs actually recur on this tree.
