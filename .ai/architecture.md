# Architecture consensus

New code follows this file; it outranks local habits.

## 1. Squad WHERE, unit HOW

- Squad: destination, continuity, roles - vicinity, latch, centroid,
  scouts, bombs (`SquadAcePilots.chooseActivity`, missions).
- Unit: execution in contact - duels, cooldowns, holds, boarding.
- Cluster concepts (centroid, latch, shared targets) live only at
  squad level.

## 2. Arbitration: first-claims chain

Ordered behaviors, first claim wins. The table is `FightFlow.order`,
walked by `FightDispatcher` (pre-gates, then only the state's own
family) - order reads as documentation. One narrow seam per phase
over pure suite-pinned kernels. No second ladder re-orders the table.

## 3. Override contract (unit over squad)

The unit brain may redirect iff it takes targets (preferring the
squad's own), makes a bounded local adjustment (holds, dances,
offsets), or runs an explicit time-boxed scout task with a staleness
gate. Never widen the search to a farther/staler target. Best case:
the unit never touches destination at all.

## 4. Testability

Branch with 2+ thresholds -> pure function with a suite (`KiteAway`,
`ReaverBoardLogic`, ...). Game-coupled reads go through a snapshot
(`ReaverSituation.read`). Squad choosers and missions stay untested
but thin; kernels go pure. `testkit.TestKit` seeds a game-free
world; matchups/battles stay game-only - next seam on demand.

## 5. Layer guide

Gameplan (tech/army) -> squad activity (where) -> unit behavior
(how) -> missions (multi-unit jobs with locks, drops only).
Shared combat vocabulary lives in `Combat` + `Decisioning/Combat/`.
`Be*` = dispatched Actions, `*Behavior` = engage helpers,
`*Brain` = first-claims chain.

## 6. From Atlantis: decisions, not plumbing

Port the decision (unload safety, hold-to-fire, tank evac), keep our
plumbing. Risky rewrites hide behind a Strategy switch with the old
code intact and the new behavior default.

## 7. New behavior = verdict first, then object + dispatch line

One `*Behavior` object per decision (when it fires, what it yields
to). Split methods past 15 lines. No new run-everything lists.
Every addition passes the doctrine gate first (conventions rule 29):
frame, invariants, PROCEED/REDIRECT/REFUSE.

## Standing tensions (not doctrine, not debt)

- March vs technique movement ownership: both write movement
  (terminus/intent vs decision/move) and only convention separates
  them - MotionVerdict bus, first-claims order, one raw outlier vote.
  Every locomotion flap is this seam disagreeing with itself: unify
  on a game showing it, never by re-deriving one side alone.
- "Marching home" is the idle fallback, not a retreat order (no
  RetreatVerdict token, no personal Fallback behind it): it means
  marching==false (no consensus, posture, suicide, toothless,
  overwhelm, advancesToGoal) with no recall and no fresh-enemy return.
  Its terminus reuses the withdrawal chain (guard slot, then main on
  a held army verdict, then default, then the middle-choke anchor) -
  so an idle slotless hull walks at the withdrawal anchor, not home.
  Retreating(...) labels, not this one, name real withdrawals.

## Load-bearing invariants (owner order 2026-12-13: the rules PurpleWave
never wrote down, so every refactor preserved the parts and broke the
whole - these are pinned here instead)

1. **Every frame ends in a deliberate order.** No unclaimed frames:
   a declined frame is a verdict, and a verdict names feet + gun.
   The dispatch default for "nobody claimed" is a fight posture
   (hold/shoot/close), never a march, dress, or stale-order drift.
2. **A veto is a pair: condition plus fallback.** Every gate that says
   "no" names who owns the stolen frames, decided from the same sight
   picture, in the same place. A bare `Declined` with no owner is a
   hole, not a decision.
3. **Shooting permission lives with the shot.** A loaded gun with a
   hittable victim gets an order on the same frame from the same leg -
   never from a separate permission kernel with vetoes, never two
   frames later, never from a march leg that happens to pass by.
4. **Designation and firing solution share one vintage.** "Hittable"
   and "designated" never disagree: no geometric epsilon, margin, or
   crowd veto between seeing a victim in range and being allowed to
   shoot it, unless the veto's fallback spends the volley itself.
5. **Priority is visible in one place.** The dispatch table reads top
   to bottom, first claim wins, fallthrough default explicit. No
   second ladder, bus, or latch re-orders the table behind its back.
6. **One verdict per question.** Retreat, motion, targeting: a single
   object owns it and every reader obeys. A new vote-holder merges
   into the existing one instead.
7. **No movement without a movement owner.** Feet are written by the
   march (terminus), a formation slot, or an explicit duel close -
   never by pipeline position, never by a stale order nobody refreshed.
