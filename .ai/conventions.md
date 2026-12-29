# Working conventions

Overriding principle (owner order): one question, one decider. New
doctrine ships as a pure decider beside its kernels with a red-first
suite; legs only execute the verdict and never branch on game reads.

Second overriding principle (owner order, 2026-12-20): skepticism
toward the owner's own directions. The agent always holds its own
view of the correct solution, evaluates every requested step
against the code and the evidence BEFORE executing it, and keeps
in mind that the owner may be wrong - and often will be. When the
requested direction looks wrong, say so plainly, with the better
alternative and its evidence (rules 1, 20, 29), before spending
work on it; silent compliance is a failure mode, not obedience.
Boundary: on strategic questions the owner's call stands after the
verdict is stated (rules 29-30); on factual and kernel questions
the evidence wins and the agent must defend it.

**Where we work:** this project (EridanWave, current branch). The
previous solution we worked on for months and then abandoned lives
in the EriWave2 folder (/sc-ai/EriWave2) on branch
`f/dropped-messy-2026` - consult it for how the old solution looked,
never port from it blindly. It died of architecture: it bypassed
concepts PurpleWave already had and piled parallel machinery on
top until complexity overwhelmed steering (knowledge.md
"Project history"; guardrails 32-38 below). Before any new concept, prove no
similar one exists here first (rule 23). The owner knows the
PurpleWave codebase negligibly - explain new concepts plainly and
record them in `.ai/glossary.md`. This tree's `.ai/` is the pruned,
current knowledge base; the full old base stays on that branch.

Ordered most to least important. Each is one rule; keep them short.

