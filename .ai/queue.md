# Request queue (living list, newest last; history in git log)

Rule for this list: a behavior change ships A/B-tested with the best kept; single reps decide nothing.
Rule for this file: decided items leave (git log keeps them); only live questions and standing rituals stay.

## Standing rituals (not requests)

- Box health: kill-cleanup first, single probe game, no `wineserver -k` from shells. A losing streak on a sick box means nothing.
- Verify ritual: blank-lines gate + `scripts/tests.sh` + `./build-jar.sh`, then commit per unit.
- Invariant audit (owner order 2026-12-13): every live doctrine must satisfy `.ai/architecture.md` load-bearing invariants; the auditor is the suite plus per-game ledgers (terminal-declined share, volley waste, flap pairs, stillness deaths).

## Now (next steps, in order)

1. Core-cut watch (owner order 2026-12-12): 20 dispatch stages sleep in `src-unused/` (kill-switches removed with the move, revert is `git mv` back). Live core: Retreat, Formation/Dress (+ClusterRejoin), Volley/Aim/DragoonStand shooting, Close + ForceAttack, Walk/AdvanceGate march, CoolingSlide terminal, ContainFire + KiteDuelStage (both restored 2026-12-13). Force-victim tail stays disabled by owner call (tail file live, unclaimed stays unclaimed). Next probe on owner-run games: unclaimed-frame share, waste composition (move vs stuck), Travel<->attack flap, stillness deaths.
2. Volley permission audit (open): marginHold / crowdedHold / oneTouchVeto / geometric epsilon vs invariant I3/I4 - a blocked loaded volley must name its owner every frame. 15v16 2026-12-13 (VICTORY k16/l6, waste 1426f): margin 0 blocked episodes, crowd/oneTouch structurally off (no slow blades in a mirror) - waste is wound-gated holds (kept) + the ledger's +4 band billing correct closes. All three vetoes now probe-logged beside marginBlocksLoaded; 4+3Zeal 2026-12-13 (pure zealot mirror, DEFEAT k1/l7): all three fire but only on zealots in squad-retreat frames (13/12/1, retreat owns the feet) - loss is focus collapse per the focus-race doc, not blocked guns; no dragoons on this map. Dragoon-vs-slowlot game still missing (DragZeal_v_Zeal NOATTACH x2, box stopped ~20:52). Veto-gate decided 2026-12-13: void A/B reverted, healthy-box retry 3+3 both winless (WITH k1/l15, WITHOUT k4/l15, stand-dies 5v5) - WITHOUT kept, gate closed, design + numbers in details/kite.md for the record.
3. Posture vote binding: Rally done (rallyHeld latched 2026-12-13); remaining: Formation/Retreat posture owns the frame.
4. marchHome re-derivation reads the RetreatVerdict bus instead - suspected root of Move>Attack 40-60x flaps. UMS mirrors never reach it (3 games 2026-12-13: Order flap none, march labels only UmsHold/Waiting/Attacking/Rallying, March key armed for the third) - needs a ladder game showing the flap; then re-derive.
5. Drill feet: assembleFor backStep vs AdvanceGate drill walk vs Formation slots - one owner (Formation claims first today; AdvanceGate declined by experiment, assembleFor still walks). MarchLeg census 2026-12-13 (ZealDrag 900f): legs stable (9x drillSlot, 10x umsHold, 1x outlier; assemble/drillHold never engage on mirrors) - no inter-leg flap, terminus churn is intra-leg crescent tracking. Probe stays for ladder games where drill states engage.
6. Rejoin radii: RallyToPack 6/<2 vs ClusterRejoin 14 vs outlier vs joinLeg 0.6 - one band. Rear latch (6.0 +- 0.5) is the first bound band. UMS shows no inter-band flap (4+3Zeal W k7/l2 2026-12-13: outlier 2x, Rallying 6 labels, Order flap none, starvation none; legs umsHold/drillSlot/overwhelm stable) - packs rejoin and attack together (first Attack f88, pack joins within 7f). Needs a ladder game showing the flap; then one band.
7. Ladder validation list (one game each, code ready): PvP anti-DT cannons, PvT wall chew, PvZ weak handful, DT raid preempt, PvP weak-small expo, PvZ SunkenTrap, Corsair corner escape, melee contact attack, Citadel-sweep, zealot rally vs rush, suicide latch, DT unfinished-static, 4Drag_v_Zeal endgame hunt, artillery gate. Plus the 2026-12-13 shipped batch (weak-hold, wall-push, dress-armed, worker draft, no-wait-6, rally latch, crush 5x, choke 7.5, holdDeathball, suicide-threats, standoff, tripwires). PvP survival batch: StaticOutgunned retreat, FFE exit + cancel, urgent Forge, choke-cannon ring, aim guard, storm leave, hot-line evac. 2026-12-13 S+B+C (all-Zerg night): BetaStar W k255/l151, Steamhammer L k19/l110, Crona L k307/l407; 0 high-priority errors, build/sim tripwires low-only (denied/waits fire as designed, no stall). PvP items (anti-DT, wall chew, DTE eyes + first-cannon timing) still need PvP ladder games. S+B+C #2 (23:00): Steamhammer L, BetaStar INFRA-CRASH (game never started, table-mapping), Crona L k5/l31 in 5m (ling flood); 0 high-priority errors, no bot crash. Combined with tonight's batch the tree is unjudged on ladder; no blind reverts on W-L alone (I10).
8. Pending-specs triggers (each its game): DT leash, vulture cannons, bank gates, weak PvP hold, HT-vs-rejoin, artillery-vs-duels, carrier-vs-siege, natural crescent hold, 2Zeal hunt-side, stalled-duel fetch.
9. Pack coherence program (owner order 2026-12-13): (a) fast rejoin shipped (rallyHeld + packCompact 8.0); (b) attack consensus healthy on UMS (4+3Zeal W k7/l2: first Attack f88, pack joins within 7f, no cross-family splits) - needs a ladder game showing solo attacks; (c) zealot-dragoon split - guns must spend when blades press (margin-hold suspect CLEARED for dragoons: 0 veto-blocked dragoon volleys in 15v16 + DragZeal A/Bs; zealot-swing blocks under retreat belong to the retreat doctrine); (d) old-code audit vs original PW. Mechanism first on one instrumented UMS game each, then doctrine.
10. StarEngine gaps: DragoonMakeRoom wiring, stuck mop-up + tabu, overwhelm-attack scenario, emergency DT cannon, DarkTemplarConfirmed narrowing, DT hunt fallback, BeRushingZealot latch.

