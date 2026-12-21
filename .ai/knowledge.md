# Knowledge base - vendored libs, build, and game numbers

## Project history (read this after a context reset)

For months (most of 2026) the bot was built on branch
`f/dropped-messy-2026` in the EriWave2 folder (`/sc-ai/EriWave2`,
sources under `/sc-ai/EriWave2/src`). That solution was abandoned
by owner decision, for an architectural reason: it kept bypassing
concepts PurpleWave already had (its execution funnel, technique
machine, force summation) and built parallel decision machinery
on top - execution split across vintages oscillated, and the
accumulated computational complexity overwhelmed the project
until it could no longer be steered (full post-mortem in git
history, was MIGRATE-TO-FRESH.md §5). This tree was therefore rebuilt fresh on
the original PurpleWave ancestor (dgant/PurpleWave upstream is
verified an ancestor of HEAD), keeping only infrastructure.

Critical lesson, binding for all future work: before implementing
anything new, establish whether a similar concept already exists
in this project (upstream PurpleWave included) and grow that
concept instead of adding a parallel one (conventions rule 23).
The owner has practically negligible knowledge of the PurpleWave
codebase, which makes this diligence doubly important: new
concepts must be explained in plain terms and landed in
`.ai/glossary.md`, never assumed known.

The old code stays available in /sc-ai/EriWave2 as a reference
for how the previous solution looked - consult it, never port
from it blindly; this tree's `.ai/` is the current knowledge base
(see conventions.md header).

## Vendored libs

Third-party code under `3rdparty/` is vendored as plain files, no
submodules: jbwapi + mjson + cherryvis kept, javajps and jbweb
deleted. jbweb peaked as a hardcoded-disabled `JBWEBWrapper`
(every entry point a no-op); this tree's wall system is its own
`Placement.Walls`, so jbweb was removed 2026-12-20 with the
wrapper, the ShowBWEB view and all call sites. Vendor policy:
`src/main` (+`src/java`) + LICENSE/README only.

## Patches we carry (do not lose on vendor refresh)

- `bwapi/Game.java`: `isVisible/isExplored/hasCreepUnsafe` - no-guard
  direct `gameData()` reads for hot paths.
- `bwapi/BWClientConfiguration.java`: public ctor.
- `Main.scala`: config via `Builder...build()`; pass
  `Math.max(framesToBuffer, 1)`.

## Dependencies

- JNA 5.1.0 (this tree's pom; the offline repo has it); our `src/`
  uses no JNA directly (jbwapi does).
- `no.fiken.oss:junixsocket-common:1.0.2`, scope `provided`.
- `org.mockito:mockito-core:4.11.0`, scope `test` (starengine
  profile only on this tree).
- IntelliJ artifact path uses `$MAVEN_REPOSITORY$` JNA + junixsocket;
  Maven stays source of truth.

## Checks

- `git submodule status` empty; each `*Unsafe` present in `Game.java`.
- No `commons-lang3|javajps|jbweb` in `pom.xml`; no `jbweb` in `src/`.
- `./build-jar.sh` auto-syncs the slot jar; blank-line gate on
  touched files only (vendored style stays upstream).

## Gotchas

- `woundPercent()` is 0.0-1.0 (Atlantis: 0-100); `Maff.minBy`
  returns Option.
- Keep `cherryvis` (Debugging/CherryVis imports it) and bwem/bwta.
- `/sc-ai/BOTS/__PlayAsEridan/__GENERIC-RUN-ERIDAN.sh` + wrappers
  live outside git.

## Game numbers (stable reference, was `attack-delay.md`)

Withhold the follow-up until its projected arrival clears (attack
start frame + stop frames + 2). The +2 is the empirical margin:
consecutive shots otherwise miss. Dragoon iScript puts the safe move
at ~frame 9 after the order executes; jaj22 and JohnJ converge on 8-9
frames after isStartingAttack, latency aside. Consequence: micro must
run on every frame to hit the earliest safe window. Full archaeology
(fallout timelines, 2017 chats, spreadsheet): git history of
`src/Micro/Agency/AttackDelay.scala`.
