# Request queue (living list, newest last)

History lives in git log. Run a game, check the named behavior in
trace/`probe.txt`/`errors.json`, delete the line.
Details live in `details/` - the queue keeps one line per item.

## Now

- Unit-state dispatch SHIPPED (P0-P3 + N1-N4, doctrine in `.ai/unit-state.md`). Open remainder: blind-mill ownership (state-latch vs roam unification, vintage first); slowlot-margin verdict depends on LEGS (flee-to-right-place probe on 1v1 to first wipe/grind).
- Kite escape ladder + crowd valve + slowlot-crowd rule SHIPPED (80a791022) + StarEngine pocket suite (30969e166). A/B verdict OPEN: 1v1 2-0 but over the <=2-hit bar (f563/6, f629/8); Drag_v_Zeal first contact ever (g1 10/5 grind-timeout). Keep or fully revert on the next batch.
- REFACTOR LEFTOVERS (owner order): retreat vote merge FOLDED (ladder-proven) / maneuver charge split FOLDED (ladder-proven) / per-order form kernels only on a sustained OrderShadow pair (none - do not build).
- 1DragWounded flee-first (owner: survive first): bar is winning volley cadence or corner awareness; residual is a 1-2 volley DPS race. Bar call still yours.
- Large-fleer clearance (1.2 mineral / 3.1 geyser rings shipped): deaths still land in the (12,4x) pocket - corner awareness open, no code until scoped.
- Ladder validation needed, code ready (one game each): PvP anti-DT cannon placement (DTs + tile distance + no ChokeCannonNoSlot); PvT wall chew (depot chewed, no WallStand/Rallying flap); PvZ weak handful holds home; DT raid preempt (StarEngine pins both directions); PvP weak-small expansion hold; PvZ SunkenTrap; Corsair corner escape (StarEngine green); melee contact attack (ladder melee-at-base + UMS ZealDrag reps); Citadel-sweep sacrifice; zealot rally vs rush flap; suicide mission latch; DT unfinished-static pick; 4Drag_v_Zeal endgame hunt latch (rule 21); artillery 160-supply gate + breakthrough observability (UMS never reaches 160).
- BE* CARVE-OUT (one-command revert): ghost push + targetless hunt march; push-at-cannon and hold-forever still live in BeDarkTemplar - needs a game showing them.
- Loner unit subsets (compiler-enforced): new behaviors pick a family at declaration time.
- TargetPick kernel: next on demand (port ladder-shape tests onto rows).
- Kite profiles: watch ZealDrag variance on the next batch.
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
- Wall-e ranking: needs a wall game (ladder PvT depot or PvP wall-in) + UMS Sunkens A/B. No game, no touch.
- Zealot leash as Close leg + blade worth-gate KEPT (ZDZD 1-1, first points in 6 games). Open owner calls: screen-doctrine vs kiting guns (generalize BehindGoons to dragoons?); spot-release on distant blips vs pinned doctrine.
- Stardust parity (KiteAway resets attack-stuck only): KEPT, zero behavior; Unstick tripwire at 0 fires - benefit unproven live.
- RallyPack (owner: AdjustLine never poses for nobody): safe (no foe inside range+6) + alone (no mate inside 2.0) walks to the nearest mate instead of dressing; kernels + suite red-first, seam in ApproachEnemyFormation.run ahead of adjustLine. Base 1834 + StarEngine 2097 green, jar synced. A/B: ZealDrag_v_Lings 2-0 (V1256 k32/3 + V860 k32/4), 1v1 2-0 (V/4 + V596/8, gate correctly silent on lone), Drag_v_Zeal 0-1 + NOATTACH (g2 k6/l1 grind-timeout f4820: RallyPack 22x in the opening f6-61, volleys from f119, 6-1 trade - convergence then duel, no donation). KEEP (fires in the designed shape, silent elsewhere).
- RallyPack stragglers (owner: behind-units stand in AdvanceGate vs FormationPending far from friends): rallyEligible jumps the queue ahead of the dress gates (retreats/chases still first); seam and gate share rallyMate/rallySafe. Base 1839 + StarEngine 2102 green, jar synced. A/B: Drag_v_Zeal 0-2 but CONTACT both (g1 k7/l6 f4424, 43 rallies; g2 k4/l6 f2774, 54 rallies + 1371 kite acts - grind trades, no donation), 1v1 2-0 (V629/10 + V530/6), ZealDrag 2-0 (k32/0 + k32/4). KEEP (mill-shape fixed into fights; wins are DPS, another unit).
- Kite last resort (owner: step 1 tile off the nearest melee when the fan finds nothing): KiteEngine.fleeMelee kernel + Place.lastResort seam; AsDragoon claims the frame (step or KiteStand hold) instead of falling through to Idle Attack. Base + StarEngine green, jar synced. A/B: Drag_v_Zeal 0-2 (k4/l6 f3764 + k3/l6 f1520; 4 last-resorts g1, 0 stands - pockets rare), 1v1 2-0 (V530/6 + V497/2, bar met once). W-L inconclusive (variance dominates, effect size is pocket-frames only); KEEP as safety net (replaces stands/attack-walks, zero regression path).
- Kite for mateless hulls (owner: last dragoon holds instead of kiting): kitable skips the formation gate when no living warrior mates exist (no line to dress). Base 1840 + StarEngine 2103 green, jar synced. A/B: Drag_v_Zeal 0-2 (k11/l4 f4820 grind + k9/l0 f4820 grind-mill; Kite/KiteAway 169/161 dominant, Attack 106/135 down from 242; kills 20 vs 7-11), 1v1 2-0 (V530/2 bar met + V596/8). Endgame hold NOT reproduced (grind/mill endings); kitable-mates fix is the mechanism, pending verification.
- Lone-hull endgame (owner: last dragoon held from far, refused attacks): rallyOutlier stands down with no mates to rally to; mateless warriors chase visible foes instead of marching past them. Base 1840 + StarEngine 2103 green, jar synced. A/B: Drag_v_Zeal 0-2 (k13/l5 f4820 wipe + k9/l5 f4820 grind-mill; ChaseVisible fired at the last dragoon f4807; kills 25 vs 20), 1v1 2-0 (V563/5 + V530/8, bar missed). KEEP (endgame chases instead of holding; W-L still grind-bound).
- Attack stands down for kite verdict (owner: Attack overwrites kite moves): Commands.Attack gated on KiteAway.wantsKite (mirrors run()'s declines, scoped to KiteAway hulls so carriers/reavers/workers keep today's Attack). Same A/B as above (gate active in both games). KEEP (kite wins the order race; residual Attack = formation-gate frames, parked mill territory).
- Perf ZDLH slow moments (owner: map slows down hard at moments): frame avg 13.5ms -> 9.2ms, decisive wins ~25fps -> ~51fps; matchup lists + kite sight memoized per frame (zero behavior, suites green); TEMP sonda fully reverted. Spikes (200ms+) are warmup-only (nothing past f400 in any run); timeout fps unchanged (96). KEEP both fixes.
- AdjustLineVerdict (owner: one class, one decision place): WHETHER moved out of AdjustLine (service keeps how), appliesRally/appliesPlant/appliesYield over VanguardSnapshot, rally latch home (+-0.5 like the march rally); six readers recomposed over the verdict, zero behavior by construction. Base 1838 + StarEngine 2101 green, jar synced. A/B: ZealDrag 2-0 (k32/4 + k32/3), 1v1 2-0 (V530/4 + V563/6, gate silent on lone), Drag_v_Zeal 0-2 (g1 k0/l0 mill despite 29 rallies - parked cold-start; g2 k6/l2 grind f4820: 51 rallies + 461 kite acts, 6-2 trade, Hold<>AttackMove cadence 249x). KEEP (contact up, no donation).
- AdjustLineBack/Forward (owner: name the directions): vanguardStep split into yieldStep/advanceStep, seam branches explicitly on the shared gate (numerically identical); old object and its mirror suite deleted, pilots read the twins. Base 1839 + StarEngine 2102 green. Zero behavior by construction, no UMS batch.
- IsReasonablePositionToRun (owner: Drag_v_Zeal pocket escapes): one check() for every run - 2.1/3.6 rings (above the 2.0/3.0 floors), 6.0 cluster-medoid ban (pre-game neutral medoids, 5.0 gap), 3x3 wall margin (0.8-tile grid form), 10-tile onward horizon; FleeMineralClearance deleted, all readers migrated; Place cruise/slide/scan/valve/held + AvoidUnseenKillers fan read it. Base 1833 + StarEngine 2096 green, jar synced. A/B: 1v1 2-0 (f530/4 + f728/10, clean cadence, over the 0-2 bar inside the baseline band); Drag_v_Zeal 0-2 k0/l0 - duel never starts (zero KiteGate/Volley, rally/dress mill), parked cold-start, not the escape. KEEP as safety net (zero regression); contact reps need the BE/dressLeg unpark call.
- 1v1 hit timing (owner: bar is max 4 hits, ideally 2; ACTIVE): DeathWatch logs every HP drop with its frame (permanent, watched hulls only); audit tool reads them next. Measured: hits land in pairs through the whole fight, coinciding with ladder collapses (stride=1) and hold orders. Map history averages ~9; recent builds average ~5 with frequent 2s - variance-dominated, no single systematic source found yet.

## Parked review (do not touch bez decyzji wlasciciela)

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
- Screen-doctrine vs kiting guns (generalize BehindGoons beyond zealots?): owner call, whole-PvP blast radius.
- March dressLeg release (stand down with no visible + no fresh so Walk/Search run): bigger blast radius on the ladder march - owner OK only.
- Be retirement: BeDetector-observer is a load-bearing scout (NOT retired); retirement needs zero claims everywhere + manual review, counter alone never suffices.

## Needs a live game (code green, jar includes it)

- Wall-in doctrine (`details/wall-in.md`).
- Stalled-duel fetch: PARKED, touch only with a new owner order.
- DT leash, vulture cannons, bank gates, weak PvP hold, HT-vs-rejoin, artillery-vs-duels, carrier-vs-siege, natural crescent hold: specs in `details/pending-specs.md`, each needs its triggering game.
- 2Zeal hunt-side coordination (separate unit from the shared pick).
- 2v3 contact-kite scope: analysis delivered, awaiting owner call - plant-and-focus when surrounded/outnumbered, kite only separable duels.
