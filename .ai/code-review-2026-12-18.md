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

## Addendum (evening pass, after the morning review)

Applied on review:

- **Expansion ledger records only placed orders.** `get()` now
  returns whether the request entered the queue; `expandNTimes`
  notes the reason only then. A production-vetoed order no
  longer mints a fake allowance on the board. Attribution
  caveat remains for unconditional sites (e.g. the PvZ reactive
  "building room" call every frame): the first recorded reason
  wins, so an ungated site can still claim base 2's reason
  before the gated allowance fires - visible on the board,
  fix at the call site when next touched.
- **Dragoon-mass clause respects commit.** The clause added
  today bypassed `agent.commit`, which on baseless maps is the
  blanket duel commitment: equal dragoon counts there would
  have retreated forever. Committed hulls (assault orders,
  baseless blanket) fight through; the +25% bar governs
  everything uncommitted, exactly as the generic retreat leg
  already did.

Watch items confirmed in the evening S+B+C run (single games,
no conclusions drawn): DT defense collapses in both PvP losses
(observer fleeing, probes/zealots dying in pairs to blades)
deserve their own trace pass; Steamhammer's early ling flood
still wipes the first army on both openings tried (YoloDragoon
and 2Gate4Gate) - composition vs fight execution is the owner's
call from the question round, not yet implemented.
