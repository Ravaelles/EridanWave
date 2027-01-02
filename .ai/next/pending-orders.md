# Pending orders queue (refreshed 2026-12-31)

Only open work lives here. Landed batches are removed as they
land - git log is the record (last removals: everything through
the 2026-12-31 review-fix series, commits ac6335ce2..f850fbf72).

## Live checks still owed

1. **DT scanner-sweep flee live** - kernel + seam shipped
   (5b276ddf0, owner order 2026-12-31, Iron trace f9455).
   Two Iron verification games (2026-12-31) cast their first
   sweeps at f20016/f21840, after every DT had died to turrets,
   so no living DT was ever inside a sweep radius: the leg
   correctly never fired. Sweep tracking into the enemy pool
   is live-proven by the discovery logs in both games; the
   first scan landing within ten tiles of a living DT closes
   this. (Worker lifetime cap live-proven in the same games:
   61 and 64 distinct Probes ever seen, cap 65.)

3. **PvPWallIn live trigger** - priority fix shipped
   (1baaedef9, owner order 2027-01-01, BetaStar trace
   GAME_381329B0: zero wall acts in a whole game at a live
   wall). Post-fix BetaStar game (Malawi) fielded no
   completed-cannon wall our dragoons reached, so zero
   PvPWall acts there is plausibly correct, not proof.
   Closes when a walled BetaStar game shows PvPWall*
   verdicts claiming frames ahead of PvpFarWithdraw.

4. **DT PvT combat-focus live trigger** - kernel + brain gate +
   Target stratum shipped (9428a3d9e, owner order 2027-01-01).
   The Iron verification game (GAME_B7AE236C, 43097f) fielded
   zero Dark Templars (Carrier/Reaver/Dragoon composition vs
   mech), so DTCombatFocus never fired - plausibly correct,
   not proof. Closes when a PvT game with living DTs shows
   DTCombatFocus claims ahead of ordinary-building shelling.

5. **2Zeal_v_LingUp basics deficit** - upgraded lings (3.94)
   outrun unupgraded zealots (3.15) on a bare UMS map; our
   zealots die unswung (k0-2). Tried 2027-01-01: KiteAway
   outrun stand-down (08b9c53ad, reverted 13fe086f9) - it
   flipped Zeal_v_Lings (plain lings also outrun base
   zealots, and the step-off wins there by pack-edge
   fighting). Needs corner-cut/edge play vs faster melee,
   not a global speed term. Zeal_v_Lings itself is ~50%
   across reps (k21 wins vs k10-18 losses) - variance or
   edge discipline, same family.

6. **15Drag residual station teleports** - apex velocity cap
   0.05 t/f shipped (d787a161d, owner order 2027-01-02) and
   15v16 now wins drawn games (k16/l4-7), but the station
   meter still reads p99 145px/f jumps in the opening: the
   FREEZE (670158120) holds anchors baseless yet slot pixels
   still jump, so the residual source is assignment churn or
   arc rebuild variance, not apex travel. Loyalty-hold assign
   (a89e5ec08) was tried and reverted (5b97c0d71): hulls
   stuck to stale slots, dress and kills both fell. Next
   probe: per-frame station-velocity split by freeze-active
   vs not, and whether arcSlots (ring rows, first-fit walks)
   re-deals geometry per rebuild. Dress-check median varies
   30-126px across identical-jar runs - variance dominates
   single readings; judge on kills over >=4 reps.

7. **Reaver-family timer defeats (UMS survey 2027-01-02,
   15W/12L)** - two stall mechanisms fixed (dead-force slot
   pull 567e60050, dead-destination walk d2097c142), Reav_v_Drag
   flipped to VICTORY, but Reav&Shut_v_Sunkens{,2,3,4} and
   DT_v_Protoss still timer out @4820f with zero losses. Focus
   logs post-fix: Reaver held in Scarabless-Fallback beside a
   sunken line (ReloadScarabs is Idle-chain only, never runs
   under Fight; Hop/Refresh need a landed ride that never
   comes), DT_v_Protoss DT oscillates Approach<->MoveToSlot
   around cannons. Next probe: Reaver reload-under-Fight seam
   (build scarabs in BeReaver when scarabs==0 && safe), DT
   cannon-ring approach lane. Other survey losses (15v16,
   14v16, 3Drag mirror, Goon_v_DT, 10Zeal_v_Lings,
   ZealDrag mirror) are ordinary duel variance at this point.

