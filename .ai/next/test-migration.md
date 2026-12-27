# Test migration from f/dropped-messy-2026

Owner direction (2026-12-20): before any refactoring, migrate the
old branch's suites here class by class, so behavior is pinned by
tests before we touch it. No extraction justified by the old
branch's habits until the suite is green here.

## Status (2026-12-27): STOPPED by owner decision

Coverage of kernels that exist in this tree is pinned where
subjects match. Landed batches: the 2026-12-20 inventory batch
(HitCounter, ArmyStrength, WoundMargin, AgentActionLog,
GameSummary, Chokes, CombatEvalLabel, ExpansionReasons),
SquadDarkTemplar kernels, DeathWatch, ErrorLedger, Separation,
UnitBehaviorLog/BehaviorLog, ObserverScout (adapted),
RevealExpansion, PlacementQuery (trimmed),
ReaverShuttleStaticAttack + gates (StaticAttack rows),
OverlordSnipe, TargetFilterFocus, ConvertBWAPI (adapted to
ancestor angle semantics). Everything else triaged was DROPPED
with reasons recorded in git history: suites pinning
old-branch-only kernels (no subject here, or semantics this
tree deliberately diverged from - porting those assertions
would pin a wrong spec or duplicate concepts rule 23 forbids).
Resume only if a touched area needs a pin.

MacroSim note (unchanged): the old MacroSimSuite pins its fork's
kernels (insertAt pacing, suppressZealots, Steals* payloads,
BuildLatency latch) - none exist here. Adopting means the fork
wholesale + owner decision + macro A/B batches. The harness
side landed instead as MacroLite (tests-starengine), calling
this tree's extracted dispatch kernels.

## Per-batch ritual (if resumed)

Copy suite -> targeted run -> triage failures (missing class /
semantic drift / wrong assertion) -> commit batch with the
triage outcome per suite in the message. Never bulk-copy.
For every suite, before trusting it: does the production class
exist here with the same semantics (compilation is the real
filter - import analysis undercounts), and do the assertions
describe behavior this tree INTENDS (PurpleWave ancestor
semantics + explicit owner orders)? Adapt the suite to the
intended behavior and say so in the commit, or drop it with
the reason recorded here.