1. **Skepticism first, context always.** Question every proposal from one level up: what is it FOR, which units does it touch? A rule right for Dragoons can be wrong for Zealots, a fix proven on UMS can break ladder. State the unit context before the change, validate it after. This applies to the owner's proposals too (second overriding principle above) - the agent's own correctness verdict comes before execution, never after.
2. **TDD, no exceptions.** Complex rules ship test-first: a failing suite, then code that greens it. Pure kernels beside their callers (`*Suite` mirrors `src/`); game-coupled reads behind thin seams. Keepers live in `tests-starengine/` (tagged slow); the legacy `tests/` folder is grandfathered.
3. **Episodic behaviors declare enter/exit.** A behavior that owns a unit's frames across frames (mission, scouting task, latch-holding) declares two named pure predicates - enter and exit - beside it, pinned by a suite (rule 40), plus a header line naming unit kind and race. Stateless per-frame brains (the Fight chain) are exempt by design: their contract is `allowed()` plus chain position, never duplicated into a second source of truth. No abstract trait, no registry (decision 2026-12-20, was MIGRATE-TO-FRESH §1). Pure movers and pure kernels are exempt as before.
4. **Reproduce before fixing.** Every behavior change starts from a live game or a StarEngine repro - StarEngine first. Never fix blind.
5. **Verify by execution.** Run the code, run the tests, read the evidence. Distrust any claim the last run did not confirm.
6. **Green commits per unit, never push unsolicited.** A finished unit (green build, tests, style gate) commits at once with an English message. Docs ride along, never alone. Never red, never pushed unless asked.
7. **English code, user's language out.** 100% of code, comments and commits in English; talk to the user in their language.
8. **One reason to change; extend, never rewrite.** New behavior arrives as a new object plus one dispatch line, never as a rewrite of untouched code.
9. **One execution slot writes movement.** Contributors vote - forces, the technique choice, intent terminus/targets - and exactly one slot issues the move per hull per frame (`Agent.execute` -> technique first-claim -> `moveForcefully` summation; traffic pushes mediated by priority). A second direct writer is refused unless it replaces the first (rules 32, 38). `scripts/decision-writers.py` inventories `.decision.set`/`forceTo`/`Commander.move` writers against its allowlist: a new unlisted writer must answer which posture/slot it serves, whether slots stay, and where its hysteresis lives before it is pinned. Exceptions: survival, boarding, pair logistics, slotless doctrines.
10. **Hysteresis lives in `Latch`; every edge ships entry and release.** Unit-keyed holds go through `Latch` (reset per game), never a fresh map. A threshold naming one side only is incomplete.
11. **One verdict per question.** Retreat, motion, production: a single object owns it and every reader obeys. A new vote-holder merges into the existing one instead.
12. **Every fix gets an architecture review.** One paragraph per solved problem - third instance of the shape? Shared gate, pure kernel, deleted special case? Log it in the fixing commit message; git log is the record.
13. **Rebuild the bot jar when done.** Run `./build-jar.sh` before the final message so the owner never waits on a cold build.
14. **The owner's tree changes are theirs.** A dirty working tree is the owner's hand: pre-analyze, adopt, split unrelated hunks, commit separately. Never drop, absorb, or leave past the session.
15. **Diagnostics through the ledger; stdout is the launcher's.** Per-frame noise goes through the diagnostics logger with a greppable key (`With.logger` today; the `ErrorLedger` port is queued in next/test-migration.md), never raw spam. `System.out` is for launchers only.
16. **Tiles unless pixels.** New thresholds in tiles; convert once at the seam. Existing `pixel*` engine APIs stay.
17. **Blank lines around `return`, nothing else.** Gate only your own new violations; never reformat untouched legacy code.
18. **Protoss unit packages import races explicitly.** The package name shadows matchers - import `{Protoss, Terran, ...}` by name, never wildcard.
19. **Doctrine outranks `Target` and says so.** A pre-`Target` override is one target, fixed priority, documented in its header. No second scoring ladder for the same question.
20. **Disagree with a better idea; investigate cheapest-first.** Say so and propose it instead of executing blindly; pause for confirmation when the direction is materially different. For behavior changes the verdict rides along in one line - frame (unit, today per trace/log, intended), invariant at stake, PROCEED/REDIRECT/REFUSE; a veto names its fallback owner, a threshold tweak needs a game first, and an owner override after REFUSE is marked in the commit.
21. **UMS and StarEngine judge behavior; ladder validates.** Maps and suites are the source of truth, ladder games only confirm.
22. **Line endings are not a concern (owner order 2026-12-20).** Preserve each file's existing endings; never convert files on purpose and never make line-ending-only edits. No LF/CRLF mandate either way - do not think about it.
23. **No new edge cases; grow the existing logic.** Before adding a concept, name the closest existing object and prove the need cannot be a parameter, branch, or range of it. A second kiter, holder, approacher, or target picker is rejected in review; extend the first one instead.
24. **No status pings while games run in the background.** Stay silent until every background game finished and the verdict is written; the resume after the batch result is the next message, never the launch.
25. **Scope behavior by matchup, prove it on a matrix.** Split by race and enemy wherever the logic genuinely differs; suite pins every split. One map per matchup family green before the verdict counts.
26. **Organize macro by matchup, duels by victim.** PvP()/PvZ()/PvT() dispatch belongs to gameplans/strategies (Playbook profiles) - never one branchy body switching on race inline. Duel micro splits by our-unit brain + victim class inside shared seams (rules 25, 36): BeDragoonVsSlowlot, VsTank filters - a fix for one victim never touches another's path, and per-race duel trees need a repeating measured failure that idiom cannot express.
27. **Survey once, verdict twice.** Check batches run every map once (`--times=1`); repeats are reserved for A/B verdicts. A single rep never decides keep/revert. Owner-named maps run alone, once.
28. **Match the evidence to the question.** Mechanism questions get ONE instrumented game plus log forensics (including historical logs in `out/`); integration questions get the suites plus one smoke game; W-L verdicts get batches only where variance allows one (down-weight NOATTACH/REFUSED/k0/l0). A batch that cannot decide is not run twice.
29. **Doctrine gate, light.** The verdict discipline lives in rule 20's one line (frame + invariant + PROCEED/REDIRECT/REFUSE); the full pre-implementation ceremony is dropped (decision 2026-12-21, was MIGRATE-TO-FRESH §3). Green tests are necessary, never sufficient; an explicit owner override after REFUSE stays allowed and is marked in the commit.
30. **Mechanical causes are fair game; strategic verdicts are the owner's.** Occurrence and mechanism questions get answered from traces/logs, including root-cause conclusions backed by a reproducible signature (attach flake = stale Wine session state; %-format crash = unescaped label). What stays with the owner: strategic loss verdicts (why a game was lost strategically) and speculative fixes from single traces - there, report counts and mechanism, propose the instrument or fix, let the owner call the strategy.
31. **No UMS/ladder behavior splits.** One behavior reads one set of values on every map; a branch on `umsMode` in combat, movement or targeting code is refused unless it names the absent input it replaces (no bases, no economy, no BWTA geography). Sanctioned exception, named at the seam: the baseless-map retreat limiter - fallbacks need the army-share floor where there is nowhere to rout to - read as a situation (no bases on the map), never as a map-type flag where the situation is readable.

## Architecture guardrails (this tree, 2026-12-20)

Learned from the abandoned branch (full post-mortem in git history, was MIGRATE-TO-FRESH §5):
its deciders were each internally consistent, yet orders flapped
for months because execution stayed split across tactic/micro
vintages. PurpleWave avoids that structurally - one execution slot
per hull per frame, one technique return, force summation at a
single point. These rules protect that property; they add no new
machinery and fix nothing retroactively.

