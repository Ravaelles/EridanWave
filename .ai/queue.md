# Request queue (living list, newest last)

History lives in git log. Run a game, check the named behavior in
trace/`probe.txt`/`errors.json`, delete the line.
Details live in `details/` - the queue keeps one line per item.

## Now

- 1DragWounded flee-first (owner order: survive first, shoot from the edge): bar is winning volley cadence or corner awareness; 2026-11-25 reps (VICTORY 895f + DEFEAT 676f) predate the wounded/dress rework - needs a fresh map re-run before any new code.
- Large-fleer clearance (owner order 2026-11-25: 1.2 mineral / 3.1 geyser rings, shared kernel + Retreat veto): shipped, volley cadence kept; deaths still land in the (12,4x) pocket - corner awareness open, no code until the owner scopes it.
- PvP anti-DT cannon placement (owner: choke pylon, then choke cannon by 5-tile anchor, then hall cannon): needs a ladder PvP with DTs (tile distance to choke + no ChokeCannonNoSlot).
- PvT wall chew (owner: always attack the depot, never WallStand; <= 13 wound chews, spent hulls yield): needs a ladder PvT (depot chewed, no WallStand/Rallying flap, no spent-hull donations).
- PvZ weak handful holds home (owner: < 10 warriors and < 200 skim never leave base): needs a ladder PvZ (no lone CatchUp out while weak).
- DarkTemplar raid preempt (owner: never dive cannons on a negative duel, latched; workers <= 1.05 die first): StarEngine pins both directions, UMS DT_v_Protoss flap gone - needs a ladder PvP (no DT into a guarded cannon, workers near the blade die).
- BE* CARVE-OUT (owner-ordered, one-command revert): ghost push (stale mobiles only) + targetless hunt marches to the known base; push-at-cannon and hold-forever still live in BeDarkTemplar - needs a game showing them.
- Loner unit subsets (active constraint, compiler-enforced): every Action/stage declares its UnitSubsets family (AllUnits everywhere except ClusterRejoinStage: LineArmy) - new behaviors must pick a family at declaration time.
- PvP weak-small expansion hold (owner: army <= 120 and warriors < 30 expand never): needs a ladder PvP (WeakHoldNatural stands, no donated Nexus).
- PvZ SunkenTrap (owner: blade inside 7.1 of a Sunken walks home): needs a ladder PvZ (no KiteHold/March flap inside the guns, hull walks home).
- Corsair corner escape (owner: corner counts from 20 tiles, blended escape inside, worst-threat rule outside): StarEngine CorsairCornerSuite green - needs a ladder corsair-under-guns game.
- Melee contact attack (owner: idle blade with hittable in range attacks via shared NearestShot tail, never marches): needs a ladder game with melee at a base + UMS ZealDrag reps.
- Citadel-sweep sacrifice (owner: latched PvP sweep vetoes PreserveScout + helpScout pull-home): needs a ladder PvP (sweep runs instead of flap-retreat, then Forge follows).
- Zealot rally vs rush flap (owner: BeRushingZealot yields to the latched rally): needs a ladder PvP opening (full-speed rejoins).
- Suicide mission latch (owner: mission has priority, no split army): done, needs a ladder game with the ball breaking into an enemy main.
- DT unfinished-static pick (owner: morphing cannon/turret first, always): needs a ladder PvP vs forge expand.
- TargetPick kernel (ladder atom as scored rows + stickiness, bestInStratum delegates): next on demand - port ladder-shape tests onto rows.
- 4Drag_v_Zeal endgame: hunt latch SHIPPED (HuntBehavior.latchedTarget, StickyAnchor kernel; Walk declines while latched) - Walk<->Hunt flips gone live (6/2, rest is coverage); needs ladder validation per rule 21.
- Kite profiles (DragoonDuel/ZealotDuel split, engine implements): suite + UMS mirror green per commit - watch ZealDrag variance on the next batch.
- AdjustLine (owner order: never pose ahead of the pack, 2026-11-28): ahead hulls fall back to squad-average-minus-0.2, engage() first-claim while FormationPending; unit + StarEngine suites green (incl. 4.5 vs 7.0 -> 2.3). UMS 8v8: 1W-2L, acts fire (23/31/139), losses are the DPS race at a formed line - next: first-volley timing, not formation. Detected-foe anchor 2026-11-28 (owner: align to the main army the moment the foe is tracked, inside 20 tiles obligatorily): seam reads likelyStillThere warriors (same positions the FormState geometry already draws), visible-only kept for dress-forward steps; StarEngine far-foe control pins the anchor. Vanguard leash 2026-11-28 (owner: never let an attack order drag the vanguard): CommanderEngage.attack stands down out-of-range attacks for drill-bound ahead hulls (one shared vanguardVerdict with the fallback); ledger drillLeashAttack counts. UMS 8v8: leash fires from f0 (253/346/335), #115 holds 16.3->16.4 over f0-96 (was 16.3->3.8), #115's death moves from f166 donation to pack grinds (f432-f958); W-L still volatile (1W-2L), mechanism proven. Winning duels plant 2026-11-28 (owner: outrange + 3-to-2 trade bills plants, no yield): gate in the shared verdict (strict outrange, worthDuel margin 1.5 alone), fallback and leash stand down together. UMS Drag_v_Hydra: gate fires (10-26 acts vs 26-50), army survives and out-kills 49:10, but 1W-3L on TIMEOUTS (zero sightings after f3000, targetless Walk) - endgame mop-up, i.e. the PARKED stalled-duel fetch, not the drill; needs an owner order to unpark. Winners plant 2026-11-28 (owner: outrange + 3-to-2 bill plants, no poke): AbuseStage plants loaded hittable winners (AttackIfReady else hold), cooling hulls keep the poke. A/B on ZealDrag_v_LingsHydra2: baseline 0-4/0-3 (~73:69, Abuse dither), plant-only 0-4/93:92 (Abuse gone from every chain, kills +27%, W-L flat), plant+chase-latch 0-4/73:69 (latch delays first volleys - reverted). Winner kept: plant; chase latch reverted. Volley-first in Abuse 2026-11-28 (owner: obligatorily attack when the gun is ready): AbuseBehavior.run shoots loaded hittable guns first (shouldVolley + geometric range, AttackIfReady else hold - the volley-first the dead slide terminal used to own), poke owns cooling feet only, retreats keep the potshot. Nothing in Abuse's order ever changed (retreat-first since the hub extraction) - the loaded-first net died with the slide kill-switch Nov 27, plant covered winners only. StarEngine AbuseVolleySuite reproduces disease and cure (old order: pressing hydra untouched 60/80 after 1200f, hull yielded 60px; new: hydra dead in 124f, hull held ground). UMS: kills 73 -> 93 (plant) -> 101 (volley-first), W-L flat 0-4 - volleys flow, the wipe is now trade efficiency (focus/endgame), not feet. No mirror risk by construction (technique Fight never runs Abuse legs; 8v8 0-4 batch is variance).

