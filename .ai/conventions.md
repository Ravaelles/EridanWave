# Working conventions

Overriding principle (owner order): one question, one decider. New
doctrine ships as a pure decider beside its kernels with a red-first
suite; legs only execute the verdict and never branch on game reads.

Ordered most to least important. Each is one rule; keep them short.

1. **Skepticism first, context always.** Question every proposal - the owner's
   and your own - from one level up: what is this concept FOR, and which
   units does it touch? Air or ground, armed or unarmed, seen or detected
   on both sides, mobile or held - a rule right for Dragoons can be wrong
   for Zealots, a fix proven on UMS can break ladder. State the unit
   context before the change, validate it after.

2. **TDD, no exceptions.** Complex rules ship test-first: a failing
   suite, then code that greens it. Pure kernels beside their callers
   (`*Suite` mirrors `src/`, never co-located); game-coupled reads
   stay behind thin seams (`TestKit` seeds game-free geometry).
   Temporary repro suites are cheap; keepers live in
   `tests-starengine/` (tagged slow, never in the default suite).
   The legacy `tests/` folder is grandfathered - leave it alone.
3. **Every unit behavior inherits its contract.** Every stage, action and behavior states, on the shared parent, which units it ever touches (`appliesToUnit`), which races (`appliesToRaces`), when it starts (`enterCondition`) and when it releases (`exitCondition`) - all four abstract, no defaults, so a behavior that forgets one does not compile and the template consults all four before `execute`/`perform` runs. Every unit-controlling dispatch still answers in `UnitControl`, never a bare boolean. Pure movers (feet only) and pure kernels (suite-pinned deciders) are exempt by design - legs execute, kernels decide.
4. **Reproduce before fixing.** Every behavior change starts from a
   live game or a StarEngine repro - StarEngine first, add the missing
   mechanic if it lacks one. Never fix blind.
5. **Verify by execution.** Run the code, run the tests, read the
   evidence. State hypotheses and outcomes; distrust any claim the
   last run did not confirm.
6. **Green commits per unit, never push unsolicited.** A finished unit
   (green build, green tests, clean style gate) commits at once with
   an English message - including hunks you did not author, as long
   as they belong to the unit. Docs ride along, never alone. Never
   red, never pushed unless asked.
7. **English code, user's language out.** 100% of code, comments and
   commits in English; talk to the user in their language.
8. **One reason to change; extend, never rewrite.** SRP/OCP: new
   behavior arrives as a new object plus one dispatch line, never as
   a rewrite of untouched code.
9. **One writer per movement.** A behavior votes a posture OR moves a
   unit to its slot - never both, never a free map point. Unlisted
   writers fail the `decision-writers` gate until they answer: which
   posture, do slots stay, where is the hysteresis. Named exceptions:
   survival, boarding, pair logistics, slotless doctrines.
10. **Hysteresis lives in `Latch`; every edge ships entry and release.**
   Unit-keyed holds go through `Latch` (reset per game), never a fresh
   map. A threshold naming one side only is incomplete - ask for the
   other before coding it.
11. **One verdict per question.** Retreat, motion, production: a single
   object owns it and every reader obeys. A new vote-holder merges
   into the existing one instead.
12. **Every fix gets an architecture review.** One paragraph per solved
    problem: third instance of the shape? Shared gate, pure kernel,
    deleted special case? Log it in the fixing commit message (the
    challenges file was retired; git log is the record).
13. **Rebuild the bot jar when done.** Run `scripts/build-jar.sh`
    before the final message so the owner never waits on a cold build.
14. **The owner's tree changes are theirs.** A dirty working tree is
    the owner's hand: pre-analyze, adopt, split unrelated hunks,
    commit separately. Never drop, absorb, or leave past the session.
15. **Diagnostics through the ledger; stdout is the launcher's.**
    Per-frame noise goes to `ErrorLedger` with a greppable
    `area.Cause.at:line` key, never raw spam. In-game words go through
    the logger; `System.out` is for launchers only (DeathWatch death
    reports excepted).
16. **Tiles unless pixels.** New thresholds in tiles; convert once at
    the seam. Existing `pixel*` engine APIs stay.
17. **Blank lines around `return`, nothing else.** Gate only your own
    new violations; never reformat untouched legacy code.
18. **Protoss unit packages import races explicitly.** The package name
    shadows matchers - import `{Protoss, Terran, ...}` by name, never
    wildcard.
