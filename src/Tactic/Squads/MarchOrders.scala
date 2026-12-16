package Tactic.Squads

import Lifecycle.With
import Macro.Facts.MacroFacts
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Combat.Decisioning.Kiting.{KiteProfile, KiteProfiles}
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.{SquadState, MarchDress, MarchFacts, MarchLabel, RetreatHome, RetreatVerdict, SuicideMission, ToothlessMarch}
import Utilities.?
import Micro.Actions.BehaviorContract
import Micro.Actions.Combat.Decisioning.Combat.Search.HuntBehavior

/**
 * March orders: where each squad unit walks. One reason to change: the
 * march rules (rally stragglers, close ranks, dress leaders, send Reavers
 * home, never hold a suicide charge). For target strata see
 * SquadTargeting, for arcs Micro.Formation.
 */
object MarchOrders extends BehaviorContract {
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)


  /**
   * Catch-up anchor (thin game seam, one home): the nearest ground enemy
   * to the alpha centroid, measured once - every reinforcement compares
   * against this one pixel, in the march gate and in the duel rejoin
   * gate alike, so the two legs never disagree about who is catching up.
   * No ground enemies, no anchor, no catch-up: the legs already march
   * when there is nothing to dress for.
   */
  def catchUpAnchors(): (Option[Pixel], Double) = {
    val alphaCentroid = With.tactics.attackSquad.centroidGround
    val anchor = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && ! e.flying))(_.pixelDistanceCenter(alphaCentroid)).map(_.pixel)
    (anchor, anchor.map(a => alphaCentroid.pixelDistance(a) * Maff.inv32).getOrElse(Double.PositiveInfinity))
  }

  private def readFacts(): MarchFacts = {
    val home = if (With.geography.ourBases.isEmpty) None else Some(With.geography.ourMain.heart.center)
    val (catchUpAnchor, alphaAnchorTiles) = catchUpAnchors()
    MarchFacts(
      // Races from units on the board, not lobby slots: UMS maps field
      // several enemy races at once while only one ever shows up, and a
      // phantom race flips every race-gated march rule for the whole game.
      // Dragoon recognition is memory, not board: a scouted Dragoon stays
      // scouted, so the roaming permission closes once and for all.
      enemyIsTerran    = With.units.enemy.exists(_.unitClass.isTerran),
      enemyIsProtoss   = With.units.enemy.exists(_.unitClass.isProtoss),
      enemyHasTanks    = With.units.enemy.exists(t => Terran.SiegeTankSieged(t) || Terran.SiegeTankUnsieged(t)),
      enemyHasVultures = With.units.enemy.exists(Terran.Vulture(_)),
      enemyDragoonSeen = MacroFacts.enemyHasShown(Protoss.Dragoon),
      bankedMinerals   = With.self.minerals,
      armyStrength     = With.battles.globalAttack.us.skimStrengthTotal,
      armyUnitsScore   = Information.Battles.ArmyStrength.score(
        With.battles.globalAttack.us.skimStrengthUnits,
        With.battles.globalAttack.enemy.skimStrengthUnits),
      supplyUsed       = With.self.supplyUsed200,
      proxyRush        = With.enemies.exists(_.isTerran) && With.fingerprints.proxyRax(),
      home             = home,
      catchUpAnchor    = catchUpAnchor,
      alphaAnchorTiles = alphaAnchorTiles)
  }

  def sendUnits(squad: Squad, units: Iterable[FriendlyUnitInfo], defaultReturn: Option[Pixel] = None): Unit = {
    // Common march reference: the pack mean distance to the squad goal, in tiles.
    // Leaders ahead of it wait (MarchDress); laggards march or rally back.
    val meanDistToGoalTiles = Maff.mean(units.view.map(_.pixelDistanceCenter(squad.vicinity))) / 32.0
    val facts               = readFacts()
    units.foreach(unit => sendUnit(squad, unit, meanDistToGoalTiles, defaultReturn, facts))
  }

  private def sendUnit(squad: Squad, unit: FriendlyUnitInfo, meanDistToGoalTiles: Double, defaultReturn: Option[Pixel], facts: MarchFacts): Unit = {
    // Single writer per frame: during re-squadding a unit sits in two squads'
    // lists and both would march it - two March probes, last-writer-wins
    // destination. Only the current owner sends; unassigned hulls march.
    if (unit.squad.exists(_ != squad)) return

    val finalReturn = MarchHome.getReturn(unit, squad, defaultReturn)
    val assault = SuicideMission.held(unit)
    // A toothless Terran fields nothing worth dressing against: the
    // posture vote below attacks instead of posing, and the legs walk
    // the line out instead of trickling it.
    val toothless = ToothlessMarch.shouldForceAttack(
      unit.unitClass.isWarrior,
      facts.enemyIsTerran,
      facts.enemyHasTanks,
      facts.enemyHasVultures)
    val (terminus, marchLabel, recalling) = MarchTerminus.select(squad, unit, meanDistToGoalTiles, defaultReturn, facts)
    // Posture marches: an attacking or regrouping cluster walks out
    // dressed instead of sitting on its return slots - the Roam vote
    // below is posture now, and the legs stay inert without consensus,
    // so the column moves without dancing. Attack goal marches too
    // (owner order): a committed squad walks at its objective steadily
    // instead of alternating home labels with the duel gait - the goal
    // owns the label and the intent terminus, contact owns the feet.
    val marching = squad.fightConsensus || MarchTerminus.postureMarches(squad) || assault || toothless || overwhelmingAttack(unit) || squad.advancesToGoal
    // Pair shuttles never march home: an empty ride that awaits, escorts
    // or rejoins belongs with the army, and marching it to a slot strands
    // the next Reaver exactly like the old fetch bug did. Loaded hulls
    // already march at the goal via PairRide; the legs dress the rest
    // near the pack instead. (Bait rides still bait: the brain's forceTo
    // outranks the march terminus either way.)
    val holdShuttle = Protoss.Shuttle(unit) && unit.loadedUnitCount == 0
    // Honest labels: marching home with no fight is not returning to a
    // slot. The slot return only names the trip home under contact.
    // A recalling hull walks the pack centroid the duel already walks,
    // never the return it would take alone - one destination for both
    // writers, named for the pack, so ForceRally stops alternating with
    // a home label every few frames.
    // Fresh eyes only (owner order, UMS 0-0 standoffs): a stale ghost
    // never recalled anyone home - likelyStillThere tracks the Imagination
    // trail (at-home packs never go Missing), but nobody marches home
    // for a blip unseen for 72f. Buildings are always fresh (they do
    // not move), so static lines dress exactly as before.
    val returning = ! marching && ! holdShuttle && unit.matchups.enemies.exists(e =>
      e.alive && e.likelyStillThere && HuntBehavior.isFresh(With.framesSince(e.lastSeen), e.unitClass.isBuilding) &&
      MarchDress.enemyNear(unit.pixelDistanceEdge(e) * Maff.inv32))
    val marchHome = ?(marching || holdShuttle, marchLabel, ?(recalling, MarchLabel.RallyingToPack, ?(returning, MarchLabel.ReturningToSlot, MarchLabel.MarchingHome)))
    // Retreats carry their reason in parens on the visible march label:
    // a stronger army routing with no enemy in front reads what it
    // voted and at what odds, instead of a bare Retreating.
    val marchReason =
      if (MarchLabel.isRetreating(marchHome))
        "Retreating(" + RetreatVerdict.retreatLabel(
          unit.agent.fightReason,
          With.battles.globalAttack.us.skimStrengthUnits,
          With.battles.globalAttack.enemy.skimStrengthUnits) + ")"
      else marchHome.label
    Debugging.CherryVis.CherryVis.decision(unit.id, marchReason)
    Debugging.Probe.note("March", unit.id,
      f"$marchHome terminus=${terminus.tx},${terminus.ty}")
    unit.squadIntend(squad)
      .setTerminus(?(marching || holdShuttle || recalling, terminus, finalReturn))
      .setRedoubt(finalReturn)
      // The march-home verdict rides the frame-fresh intention: a unit the
      // march sent home must not re-engage in the unit phase. Consensus
      // reads agree within a frame, but the verdict can change hands
      // between the phases (re-squadding, HuntContact mode), and one
      // overwrite frame is enough to feed a charge into a retreat.
      // Retreating counts as marching home even when the consensus
      // marches on: the label already says home, so the flag must agree
      // with it instead of opening the duel dispatch behind its back.
      .setMarchHome( ! marching || MarchLabel.isRetreating(marchLabel))
    // The opening stand owns the frame outright: the line holds instead
    // of walking, dueling or retreating, so the chain carries the
    // owner's name instead of the vote it overruled. One credit, from
    // the march that owns the destination - legs stay silent behind it.
  }

  // The march rules, innermost first: rallying stragglers beat slots,
  // closing ranks beats marching alone, dressing beats everything but
  // a gated march above. The gate table holds travel overrides (lone
  // and main-march columns walk at the goal instead of rallying home),
  // missions (suicide, pair rides) and the slotless hunters - battle
  // squadIntent lives in the cluster posture now, not in gate-skipped legs.
  // Order is load-bearing (first gate wins, like every first-claims
  // chain in the tree).
  // The gate table lives in Decisions.MarchGates (pure predicates over
  // MarchFacts + MarchUnit, first claim wins); the order table suite
  // pins the sequence row by row.

  /**
   * Far dress-and-wait probe (baseless mirrors, no reavers): arriving
   * at five tiles outside gun reach the line dresses and waits for
   * the enemy ball instead of trickling into it. Cheap gates first
   * so macro games pay nothing: the scans run only while a baseless
   * Protoss mirror stands (situation read, conventions rule 31).
   */
  /**
   * Far dress-and-wait read, shared with the technique: the dispatch
   * pauses the duel (advance) while the march dresses the line, so the
   * legs and the technique never split the frame between waiting and
   * charging. Same latch the march ticks - stateless per tick, so a
   * second read in the unit phase agrees by construction.
   */
  def farWaitHolding(unit: FriendlyUnitInfo): Boolean = {
    // Player records stay empty on UMS (nothing ever assigns them), so
    // read the race off seen units instead: blind at spawn, exact later.
    // Eyes and guns never dress the line: the gap reads warriors only,
    // so an observer (or a cannon) never holds a column that should
    // march past it.
    if ( ! RetreatHome.baselessMap) return false
    if ( ! With.units.enemy.exists(_.unitClass.isProtoss)) return false
    if (With.units.enemy.exists(e => e.alive && Protoss.Reaver(e))) return false

    val gapTiles = Maff.minBy(With.units.enemy.view.filter(e => e.alive && e.unitClass.isWarrior))(_.pixelDistanceEdge(unit))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)

    MarchDress.holdFarWait(
      unit.id,
      unit.unitClass.isWarrior,
      baselessMap = true,
      enemyProtoss = true,
      enemyReaverKnown = false,
      gapTiles,
      unit.pixelRangeMax * Maff.inv32)
  }


  /**
   * Assembly read, shared by the march, the motion verdict and the
   * technique: while the squad drills (FormationPending) every hull ahead of the
   * rear rank falls back to it and the rear holds the anchor, so the
   * line meets the enemy shoulder-to-shoulder instead of trickling in.
   * Stragglers behind the rear keep their rally, contact hulls keep
   * their duel, sacred ground and flanks never assemble. True while
   * this hull drills (movement or hold), false when another leg owns it.
   */
  def assemblyHolding(unit: FriendlyUnitInfo): Boolean =
    unit.squad.exists(squad => MarchLegs.assembleFor(squad, unit, rallying = false, mateFighting = MarchLegs.matesFighting(squad, unit))._1)

  /** Drilling right now (thin read over the tick above): the unit-phase
    * gait asks this instead of marching at a stale goal - the march owns
    * drill feet outright while the line forms. */
  def isDrilling(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWarrior && ! unit.flying && ! Protoss.DarkTemplar(unit) &&
      unit.squad.exists(squad => SquadState.update(squad, With.frame) == SquadState.FormationPending)

  /**
   * Outlier ahead (one shared signal for the march leg and the duel):
   * how far this hull stands ahead of its pack. Foe-axis while the pack
   * shares vision - tiles to the seen enemy never lie. March-axis while
   * it does not: a vanguard whose pack is blind has no foe-axis ahead
   * (the rearmost seeing hull is itself), yet by definition it stands
   * alone - the column marches on the goal, so the goal axis says who
   * leads. Blind hulls are never ahead: they hold, never rally at
   * ghosts. Both readers feed this one value into the one latch, so the
   * march and the duel never disagree about who rallies.
   */
  def outlierAhead(squad: Squad, unit: FriendlyUnitInfo): Double = {
    val (foeAhead, myGap, rearGap) = SquadState.foeGeometry(squad, With.frame, unit)
    val shared = myGap < Double.PositiveInfinity && rearGap < Double.PositiveInfinity && rearGap != myGap
    if (shared) foeAhead
    else if (myGap < Double.PositiveInfinity) {
      val mean = Maff.mean(squad.units.view.map(_.pixelDistanceCenter(squad.vicinity))) / 32.0
      mean - unit.tileDistanceCenter(squad.vicinity)
    }
    else Double.NegativeInfinity
  }

  /**
   * Overwhelming attack (owner order, Drag_v_LingsUpg): at crushing
   * global odds the pack walks straight at the enemy and attacks - no
   * rallying home, no advance-gate dance around a won fight. Same bar
   * as the global dress-skip, so the march and the formation agree.
   * Retreats, suicides, casters and slow hulls keep their own orders;
   * callers add that context beside this read.
   */
  def overwhelmingAttack(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWarrior && ! Protoss.Reaver(unit) && ! Protoss.HighTemplar(unit) &&
      Micro.Actions.Combat.Decisioning.Formation.OverwhelminglyStronger.globally(
        With.battles.globalAttack.us.skimStrengthTotal,
        With.battles.globalAttack.enemy.skimStrengthTotal)

  /**
   * Outlier stand-down (thin game seam: the raw vote, shared by the
   * march legs and read raw by every duel leg): a hull far ahead of
   * its pack that is already fighting while the pack's heart is still
   * clean rejoins the centroid instead of dueling alone. One predicate
   * for all readers (march leg, kite verdict, safety, brawl,
   * terminal) - a single source that cannot disagree with itself;
   * temporal stability of the vote is an open hunt (unit-state
   * follow-up), not a second predicate.
   */
  def outlierStandsDown(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && ! Protoss.DarkTemplar(unit) && unit.squad.exists(squad =>
      squad.units.count(o => o.alive && o.unitClass.isWarrior) >= 2 &&
        SquadState.outlierYields(
          MarchDress.outlierHold(unit.id, outlierAhead(squad, unit)),
          unit.matchups.targetsInRange.exists(t => ! t.unitClass.isStaticDefense) ||
            // Ghost contact (owner order, 4Drag_v_Lings endgame): threats
            // and chase reads fire on unseen memories too - a hull
            // stepping on a stale ghost recalled home every ~28f while
            // the real ling sat twelve tiles out, and the Motion latch
            // wedged on the two-frame Duel blips until timeout. A live
            // press this close is always visible, so unseen memories are
            // never contact on UMS; ladder keeps today's reads.
            unit.matchups.threatsInRange.exists(t => ! t.unitClass.isStaticDefense && (! With.umsMode || t.visible)) ||
            (chaseContact(unit, KiteProfiles.forUnit(unit)) &&
              ! unit.agent.toAttack.exists(_.unitClass.isStaticDefense) &&
              (! With.umsMode || unit.agent.toAttack.exists(_.visible))),
          SquadState.medianContact(squad, With.frame)))

  /** Arrival band, in tiles: inside this of the pack centroid the hull
   * counts as home - the rally walks only the genuinely displaced,
   * arrived hulls fight with the pack instead of posing. */
  val outlierArrivalTiles: Double = 3.0

  /**
   * Outlier rally need (one predicate for the brawl, the outer gate,
   * the safety and the terminal): the shared stand-down vote plus the
   * arrival band - an arrived hull brawls with its pack instead of
   * standing down. Compact packs only (owner order, outlier-rally
   * retry): the duel stands down for a rejoining hull exactly where
   * the march rallies it, so the two phases never flap. Fliers never
   * stand down above, so the ground centroid is the only home this
   * reads. The march rally leg keeps its own raw vote (it walks
   * arrived hulls through home instead of holding them).
   */
  def outlierNeedsRally(unit: FriendlyUnitInfo): Boolean = {
    val squad = unit.squad.getOrElse(return false)
    val pack = squad.centroidGround
    val spread = squad.units.view.filter(o => o != unit && o.alive && o.unitClass.isWarrior)
      .map(_.pixelDistanceCenter(pack) * Mathematics.Maff.inv32).foldLeft(0.0)(_ max _)

    outlierStandsDown(unit) && Tactic.Squads.Decisions.SquadRally.packCompact(spread) &&
      unit.pixelDistanceCenter(squad.centroidGround) > outlierArrivalTiles * 32.0
  }

  /**
   * Chase contact (owner order, 8Drag mirror): an enemy inside the kite
   * chase band the hull already walks at counts as pressed for the
   * vanguard fallback - kiting standoffs never touch the in-range
   * predicates, so without this the vanguard duels alone 5 tiles out
   * while the dress hold waits for a contact that never comes. The
   * walk proves the duel; a victimless hull never chases. Rear dress
   * keeps the old in-range rule: only real contact releases the line.
   */
  def chaseContact(unit: FriendlyUnitInfo, profile: KiteProfile): Boolean =
    unit.agent.toAttack.exists(t => t.alive && unit.pixelsToGetInRange(t) <= profile.chaseTiles * 32.0)

  /**
   * Dragoon screen (thin game seam, mirror of the Zealot leash): guns
   * never enter contact before the blades - a dragoon line arriving
   * ahead of its zealots meets the enemy alone, convex instead of
   * concave. Holds only the approach: own contact and a joined pack
   * stay free, and with no blades mustered there is nothing to screen
   * behind. Explicit orders keep theirs, flankers keep theirs.
   */
  def dragoonScreenHolds(unit: FriendlyUnitInfo): Boolean =
    // Committed duelists stay screened: on UMS every duelist commits,
    // so excluding commit would void the leash exactly where the line
    // forms. Explicit all-ins keep their orders through suicide and
    // yolo instead.
    Protoss.Dragoon(unit) && ! unit.agent.isScout && ! With.yolo.active &&
      ! SuicideMission.held(unit) && ! unit.formationEngage.exists(_.flanking) &&
      unit.squad.exists(squad => {
        val blades = squad.units.view.filter(o =>
          o.alive && o.unitClass.isWarrior && o.unitClass.melee && ! o.flying && ! Protoss.DarkTemplar(o))
        SquadState.screenHolds(
          blades.nonEmpty,
          unit.matchups.targetsInRange.nonEmpty || unit.matchups.threatsInRange.nonEmpty,
          blades.exists(o =>
            o.matchups.targetsInRange.nonEmpty || o.matchups.threatsInRange.nonEmpty))
      })




}