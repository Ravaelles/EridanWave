# StarEngine: modeled, approximated, missing

StarEngine (tests-starengine/) models unit-vs-unit combat and
movement faithfully enough to judge behavior locally: pilots
decide (mirroring production seams/kernels), the engine owns
physics. This file is the gap inventory - what the engine
cannot say yet, learned from the BetaStar cannon series and
the wall-in micro-step work. Additions ship opt-in
(World flags / per-body state defaults): pooled behavior stays
bit-for-bit identical, so the Tier-0 suites in this tree never
move under a new feature. (This tree carries Tier 0 only - 28
suites; Tier 1/2 items below stayed on f/dropped-messy-2026.)

## Modeled faithfully

- Real UnitType tables: speed, ranges, damage, cooldowns,
  sight, splash radii, build frames.
- Cooldowns, attack lock, order-change reissue cost, chase
  stop-at-reach for statics.
- Upgrades: range bonuses (Singularity/U-238/Charon/Muscular),
  weapon levels, armor levels.
- Fog of war: sight stamping, visible/known foes, last-seen
  frame+pixel. Cloak + detector coverage for targeting.
- Transports (slots, riding cargo, death with hull), PS storm
  casts with cast delay (ours only), blocked-rect queries,
  static leashes, opt-in bugged Reaver static launch.
- Scarab flight (opt-in `World.scarabFlight`, this tree): a
  Reaver shot launches a scarab that homes on its victim and
  detonates on contact (full primary damage, half inside the
  outer splash radius; last ground point when the victim dies
  or boards mid-flight). Unflagged shots stay instant.

## Approximated (documented in Body/World)

- Instant acceleration, instant damage (no projectiles besides
  the opt-in scarab flight above), radial splash full+half,
  storms instant flat in the landing frame, point-body
  distances (center-based).
- Shield split (World.splitShields opt-in): shields soak
  unarmored before hull, regen after a quiet window
  (ShieldRegenDelayFrames/FramesPerPoint in World - BW exposes
  no regen numbers, corrections land in that one home).
- Pylon psi radius center-to-center (World.PsiRadiusPx).

## Missing, ranked by pain felt

1. **Economy/macro pipeline** - SHIPPED (adapted) 2026-12-27:
   `MacroLite` harness in tests-starengine owns the wallet, the
   clock and the probe pool while gate decisions call extracted
   shipped kernels (`ProduceBuilding.builderAdvanceFrames` /
   `needBuilderWindow` companion kernels, `MacroSim.maximumFramesAhead`)
   plus documented harness mirrors for the lock-based parts
   (foundation tiers, paced power gate, insertion horizon). No
   starved term (no BuildLatency in this tree). Scenarios:
   MacroLiteScenarioSuite (chain/insert/power-gate/foe-forge
   arms discriminate shipped vs legacy gates) and
   BuildOrderDTSuite (whole DT-cannon build order through the
   harness, incl. the off-coverage pylon stall symptom). Warps
   stay engine-native; payment lands when the builder stands
   adjacent and the wallet covers the price, pilots hold
   `BuildAt` until paid. Supply blocking remains out of scope
   for v1 (documented). Known limit: harness gates mirror this
   tree's formulas - they do not run the shipped locks.
2. **Construction** - SHIPPED: Body carries
   remainingBuildFrames/warpStarted and World ticks warps only
   while powered (completed pylon/Nexus within PsiRadiusPx,
   pylons warp unpowered), with a BuildAt directive mirroring
   the shipped Build leg (Protoss scope: builder starts, warp
   walks alone; warping buildings cannot shoot). Native
   cannon-warp scenarios (CannonWarpNative) no longer need
   pilot timers. Still missing inside construction: Terran/
   Zerg builder-rides-the-building, placement validity grids.
3. **Command latency** - SHIPPED: World.orderLatencyFrames
   (opt-in buffer; zero keeps every suite bit-for-bit). Orders
   land N frames after issue, first-shot stamps in duels move
   by the buffer (LatencyScenario).
4. **Acceleration** - attempted and rejected: the test
   environment's UnitTypeContainer reports acceleration256=1
   for every combat kind probed (dragoon, zealot, marine,
   zergling; probe reads a sane 67), so the table cannot drive
   a combat ramp (1/256 px/f^2 would need ~1300 frames to top
   speed). Revisit when the data table is fixed upstream;
   instant top speed flatters retreat/dress timing until then.
5. **Collision** - SHIPPED (opt-in): `Constraints.PushApart`
   separates overlapping hulls to the sum of their real radii
   (UnitClass dimension edges) after movement, statics never
   move, air passes over ground (CollisionScenario: stack,
   crossing and building-face arms discriminate treatment
   from control). Walls remain pilot convention - blocked
   rects are query-only, and sliding along them is not
   modeled.
6. **Fog expiry** - SHIPPED: World.knownFoeMemoryFrames
   (opt-in TTL on knownFoes; unbounded by default).
7. **Burrow** - SHIPPED: Body.burrowed roots ground hulls,
   hides them from guns and fog stamps unless a detector
   reveals them, and still shoots (BurrowScenario).
8. **Foe casters** - RESOLVED 2026-12-27: foe High Templars cast
   storms through the same CastStorm directive (Body energy starts
   charged for HT; World.castSide runs both sides; FoeStormSuite
   discriminates charged vs drained batteries). Still unmodeled:
   EMP/feedback and foe spell target selection beyond the pilot.

## Build-order harness limits (BuildOrderDTSuite)

NOT in this tree: BuildOrderDTSuite and MacroLite stayed on
f/dropped-messy-2026 (Tier 2). Kept below as the record of the
harness limits if it is ever ported.

One-second ticks over MacroLite + native warps; orders are
scripted (the PvPIdeas branch shape, not its per-frame reads),
candidate tiles are supplied by the scenario (placement
candidate GENERATION is not exercised - only the gate kernels
and power geometry are), mining is a flat per-probe rate (no
patch travel/variance, no gas unless a scenario adds it), no
supply blocking (MacroLite v1), straight-line builder travel
(no pathing/blockers), `World.powered` is the 160px
center-to-center approximation (real fields are `tiles2`
shapes), no cancel churn model (MacroLite orders never cancel;
the ladder loop needs the cancel seams), no builder death or
enemy pressure on builders, one spawn's geometry per scenario.
What it does prove: order of completion, prerequisite and
power gating, and stall reproduction by segment.

## Rule for additions

Opt-in or per-body default-off, one home for constants,
scenario proof that discriminates (treatment vs control),
full starengine run green before commit. Pilots mirror seams;
the engine owns physics - never the reverse.