8. **Ladder form slump (2027-01-02)** - last 16 recorded
   ladder games: 2W. Formation package (arc-local radius,
   15t floor, 0.01 t/f apex, formationSkip seam) suspected
   from one A/B Steamhammer win without it - full series
   re-run after selective reverts (0ef5def60, c5a922c26)
   STILL 0W-4L, so the single A/B win was variance, not
   causation; package stays reverted pending a dress-vs-
   ladder controlled measurement (its UMS numbers were
   genuinely better). Dominant trace reasons in the slump
   games (GAME_835EA9DE etc.): Fight(Unreasoned) /
   WorkerGuard / Walking - ordinary attrition grinds, no
   single new mechanism. Formation dress work continues
   from the remote (owner order: one decision-writer).

9. **Series 2027-01-02 evening (S+B+I+M post pack-fixes)** -
   1W-3L: Iron VICTORY k153/l56 (23.5k f), Steamhammer DEFEAT
   k215/l232 (33.5k f, near-even attrition grind - PushMarch
   3044 acts marks the dead-force/no-foe march legs doing
   their job), BetaStar DEFEAT k56/l157 (24.7k f), Monster
   DEFEAT k13/l52 (11.3k f - early collapse, WorkerGuard/
   CrushingEvalHold defense reads only). No single new
   mechanism dominates the traces; next lever candidates:
   Monster early-game defense read, BetaStar PvP attrition.
   All four recorded (379 ladder rows).

10. **Walk/ChargeHold/WorkerGuard/March review residue
    (2027-01-02, three slices)** - shipped: PushMarch kernel
    un-inverted (a6042ba84), KiteAway under aggregate hard
    hold, Aim technique reachable, slot-stick release latch,
    walkAdvance choke recheck + squad-latch option equality,
    Disengage apex-cache poisoning fix + memo stamp-after
    (7a8a56d9f), walk slot-march live clock + terminus
    decision, reengage gate on label vintage with
    BaselessHold exemption and estimation suppression,
    committed/rich holds added to holdsGround, fight-latch
    seed cleared after flips. Still open: WorkerGuard seed
    hysteresis (enter <=20t / exit >22t latch), guard anchor
    on lastFrameTechnique instead of split-vintage
    shouldFight, MeleeParity/DragoonKite below squad-retreat
    decides, lastFrameTechnique staleness across brain
    absences (stamp frame + shared predicate), fight-latch
    absolute cap (2x150f + skim past 1.25), static-retreat
    latch touching-distance clear, consensus hysteresis
    (TFriendlyUnitGroup modeOpt), attack-vicinity latch
    (SquadAttack), nearestMateStation gating on
    formationEngage, assemble branch dead code (false &&),
    charge closability latch, formationSkip re-measure
    (dress vs ladder controlled A/B before any re-land).

Closed 2027-01-01: walk-advance latch live trigger
(BetaStar trace GAME_0B2B9D05: WalkAdvance acts fired -
equilibrium break reached live; the 2750f choke freeze
shape from GAME_CFD498C0 has not recurred since).

Closed 2027-01-01: carrier must-attack / widened vuln
trigger (Iron trace GAME_CFD498C0: 9 carriers fielded, every
one CarrierAttack-ing through long CarrierVuln stretches,
most living to the game end - no open-leash circling).

Closed 2026-12-31 on trace evidence: observer overwatch
(ObserverOverwatch acts in Iron games), forced corsair
relocate under the pool+sticky jar (Steamhammer trace),
DT-vs-cannons (DTBuildingShell 1183 acts in the BetaStar
trace; ring latch itself still StarEngine-only).

## Architecture proposals (recorded, not implemented)

4. **SquadCombatSnapshot** - one memoized per-squad-per-frame
   read (medoid+eval, centroid band, local sums from centroid)
   replacing per-hull recomputation. Full rationale + migration
   steps in `combat-audit.md`. Second fruit there: unified
   destination-arrival semantics across legs.
5. **MacroLite observatory scenario** - supply/threat timeline
   through the harness (see combat-audit.md queue).
6. **Forge-vs-Observatory economics** - when a DT is confirmed
   early and Observatory is already warping,
   EmergencyCannonExtender stands down at started Observatory;
   whether the Forge-first path should ever be skipped when
   Robotics is already up is a measurement question, not yet
   implemented.
