package Tactic.Squads

import Information.Geography.Chokes
import Lifecycle.With
import Macro.Facts.MacroFacts
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Combat.Decisioning.Combat.EngageAdvance
import Micro.Actions.Combat.Decisioning.Kiting.{KiteProfile, KiteProfiles}
import Micro.Actions.Combat.Spells.Protoss.PsionicStorm
import Micro.Agency.Commander
import Micro.Formation.{FormationStyleDisengage, FormationStyleGuard}
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.{AttackModes, CatchUpMarch, ClusterPosture, SquadState, MarchDress, MarchFacts, MarchGates, MarchLabel, MarchUnit, MotionVerdict, RetreatExtraPenalties, RetreatVerdict, SlotDiscipline, SquadRally, SuicideMission, ToothlessMarch, UmsHold, WithdrawAnchor}
import Utilities.?
import Micro.Actions.BehaviorContract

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

    val finalReturn = getReturn(unit, squad, defaultReturn)
    val assault = SuicideMission.held(unit)
    // A toothless Terran fields nothing worth dressing against: the
    // posture vote below attacks instead of posing, and the legs walk
    // the line out instead of trickling it.
    val toothless = ToothlessMarch.shouldForceAttack(
      unit.unitClass.isWarrior,
      facts.enemyIsTerran,
      facts.enemyHasTanks,
      facts.enemyHasVultures)
    val (terminus, marchLabel) = marchTerminus(squad, unit, meanDistToGoalTiles, defaultReturn, facts)
    // Posture marches: an attacking or regrouping cluster walks out
    // dressed instead of sitting on its return slots - the Roam vote
    // below is posture now, and the legs stay inert without consensus,
    // so the column moves without dancing.
    val marching = squad.fightConsensus || postureMarches(squad) || assault || toothless
    // Pair shuttles never march home: an empty ride that awaits, escorts
    // or rejoins belongs with the army, and marching it to a slot strands
    // the next Reaver exactly like the old fetch bug did. Loaded hulls
    // already march at the goal via PairRide; the legs dress the rest
    // near the pack instead. (Bait rides still bait: the brain's forceTo
    // outranks the march terminus either way.)
    val holdShuttle = Protoss.Shuttle(unit) && unit.loadedUnitCount == 0
    // Honest labels: marching home with no fight is not returning to a
    // slot. The slot return only names the trip home under contact.
    // Fresh eyes only (owner order, UMS 0-0 standoffs): a stale ghost
    // never recalled anyone home - likelyStillThere tracks the Imagination
    // trail (at-home packs never go Missing), but nobody marches home
    // for a blip unseen for 72f. Buildings are always fresh (they do
    // not move), so static lines dress exactly as before.
    val returning = ! marching && ! holdShuttle && unit.matchups.enemies.exists(e =>
      e.alive && e.likelyStillThere && Micro.Actions.Combat.Decisioning.Combat.Search.HuntBehavior.isFresh(With.framesSince(e.lastSeen), e.unitClass.isBuilding) &&
      MarchDress.enemyNear(unit.pixelDistanceEdge(e) * Maff.inv32))
    val marchHome = ?(marching || holdShuttle, marchLabel, ?(returning, MarchLabel.ReturningToSlot, MarchLabel.MarchingHome))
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
      .setTerminus(?(marching || holdShuttle, terminus, finalReturn))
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
   * Far dress-and-wait probe (UMS mirrors, no reavers): arriving at five
   * tiles outside gun reach the line dresses and waits for the enemy
   * ball instead of trickling into it. Cheap gates first so ladder
   * games pay nothing: the scans run only while UMS Protoss stands.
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
    if ( ! With.umsMode) return false
    if ( ! With.units.enemy.exists(_.unitClass.isProtoss)) return false
    if (With.units.enemy.exists(e => e.alive && Protoss.Reaver(e))) return false

    val gapTiles = Maff.minBy(With.units.enemy.view.filter(e => e.alive && e.unitClass.isWarrior))(_.pixelDistanceEdge(unit))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)

    MarchDress.holdFarWait(
      unit.id,
      unit.unitClass.isWarrior,
      umsMode = true,
      enemyProtoss = true,
      enemyReaverKnown = false,
      gapTiles,
      unit.pixelRangeMax * Maff.inv32)
  }

  /** Creep step toward the nearest enemy, every couple dozen frames. */
  private def farCreepPixel(unit: FriendlyUnitInfo): Pixel =
    if (MarchDress.creepNow(With.frame))
      Maff.minBy(With.units.enemy.view.filter(_.alive))(_.pixelDistanceEdge(unit))
        .map(foe => unit.pixel.project(foe.pixel, MarchDress.creepTiles * 32.0).walkablePixel)
        .getOrElse(unit.pixel)
    else unit.pixel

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
    unit.squad.exists(squad => assembleFor(squad, unit)._1)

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
            unit.matchups.threatsInRange.exists(t => ! t.unitClass.isStaticDefense) ||
            (chaseContact(unit, KiteProfiles.forUnit(unit)) &&
              ! unit.agent.toAttack.exists(_.unitClass.isStaticDefense)),
          SquadState.medianContact(squad, With.frame)))

  /** Arrival band, in tiles: inside this of the pack centroid the hull
   * counts as home - the rally walks only the genuinely displaced,
   * arrived hulls fight with the pack instead of posing. */
  val outlierArrivalTiles: Double = 3.0

  /**
   * Outlier rally need (one predicate for the brawl, the outer gate,
   * the safety and the terminal): the shared stand-down vote plus the
   * arrival band - an arrived hull brawls with its pack instead of
   * standing down. Fliers never stand down above, so the ground
   * centroid is the only home this reads. The march rally leg keeps
   * its own raw vote (it walks arrived hulls through home instead of
   * holding them), like the outlier leg below.
   */
  def outlierNeedsRally(unit: FriendlyUnitInfo): Boolean =
    outlierStandsDown(unit) &&
      unit.pixelDistanceCenter(unit.squad.map(_.centroidGround).getOrElse(unit.pixel)) > outlierArrivalTiles * 32.0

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

  private def assembleFor(squad: Squad, unit: FriendlyUnitInfo): (Boolean, Pixel, Boolean) = {
    if ( ! unit.unitClass.isWarrior || ! unit.canMove || unit.agent.isScout || unit.flying) return (false, unit.pixel, false)

    if (Protoss.DarkTemplar(unit)) return (false, unit.pixel, false)

    if (Micro.Actions.Combat.Decisioning.Skirmish.NoRetreat.holdsAny(unit)) return (false, unit.pixel, false)

    if (SuicideMission.assign(unit)) return (false, unit.pixel, false)

    if (unit.formationEngage.exists(_.flanking)) return (false, unit.pixel, false)

    if (SquadState.update(squad, With.frame) != SquadState.FormationPending) return (false, unit.pixel, false)

    if (unit.matchups.targetsInRange.nonEmpty || unit.matchups.threatsInRange.nonEmpty) return (false, unit.pixel, false)

    val mates = squad.units.filter(o => o.alive && o.unitClass.isWarrior && ! o.flying)
    if (mates.size < 2) return (false, unit.pixel, false)

    // Foe-axis anchor (owner order): form at the rearmost hull measured
    // in tiles to the seen enemy, never in ground pixels to a guessed
    // map goal - the goal estimate explodes on baseless maps while the
    // pack still dresses.
    val (ahead, myGap, rearGap) = SquadState.foeGeometry(squad, With.frame, unit)
    if (ahead < -SquadState.rearBandTiles) return (false, unit.pixel, false)

    val step = SquadState.backStepTiles(myGap, rearGap)
    if (step <= 0) {
      unit.agent.act("FormationPending")

      return (true, unit.pixel, false)
    }

    Maff.minBy(unit.matchups.threats.view.filter(t =>
      t.likelyStillThere && t.visible && t.unitClass.isWarrior))(
      unit.pixelDistanceEdge(_)) match {
      case None      => (true, unit.pixel, false)
      case Some(foe) =>
        unit.agent.act("FormationPending")
        val away = foe.pixel.radiansTo(unit.pixel)
        (true, unit.pixel.radiateRadians(away, step * 32.0).walkablePixel, true)
    }
  }
  private def marchTerminus(squad: Squad, unit: FriendlyUnitInfo, meanDistToGoalTiles: Double, defaultReturn: Option[Pixel], facts: MarchFacts): (Pixel, MarchLabel) = {
    val suicide = SuicideMission.assign(unit)
    // The verdict postdates the read (it needs the armed scan below),
    // so the gate reads it through a copy: the duel and retreat facts
    // ride the same unit, never two vintages.
    val marchUnit = MarchUnit.read(squad, unit, facts, verdictRetreat = false)
    // First verdict reader (step 2): the march ticks the shared bus with
    // the unified raw inputs and obeys the held verdict instead of
    // re-deriving retreat. Same vintage as before (shouldFight arrives
    // from the unit phase); only the inputs unify - a committed hull or
    // a storm-holding Templar no longer marches home under a technique
    // that walks or duels beside it.
    // Weak far expedition (owner order): a thin force deep out counts
    // three quarters of its skim, so it walks home instead of trading.
    // Same penalized score on all three arms, or the trio drifts apart.
    val expeditionScore = RetreatExtraPenalties.expeditionScore(facts.armyUnitsScore)
    // Slowlot press (owner order, DragZeal): dragoons never hold a
    // retreat against slowlots alone - same kernel the sim vote reads,
    // so the bus never opens what the duel already owns.
    val pressSlowlot = Micro.Actions.Combat.Decisioning.Skirmish.NoRetreat.dragoonPressesSlowlot(unit)
    RetreatVerdict.update(
      unit.id,
      (RetreatVerdict.shouldHold(
        unit.unitClass.isWarrior,
        Protoss.Reaver(unit),
        unit.squadIntent.canFlee,
        Protoss.HighTemplar(unit) && PsionicStorm.canCast(unit),
        unit.agent.shouldFight,
        unit.totalHealth,
        expeditionScore,
        marchUnit.nearestArmedTiles,
        facts.proxyRush,
        MacroFacts.enemyHardCounterKnown,
        Maff.minBy(With.units.enemy.view.filter(e => e.alive && e.unitClass.isWarrior))(_.pixelDistanceCenter(unit.pixel))
          .map(e => unit.pixelDistanceCenter(e.pixel) * Maff.inv32).getOrElse(Double.PositiveInfinity),
        pressSlowlot) ||
        // PvZ handful retreats to the natural choke: below ten hulls and
        // two hundred skim the line falls back and receives the wave
        // there instead of trading in the open. Same gate on both arms.
        // A weak handful holds home outright, enemy sighted or not:
        // marching blind out of the base donates the wave before it
        // arrives, and no consensus outranks the empty roster - only
        // recovery releases it. Ladder homes only: UMS duels are always
        // joined, never judged.
        ! With.umsMode && (Tactic.Squads.Decisions.NaturalChokeRetreat.shouldRetreat(
          With.enemies.exists(_.isZerg),
          With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
          facts.armyUnitsScore,
          marchUnit.nearestArmedTiles) ||
          Tactic.Squads.Decisions.NaturalChokeRetreat.shouldHoldHome(
            With.enemies.exists(_.isZerg),
            With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
            facts.armyUnitsScore))) &&
        // PvP proxy defense owns both verdict arms: with few hulls home
        // and an enemy ground army already inside, neither phase walks
        // the line home - the march and the technique read the same gate.
        ! Micro.Actions.Combat.Decisioning.Skirmish.NoRetreat.proxyDefense() &&
        // Forbidden retreat owns them too: an enemy on or past our
        // natural choke with our hull inside dueling range fights where
        // it stands instead of walking home through the enemy.
        ! Micro.Actions.Combat.Decisioning.Skirmish.NoRetreat.retreatForbidden(unit) &&
        ! RetreatVerdict.suppressUmsOpening(With.umsMode, With.frame),
      With.frame)
    // An overwhelming line marches instead of going home: the same
    // release that frees the technique owns the march, or the two
    // phases split the frame between home and the duel.
    val verdictRetreat = RetreatVerdict.heldArmy(With.frame) &&
      ! ClusterPosture.overrulesRetreat(squad.battlePosture, facts.armyUnitsScore) &&
      // Slowlot press (owner order, DragZeal): a pressing dragoon never
      // sees the army retreat - the squad may walk home without it.
      ! pressSlowlot
    // Stage 2 motion verdict: tick the desired owner from the fresh duel
    // and dressing scans. The gates read the latched side instead of
    // re-deriving their own; the legs always march, the technique duels
    // through its own orders. Upgrades preempt sharp (contact answers
    // the same frame the march sees it), downgrades wait out the
    // release, so a one-frame target flicker never marches the duel
    // out of the map.
    // Catch-up (nadrzędna): a reinforcement trailing the alpha joins at
    // full speed - a far assigned target is a march, not a duel, so the
    // verdict reads Advance and both phases march instead of dancing.
    // Nearby teeth still own the frame (hittable in reach, fire incoming,
    // statics owning their reach); retreat outranks everything. Same
    // predicate the gate reads, ticked once here: the latches are
    // idempotent within the frame, so gate and verdict agree.
    val catchUpFullSpeed = marchUnit.shouldFight && ! marchUnit.isHighTemplar && ! verdictRetreat && ! marchUnit.hasContact &&
      marchUnit.nearestStaticTiles.forall(_ > MarchDress.staticDressTiles) &&
      CatchUpMarch.catchUp(marchUnit.unitId, marchUnit.behindAlphaTiles)
    // Drill pins the verdict (owner order, extraordinary formation):
    // while the squad drills every warrior dresses - even sight-only or
    // momentarily blind. Per-unit visibility flickers at sight range and
    // would otherwise flap Dress/Duel every few frames, wedging the
    // latch on Duel and marching the duel out of the map. Contact hulls
    // rally home through the outlier leg below; the verdict still holds
    // the line. Eyes keep their jobs.
    val drilling = unit.unitClass.isWarrior && ! unit.flying && ! Protoss.DarkTemplar(unit) &&
      unit.squad.exists(s => SquadState.update(s, With.frame) == SquadState.FormationPending)
    // Contact release (owner order, 4+3Zeal): a dressed line that meets
    // the enemy stops dressing - the duel owns contact frames (its own
    // reach plus the contact band, same vintage the technique reads)
    // instead of posing through them while the march walks the line
    // home and back.
    val foeNearContact = unit.matchups.enemies.exists(e =>
      e.alive && e.visible && e.unitClass.isWarrior && unit.canAttack(e, EngageAdvance.contactDuelTiles))
    val wanted = MotionVerdict.desired(verdictRetreat, marchUnit.hasDuel && ! catchUpFullSpeed, farWaitHolding(unit) || assemblyHolding(unit) || drilling, foeNearContact)
    MotionVerdict.update(unit.id, wanted, With.frame)
    val verdictDuel = MotionVerdict.held(unit.id, With.frame) == MotionVerdict.Duel
    val latched = marchUnit.copy(verdictRetreat = verdictRetreat, verdictDuel = verdictDuel)
    val (terminus, marchLabel) = MarchGates.select(facts, latched) match {
      // A lone hull kites better from a set line than from a march: at
      // five tiles outside gun reach it dresses and waits instead of
      // walking into the enemy corner, where there is nowhere left to
      // kite to. Same gate as the dressed far-wait, same creep.
      case Some(MarchLabel.LoneMarch) if farWaitHolding(unit) => (farCreepPixel(unit), MarchLabel.WaitingForPack)
      case Some(label) => (squad.vicinity, label)
      case None if verdictRetreat =>
        // Retreat outranks every formation rule below: the verdict already
        // sent this hull home, so no gate and no leg gets asked - the line
        // to the Guard slot is the whole order for this frame. A forbidden
        // retreat (strong and clear, or proxy answered, unless dying)
        // falls through to the legs instead, so the line marches instead
        // of milling home.
        (getReturn(unit, squad, defaultReturn), MarchLabel.Retreating(RetreatVerdict.tokenOrThrow(With.frame)))
      case None =>
        val finalTravel = getTravel(unit, squad, defaultReturn)
        marchLegs(squad, unit, facts, meanDistToGoalTiles, finalTravel, suicide, verdictRetreat)
    }
    // Stage 2 motion audit: the desired owner, the latched verdict the
    // technique obeys, and what the march actually ordered. The change-only
    // probe keeps quiet maps quiet; want-vs-held disagreements inside the
    // release are the flicker the bus absorbs. Duels own no march label:
    // the legs always march, the technique duels through its own orders -
    // so have=Duel never appears and want=Duel against have=Advance is
    // the healthy split, not a flap.
    val actual = marchLabel match {
      case _: MarchLabel.Retreating => MotionVerdict.Withdraw
      case MarchLabel.WaitingForPack => MotionVerdict.Dress
      case _                        => MotionVerdict.Advance
    }
    // L1 rivalry tripwire: the march retreats a held duel - the line walks
    // the fight out of the map. (Was compared against the mapped motion
    // verdict, which can never equal a march label - the tripwire never
    // fired. It reads the march label now, as intended.)
    if (MarchLabel.isRetreating(marchLabel) && MotionVerdict.held(unit.id, With.frame) == MotionVerdict.Duel) {
      Debugging.MotionMismatch.bumpMarch(unit.id, unit.unitClass.toString, With.frame)
    }

    Debugging.Probe.note("Motion", unit.id, s"want=${wanted.label} have=${actual.label} held=${MotionVerdict.held(unit.id, With.frame).label}")
    (terminus, marchLabel)
  }

  // Wave 4 — march legs (no parent; table only, per .ai/behavior-contract.md):
  // entry = gate that claims the frame, exit = release band (all exits
  // start as !entry; widen per leg only with a game showing the flap).
  // | leg          | entry (claims)                                              | exit (releases)                        |
  // |--------------|-------------------------------------------------------------|----------------------------------------|
  // | rallyLeg     | !suicide && slotOpen && fightConsensus && mayRally &&      | !entry (rally latch releases inside    |
  // |              | isRallyingLatched(dist > rallyRadius, Reaver-long leash) | the leash)                             |
  // | templarLeg   | ladder only && HighTemplar && canMove && !suicide &&      | !entry (UMS / non-templar / suicide /  |
  // |              | (spellIntent spot || shouldPush spearhead || centroid    | immobile; cast keeps its pixel)        |
  // |              | standoff anchor)                                          |                                        |
  // | outlierLeg   | !flying && !DarkTemplar && !suicide && slotOpen &&        | !entry (pack rejoined / mobile        |
  // |              | fightConsensus && mayRally && outlierYields(outlierHold  | contact cleared / median contact)     |
  // |              | (outlierAhead), mobile ownContact, medianContact)        |                                        |
  // | joinLeg      | !suicide && slotOpen && fightConsensus && mayRally &&   | !entry (nearest ally inside the join  |
  // |              | shouldJoinAlly(nearest ally past the join band)          | band)                                  |
  // | dressLeg     | !suicide && slotOpen && shouldHoldForPack(consensus,    | !entry (pack formed / enemy in reach /|
  // |              | enemyNear, !skipCompactStrong, staticNear/massed,       | firing; Reaver branch walks home)      |
  // |              | holdDress leash, !targetsInRange, !threatInReach);       |                                        |
  // |              | Reaver branch: Reaver && holdDress leash walks home      |                                        |
  // | umsHoldLeg   | umsMode && warrior && (no known warriors -> hold; else  | !entry (non-UMS / non-warrior)         |
  // |              | settled 4/5 still && strideNow throttles the stride)    |                                        |
  // | assembleFor  | warrior && canMove && !scout && !flying && !DT &&        | !entry (drill stood / contact arrived /|
  // |              | !holdsAny-retreat && !suicide && !flanking &&            | foe axis inside the rear band)         |
  // |              | FormationPending && !targetsInRange && !threatsInRange  |                                        |
  // |              | && mates >= 2 && ahead >= -rearBand; step>0 strides      |                                        |
  // |              | away, step<=0 holds                                      |                                        |
  // The march legs: rallying stragglers beat slots, closing ranks beats
  // marching alone, dressing beats everything but a gated march above.
  // Every leg answers to the slot discipline: a firing gun, fresh wounds
  // or a held retreat vetoes the pose that frame, but contact alone never
  // does - the line only exists if it forms while the enemy is out there.
  private def marchLegs(squad: Squad, unit: FriendlyUnitInfo, facts: MarchFacts, meanDistToGoalTiles: Double, finalTravel: Pixel, suicide: Boolean, verdictRetreat: Boolean): (Pixel, MarchLabel) = {
    val slotOpen             = SlotDiscipline.maySlot(
      firingNow         = unit.matchups.targetsInRange.nonEmpty && unit.cooldownLeft <= 0,
      framesSinceDamage = With.framesSince(unit.lastFrameTakingDamage),
      verdictHeld       = verdictRetreat)
    // Dressing veto scans (same vintage as the legs): buildings veto by
    // plausibility (a wall depot still counts, a confirmed-rubble hall
    // does not), melee vetoes only by warriors that could still be
    // there - workers and Overlords never stopped a blade from dressing,
    // and a remembered ghost must not pin the line. Building scan is the
    // shared wallScan (same filters the march ran inline).
    val nearEnemyBuildingTiles = Tactic.Squads.Decisions.MarchDress.nearestEnemyBuildingTiles(unit)
    val nearEnemyTiles       = Maff.minBy(unit.matchups.threats.view.filter(t =>
      t.likelyStillThere && t.unitClass.isWarrior))(
      unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32)
      .getOrElse(Double.PositiveInfinity)
    val dressOpen            = SlotDiscipline.mayDress(
      firingNow         = unit.matchups.targetsInRange.nonEmpty && unit.cooldownLeft <= 0,
      framesSinceDamage = With.framesSince(unit.lastFrameTakingDamage),
      verdictHeld       = verdictRetreat,
      nearEnemyBuildingTiles = nearEnemyBuildingTiles,
      isMelee           = unit.unitClass.melee,
      nearEnemyTiles    = nearEnemyTiles)
    val (finalMarch, rallying) = rallyLeg(squad, unit, finalTravel, suicide, slotOpen)
    val templarPixel           = templarLeg(squad, unit, suicide)
    val (outliering, outlierPixel) = outlierLeg(squad, unit, suicide, slotOpen)
    val joinPixel              = joinLeg(squad, unit, suicide, slotOpen)
    val (holding, homing)      = dressLeg(squad, unit, meanDistToGoalTiles, suicide, dressOpen)
    val (umsHolding, umsPixel) = umsHoldLeg(squad, unit, facts)
    val (assembling, assemblePixel, assembleStepped) = assembleFor(squad, unit)
    // One definition of drilling for march and technique alike (see
    // isDrilling): eyes and lone templars never drill.
    val drilling = isDrilling(unit)
    val drillHold = drilling && ! assembling && ! outliering && ! rallying && ! homing
    // Drill intent (owner order): while the squad drills, the march votes
    // formation positions (fallback, rally home, in-place hold) and the
    // unit-phase gait below executes them - march-set pixels die in the
    // per-frame destination reset, so only the gait's own forceTo moves
    // a drilling hull. Nothing walks at the enemy.
    // Far dress-and-wait (UMS mirrors, no reavers): arriving at five
    // tiles outside gun reach the line dresses and waits for the enemy
    // ball instead of trickling into it, creeping a step every couple
    // dozen frames so a waiting enemy still gets met. Warriors only -
    // eyes keep their own march. Contact still duels first (above), and
    // a retreating hull never waits - it walks its way out.
    val farWait = ! verdictRetreat && farWaitHolding(unit)
    val farCreep = farCreepPixel(unit)
    val pack                   = ?(unit.flying, squad.centroidAir, squad.centroidGround)
    // Drill freeze (owner order, extraordinary formation): while the
    // squad drills, nobody walks at the enemy - the line forms in place
    // and the enemy closes the distance. Fallbacks step back, stragglers
    // rally home, everyone else holds. Strides, creeps and marches wait
    // for a formed line. Warriors only: eyes keep their jobs.
    val terminus = templarPixel.getOrElse(?(assembling, assemblePixel, ?(outliering, outlierPixel, ?(drillHold, unit.pixel, ?(umsHolding, umsPixel, ?(farWait, farCreep, ?(holding, unit.pixel, joinPixel.getOrElse(?(homing, pack, finalMarch)))))))))
    val label    = if (templarPixel.isDefined) MarchLabel.TemplarEscort else ?(assembling || drillHold, MarchLabel.WaitingForPack, ?(outliering, MarchLabel.RallyingToPack, ?(umsHolding, MarchLabel.UmsHold, ?(farWait || holding, MarchLabel.WaitingForPack, ?(rallying || homing, MarchLabel.RallyingToPack, MarchLabel.MarchingToSlot)))))
    (terminus, label)
  }

  /**
   * UmsHold (thin game seam over the pure pace): on UMS the line stands
   * in formation and shrinks the range instead of freezing or
   * trickling. The stride scales with the strength score and issues at
   * most every third frame, and only while four in five hulls stand
   * still - between strides the formation stands motionless. Warriors
   * only, and only toward known warriors: eyes and guns never set the
   * pace. No known warriors, no stride - the line stands.
   */
  private def umsHoldLeg(squad: Squad, unit: FriendlyUnitInfo, facts: MarchFacts): (Boolean, Pixel) = {
    if ( ! With.umsMode || ! unit.unitClass.isWarrior) return (false, unit.pixel)

    val foe = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.isWarrior))(_.pixelDistanceEdge(unit.pixel))
    if (foe.isEmpty) return (true, unit.pixel)

    val settled = UmsHold.settled(
      squad.units.count(u => u.alive && ! u.moving),
      squad.units.count(_.alive))
    if (settled && UmsHold.strideNow(unit.id, With.frame)) {
      val step = foe.get.pixel
      (true, unit.pixel.project(step, UmsHold.strideTiles(facts.armyUnitsScore) * 32.0).walkablePixel)
    } else (true, unit.pixel)
  }

  // Straggler rally (Stardust): a unit lagging behind the marching pack
  // rejoins the pack centroid first instead of walking alone to its slot.
  // Returning units keep their own slots - they are meant to disperse.
    // Slow hulls (Reavers) rally on a longer leash so they keep their slot
  // and their shot instead of chasing the pack all march.
  // A retreating warrior never rallies: it walks its own way out instead
  // of rejoining the pack centroid it just fled - the line it left is
  // where the guns are. Non-warriors keep their legs (no verdict gates
  // what never fights).
  private def rallyLeg(squad: Squad, unit: FriendlyUnitInfo, finalTravel: Pixel, suicide: Boolean, slotOpen: Boolean): (Pixel, Boolean) = {
    val pack     = ?(unit.flying, squad.centroidAir, squad.centroidGround)
    val leash    = SquadRally.rallyRadiusFor(Protoss.Reaver(unit))
    val rallying = ! suicide && slotOpen && squad.fightConsensus && SquadRally.mayRally(unit.unitClass.isWarrior, unit.agent.shouldFight) && SquadRally.isRallyingLatched(
      unit.id,
      unit.pixelDistanceCenter(pack) * Maff.inv32,
      leash * Maff.inv32)
    (?(rallying, pack, finalTravel), rallying)
  }

  /**
   * Templar escort (owner order): a High Templar walks with the pack
   * instead of milling through the march legs - catch-up sprints, dress
   * slots, far waits and outlier rallies all assume guns the caster does
   * not have, so they strand it alone ahead or park it under fire. The
   * escort owns every non-retreating ladder frame: hold the standoff
   * behind the centroid away from the nearest threat (a spot the
   * friendly-fire veto never mutes), walk there otherwise - and a
   * committed cast keeps its own pixel, so the escort marches the
   * walk instead of dragging the hull home mid-cast. Casters never
   * drill, never dress, never rally home.
   */
  private def templarLeg(squad: Squad, unit: FriendlyUnitInfo, suicide: Boolean): Option[Pixel] = {
    // Ladder only: UMS Templar play keeps today's legs.
    if (With.umsMode || ! Protoss.HighTemplar(unit)) return None

    if (suicide || ! unit.canMove) return None

    val centroid = squad.centroidGround
    // A committed cast walks its own pixel: the escort holds the frame
    // around it instead of dragging the hull home mid-cast.
    unit.agent.spellIntent match {
      case Some((_, spot, _)) => Some(spot.walkablePixel)
      case None =>
        if (SquadRally.shouldPush(unit.energy)) {
          // Loaded casters walk with the spearhead (owner order): a
          // Templar that can nearly double-cast glues to the foremost
          // fighter instead of dressing three tiles behind the pack -
          // the escort owns empty batteries; loaded ones hunt storms at
          // the front. Ladder only, like the escort itself. Nobody to
          // follow reads as nobody to dress away from: keep the old anchor.
          val fighters = squad.units.view.filter(u => u.alive && u.unitClass.isWarrior && u != unit)
          val front = Maff.minBy(fighters)(u =>
            Maff.minBy(u.matchups.threats.view.filter(t => t.likelyStillThere && t.unitClass.isWarrior))(
              _.pixelDistanceEdge(u)).map(u.pixelDistanceEdge(_)).getOrElse(Double.PositiveInfinity))
          Some(front.map(_.pixel).getOrElse(SquadRally.templarAnchor(centroid, None)).walkablePixel)
        } else {
          val foe = Maff.minBy(unit.matchups.threats.view.filter(_.likelyStillThere))(_.pixelDistanceEdge(unit))
          Some(SquadRally.templarAnchor(centroid, foe.map(_.pixel)).walkablePixel)
        }
    }
  }

  /**
   * Outlier rally (owner order): a hull far ahead of the pack and
   * locally outnumbered rejoins the centroid instead of dueling alone.
   * Ground blades and guns only: fliers dance their own dance, Dark
   * Templar duel alone by doctrine. Rally, never retreat.
   */
  private def outlierLeg(squad: Squad, unit: FriendlyUnitInfo, suicide: Boolean, slotOpen: Boolean): (Boolean, Pixel) = {
    if (unit.flying || Protoss.DarkTemplar(unit)) return (false, unit.pixel)

    val pack = squad.centroidGround
    // Mobile contact only: a hull dueling a lone static rejoins nothing -
    // the verdict owns lone masonry (walk home under cover, chew it when
    // abandoned), so the outlier leg stands down instead of rallying the
    // chew home every other frame against the brain that owns it.
    val ownContact = unit.matchups.targetsInRange.exists(t => ! t.unitClass.isStaticDefense) ||
      unit.matchups.threatsInRange.exists(t => ! t.unitClass.isStaticDefense)
    val outlier = ! suicide && slotOpen && squad.fightConsensus && SquadRally.mayRally(unit.unitClass.isWarrior, unit.agent.shouldFight) &&
      SquadState.outlierYields(
        MarchDress.outlierHold(unit.id, outlierAhead(squad, unit)),
        ownContact,
        SquadState.medianContact(squad, With.frame))
    (outlier, ?(outlier, pack, unit.pixel))
  }

  // Close ranks on the march: a unit adrift from its nearest ally
  // rejoins instead of milling alone. Consensus-only, so guards and
  // defenders keep their posts instead of bunching up.
  private def joinLeg(squad: Squad, unit: FriendlyUnitInfo, suicide: Boolean, slotOpen: Boolean): Option[Pixel] = {
    val nearestAlly  = Maff.minBy(squad.units.view.filter(_ != unit))(_.pixelDistanceCenter(unit.pixel))
    val joiningAlly  = ! suicide && slotOpen && squad.fightConsensus && SquadRally.mayRally(unit.unitClass.isWarrior, unit.agent.shouldFight) && nearestAlly.exists(a => SquadRally.shouldJoinAlly(unit.tileDistanceCenter(a.pixel)))
    if (joiningAlly) nearestAlly.map(_.pixel) else None
  }

  // March dressing: a leader running ahead of the pack holds position so
  // the line arrives together instead of trickling in. Waiting zeroes the
  // stuck counter (tryingToMove is false), so Unstick stays out of it.
  // Reavers never hold: a slow hull waiting ahead of a stalled pack
  // freezes next to the enemy, so it walks back to the pack instead.
  // Fresh eyes only (owner order, UMS 0-0 standoffs): the line dresses
  // for live pressers and fresh blips, never for a 72f-stale ghost -
  // a pack that never revalidates its intel marches instead of posing
  // at home until the timeout. Same isFresh the hunt reads, so the
  // march and the mop-up never disagree about what counts as seen.
  private def dressLeg(squad: Squad, unit: FriendlyUnitInfo, meanDistToGoalTiles: Double, suicide: Boolean, slotOpen: Boolean): (Boolean, Boolean) = {
    // Fresh reinforcements never dress on an empty battlefield: with no
    // enemy inside twenty tiles there is nothing to dress for, so the
    // line marches instead of posing at the spawn. A strong compact pack
    // with no armed enemy in sight marches through for the same reason.
    val enemyNear = unit.matchups.enemies.exists(e =>
      e.alive && e.likelyStillThere && Micro.Actions.Combat.Decisioning.Combat.Search.HuntBehavior.isFresh(With.framesSince(e.lastSeen), e.unitClass.isBuilding) &&
      MarchDress.enemyNear(unit.pixelDistanceEdge(e) * Maff.inv32))
    val skipCompactStrong = MarchDress.shouldSkipWait(
      squad.warriorsCasters.map(_.subjectiveValue).sum,
      Maff.minBy(squad.units.view.filter(_ != unit))(_.pixelDistanceCenter(unit.pixel)).map(_.pixelDistanceCenter(unit.pixel) * Maff.inv32).getOrElse(Double.PositiveInfinity),
      With.units.enemy.exists(e => e.visible && e.unitClass.canAttack))
    val staticNear = unit.matchups.enemies.exists(e =>
      e.likelyStillThere && e.unitClass.isBuilding && MarchDress.staticNear(unit.tileDistanceEdge(e)))
    // A crowd needs no line: with six friendlies inside four tiles the
    // formation already stands, so the leader marches instead of posing
    // for stragglers that are not straggling.
    val massed = MarchDress.isMassed(squad.units.count(u =>
      u != unit && unit.pixelDistanceCenter(u.pixel) <= MarchDress.massedTiles * 32.0))
    // No posing under guns: a threat that can walk the leader down
    // within two tiles past its reach owns the frame - the line walks
    // instead of donating a standing hull.
    val threatInReach = unit.matchups.threatsInPixels(MarchDress.threatReachTiles * 32.0).nonEmpty
    val waiting      = ! suicide && slotOpen && MarchDress.shouldHoldForPack(
      squad.fightConsensus,
      enemyNear,
      skipCompactStrong,
      staticNear,
      massed,
      MarchDress.holdDress(unit.id, meanDistToGoalTiles - unit.tileDistanceCenter(squad.vicinity)),
      unit.matchups.targetsInRange.nonEmpty,
      threatInReach)
    val reaverToArmy = Protoss.Reaver(unit) && MarchDress.holdDress(unit.id, meanDistToGoalTiles - unit.tileDistanceCenter(squad.vicinity))
    (waiting && ! reaverToArmy, reaverToArmy)
  }

  def getReturn(unit: FriendlyUnitInfo, squad: Squad, defaultReturn: Option[Pixel] = None): Pixel = squad
    .formations
    .find(f => f.style == FormationStyleGuard || f.style == FormationStyleDisengage)
    .filter(_.placements.contains(unit))
    .map(_.placements(unit))
    .orElse(defaultReturn)
    // No slot and no override: the middle choke anchors the withdrawal
    // instead of bleeding home through the open map - the choke narrows
    // what can chase, and the march back out is short. Home when the
    // choke is unknown or the ground path there does not exist.
    .getOrElse(withdrawAnchor(unit, squad))

  private def withdrawAnchor(unit: FriendlyUnitInfo, squad: Squad): Pixel = {
    val home = squad.homeConsensus
    // PvZ handful retreats to the natural choke, not the middle: below
    // ten hulls and two hundred skim the line receives the wave at the
    // wall instead of bleeding home through the open map - or worse,
    // trickling out to meet it past the middle. Same gate the verdict
    // arms read, so the vote and the feet never disagree.
    // Ladder homes only (see the verdict gates above).
    val weakPvZ = ! With.umsMode && Tactic.Squads.Decisions.NaturalChokeRetreat.shouldRetreat(
      With.enemies.exists(_.isZerg),
      With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
      Information.Battles.ArmyStrength.score(
        With.battles.globalAttack.us.skimStrengthUnits,
        With.battles.globalAttack.enemy.skimStrengthUnits),
      Maff.minBy(With.units.enemy.view.filter(e =>
        e.alive && e.likelyStillThere && e.unitClass.canAttack(unit)))(_.pixelDistanceCenter(unit.pixel))
        .map(e => unit.pixelDistanceCenter(e.pixel) * Maff.inv32).getOrElse(Double.PositiveInfinity))
    val choke = Chokes.middleChoke.map(_.pixelCenter)
    val natural = Chokes.naturalChoke.map(_.pixelCenter)
    if (weakPvZ && natural.exists(n => With.paths.groundPathExists(unit.tile, n.tile)))
      return natural.get.walkablePixel

    val (ax, ay) = WithdrawAnchor.anchor(
      home.x.toDouble, home.y.toDouble,
      choke.map(c => (c.x.toDouble, c.y.toDouble)),
      choke.exists(c => With.paths.groundPathExists(unit.tile, c.tile)))
    new Pixel(ax.toInt, ay.toInt).walkablePixel
  }

  /**
   * Posture marching (one predicate for the send and the travel legs):
   * an attacking cluster walks at the goal and a regrouping one dresses
   * out to it - both move without consensus, and the legs stay inert
   * without it, so the column walks instead of dancing. Squads without
   * a posture keep the consensus gate untouched.
   */
  private def postureMarches(squad: Squad): Boolean =
    squad.battlePosture.exists(p => ClusterPosture.advances(p) || p == ClusterPosture.Regroup)

  def getTravel(unit: FriendlyUnitInfo, squad: Squad, defaultReturn: Option[Pixel] = None): Pixel =
    ?(squad.hasGround, None, Some(squad.vicinity))
      .orElse(
        squad
          .formations
          .headOption
          .find(_.placements.contains(unit))
          .map(_.placements(unit)))
      .getOrElse(?(squad.fightConsensus || postureMarches(squad), squad.vicinity, getReturn(unit, squad, defaultReturn)))
}