8. **Hysteresis lives in `Latch`.** Every threshold ships entry and
   release; unit-keyed holds go through `Latch`, never a fresh map.
9. **Kernels stay pure, decisions stay co-located.** Split computation
   freely (pure kernels with suites); never split one decision across
   layers - the vote, its permission, and its fallback live together,
   or the frame falls between them.
10. **Best kept wins; single reps decide nothing.** Behavior changes
    ship A/B-tested on batches, keepers decided on W-L plus kills plus
    mechanism - never on one game, never on a void-by-mechanism batch.

## Decision audit map (every live doctrine must satisfy every invariant above; auditor: `scripts/tests.sh` + per-game ledgers - terminal-declined share, volley waste, flap pairs, stillness deaths)

- Volley (VolleyDuelStage + VolleyHold + ContainFire): I1 unclaimed loaded frames hold and shoot; I3 permission inline; I4 designated == hittable.
- Retreat (RetreatVote bus + RetreatStage + MotionVerdict): I6 one verdict; I8 held verdict, timed release; I7 march owns withdrawing feet only through its verdict.
- Kite (KiteDuelStage restored 2026-12-13 after the core-cut comparison game): a margin/crowd-blocked volley must name its owner every frame (hold or charge), never dress-march by fallthrough (I1/I2).
- Close (CloseDuelStage + ForcedAttack + packfought hold): I2 - a declined charge names its owner (forced-attack window, formation slot, explicit hold).
- Formation (FormationDuelStage + slots + drill): I7 slots own feet; I8 drill latch with contact release; I9 dress never vetoes a loaded volley.
- Targeting (Target ladder + filters): I4 in-range means pickable (worker discipline is the race-gated exception); I5 one ladder, first claim wins.
- Leash (cut 2026-12, stage in src-unused): blades owned by Close/ForceAttack only - no screen/home fallback without an I2 owner.
- Force-victim tail (disabled 2026-12-12, tail file live): I2 - unclaimed frames stay unclaimed (explicit hold + probe label).
- Corsair ceiling (PvZArmyWeights.corsairCap): I9, pure kernel, red-first suite.
- Zerg static discipline (mayHitZergStatic + latched 160/110 push): I3 permission with the pick; I2 free shots stay legal; I4 in-range static stays hittable.
- Mine/DT-hunt legs restored to tree, dormant (2026-12-13, owner order: keep, fix manually): DarkTemplarHunt/DragoonCarrier/DragoonMineDefuse stages + behaviors compile but dispatch nothing - manual fix owns them, no games yet. (Unlike CooldownToSlot, deleted entirely 2026-12-18 - no dormant stages kept.)
- Worker discipline (TargetFilterWorkerDiscipline): I2 far workers illegal vs P/Z, in-range cleanup stays legal; I9 pure kernel.
- Contact hold (holdForContact + marchLegs fallthrough): I1/I7 duel owns in-range feet; I9 pure kernel.
- Join discipline (mayJoin): I7 flying support never rejoins; I9.
- Choke hold (MainChokeHold + SquadDefendBase): I8 post range with release; I6 one posture vote per squad.
- Top-priority reflexes (TopPriorityStage, Dodge pre-gate): I1 survival + opportunistic shots outrank every phase, squadless included; I9 legs stay pure, the stage only orders them first.
- Outlier rally, compact packs only (march leg + duel safety share the vote): I1/I7 far vanguard rejoins instead of dueling alone or posing; I8 latched vote, arrival hands back; I10 needs a game.
- No forming while the pack fights (march dress + drill slot + assemble + drillHold yield; contactHold stays duels): I1/I2 the duel owns those feet; I9 pure kernel. BetaStar A/B kept (WITH 1W-2L k21/l25 vs WITHOUT 1W-2L k15/l24, no new flaps vs one Move>Attack flap without).
- Wall push (WallPush 14/80/7.15/2x + TargetFilterWallBust): I3 healthy dragoons spend the volley on the wall instead of posing; I5 one filter, dragoons only; I9 pure kernel.
- Weak-PvZ middle hold (shouldHoldWeakZerg 160/230/160, holdMid outranks pushes): I6 one posture vote per army; I9 pure kernel; I10 needs ladder.
- Armed-only dress (enemyNear reads warriors only): I1 no line posed at unarmed statics; I9 pure kernel.
- Bleeding-worker draft (workersNeedHelp, hurt worker within 12 tiles): I1 the pack fight drafts its line; I9 pure kernel, potshots don't count.
- No wait inside six (yieldsNearFoe 6.0 + duelEngageTiles): I1/I7 contact owns the feet, dress/drill/assemble yield; I9 pure kernel.
- Overwhelming crush (OverwhelminglyStronger 2.5+4.0 skip, 5.0 crush): I1 the won fight owns the frame, no dress parade; I9 pure kernel.
- Choke-mouth proximity (0.3 bar, 7.5 tiles): I6 feeds the single fight vote; verdict-only, no latch by design.
- Small deathball (holdDeathball, under 20 warriors vs P/Z): I6 one posture vote (march with Alpha, whole-army recall); I9 pure numbers.
- Suicide threats-first (Target.best workers, then in-range threats, then any-range threats, DT-exempt): I4 in-range threats stay pickable past masonry; I5 one ladder, first claim wins.
- Air static standoff supreme (AirStaticStandoff 8/12 latch): I8 engage at 8, release past 12, deliberate engagements exempt; I2 the fallback leg owns vetoed frames.
- Build-pipeline tripwires (buildNoSite/Waits/Retarget/EnRoute/Waiting + sim-denial buildDenied): ledger only, no behavior; I10 ladder confirms the stall pattern.
- Point-blank force (dormant, lost mirror A/B 2026-12-13): kernel pinned, dispatches nothing; returns only on a fresh A/B.
- Drill-freeze rejoin (re-wired on ladder proof): I7 rejoin owns the feet home, outward freeze stays vetoed.
- Reaver pair (ReaverVolley.mustShoot first + threatened-shuttle-flees): I3 the ready shot owns the frame, no walk outranks a volley; I1 a threatened hull flies before it ferries; I9 pure kernel.
- Emergency eyes stay (emergencyCancelSet funds Forge + first cannon without Observatory/Observers; DT line demoted, not cancelled): I2 the eyes own fallback detection frames when the cannon never breaks ground; I6 single scheduler, only the cancel set narrowed.
- Retreat hysteresis (+15% release) + pressSlowlot unification (unit follows march): I2/I8 debounced bus; ADDED WITHOUT A/B PER OWNER ORDER (void A/Bs on sick box, UMS cannot judge it) - ladder validates or it gets reverted.
- Observer escort glues to centroid (monitor's pick executed; standoff yields): I7 one owner; visible-only detectors.
- DT overlord memory (15s window): I8 latch unchanged; busted ghosts exempt.
- HoldMid beats Contain/PunishExpo when weak (weakHold verdict): I6 one ladder; Yolo/Raze/Defend untouched.
- No Waiting while pack fights (assemble + drillHold join dress + drillSlot): I2 duel owns fighting feet; contactHold stays duels (Holding for duel label).
- HT static keep-off 7.5/8.5 + wall-push static priority (rankStaticFirst 8 tiles, bunkers 6): pure kernels, game-coupled wiring.
- PvZ weak-expand to four (120+ supply, weak army) + screened static counts double (guardBonus 1.0 = +40% fully guarded): I6 one queue; I4 the bar prices the screen.
- March walks out until contact (15-tile no-formation + roam yield, ladder-only; MarchGait names the walker; FollowingArmy for fliers): I7 one purposeful mover.
- Forced worker scout + ScoutThird/Natural/Base logs (third-base minute check keeps eyes): ladder-only.
- No posing while the pack fights, all Waiting legs (matesFighting shared read; assemble + drillHold gated like dress + drill slot): I1/I2 the duel owns fighting feet; contactHold stays (duel owns contact feet, label only); I9 pure kernel.
- Formation never takes fliers (FormationDuelStage enter gate + FollowingArmy fallthrough label): I7 march Walk + mission brains own flier feet; I5 no second ladder, one gate; ClusterRejoin untouched (rejoin is not a slot).
- High Templar static keep-off (7.5 engage, 8.5 release, committed casts exempt): I7 the escort/push anchor bends out, no new writer; I8 band pinned in suite.
- Rush static priority (cannons/sunkens inside 8 own the rush pick; no Waiting pose inside 8 of static guns): I4 designated == hittable past masonry; I3 the volley spends instead of farming workers; I9 kernels.
- March walks out until contact (15-tile formation skip + roam yield, ladder-only): I7 one purposeful owner per frame when posture fights with no foe in 15; I1 no milling; I9 pure kernel.
- DT overlord memory (15s window on top of likelyStillThere; busted memories exempt): I8 latch unchanged, window pinned; I2 flee names the gun.
- Observer escort glues to centroid (monitor's pick executed; standoff + spread yield to it; visible-only detectors): I7 one owner; I2 ghosts name no fallback, live eyes keep survival.
- PvZ weak expand (supply>=120, <4 mining bases, army<=130: require up to four bases): I6 one build queue, new branch not a new voter; I10 ladder decides.
- Screened static counts double (guardBonus 0.5->1.0: fully-guarded line reads +40%): I4 the bar prices the screen; I9 pure kernel.
