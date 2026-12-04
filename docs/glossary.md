# Combat-management glossary (the colloquialisms)

One line per word as used in the queue, the logs and daily talk.
Each entry points at the code that owns it.

## Moving the pack

- **March** - the squad-level walk: where the pack goes, how it gets
  there, who it waits for. Slots, rally, catch-up, waits and holds.
  Code: `Tactic/Squads/MarchOrders.scala`, `MarchDress`, `MarchGates`.
- **Leg** - one named branch inside a behavior or stage (rally leg,
  force-attack leg, drill leg). Legs only execute; kernels decide.
- **Rally** - walk back to the pack. A safe, lonely hull rejoins the
  nearest mate instead of posing alone; stragglers past the leash
  rejoin the centroid instead of travelling solo. Code:
  `ApproachEnemyFormation.rallyPack`, `MarchOrders.rallyLeg`,
  `SquadRally` (the latched version), `ClusterRejoinBehavior`.
- **Dress** - form the line: take slots, hold the rank, creep forward
  dressed. The duel phase that owns forming frames, never fighting
  ones. Code: `ApproachEnemyFormation`, `Combat/Dress/`.
- **Formation** - the dressed line itself: slots, centroid, metronome,
  stall nudge, vanguard fallback. Code: `Micro/Formation/`.
- **Slot** - a hull's assigned place in the formation (march slot,
  dress slot, crescent slot). Legs walk to slots, never to map points.
- **Anchor** - the point the line dresses around: usually the foe
  centroid inside the anchor band. Code: `foeCentroid`,
  `AdjustLineVerdict.anchorTiles`.
- **Pack** - the fighting group: its centroid, its mates, its leash
  band (six tiles). Everything measures against the pack average.
- **Vanguard** - hulls ahead of the pack average. The vanguard either
  yields back into the line or the line walks up to it - never poses
  alone. Code: `AdjustLineVerdict`, `AdjustLineBack/Forward`.
- **Leash** - how far a hull may stray before it turns back: six tiles
  off the pack, half a tile off a dragoon for an escorted zealot.
- **Screen** - zealots ahead of the guns: blades between the dragoons
  and the enemy melee. Code: `ZealotsBehindGoonsBehavior`, leash.
- **Push** - advance with local advantage instead of falling back
  (at the wall, through a breach). One decider, many readers. Code:
  `MarchDress.shouldPushThrough`.
- **Chase** - pursue a visible runner: closing foes get attack-moved,
  ghosts never do. Code: `ChaseVisible`, forced-attack window.
- **Mop-up / Search** - the blind endgame walk: no live enemy known,
  so latched spots get checked until contact or timeout. Code:
  `SearchBehavior`, `WalkStage`, `HuntBehavior`.
- **Hunt** - chase a latched or remembered target (as opposed to a
  visible chase). Code: `HuntBehavior.latchedTarget`.
- **Scout** - eyes: the observer walks ten tiles ahead of the pack and
  sits, instead of babysitting the army. Code: `BeDetector` scout leg.

## Fighting

- **Duel** - the unit-level fight: volley, kite and close reads that
  own contact frames. Who shoots, who yields, who stands. Code:
  `Combat/Decisioning/` (verdicts) + duel legs.
- **Kite / KiteAway** - yield ground the cooldown forces: cruise
  twelve tiles straight, slide square along walls, scan the ring,
  valve off the crowd when boxed. Never into pockets, minerals or
  dead ends. Code: `Kite/KiteAway/`, `KiteEngine`.
- **Volley** - one spent volley: a loaded gun fires instead of moving.
  Forgone volleys with a hittable gun in range are waste. Code:
  `VolleyHold`, `VolleyWaste` ledger.
- **Plant** - stand and shoot: a loaded hull (or a won duel) holds
  instead of stepping - the volley matters more than the footwork.
- **Hold** - stand and keep orders (`HoldPosition` / `HoldGround`):
  the freeze must own the order outright, never arrive by skipping.
- **Retreat / Fallback** - a voted withdrawal, never a feeling: one
  `RetreatVote` per unit per frame, both phases read it. Code:
  `FightOrFlee`, `RetreatVerdict`, `Retreat`.
- **Standoff** - hold at range instead of closing: outranged guns back
  off, tank hugs go point-blank, statics get held at scarab range.
- **Contact** - inside striking range (the 2-tile band). The duel owns
  contact frames; marches and dresses stand down inside it.

## Reading a game

- **Flap** - two behaviors alternating orders every few frames (the
  disease). Read it first in the focus log; every fix names both legs.
- **Mill** - standing grind with no progress: the pack mills at the
  terminus while the duel never starts (dress mill, mop-up mill).
- **Grind** - a long HP trade to timeout. Kills flow, nobody donates,
  the clock decides - a DPS race, not a bug.
- **Stuck** - no movement for N frames. Plants hold on purpose (never
  stuck); withdrawals that never move are. Code: `Unstick`.
- **Claim** - a leg taking the frame. First-claims wins, the order is
  the contract - read the chain, don't guess the owner.

## How decisions are built

- **Verdict** - a pure decider: numbers in, one answer out, no orders.
  `KiteDecision`, `AdjustLineVerdict`, `LeashDecision`. Kernels
  decide, legs execute - never the other way round.
- **Seam** - the thin game-coupled read over a pure kernel: walkable
  closures, tile nets, one vintage per frame. Seams read, kernels
  compute.
- **Vintage** - one per-frame value every reader shares (forced
  victim, foe-near-contact, margins). Computed once, read everywhere -
  never a second copy drifting apart.
- **Latch** - per-unit hysteresis: enter to start, release to stop,
  reset every game. Every threshold ships both edges - a naked edge
  is an incomplete rule. Code: `Utilities.Latch`.
- **Probe / Ledger** - greppable diagnostics, never stdout noise:
  `PROBE <Area> <frame> <unit>` rows in the game log, counts in
  `ErrorLedger` / `FlapLedger` / `WasteLedger`. Rule: reproduce from
  the log first, fix second.