- Mop-up search 2026-11-28 (owner: when no enemy is known on UMS, go look - two last-known spots, halves of the pack, roam stalest ground when spots run out; land path required, fliers exempt). SearchBehavior + SearchSpots kernels pinned; UMS-only. Drag_v_Hydra: 2-2 (was 1-3) with fast wins 15/3-15/4 when contact holds; timeouts persist when the last hydras hide (search fires f807+, Walk/Search flap every ~27f - cause undiagnosed, walk-vicinity vs search-spot ping-pong suspected). WATCH ITEM: diagnose the flap or scope the search (e.g. commit to spots until reached).
- Static guns absolute retreat 2026-11-28 (owner: <7.15 of a shootable static -> walk home, hold if <10 of any base): implemented, then REVERTED per A/B - Drag_v_Sunkens without rule 1W-1L incl. VICTORY 22/7 (plant-and-grind, 446f stuck), with rule 0-2 (retreat ping-pong, nothing dies). Absolute retreat bans the only winning play vs outranging statics. Ladder cannon-dance from the log stays open; cannon-scoped variant proposed, not implemented.
- PvZ no-withdraw tolerance 2026-11-28 (owner: after killing the natural, don't withdraw on OutOfContact in PvZ): queued next - needs march-vs-technique vote check first (the flap may be the bus disagreeing, not the edge).
- WaitingForPack under fire 2026-11-28 (owner: no dress-wait while an enemy can hit us within its range + 2): MarchDress.shouldHoldForPack gate + threatsInPixels seam. 8v8 batch 1-1 (within mirror variance; the bad loss shows gate closed at 9.3 > 6, unrelated). Sunken/outlier mobile-only 2026-11-28: Sunkens batch kills 1-9 -> 11-12, zero Rallying acts (stand+shoot replaces rally-home). W-L still volatile everywhere (mirrors gonna mirror). Open: PvZ no-withdraw tolerance, search-flap watch, ladder validation of all three.

## Needs a live game (code green, jar includes it)

- Wall-in doctrine (`details/wall-in.md`).
- Stalled-duel fetch: PARKED, touch only with a new owner order.
- DT leash, vulture cannons, bank gates, weak PvP hold, HT-vs-rejoin, artillery-vs-duels, carrier-vs-siege, natural crescent hold: specs in `details/pending-specs.md`, each needs its triggering game.
- 2Zeal hunt-side coordination (separate unit from the shared pick).
- 2v3 contact-kite scope: analysis delivered, awaiting owner call - plant-and-focus when surrounded/outnumbered, kite only separable duels.
- Progressing-duel ferry question (`details/sunkens.md`).

## Parked (do not touch)

- 3Drag, 1v4, 2Zeal lings, LingsHydra, P_v_Lurkers maps (unwinnable setups or separate units).
- Audit leftovers needing a game: KiteAway squad-mate gating, dogfight 0.25 band, carrier-hunt and minedefuse release bands, escaping-toggle smoothing, SuicideMission path/euclidean + squadInZone latch, FormationHold Reaver hold, MeleeKiteAway dragoon-as-mate counting.
- Contain carve-out, C6 profiling, krasi0, Sunkens2 mission fallback, refresh-hop timing. Goon_v_DT + DT_v_Protoss unwinnable without detection: leave alone.