32. **One execution slot per movement.** New behavior runs inside an
    existing slot (`intent.action`, a combat technique, a force
    contribution) and names what it demotes. A second movement
    writer is refused unless it replaces the first. ("Slot" means
    execution slot - the one code point allowed to issue movement
    this frame - not a formation station; see `.ai/glossary.md`.)
33. **New decider = slot + vintage + override.** Any new decider
    object declares which execution slot it writes through, when it
    is computed vs read (its vintage), and which existing decision
    it overrides or demotes. No slot/vintage named, no decider.
34. **Cohesion through forces and terminus first.** An explicit
    cohesion verdict is allowed only when it owns the terminus slot
    exclusively; spacing/regroup forces are the default mechanism.
35. **Stored state is earned by measured flicker.** Latches, buses
    and posture objects require a measured oscillation on this tree
    (flap counts, see rule 37); per-frame recompute inside the
    existing machine is the default.
36. **Split by victim class inside existing seams.** Matchup-
    specific behavior goes into filters, techniques and brains
    keyed on the victim class (the PurpleWave idiom), not into
    per-race trees; a per-race split needs a repeating measured
    failure that idiom cannot express (decision 2026-12-21, was MIGRATE-TO-FRESH §4).
    Duel splits key on (our unit, victim class) pairs inside the
    Fight chain - BeDragoonVsSlowlot, BeDarkTemplar-vs-mines -
    never race trees (rule 26 carries macro only).
37. **Arbitration changes prove themselves by flap counts.** Any
    change touching who writes movement is verified with
    probe/focus/cycle counts before-and-after on the same maps;
    a single game never verdicts arbitration (rule 27 applies).
38. **Intent is the only squad→unit command channel.** Squads write
    intent (`terminus`/`station`/`redoubt`/`action`/`targets`/
    `canFight`) via `unit.intend(this).set*` — never direct move
    orders — and units execute it in `Agent.execute`'s single slot.
    New unit-controlling functionality plugs into an existing
    execution slot (a technique condition, a brain in the Fight
    chain like `BeDragoonVsSlowlot`, a force contribution, or an
    intent field a squad already writes); micro code never writes
    `terminus`. Before inventing vocabulary, read `.ai/glossary.md`.
39. **Branch on the situation, not on the map kind.** An
    `if (umsMode)` is allowed only for logic absolutely typical of
    UMS maps (no macro game at all) and must say so in its comment.
    Everything else names the absent input instead: a missing main
    is a situation (baseless map, or main destroyed mid-game while
    the game is still winnable), read through total accessors like
    `mainBaseOrBuilding` - never a fresh `ourBases.isEmpty` special
    case scattered per call site (rule 31 applies).
40. **Tests before refactoring.** No refactor (extract, move, rename,
    split) lands without a green suite pinning the touched unit's
    current behavior first - port the old branch's suite or write a
    new one (pure kernels beside the caller where the unit is
    game-coupled). The refactor commit then changes structure only:
    the pinning suite passes unchanged, or its edits are listed in
    the commit as seam moves only. A refactor that discovers
    untested behavior stops and tests first (owner order
    2026-12-20, after the SquadDarkTemplar refactor landed without
    a pinning suite).
41. **Temp-log the unit before theorizing further.** If a UMS-map
    problem survives two fix attempts, behavior-sequence logging
    of the most-related unit is MANDATORY before the next change:
    use Combat.perform's TEMP-LOG hook
    (`TempUnitLog.shouldTempLogThisUnitToFile` /
    `logToTempFile`, env `ERIDANWAVE_TEMP_UNIT_LOG=1` or file arm
    `bwapi-data/write/temp-log.txt` (`1`/`all`) - scbw launchers
    may not propagate env into the bot JVM, change-only
    lines in `bwapi-data/write/temp-unit.log`, same chain format
    as CherryVis decisions) on the unit closest to the problem
    (e.g. the dragoon nearest the enemy), run one game, and READ
    the sequence before proposing the fix. Apply it much earlier
    whenever actual behavior is opaque - the sequence, not the
    theory, decides. The hook stays in code permanently (disable
    via env, comment out rather than delete). Owner order
    2026-12-21, after three rounds of formation fixes that
    theorized past the unit's actual behavior.
