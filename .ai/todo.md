# HIGH PRIORITY: order-issuers review (SRP, one question per unit) - audit done 2026-11-24

Each combat order-issuer answers exactly one question (rules 9/11), never sets another owner's state. Done: leash/rejoin extracted; Retreating-label token (compiler-enforced). Deferred as structural (needs owner): Combat.scala split, BeDarkTemplar/BeCarrier breakdowns, Commander* sink slimming, Target ladder ownership, Bust double toAttack write, perch.clear ownership, march-tick removal (load-bearing: marching-only units need a vote).

# 1Drag_v_1Zeal kite duel (owner bar: max 1-3 hits, wins on both maps) - UNMET, reps stale

Mechanism: chase-7 kite from first sight, contact-kite bypass (dragoon + melee <= 2 tiles + cd >= 15), leashed/aligned/edge-capped guards. StarEngine: 0 hits, kill in 223f. UMS 1v1: wins + draws on identical code, hits 0-23 across reps (glue fights decide). Bar met ~2/9 on 2026-11-24 reps - STALE: dress/vanguard/chase-contact/AdjustLine rework since; needs a fresh batch before any new code.
Pending ladder confirmation (rule 21): UmsHold paced advance, CatchUp full-speed join, lone-blade kite, UMS-restricted Beast/Dragon maps. PvP home defense batch (needs ladder PvP/PvZ): expansion hold vs pressure, proxy no-retreat, ground choke distance, DT natural-choke hold, anti-DT cannon split, PvZ handful retreat, RetreatForbidden at/beside the choke.

# Architecture: one governor per line (owner order 2026-11-24)

ApproachBehavior MERGED into ApproachEnemyFormation (2026-11-24): deleted behavior + FormationApproach kernel + suite + lineStats seam + allowlist row (smoke: 1Drag 1/1, 15v16 16/8, LingsUpg 40/0). Abuse stays a Close leg (bisect: fold correlated with 15v16 losses, no mechanism/acts; mirror back 16/7 after withdrawal - closed unless a game proves it). HoldLineAdvance folded into the Formation metronome (advanceAnchor deleted, terminal calls Reposition; Be* untouched).

# Formation advance (owner orders: 0.85 tiles window, 1.5 tiles stall nudge)

- Move window: frames 0-8 of every 20f, all warriors step staggered by id, 0.85 tiles/step; re-issues until the hull moves. Reads lastChangedPosition (memorized per frame in UnitInfo.update).
- Stall nudge: a Formation-ordered hull unchanged 4f steps 1.5 tiles at the nearest known foe (self-limiting, no latch).
- Pack brawls together (melee only): one fighting blade releases the whole melee line (any mate firing/engaged/hittable/in-gun/contacted); re-dress only when every blade stands clear (2.0/3.5 band).
- Kite press is personal: only the press on the hull enters the kite decision; far hulls decline and walk via Close.
- Hunt is blind mop-up: zero visible enemy warriors - live contact owns the frame (duel+formation), memories walk only when nothing live is in sight.
- Formation receives as a line ("follow the slot", 8Zeal_v_LingUp 18/2): melee breaks only for the pack fight, never sight alone; 3:1 skim breaks only at contact, workers-only anywhere; slotless holds while its formed pack stands calm; pursuit waits for full placement, never chases a pack-pressing enemy. Watch: vanguard still pursues retreating screens past 12 - needs a game lost on it.
- PvP don't-die batch (2026-11-25, needs ladder PvP): StaticOutgunned retreat, FFE exit (foeCannonedExpo + cancel), urgent Forge order, choke-cannon ring slots, aim guard + latched advance, storm leave, hot-line evacuation.

# Don't stand and die (owner orders 2026-11-25 - "najważniejsza zasada")

One shape: feet flap between owners while the hull stands in killing damage. Shipped, all suite-pinned: AdvanceGate yields loaded hittable volleys to the duel; engage() advance reads latched MotionVerdict (held Duel rides, Withdraw never duels); FightRules StaticOutgunned; VsFE fires on foeCannonedExpo (+Citadel/Archives cancel, urgent Forge first); choke cannons pinned 5-6 off the main choke (ChokeCannonNoSlot tripwire); AvoidEffects first in the pipeline; workers flee fresh DT memories and evacuate hot lines to the hall until 480 quiet frames (MineralLineHeat). Live: 1Drag 1/0, 4Drag 18/1 (new pipeline order).

# Kite discipline (owner direction: never yield ground for free)

Kiting must not leave shooting range when it can fight from it - especially against ranged guns, where the yielded ground buys nothing. Refactor the kite so a loaded-enough hull holds its volleys inside its own reach and only yields what the cooldown forces. Exceptions: near-dead hulls (shields <= 5 and falling - kite early and far). The wasted-frames ledger judges it: forgone shots with a hittable enemy in range must fall, kills must not.

# Distance hygiene (owner direction: tiles everywhere)

Convert `.pixelDistance` to tiles where possible (`tileDistanceEdge/Center`, `Pixel.tx/ty`, `Maff.div32`). Exceptions: pixel construction, mixed range math, hot sim loops. Count with `grep -rn "\.pixelDistance" src --include=*.scala | wc -l` (763 on 2026-11-28 - the recorded 251 was stale); keep suites green, no behavior change.

# Targeting parity with Atlantis

Pin pure kernels beside the caller with a `*Suite`; game-coupled strata stay thin and delegate. `testkit.TestKit` covers geometry; matchups/battles stay game-only. Done 2026-11-25: `TargetPick` owns the ladder's atom (scored rows + current pick in, one pick out), `bestInStratum` delegates, dead `bestUnfiltered` removed. Next on demand: port ladder-shape tests onto rows.

# Open ends (each needs a game to prove)

- Creep Colony: morphing colony over idle; fighters still outrank colonies; Reavers skip non-combat buildings. Neither combat state may idle past a standing colony.
- 4th/5th base progression: watch (shifted base may have fixed it).
- Spot retreat: catch-all today, needs one game per case (observer/detector/caster).
- Carrier stop-hold micro (SH doubles DPS; links in BeCarrier) and the 24f post-attack wait: need a Carrier map + visualizations.

# Code health

- `SquadAutomation` shell DELETED (2026-11-25): 29 forwarders across 14 files now go to `SquadTargeting`/`MarchOrders`/`SquadForming` directly. Live: 4Drag 18/1 after the cut.
- `StaticStandoff` radius by matchup (2026-11-25): 7.8 PvP, 9.1 PvZ, 6.6 Terran, 15.2 under siege - the guns decide, not the map.
- `docs/longest-files.md`: cut cheapest first (`WallFinder`, `SimulationGrid`, painters); controllers need a game per cut.
