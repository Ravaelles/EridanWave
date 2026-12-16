# Mighty architecture: the squad commands, the unit obeys

Owner doctrine 2026-12-16. The overriding strategic reasoning for every
combat change; when a change disagrees with this file, the change is
wrong, not the file. Returns here before every combat unit.

## 0. Why this file exists

Months of per-unit macro optimization produced three times more bugs
than benefits: the complexity crushes us. Per-unit micro is practically
unsolvable at our scale - Stardust wins with balls and arcs, PurpleWave
with decisions, never with clever duels. So we stop optimizing the
duel and start obeying the squad.

## 1. Prime directive

The squad decides; the unit executes. A unit's only free decisions are:

- **kite-away** (a cooling gun steps out and back in), and
- **survival reflexes** (Storm, Dark Templar, Lurkers, mines - the
  TopPriority tail; these are reflexes, not tactics).

Everything else - where to stand, when to advance, when to leave - is
the squad's. A unit that "decides" to hold somewhere its squad did not
order is a bug, whatever its local reasons.

## 2. The three postures (plus the economic fourth)

One posture per fighting cluster per frame (`ClusterPosture` is the
seed: Fight / HoldLine / Withdraw / Regroup with hysteresis). The
posture is computed from **ArmyStrengthUnits + ArmyStrength combined**
(global backbone plus global odds), then the local sim may delay but
never invert it:

- **ATTACK.** The cluster closes and kills. Units may kite-away;
  nothing else is negotiable.
- **HOLD-AT-ANCHOR.** Never hold-where-standing. A hold names its
  ground: the middle focus choke, or before the enemy natural choke -
  the ground that fits defending. The cluster deploys **in formation
  seven tiles off the choke center, never on it.**
- **WITHDRAW.** Never bleed home through the open map. A withdraw
  names the next anchor down the **fallback chain**: enemy base ->
  middle focus choke -> our natural choke -> main. Each anchor holds
  until the next threshold fires; slow units are the chain's design
  constraint, not its casualties (a withdraw that kills our slow hulls
  is a wrong withdraw, widen the band or skip the anchor).
- **EXPAND (fourth).** Stronger army neutralized by static defense is
  not a won fight and not a lost one: take the time and expand
  (PurpleWave's rule; our stall-expand profiles are the seed).

No forced unfavorable engagements, ever. If the fight is not
favorable, we defend; if defense has no ground, we withdraw; if the
enemy is pinned by statics, we expand.

## 3. States are stored, not recomputed

The main cluster owns a **stored strategic state**: posture plus the
anchor it holds. Thresholds move the state (entry AND exit bands on
every one - coherence lives across 2-5 frames, never in one frame);
frames only execute it. A withdraw at the enemy base means the next
state is middle-choke defense, not a fresh vote from wherever the
hulls happen to stand. Latches everywhere (`Latch`, rule 8); a bare
threshold with no release band is not a decision.

## 4. Anchor geometry and tripwires

- Deploy 7 tiles off the choke center, in formation.
- **Tripwire:** any hull closer than 6.5 tiles to the choke center is
  a detected fault - order it back. Think squad strategy, not unit
  macro: the mechanism says what is wrong, the posture says where
  instead.
- Symmetric bands on every number (6.5/7 is the shape; Stardust's
  480-in/600-out is the model). No flicker on any boundary.

## 5. What gets deleted

Most march legs go away (rally/outlier/join/dress/assemble answer
questions the posture already answered). The march keeps one job:
walk the posture's ground in formation. Decisions ride the sim value
and combat eval through one decision system, not a dozen gates.

## 6. Fit with what exists (conflict map, auditor: this section)

- `ClusterPosture` (Fight/HoldLine/Withdraw/Regroup + hysteresis) is
  the posture object - but its HoldLine currently holds wherever the
  cluster stands. **Conflict:** HoldLine must become hold-AT-anchor
  (section 2) or it stays the bug this file retires.
- `AttackModeVote.shouldHoldMid` votes holds from strategy on its own
  thresholds. **Conflict:** its numbers must move under the stored
  posture state (section 3), not fire beside it.
- `WithdrawAnchor` + the march `getReturn` chain already withdraw to
  the middle choke, then home. **Seed, not conflict:** extend to the
  full fallback chain (enemy base -> mid -> natural -> main).
- Gameplans define their own pushes/punishes. **Open:** per-gameplan
  audit needed - a gameplan that orders a push the posture forbids
  loses to the posture (section 1), but each override must be found,
  not assumed.
- `docs/stardust-combat.md` (move as one ball, arc before contact,
  one order per unit, straggler rally) is HOW the cluster moves;
  `docs/PURPLE_VS_STARDUST.md` (exclusive ownership vs first-claims)
  is WHO may move it. This file is WHAT it decides. All three agree:
  one decider, one movement, one posture.
- Move-order throttle (same target past 2 tiles: re-issue at most
  every 3 frames) is Stardust's busy-unit rule through our Commander;
  it belongs to section 5's march, not to any duel.

## 7. Engage / retreat prototype (owner order 2026-12-16, PvZ + PvP; Terran out)

- ENGAGE (Fight): targeting + kite-away only. Slot hold/creep stays
  (a slot is a firing position); chases, dresses and rallies stand down.
  Tank-breaking stays on today's TankVerdict, unwired.
- RETREAT (Withdraw): every hull walks the fallback anchor. Regroup
  (stop running, rebuild the line) only when no enemy reaches any
  hull even with +5 tiles of spare reach; otherwise keep running.
- FEED-FORWARD: rear hulls return to the front in waves as the local
  eval improves (e.g. 80 -> 100 -> 120), safest first, each wave under
  the same +5 guard. No piecemeal donations.
- Known prototype gaps (not wired): slow units set the chain's pace;
  regroup past chokes, never in them; keep-off owns regroup points;
  ground only; cloaked voids regroup; Terran excluded entirely.
- Retreat modes (squad-level question, owner order 2026-12-16): the
  squad computes hasSlowPrecious (Reaver/High Templar aboard) once per
  frame. Slow hulls aboard -> CAUTIOUS (anchor waits, pace capped to
  the escort, staged bands); nobody precious -> FAST (full run).
  Today's per-unit exemptions (Reaver out of recall, templar escort)
  fold into the mode, never beside it.
- Prime improvement dial: CrescentLine.closingRadius (12.5 start,
  7-gun / 4-blade floors) + FormationHold full-formation gate
  (fractionInSlot == 1.0) + BreakFormation pursuit horizon (12).
  Stardust shapes the same dial as arc-tighten-by-32 on 8-in-place.

## 8. Validation

CoherePack proves the veto shape on ladder first. Then posture states
ship one at a time, A/B-tested, best kept (rule 10). Single reps
decide nothing.
