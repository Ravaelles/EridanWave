# Request queue (living list, newest last)

History lives in git log. One line per item; details in `details/`.
Rule for this list: a behavior change ships A/B-tested with the best kept; single reps decide nothing.

## Now (next steps, in order)

1. CooldownToSlot KEPT (Close phase, latched): A/B 2W/1L k47/l33, 174 firings, no CooldownToSlot-involved flaps - cooling vanguards rejoin instead of force-dueling alone. Latch holds the walk against per-frame re-designation.
2. Rear laggards SHIPPED on wins (3W/0L k48/l30) but stall metric unconvinced: rejoin latch (pack<->slot holds through the leash) + Unstick never stops travelers (no counter reset, no Hold flap) + stuck jog (1.5 tiles lateral, sides alternate every 24f). Game2 outlier: #119 240f move / 114f stuck, team still won 16/9 - next probe is funnel vs clump at [1959,1251]: if the queue stands at a map choke, the column needs spacing, not a stronger jog.
3. Fresh-gun ForceAttack-ahead: allowed (spend volleys) or gated like cooling - owner call. Recommendation NO with numbers: the forced band is 2.5 tiles past range (~20f walk ≈ one cooldown - the hull arrives loaded, holding it home strands a loaded volley); the 13-tile A/B just showed sidelined guns donate the race (1-6 combined). Contact-band ForceAttack/DesignatedAttack in behaved lines is focus fire, not the approach disease.
4. Move-issue throttle KEPT (owner order): walking Move re-issues at most every 3rd frame, id-staggered, kite/retreat/dodge overrides bypass. Metrics green (waste totals 224/652/291 -> 146/178/136, flap offenders 4-5 -> 0-1, FIRSTSHOT earlier f43/f56 - the column walks instead of milling). Restore batch after the 13-tile revert went 2W/1L k46/l30 - the throttle stands.
5. AdvanceGate OFF experiment KEPT on level (owner order, 2W/1L k47/l31, zero acts in 3 games): the stage declines outright, formation owns the feet. Removed with it: brace-under-threat, visible chase (mateless lone-hull endgames!), zealot forming leash, drill terminus walk. Ladder validation REQUIRED before calling it safe (brace + leash + lone chase are ladder-shared); melee floor 4 needs a 4+3Zeal matrix (no blades on 16v16).
6. Drill-attack ban REVERTED after two losing batches (owner-ordered experiment, A/B-killed 1-2 k35/l45 + 1-2 k40/l45): dispatcher walked Advancing during Pending + Attack action declined - zero drill attacks verified (no AttackUnit before drill-end f100), but the ban also removed the drill-time Close advance (charge walks at victims): FIRSTSHOT slipped to f154-213 and the line arrives late to its own race. The +1 door probe had already shown nothing reaches the door during drill - the "breaker" was never a drill attack (stale act chains + wantsKite-declined Attack action + post-drill Close charge). Code restored byte-identical to the pre-ban 2-1 state; no new batch needed.
6. 13-tile far-duel gate REVERTED with evidence (owner-ordered, A/B-killed): Attack action + Fight technique stood down with no attackable foe in 13 tiles (UMS-only) - rear went tech=Walk, zero Attack alternation, zero flaps, but the line lost the damage race (16v16 0-3, all 14/16; 15v16 1-2 + 0-1 probe). Flappy rear fire beats silent ranks: formation without DPS donates the grind. Root cause kept on record: rear gets far designated victims from f0 (ladder-open/assigned-demise) + Fight excludes Dress - the fix must keep rear guns firing while it forms, not sideline them.
7. Forming-Attack ban REVERTED with evidence (owner-ordered, two A/Bs killed it: 1-2 k40/l40 then 0-2 k22/l32, restore batch 2-0 k32/l13): Attack action declined while the squad formed - verified zero Attack-during-forming on nearest hulls, but re-pends re-arm the ban ALL game (Pending<->Ready flap f100-203): zero Attack ACTS in full games (557 with the ban off), no designated focus, no chase - k9/k13 grind losses. Unscoped and hittable-scoped both lose; the ban is the common factor. Floor-9 arc kept (explicit owner order). Lesson recorded: the "conflict" on nearest hulls is the sequential fallback on Formation-decline frames (nothing owns them), not a duel breaking the line - the fix belongs in Formation eligibility for the hole frames, never in banning Attack.
8. Drill-attack +1 leash REVERTED unfired (measured, not shipped): the door gate at Commander.attack stood down drilling hulls past reach+1, but fired 0x in 2 valid games - formation already owns drill frames (Pending->Ready->Fighting f162 with no drill attacks; "Attack/Pending" chains are stale-act artifacts + wantsKite-declined Attack action). The batch losses were formed-brawl collapses (first death f135 in Ready), not drill-breakers. Real breaker lever (if wanted): the anyFighting instant-handover flips the whole squad to Fighting on first bite - contradicts "join the bite", needs its own owner call + A/B.
9. Kite-rarity answer (measured, not shipped): stripped shields<=5 gate fired 0x - volley granularity skips the window (hulls die at 7-8 shields) and wound bars + confirmed presses already kite those frames. Real rarity levers are holdsCoolingFormation (healthy cooling guns stand), confirmsPress 3.5 demotion (gun presses at 4-8 tiles don't confirm) and Close-owns-contact routing - each its own A/B, never a bundle.
10. Drill approach (tracked-foe dress) A/B was inconclusive (box dead, 1W/2L + NOATTACHs) - re-run vs baseline.
11. 16v16 matrix re-run on healthy box (recent: 2-0, 3-0, 1-2, 0-3, 2-1, 3-0, 1-2, 0-3, 2-1, 2-1 - foe variance dominates, 3-game batches only).
12. Posture vote binding: Formation/Rally/Retreat posture owns the frame (dispatch reads the vote); start with Rally (march gait stands down for the rally leg).
13. marchHome re-derivation (MarchOrders.sendUnit:101-119) reads the RetreatVerdict bus instead - suspected root of Move>Attack 40-60x flaps.
14. Drill feet: assembleFor backStep vs AdvanceGate drill walk vs Formation slots - one owner (Formation claims first today; AdvanceGate declined by experiment, assembleFor still walks).
15. Rejoin radii: RallyToPack 6/<2 vs ClusterRejoin 14 vs outlier vs joinLeg 0.6 - one band. Rear latch (6.0 +- 0.5) is the first bound band; the rest still flap.
16. Box health: NOATTACH storms 2026-12-11 afternoon (host-side); kill leftovers + `wineserver -k`, single-game probe before batches.

## Standing (working state, no history)

- 16v16: won 22 of last 37 valid (sweeps k16/l5-l11 when won); losses grind out k7-16/l16. Rear-column unit 3-0 k48/l30; throttle kept (waste 652 -> <=178, flaps ~none); crescent far-branch kept (2W/1L k47/l28). AdvanceGate OFF + anchor floor 7/9 kept on level (2W/1L k47/l31, ZERO AdvanceGate acts in 3 games). Attack-while-forming ban killed by A/B twice (1-2 + 0-2, zero Attack acts all game) and reverted; restore batch went 2-0 k32/l13 with 557 Attack-act lines back. CooldownToSlot firing (44-82/game), no involved flaps.
- 4+3Zeal: 1-2 band (k15-16/l15-17); zealot 1.5-tile leash holds.
- 1Drag_v_1Zeal: won every batch; bar (<=4, ideally 2) met ~half (foe variance, guard it).
- Focus fire: queue advances on death in every game (measured 83 head + 23 fallback picks); join-mates fallback shipped, matrix still needed (rule 25).
- Doctrine shipped this week, guard don't chase: median-anchor centroids, RallyToPack, slot march, middle-choke staging (120/170), HL Hatchery rule, Corsair straight flee, HT dragoon>=10 + HT<=dragoons + HT cap 13, PvZ max 2 Reavers, Reaver 11-tile harmless + shield<=38 hold, dragoon no-retreat 15 tiles ground, dragoon production pressure (250 gas + legs/+1), PvP early-cannon hold, zealot 1.5-tile leash/support/screen, FIRSTSHOT ledger, slot overlay viz, CooldownToSlot (Close phase), drillQuiet vote, freeze exemption for formation steps.
- Doctrine cut this week: AdjustLine walk (Forward/Mate to src-unused); dress walk owns no frame, slots do. Back/Verdict kernels kept for leash/plant/rally readers - full removal needs slot-based leash + plant home.

## Parked review (owner call needed, do not touch)

- Kite-vs-focus doctrine (kite cooling hulls or hold them on the head for the finish); score-term rebalancing; needs ladder (rule 21).
- 2v3 contact-kite scope: plant-and-focus when surrounded vs kite-only-separable-duels.
- Goon_v_DT closure: Nexus never seen - needs a scouting doctrine.
- Sunkens victim order (lings-first vs masonry-first A/B); wipe tripwire (>50% over 6 games -> bisect).
- Screen-doctrine vs kiting guns (generalize BehindGoons to dragoons?); spot-release on distant blips.
- Shoot-mid-glide vs thinner floor vs accept-the-tax (1v1 bar); corner cooldown-window trap hunt; 0-0 standoff watch (check foe visibility first).
- Leash-release doctrine (sticky glue vs touching-band floor vs half-leash).
- Dual siege detectors / OrderContinue AND-vs-OR / FocusFire double-count / kite in-range mismatch / two advances / ContainFire order / leg run() suite gap / KiteAway step kernel: each needs one game or one owner call, never blind refactors.
- MotionVerdict symmetric release: needs owner OK + ladder-bus A/B.
- Be retirement needs zero claims + manual review; BeDetector-observer is load-bearing.
- Wall-in duplication / target-memory horizon / sunkens3 map answer / mode-selection-as-data / StrategyToggles default-OFF: parked per challenges/pending-specs.
- 15Drag mirror variance (first-blood decides) unless first-blood doctrine ordered.
- Ladder validation list (one game each, code ready): PvP anti-DT cannons, PvT wall chew, PvZ weak handful, DT raid preempt, PvP weak-small expo, PvZ SunkenTrap, Corsair corner escape, melee contact attack, Citadel-sweep, zealot rally vs rush, suicide latch, DT unfinished-static, 4Drag_v_Zeal endgame hunt, artillery gate.
- Pending-specs triggers (each needs its game): DT leash, vulture cannons, bank gates, weak PvP hold, HT-vs-rejoin, artillery-vs-duels, carrier-vs-siege, natural crescent hold, 2Zeal hunt-side, stalled-duel fetch.
- StarEngine gaps: no-dress-while-fighting, DragoonMakeRoom wiring, stuck mop-up + tabu, overwhelm-attack scenario, emergency DT cannon, DarkTemplarConfirmed narrowing, DT hunt fallback, BeRushingZealot latch.