42. **Prove before you fix; one variable at a time.** Before any
    behavior change, name the metric that decides success (e.g.
    median distance-to-station in the first 300 frames, arrivals
    at <=48px, station jump rate) and baseline it from logs
    BEFORE touching code. Change exactly one mechanism per
    attempt (anchor OR apex OR gate OR assignment - never a
    stack), re-measure the same metric, and revert the change
    if it does not move; do not layer the next hypothesis on
    top of an unproven one. Distinguish proven defects (log
    evidence) from hypotheses in commits and reports; a
    hypothesis is labeled as such and earns implementation only
    through a discriminating experiment (A/B, frozen-variable
    run, audit line). After two failed attempts on the same
    symptom, ONLY measurement instrumentation may land until
    the mechanism is evidenced (rule 41 is the instrument).
    Owner order 2026-12-21, after the formation saga: six
    rounds of stacked gates and geometry changes, each
    individually plausible, none measured against a predefined
    criterion - convergence took longer than the mechanism
    itself warranted. W-L at small n and visual impressions
    are never the metric; the metric is chosen from the logs
    first, then the game is run.
43. **Read live concepts live.** A value another subsystem
    recomputes on its own cadence (formation placements each
    tactic tick, engaged state each frame, a mate's pixel)
    must be read from that source at use time. Cached copies
    diverge silently - the copy keeps answering after the
    source moved on, and the divergence presents as
    mysterious behavior everywhere else (frozen slots standing
    still while live placements rebuilt elsewhere, then a
    wholesale jump at release; a streak read as a latch while
    contact flickered off each frame). If state must be
    stored, its invalidation names the source's rebuild
    cadence and a measured oscillation justifies it (rules
    10, 35); otherwise derive the answer at read time, however
    derived it is (slotError and mate-glue are derived, not
    stored). Owner order 2026-12-22, after the formation
    cycle: most "impossible" behaviors traced back to a copy
    outliving its source, not to the source logic itself.
44. **Acceptance tests lead; kernels are the floor.** Every bug
    fix and every non-trivial behavior ships the highest-level
    test that can express it: a StarEngine scenario, a live-game
    audit metric, or a script acceptance test for system
    behavior (force sums, targeting funnels, gate scripts);
    pure-kernel suites only where the decision truly is pure.
    A kernel suite alone never closes a bug whose mechanism
    lives in integration. Every bug found gets a regression
    test at that highest level before its fix lands. Owner
    order 2026-12-22: we care that the system works, not that
    individual classes are exercised.
45. **Act logs name the concrete leg, never the bare brain.** A
    CherryVis/TempUnitLog chain segment must say which leg owned
    the frame (DTWorkerSwing, DarkTemplarCannon, HoldShot,
    DuelCommit claim...), never just the dispatching class
    (`BeDarkTemplar` bare chains hid a living DT raid behind a
    class name, BetaStar trace f13776 - owner order 2026-12-27).
    Brains whose legs act separately remove their Action.act
    entry credit at perform entry (the DuelCommit/BeDarkTemplar
    pattern) and re-act only on real claims; single-leg brains
    whose class name IS the behavior are exempt by definition.
46. **Losing streaks are incidents, not weather.** Two consecutive
    losses against top-tier bots (Stardust, Monster, PurpleWave,
    adias, Dragon) force a reaction: analyze the probable cause
    from traces/metrics FIRST, then report to the owner that the
    streak is happening and what the analysis found - before
    more feature work ships on top of it. A loss against a
    non-top-tier bot (Steamhammer, Crona class) is a RED FLAG
    that must be looked into, not shrugged off as variance.
    Streaks noticed late are un-diagnosable (the regressing
    commit gets buried under later work), so the check happens
    the moment the second loss lands, not at session end.
    Owner order 2026-12-28, after a long losing run went
    unremarked while further behavior changes kept shipping.
47. **UMS smoke/basics regressions stop the line.** The UMS
    smoke gate maps and the basics cycle (`scripts/ums-basics.sh`)
    are the most basic scenarios we own and are expected to pass
    (win) by assumption. If ANY smoke map stops passing, or more
    than one basics map regresses against its last recorded
    result in the dashboard history, STOP feature work: diagnose
    the mechanism from the run logs, fix it, and re-run the
    failing maps. If the fix does not land after a genuine
    attempt (or the cause stays unclear), escalate to the owner
    with the data instead of shipping on top. A smoke PASS by
    gate criteria (fought, no errors) with lost duels is NOT
    "all green" and must never be reported as such. Owner order
    2026-12-28, after a 2W/4L smoke run was reported as PASS
    without flagging the defeats.
48. **A failing UMS Smoke test is analyzed, never shrugged off.**
    Any smoke map that stops passing gets a mechanism diagnosis
    from the run logs before anything else ships - the cause is
    usually a recent change, so name the regressing commit or
    mechanism explicitly. If a genuine attempt finds no correct
    working solution (or the cause stays unclear), the owner
    must be notified with the data - map, result, and mechanism
    evidence - instead of shipping on top of the failure.
    Owner order 2026-12-29.