## Proposed, needs owner call (no code yet)

- Local retreat unit (BetaStar f18729: pack retreats while the lone dragoon attacks and dies): the bus is army-global by design (one hull's vote would rout 100 supply), so the fix is a per-hull fallback that does NOT join the army OR (duelFallbackSolo pattern), never a local vote. Needs owner call + A/B.
- Retreat-bus hold at parity (Yes/No sim flicker at 50vs50 re-arms the whole army; 24f hold bridges only shorter gaps): lengthen the hold or add sim hysteresis. Material trade-off (delays genuine retreats) - needs owner call + A/B.
- PressSlowlot march/unit asymmetry (select() ignores the army retreat for pressed dragoons, readRetreat does not): unify on one side or document the split. Needs owner call - touches the DragZeal doctrine.

## Parked / owner call needed, do not touch

- Kite-vs-focus doctrine (kite cooling hulls or hold them on the head for the finish); score-term rebalancing; needs ladder (rule 21).
- Goon_v_DT closure: Nexus never seen - needs a scouting doctrine.
- Sunkens victim order (lings-first vs masonry-first A/B); wipe tripwire (>50% over 6 games -> bisect).
- MotionVerdict symmetric release: needs owner OK + ladder-bus A/B.
- Be retirement needs zero claims + manual review; BeDetector-observer is load-bearing.
- 15Drag mirror variance (first-blood decides) unless first-blood doctrine ordered.
