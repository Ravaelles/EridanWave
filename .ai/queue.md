# Request queue (living list, newest last)

History lives in git log. Run a game, check the named behavior in
trace/`probe.txt`/`errors.json`, delete the line.
Details live in `details/` - the queue keeps one line per item.

## Now

- Unit-state dispatch SHIPPED (P0-P3 + N1-N4, doctrine in `.ai/unit-state.md`). Open remainder: blind-mill ownership - folded into the mop-up search watch below (vintage first, no blind code).
- 1DragWounded flee-first (owner: survive first): bar is winning volley cadence or corner awareness; residual is a 1-2 volley DPS race. Bar call still yours.
- Large-fleer clearance (1.2 mineral / 3.1 geyser rings shipped): deaths still land in the (12,4x) pocket - corner awareness open, no code until scoped.
- Ladder validation needed, code ready (one game each): PvP anti-DT cannon placement (DTs + tile distance + no ChokeCannonNoSlot); PvT wall chew (depot chewed, no WallStand/Rallying flap); PvZ weak handful holds home; DT raid preempt (StarEngine pins both directions); PvP weak-small expansion hold; PvZ SunkenTrap; Corsair corner escape (StarEngine green); melee contact attack (ladder melee-at-base + UMS ZealDrag reps); Citadel-sweep sacrifice; zealot rally vs rush flap; suicide mission latch; DT unfinished-static pick; 4Drag_v_Zeal endgame hunt latch (rule 21); artillery 160-supply gate + breakthrough observability (UMS never reaches 160).
- BE* CARVE-OUT (one-command revert): ghost push + targetless hunt march; push-at-cannon and hold-forever still live in BeDarkTemplar - needs a game showing them.
- AdjustLine: losses are the DPS race at a formed line - next is first-volley timing, not formation.
- Mop-up search: WATCH ITEM (Walk/Search flap texture on timeouts) - diagnose or scope, no blind code.
- Sunkens victim order: lings-first vs masonry-first A/B before any doctrine call (rule 4).
- Sunkens wipe tripwire: >50% wipe rate over 6 games triggers bisection via stash.
- Goon_v_DT closure: Nexus never seen (0 sightings) - needs a scouting doctrine (observer scout? Search-to-buildings? unpark fetch?) - owner call.
- Ladder flap pairs (Attack/CatchUp, Retreat/AdvanceGate-outlier) + DuelStarvation: need ladder probe games with behavior.txt arming; do not touch march or duel blind.
- PvZ dragoon-vs-ling KiteAway: insertion REVERTED (line kites instead of shooting) - plant-preserving variant only with owner OK.
- TanksVult local assault: wiring REVERTED, kernel + suite pinned as spec - retry needs owner OK + new batch.
- Observer forward scout: the eye reaches the post but never sits (anchor flips + re-issue resets accel) - next step is an anchor latch or leg-level order latch.
- 15Drag: parked as mirror variance (crescent 2-1 shows the mechanism; first-blood timing decides) unless owner orders first-blood doctrine.
- Zealot leash as Close leg + blade worth-gate KEPT (ZDZD 1-1, first points in 6 games). Open owner calls: screen-doctrine vs kiting guns (generalize BehindGoons to dragoons?); spot-release on distant blips vs pinned doctrine.
- 1v1 hit timing (owner: bar is max 4 hits, ideally 2; ACTIVE): DeathWatch logs every HP drop with its frame (permanent, watched hulls only); audit tool reads them next. Measured: hits land in pairs through the whole fight, coinciding with ladder collapses (stride=1) and hold orders. Map history averages ~9; recent builds average ~5 with frequent 2s - variance-dominated, no single systematic source found yet.
- NEXT HUNT (owner call, no code): corner cooldown-window trap - 1v1 (13,50): planted volley mauled 7 hits over 70f while Kite/Volley owned the frame. Plant timing vs corners is a separate unit from destination stability.
- NEXT HUNT (no code yet): degenerate 0-0 standoffs (Drag 4820f k0/l0, 1v1 4820f k0/l0) - passive foe + dress holds + march Move/Hold treadmill to timeout, full armies starving with loaded guns. Dress-freshness shipped as the answer (no 0-0 in 3 batches since); if a 0-0 returns, check foe visibility first (ghost vs visible-passive need different units).
- WATCH (downgraded: productive cadence, not a flap): Hold>AttackMove 176x alternation on DragZeal is plant-hold (KiteHold/Volley) interleaved with attack-move chase and Kite/Attack volley cadence every ~20-30f - kills land through it (k4-6), firing solutions complete. Do NOT gate it: the alternation IS the duel breathing. Revisit only on a tight (<10f) pair with zero kills.
- Search stands down inside ten tiles SHIPPED (owner: never Search/SearchHold/derivatives with any enemy within 10 tiles): noEnemyNear gate at run() entry; SearchHold branch + kernel + suite + StarEngine keeper removed as dead (a hittable gun is always inside ten - the duel's own Volley owns every volley now). Base 1849 + StarEngine green, jar synced. A/B (1 DragZeal): Search acts collapsed to 9 Walk/Search (gate engages), k7/l3, no stillness, clean log. KEEP (mechanism + suite-verified, zero regression).
- Kite fan commits to the previous destination (owner: stop changing kite target, we eat swings on every switch): pickAt ranks every clear turn of the tier by ground distance to the last ordered spot and takes the nearest (same gates); no memory yet falls back to the old first-clear ladder. Base 1849 + StarEngine green, jar synced. A/B (same 1 DragZeal game as above): Kite/KiteAway cadence healthy, no flap pairs, no stillness. KEEP (reduces re-picks by construction, zero regression).
- Cliff-walk sonda: zero unreachable orders in 1 instrumented DragZeal game (skirmish never ordered a move/attack-move without a ground path). TEMP sondas reverted. KEEP the Hunt gate + hasLandPathTo (owner-ordered safety net, zero behavior while unfired).
- Slowlot press SHIPPED (owner: dragoons never retreat vs slowlot-only PvP): pressSlowlot kernel (dragoon + slowlot foes only, dying hulls exempt) read at BOTH bus ticks plus the sim vote - the bus never opens what the duel already owns. Base 1847 + StarEngine green, jar synced. A/B (one instrumented DragZeal game, TEMP sondas reverted after): press=true from f1 (190 notes, slow-only confirmed live), dragoon RetreatSimple 12+ -> 0, k4/l2 with zero dragoon losses (zealots die as before - separate screen-doctrine item). KEEP (mechanism verified live, zero regression; W-L unchanged by design - pressing is not killing).
- Hunt walks only reachable targets SHIPPED (owner: zealots pointed at a cliff ghost, attackMove clamped forever): hasLandPathTo helper on UnitInfo + Hunt.run declines unreachable picks (no designation, roam owns the frame instead). Same gate the walkdown already reads; one writer per known hole. Base + StarEngine green, jar synced. Zero "unreachable" notes across all batches (no cliff-ghost pick observed in the wild yet - the gate stands armed for the shape the owner saw).
- Unthreatening duel holds ground (owner: dragoon never kites a still or turned-away melee past 2.1 tiles): holdsUnthreatening kernel + victimStill/victimFacingAway seam + StandDown map after the plant (loaded volleys still spend first). Base 1849 + StarEngine 2112 green, jar synced. A/B (1 game, DragZeal): k4/l0 DEFEAT, zero deaths both sides, clean log - firing unverified live (no probe on the map), zero regression, mechanism + suite-pinned per explicit owner order. KEEP.
- Wounded outrange SHIPPED (owner: sub-80 HP dragoons kite until the gun loads or the press falls past own reach minus 0.3, Drag_v_HydraUpg; limit raised 60->80 by owner 2026-12-06, pins adopted): kitesWoundedOutranged kernel (strictly under 80, cooling, foeDist <= ownRange - 0.3, PvZ/PvP scope like the melee bar beside it) + ownRangeTiles seam (upgrade-aware pixelRangeAgainst the nearest presser, never a lobby number) + bar beside the wounded melee bar (contact owns first; loaded guns plant, clear presses approach). Base 1851 + StarEngine 2113 green, jar synced. A/B (1 instrumented Drag_v_HydraUpg game, TEMP sonda reverted after): 15 firings, all hp<60/cd>0/foe<=5.7 at own=6.0, KiteAway legs each time, release onto the loaded plant (f379), VICTORY k15/l3, no stillness, zero high-priority errors. KEEP (mechanism verified live; the three deaths at 5-17 HP are volley trades on re-approach, not stands).

## Standing (working state for map iteration, no history)

- 1Drag_v_1Zeal: won every batch (2-0 throughout); bar (<=4, ideally <=2) met in roughly half the games - the rest is foe variance (sticky chasers), not verdict shape. Guard, do not chase.
- Drag_v_Zeal: first VICTORY k15/l3 f2477 this week (strict-snapshots batch); otherwise 0-2 grind timeouts, kills 1-22 with foe variance dominating. Iteration map: volley volume up (+finisher/pack/plant lanes), sleep tax untouched.
- DragZeal_v_Zeal: 0-2 chronic, best 1-1 (two fast wins total); our 2 zealots die 2v5 by f412 every game while dragoons never die and grind k4-6 alone - needs the parked screen doctrine (owner call).

## Parked review (do not touch bez decyzji wlasciciela)

- Shoot-mid-glide vs thinner floor vs accept-the-tax (bar 1v1): the kite glide sleeps through the reload (~40% structural, no verdict tweak moves it). Options: cancel the step at cooldown zero (contact risk), thinner slowlot floor (more hits), or accept the tax (bar met, 1v1 won). Owner call.
- Leash-release doktryna (ZealotLeash.releaseFor): releaseFor(1.0)=0.0 i releaseFor(0.5)<0.0 przy releases `dist < release` sa nieosiagalne - raz zalatchowany PvP/escort wraca do domu do konca gry. Suite to pinuja jako zamiar (ZealotLeashSuite:43,58: "only touching hulls stand down"). Opcje: (a) zostawic sticky (doktryna glue), (b) floor na touching-band ~0.25, (c) polowa leasha (0.5/0.25). Zmiana czestosci re-screenow w PvP - decyzja wlasciciela.
- Dwa detektory siege na jedno pytanie: rank `matchups.threats.exists(SiegeTankSieged)` (ApproachEnemyFormation:350) vs dress `With.enemies.../With.units.enemy...` (:388,:447) - rozjazd ghost/lokalnie => dress 15 vs rank 12.5 pod ogniem. Zunifikowac do jednego decidera.
- OrderContinue AND-vs-OR: move to `nearGoal || holdsCourse`, attackMove to `onGoal && holdsCourse` (CommanderMove:97-99 vs :217-218, OrderContinue:30/40) - scislejsze, celowe lub nieudokumentowane. Test okablowania + komentarz/unifikacja.
- FocusFire/TargetScoring double-count: wound-rank (designate) + injury weight 8.0 UMS (TargetScoring:106-107 czyta With.umsMode na sciezce sim-thread) - oba pchaja finish; interakcja nieanalizowana. Dispatcher injuryWeightTiles bez testu, granica 8.0 bez pinu.
- Kite in-range mismatch: entry/release czytaja hasHittable (dowolny hittable), race czyta chaserGapPx vs chaserRangePx (KiteDuelClose:31, HoldToShoot:119-130) - obcy hittable blokuje wejscie i pinuje release. Doktryna "in range the shot owns" - zmiana za zgoda.
- StarEngine luki: KiteDecisionDoctrineSuite hardcoduje closing/facing martwe (101-102, early-hold bez coverage), CrescentLine pilot mierzy do anchora a weryfikuje do mean (:38 vs :138), FleeMineralsSuite wola kernel wprost zamiast nóg.
- Dwa awanse (Combat:681-684 vs CombatEngagement:808-819): tripwire AdvanceSplit milczy na ostatnich batchach (same zera) - unifikowac dopiero gdy policzy pare, inaczej refactor bez swiadka.
- ContainFire doc-vs-order: header mowi "outranks everything below snipe", tabela stawia go po Retreat (FightFlow:36-44). Kolejnosc Retreat-przed-Shoot to survival-first; zmiana kolejnosci to decyzja doktryny wlasciciela, nie sprzatanie.
- Leg run() suite gap (Potshot/Aim-split/AlwaysAttack-split/ContainFire-run/DT-run/DragoonStand-run/DarkTemplarHunt-run): appliesToUnit pinowane wszedzie (Technique/Engage/DuelStageGatesSuites), ale run() potrzebuje wrogow w TestKit - brak fixture'ow wroga. Opcje: fixture wroga w TestKit albo A/B jako suita. Decyzja wlasciciela.
- KiteAway step kernel (offsetPixels ladder + DragoonVsZerg branch): galezie juz deleguja do pinowanych kerneli (KiteYield/contactYield/escapeYield); wyciagniecie drabinki to czysty routing - niski priorytet, osobny unit z A/B zero-diff.
- TankHold vs HoldVolley: zweryfikowana warstwowosc (werdykt otwiera, nogi wykonuja po kolei hug->kite->hold; KiteDuelStage:590) - nie kolizja, nie tykac.
- MotionVerdict symmetric release (mill root cause 2026-12-04: want flaps Duel/Dress, bus piles 3f downgrade): fix needs owner OK + ladder-bus A/B; parked, contact-answers-same-frame is owner doctrine.
- Spot-release on distant blips vs pinned "any live sighting beats the latched memory": reversal flips a suite row - owner OK only.
- Screen-doctrine vs kiting guns (generalize BehindGoons beyond zealots?): owner call, whole-PvP blast radius. READY with repro: DragZeal g1+g2 (glued batch) lose identically - 2 own blades brawl 2v5 at f31 via pack-fight release, dead by f412, dragoons grind alone (k4-6, zero dragoon losses). Blades-behind-guns-when-outnumbered would keep all 5 guns firing.
- March dressLeg release (stand down with no visible + no fresh so Walk/Search run): bigger blast radius on the ladder march - owner OK only.
- Be retirement: BeDetector-observer is a load-bearing scout (NOT retired); retirement needs zero claims everywhere + manual review, counter alone never suffices.
- Shared focus quorum (from challenges.md): SharedFocus latch (pack memory, hold while reach>=1, release on death/zero-reach); open owner calls: kite-vs-focus doctrine, score-term rebalancing. Needs ladder validation (rule 21).
- Single retreat verdict (from challenges.md): no RetreatVote in tree; target is one pure vote per unit per frame. Blocked on a ladder game reaching lone statics; known leftover: technique terminal gates on nearestArmedTiles while the march bus gates on nearestEnemyWarriorTiles.
- Wall-in duplication (from challenges.md): Terran + Protoss implementations grew in parallel; the next wall rule (Zerg?) must generalize, not copy.
- Target-memory horizon (from challenges.md): TargetRecall.shouldRecall is spatial-only (12 tiles); needs a temporal bound that does not break the Goon_v_DT hunt.
- Sunkens3 map-side answer (from challenges.md): hold-at-range for picked lurkers shipped (ReaverLurkerHold); map-side answer still owner call.
- Mode selection as data (from challenges.md): SquadAttack.chooseMode is if/else, not a table; extract into an order table only when a reorder flaps provenly, not before.
- StrategyToggles still default-OFF (from challenges.md, PvP Robo/Reaver testing 2026-11): revert is two vars (roboGameplansEnabled, reaverProductionEnabled) - owner call before the temporary kill fossilizes into doctrine.

## Needs a live game (code green, jar includes it)

- Wall-in doctrine (`details/wall-in.md`): needs a wall game (ladder PvT depot or PvP wall-in) + UMS Sunkens A/B. No game, no touch.
- Stalled-duel fetch: PARKED, touch only with a new owner order.
- DT leash, vulture cannons, bank gates, weak PvP hold, HT-vs-rejoin, artillery-vs-duels, carrier-vs-siege, natural crescent hold: specs in `details/pending-specs.md`, each needs its triggering game.
- 2Zeal hunt-side coordination (separate unit from the shared pick).
- 2v3 contact-kite scope: analysis delivered, awaiting owner call - plant-and-focus when surrounded/outnumbered, kite only separable duels.