19. **Doctrine outranks `Target` and says so.** A pre-`Target` override
    is one target, fixed priority, documented in its header. No second
    scoring ladder for the same question; squad assignment belongs in
    `Target` as a filter instead.
20. **Disagree with a better idea; investigate cheapest-first.** Say so
    and propose it instead of executing blindly; pause for
    confirmation when the direction is materially different. Prefer
    the smallest investigation that unblocks a confident fix.
21. **UMS and StarEngine judge behavior; ladder validates.** Maps and
    suites are the source of truth, ladder games only confirm.
22. **Line endings are LF, locked by `.gitattributes`.** The tree was
    mixed CRLF/LF and the friction (edit misses, git warnings) cost more
    than the one-time sweep, so everything is LF now - except `*.bat`,
    which stays CRLF because cmd.exe requires it. No whitespace-only or
    line-ending-only edits.
23. **No new edge cases; grow the existing logic.** Before adding a
    concept (behavior, kernel, gate, holder, picker), name the closest
    existing object and prove in review that the need cannot be a
    parameter, branch, or range of it. A second implementation of an
    existing shape - a second kiter, holder, approacher, or target
    picker - is rejected in review; extend the first one instead.
    `TankHug`/`KiteTo` and the half-dozen `HoldPosition` gates are the
    cautionary tale.
24. **No status pings while games run in the background.** Launching a
    batch (or any background game) is not a message - the owner gets a
    notification per message and reads it as done. Stay silent until
    every background game finished and the verdict is written; the
    resume after the batch result is the next message, never the
    launch.
25. **Scope behavior by matchup, prove it on a matrix.** Every behavior
    change ships split by race and enemy (PvP vsDragoons/vsZealots,
    PvZ vsZerglings/vsHydralisks, PvT, UMS-only) wherever the logic
    genuinely differs - independent methods, never one forced shape;
    suite pins every split. Keep needs a regression matrix first: one
    map per matchup family (PvP mass, PvP duel, PvZ) green before the
    verdict counts.
26. **Organize duels by enemy race, then by enemy.** Duel concepts live
    one level per enemy: PvP(), PvZ(), PvT() dispatch to per-enemy
    methods and classes (vsDragoon(), vsZealot(), vsZergling(),
    vsHydralisk(), vsVulture()...) - never one branchy body switching
    on race inline. A fix for one enemy never touches another's path:
    shared kernels stay shared, enemy logic stays separate, and the
    ladders route instead of branching.
27. **Survey once, verdict twice.** Multi-map check batches (does it
    attach? does it pass? smoke after a refactor) run every map once
    (`--times=1`). Repeating a map (`--times=2` or more) is reserved
    for A/B verdicts on the tuned map or mechanic - the only place
    W-L means anything. A single rep never decides keep/revert.
    Named-map runs are single-map single-rep: when the owner names a
    map, run only that map, only once (`--maps=<it> --times=1`) -
    no standing-order companions, no verdict reps.
28. **Match the evidence to the question.** Not every change needs
    games, and not every question needs W-L. Mechanism questions
    ("does this gate fire?", "who orders this retreat?") get ONE
    instrumented game on the relevant map (TEMP probe armed for
    the run, reverted after) plus log forensics
    (`scripts/behavior_audit.py`, per-unit act/order counts) -
    including over historical logs in `out/`, before any new run.
    Integration questions ("does it break anything?") get the
    suites plus one smoke game with error-ledger review. W-L
    verdicts get batches only where variance allows one: skip or
    down-weight degenerate games (NOATTACH, REFUSED, transient
    traces, k0/l0 timeouts), and prefer per-frame rates over
    totals where foe variance dominates. A batch that cannot
    decide is not run twice.

38. **Doctrine gate (owner order 2026-12-13): no behavior change without a verdict.** Before implementing, the assistant states: (1) the frame - which unit, what happens today per trace/log, what should happen instead; (2) the invariant(s) at stake from `.ai/architecture.md`; (3) the verdict: PROCEED, REDIRECT (with the concrete alternative), or REFUSE (with the reason). A new veto must name its fallback owner; a new decider merges into the existing vote-holder; a threshold tweak needs a game first. Green tests are necessary, never sufficient - suites pin parts, the invariants pin the whole. An explicit owner override after a REFUSE is always allowed, but the commit message marks it as such and opens a watch item, so future breakage traces back to the decision, not to the code.
