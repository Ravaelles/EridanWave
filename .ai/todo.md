# HIGH PRIORITY: order-issuers review (SRP, one question per unit) - audit done 2026-11-24

Each combat order-issuer answers exactly one question (rules 9/11), never sets another owner's state. Deferred as structural (needs owner): Combat.scala split, BeDarkTemplar/BeCarrier breakdowns, Commander* sink slimming, Target ladder ownership, Bust double toAttack write, perch.clear ownership, march-tick removal (load-bearing: marching-only units need a vote).

# 1Drag_v_1Zeal kite duel (owner bar: max 0-2 total hits, wins on both maps)

Standing order: every test runs on Drag_v_Zeal AND 1Drag_v_1Zeal. Remainder is foe variance, not verdict shape - guard the wins. Pending ladder confirmation (rule 21): UmsHold paced advance, CatchUp full-speed join, lone-blade kite, UMS-restricted maps.

# Architecture: one governor per line (owner order 2026-11-24)

ApproachBehavior MERGED into ApproachEnemyFormation (2026-11-24). HoldLineAdvance folded into the Formation metronome. Core-cut 2026-12-12 moved the exotic legs to src-unused/ (dispatch table in FightFlow owns the live set; revert is git mv back).

# Formation advance (owner orders: 0.85 tiles window, 1.5 tiles stall nudge)

- Move window: frames 0-8 of every 20f, all warriors step staggered by id, 0.85 tiles/step; re-issues until the hull moves.
- Stall nudge: a Formation-ordered hull unchanged 4f steps 1.5 tiles at the nearest known foe (self-limiting, no latch).
- Pack brawls together (melee only): one fighting blade releases the whole melee line; re-dress only when every blade stands clear (2.0/3.5 band).
- Formation receives as a line ("follow the slot"): melee breaks only for the pack fight, never sight alone; 3:1 skim breaks only at contact; pursuit waits for full placement. Watch: vanguard still pursues retreating screens past 12 - needs a game lost on it.

# Don't stand and die (owner orders 2026-11-25 - "najważniejsza zasada")

One shape: feet flap between owners while the hull stands in killing damage. Shipped, all suite-pinned: AdvanceGate yields loaded hittable volleys to the duel; engage() advance reads latched MotionVerdict; FightRules StaticOutgunned; VsFE fires on foeCannonedExpo (+Citadel/Archives cancel, urgent Forge first); choke cannons pinned 5-6 off the choke; workers flee fresh DT memories and evacuate hot lines until 480 quiet frames. Dodge/Avoid legs cut 2026-12-12 (stages in src-unused).

# Distance hygiene (owner direction: tiles everywhere)

Convert `.pixelDistance` to tiles where possible. Exceptions: pixel construction, mixed range math, hot sim loops. Keep suites green, no behavior change.

# Targeting parity with Atlantis

Pin pure kernels beside the caller with a `*Suite`; game-coupled strata stay thin and delegate. Next on demand: port ladder-shape tests onto rows.

# Open ends (each needs a game to prove)

- Creep Colony: morphing colony over idle; fighters still outrank colonies.
- 4th/5th base progression: watch (shifted base may have fixed it).
- Spot retreat: catch-all today, needs one game per case (observer/detector/caster).
- Carrier stop-hold micro (SH doubles DPS) and the 24f post-attack wait: need a Carrier map + visualizations.

# Code health

- `docs/longest-files.md`: cut cheapest first; controllers need a game per cut.
