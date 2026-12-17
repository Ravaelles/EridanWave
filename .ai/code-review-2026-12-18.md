# Code review 2026-12-18: today's cohesion/cannon/worker session

Scope: commits since `19cccf9fc` (the BetaStar/Steamhammer trace
fixes: cohesion ball, pack gate, main-radius gate, worker leash
and return, cannon keep-out, DT avoid cannon, suicide targeting,
DT posture bar, expansion ledger, UMS unification, verdict
consolidation P0-P3). Reviewed from a distance: every new or
touched decider checked for a second writer, a silent path, a
stale comment, and a test that pins the production seam rather
than a hand-copy of it.

## Applied in this review pass

1. **DT ring slide** (`DTAvoidCannon`): with completed cannons
   fully owned by the avoid leg, a blade whose goal stands past
   a cannon held face-to-the-gun forever - the release band
   never lets it pass. It now slides along the keep-out ring
   (tangent kernel re-radiused to 7.3 edge-to-edge) when the
   road crosses the ring, exactly the old standoff circle but
   outside the keep-out. Plain hold remains for goals on the
   near side.
2. **`SuicideMission.held` frame memoization**: targeting
   filters ask per target row after the latched-verdict change;
   the latch now ticks once per hull per frame (skim reads were
   already memoized; the latch read itself was not).

## Deferred: bigger than one commit, decide with traces in hand

1. **Single Feet arbitrator (P3 endgame)**. MarchLegs computes
   ~10 candidate legs as booleans/pixels; MarchTerminus picks
   in one match. It works, but adding a leg still means editing
   both files and their labels. Endgame: one sealed
   `FeetDecision` enum returned by one function; legs become
   rows feeding it. Do after the current ladder sample settles.
2. **Cluster rejoin + zealot leash as verdict rows**.
   `ClusterRejoinBehavior` (own latch, centroid destination)
   and `ZealotLeashBehavior` (own latch) still decide walk-home
   questions beside PackCohesion, in the Dress gait. Fold when
   their destinations also move to recallDestination.
3. **Typed UnitDecision migration debt**: decision-audit counts
   131 string `act("...")` sites; Rally/Rejoin/Shoot/Survive/
   Retreat have zero typed writers. Continue leg-by-leg; the
   audit script is the gate.
4. **Cannon engage-bar semantics**: `combatEval` counts the
   pack inside twelve tiles, so the dragoon exception
   (eval >= 2.0, HP >= 80) can arm on pack odds while the point
   hull dies alone at the gun - observed in the verification
   BetaStar game. Owner decision: keep the literal formula, or
   re-base the bar on the hull-vs-cannon exchange alone.
5. **Ladder-watch from the UMS unification**: mop-up
   search/hunt now fire on ladder (Walk gait), the observer
   overmind roams when nothing is tracked (after the escort
   leg), ghost contacts no longer veto search or duel, and
   preset-hold no longer fires on UMS maps that register
   bases (baseless situation, not map kind). Each is intended;
   watch the next ladder traces for abuse before ratcheting.
6. **Scenario pilot drift**: StarEngine pilots hand-mirror
   seams (static standoff, cannon avoid, worker support). Two
   already drifted once this session (SearchSpots crash hid
   behind a pilot-shaped input). Migrate the load-bearing
   scenarios to call production seams directly where a seam
   exists (verdict/softVerdict/avoidLatched already do).
7. **Verdict cache first-caller vintage**: the per-frame cache
   keys on unit id only; the first caller (tactic phase in
   practice) defines the retreating vintage for every reader
   that frame. Correct today by frame order; if the frame
   order in Brain ever changes, this silently changes verdicts.
   Pin the order with a test if Brain is touched again.

## Verified clean this pass

- No remaining gameplay `With.umsMode` outside the retreat
  family (grep-verified after the unification commit);
  debugging/history gates are tooling, not behavior.
- No direct cohesion latch calls outside PackCohesion
  (registry guard green); destination writers at baseline 66.
- No new dormant/stage code kept: CooldownToSlot and the
  cooling slide deleted outright, contracts added where a
  seam grew unit-taking surface (FixRetreat, DarkTemplarEvade).
- Kernel suites pin every changed edge (verdict rows, soft
  latch, cannon keep-out, worker line, expansion ledger,
  DT fight bar) against production functions, not copies.
