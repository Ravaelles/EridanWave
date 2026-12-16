package Tactic.Squads

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.{MarchDress, SquadState, MarchFacts, MarchLabel, SlotDiscipline, SquadRally, PackCohesion, SuicideMission, TemplarStaticKeepOff, UmsHold}
import Utilities.?
import Micro.Actions.BehaviorContract
import Micro.Actions.Combat.Decisioning.Combat.Dress.ApproachEnemyFormation
import Micro.Actions.Combat.Decisioning.Combat.Search.HuntBehavior

/**
 * March legs (owner order): rally stragglers, escort casters,
 * rejoin outliers, close ranks, dress leaders, hold UMS ground.
 * Every leg answers to the slot discipline; the order table in
 * the header comment below is the contract. MarchOrders sequences
 * the frame and owns the gates; the legs own the feet (DIP).
 */
object MarchLegs extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  // Wave 4 — march legs (no parent; table only, per .ai/behavior-contract.md):
  // entry = gate that claims the frame, exit = release band (all exits
  // start as !entry; widen per leg only with a game showing the flap).
  // | leg          | entry (claims)                                              | exit (releases)                        |
  // |--------------|-------------------------------------------------------------|----------------------------------------|
  // | rallyLeg     | warriors only && !suicide && slotOpen (volley      | !entry (pack rejoined / mate nearby    |
  // |              | first) && no foe warrior inside 5 && (far past 6     | / foe closed in)                     |
  // |              | from centroid with <2 mates in 2 tiles, or past 8    |                                        |
  // |              | from centroid && past 4 from its station with        |                                        |
  // |              | nothing hittable): RallyToPack instead of milling    |                                        |
  // |              | or chasing                                           |                                        |
  // | templarLeg   | ladder only && HighTemplar && canMove && !suicide &&      | !entry (UMS / non-templar / suicide /  |
  // |              | (spellIntent spot || shouldPush spearhead || centroid    | immobile; cast keeps its pixel)        |
  // |              | standoff anchor)                                          |                                        |
  // | recallLeg    | warriors only && !suicide && !verdictRetreat &&        | !entry (pack rejoined / retreat /       |
  // |              | !overwhelm && !scout: PackCohesion table (small-army    | suicide)                       |
  // |              | blade past 2, small-army gun past 8, lonely past 8)     |                                        |
  // |              | walks the centroid instead of dueling alone - one      |                                        |
  // |              | verdict, one latch, march and duel obey (rule 11)       |                                        |
  // | outlierLeg   | !flying && !DarkTemplar && !suicide && slotOpen &&        | !entry (pack rejoined / mobile        |
  // |              | fightConsensus && mayRally && outlierYields(outlierHold  | contact cleared / median contact)     |
  // |              | (outlierAhead), mobile ownContact, medianContact)        |                                        |
  // | joinLeg      | !suicide && slotOpen && fightConsensus && mayJoin &&    | !entry (nearest ally inside the join  |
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
  private[Squads] def marchLegs(squad: Squad, unit: FriendlyUnitInfo, facts: MarchFacts, meanDistToGoalTiles: Double, finalTravel: Pixel, suicide: Boolean, verdictRetreat: Boolean): (Pixel, MarchLabel, Boolean) = {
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
    // Near-foe release (owner order): an armed enemy inside six tiles
    // is contact, never patience - first engager breaks every wait
    // below so the line joins instead of posing through its volleys.
    // Fresh like the dress vintage, so stale ghosts never charge us.
    val foeCloseTiles = Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.isWarrior &&
      HuntBehavior.isFresh(With.framesSince(e.lastSeen), e.unitClass.isBuilding)))(
      unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32)
      .getOrElse(Double.PositiveInfinity)
    // No forming at nothing (owner order, BetaStar march-out): without a
    // visible enemy warrior inside fifteen tiles the drill, the slots
    // and the rear-rank hold stand down - the march owns the walk out
    // instead of posing at nothing. Ladder only: UMS keeps today's legs.
    val foeVisibleTiles = Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.visible && e.unitClass.isWarrior))(
      unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32)
      .getOrElse(Double.PositiveInfinity)
    val skipFormation = ! With.umsMode && MarchDress.skipsFormation(foeVisibleTiles)
    val foeClose = MarchDress.yieldsNearFoe(foeCloseTiles)
    val dressOpen            = SlotDiscipline.mayDress(
      firingNow         = unit.matchups.targetsInRange.nonEmpty && unit.cooldownLeft <= 0,
      framesSinceDamage = With.framesSince(unit.lastFrameTakingDamage),
      verdictHeld       = verdictRetreat,
      nearEnemyBuildingTiles = nearEnemyBuildingTiles,
      isMelee           = unit.unitClass.melee,
      nearEnemyTiles    = nearEnemyTiles)
    val templarPixel           = templarLeg(squad, unit, suicide)
    // Overwhelming attack (owner order, Drag_v_LingsUpg): at crushing
    // global odds the pack walks straight at the enemy and attacks -
    // no rallying home, no advance-gate dance around a won fight.
    // Casters keep their escort, retreats and suicides keep theirs.
    val overwhelm = ! suicide && ! verdictRetreat && templarPixel.isEmpty && MarchOrders.overwhelmingAttack(unit)
    // Pack attack (owner order): consensus plus a live hittable duel in
    // the pack means the line joins the bite - rally-home and hot
    // posing stand down so half the pack never mills while the other
    // half duels. Without consensus the line forms; without contact
    // there is nothing to join.
    val attacking = SquadRally.packAttacking(
      squad.fightConsensus,
      squad.units.exists(u => u.alive && u.unitClass.isWarrior && u.matchups.targetsInRange.nonEmpty))
    val (finalMarch, rallying) = rallyLeg(squad, unit, finalTravel, suicide, slotOpen, overwhelm, attacking)
    // ForceRallyToPack (owner order, Crona scatter): past eight tiles
    // from the anchor with fewer than two warrior mates inside four
    // tiles the hull walks the fight - second only to survival and
    // retreat, ahead of every slot, dress and attack. No contact
    // exemption: a lone blade trading alone donates the ball. Solo
    // doctrines keep today's feet, scouts keep their mission.
    // Pack cohesion (owner order, Crona scatter): the one hard-recall
    // verdict - a scattered blade or gun walks the fighting front
    // (median of cooling packmates, centroid when nobody fights)
    // instead of dueling alone. The march leg and the duel behavior
    // tick the same latch on the same anchor, so the phases never
    // disagree about who walks where (rule 11). Solo doctrines keep
    // today's feet, scouts keep their mission.
    val forcePack = PackCohesion.rallyAnchor(squad, unit)
    val distCentroidTiles = unit.pixelDistanceCenter(forcePack) * Maff.inv32
    val warriorsOut = With.units.ours.count(o => o.alive && o.unitClass.isWarrior)
    val matesNear4 = PackCohesion.countNear(unit, squad.units.view.filterNot(_ == unit), PackCohesion.lonelyMateTiles)
    val zealotBlades = squad.units.view.filter(o => o.alive && Protoss.Zealot(o)).toSeq
    val distZealotMateTiles = zealotBlades.view.filterNot(_ == unit)
      .map(o => unit.tileDistanceCenter(o.pixel)).reduceOption(_ min _)
      .getOrElse(Double.PositiveInfinity)
    val friendNear5 = PackCohesion.countNear(unit, squad.units, PackCohesion.brawlTiles)
    val foeNear5 = PackCohesion.countNear(unit, unit.matchups.enemies, PackCohesion.brawlTiles)
    val matesNear15 = PackCohesion.countNear(unit, squad.units, PackCohesion.companyTiles)
    val recalling = ! suicide && ! overwhelm && ! verdictRetreat &&
      unit.unitClass.isWarrior && unit.canMove && ! unit.agent.isScout &&
      ! Protoss.Reaver(unit) && ! Protoss.DarkTemplar(unit) &&
      PackCohesion.holdRejoin(
        unit.id,
        Protoss.Zealot(unit),
        Protoss.Dragoon(unit),
        warriorsOut,
        distCentroidTiles,
        matesNear4,
        retreating = verdictRetreat,
        zealotBlades.size,
        distZealotMateTiles,
        ladderOnly = ! With.umsMode,
        foeNear5,
        friendNear5,
        matesNear15)
    val recallRow = PackCohesion.row(
      Protoss.Zealot(unit),
      Protoss.Dragoon(unit),
      warriorsOut,
      distCentroidTiles,
      matesNear4,
      retreating = verdictRetreat,
      zealotBlades.size,
      distZealotMateTiles,
      ladderOnly = ! With.umsMode,
      foeNear5,
      friendNear5,
      matesNear15)
    val cohesionHome = if (recalling) Some(forcePack) else None
    val rallyingAll = rallying || recalling
    val overwhelmFoe = if ( ! overwhelm) None else Maff.minBy(
      With.units.enemy.view.filter(e => e.alive && e.visible && e.unitClass.isWarrior))(
      unit.pixelDistanceEdge(_)).filter(foe => unit.hasLivePathTo(foe.pixel))
    val (outliering, outlierPixel) = outlierLeg(squad, unit, suicide, slotOpen, overwhelm)
    val joinPixel              = joinLeg(squad, unit, suicide, slotOpen)
    val mateFighting = matesFighting(squad, unit)
    // No posing under static guns (owner order, Steamhammer): a Waiting
    // for pack pose inside eight tiles of an enemy defensive building
    // trades the line under guns that never move - the duel owns those
    // feet instead (close or hold through its own gait). Same eight as
    // the dress bar above, one rule for every Waiting leg.
    val staticDefenseNear = unit.matchups.enemies.exists(e =>
      e.alive && e.likelyStillThere && e.unitClass.isStaticDefense && MarchDress.staticNear(unit.tileDistanceEdge(e)))
    // Contact hold (owner order, Steamhammer grind): the duel owns
    // in-range feet - a hull with something hittable or shooting it
    // holds instead of walking a slot or the squad goal through the
    // contact. Far contact still forms; only this band holds. Armed
    // hulls only (owner order, Shuttle grind): a weaponless hull has
    // no duel - holding its pixel under fire instead of fleeing donates
    // it, so Shuttles, eyes and lone templars never plant.
    // Computed here so drill slots and dress holds below both read it.
    val contactHold = MarchDress.holdForContact(
      unit.matchups.targetsInRange.nonEmpty,
      unit.matchups.threatsInRange.exists(_.canAttack(unit))) &&
      MarchDress.holdsContactVsZerg(Protoss.Dragoon(unit), With.enemies.exists(_.isZerg)) &&
      unit.canAttack
    val (holding, homing)      = dressLeg(squad, unit, meanDistToGoalTiles, suicide, dressOpen, overwhelm, attacking, mateFighting, foeClose)
    val (umsHolding, umsPixel) = umsHoldLeg(squad, unit, facts)
    val (assembling, assemblePixel, assembleStepped) = assembleFor(squad, unit, rallyingAll, mateFighting)
    // One definition of drilling for march and technique alike (see
    // isDrilling): eyes and lone templars never drill.
    val drilling = MarchOrders.isDrilling(unit)
    val drillHold = drilling && ! foeClose && ! assembling && ! outliering && ! rallyingAll && ! homing && ! mateFighting && ! staticDefenseNear && ! skipFormation
    // Drill slot (owner order, 15Drag_v_16Drag): while the squad drills,
    // every warrior walks its own crescent slot instead of the leg
    // outputs above - one slot, one owner, no march/duel foot flap. The
    // duel walks the same slots through its own gait, so both phases
    // converge instead of trading destinations every other frame.
    // Retreats, suicides and templars keep their own feet; overwhelming
    // lines keep charging; blind packs keep the old legs (no arc to
    // dress on without a tracked foe).
    // A firing outlier rejoins instead of dressing: the rejoin outranks
    // the drill slot the same way the drill hold already yields to it
    // below (drillHold checks ! outliering) - a vanguard in contact
    // walks home, never to its arc slot.
    // No slots walked through contact (owner order, BetaStar grind):
    // a hull the enemy can already hit, or that can already hit back,
    // holds instead of walking its slot - the duel owns those feet.
    val drillSlot = if ( ! suicide && ! verdictRetreat && templarPixel.isEmpty && ! overwhelm && ! mateFighting && ! outliering && ! contactHold && ! rallyingAll && ! foeClose && ! staticDefenseNear && ! skipFormation &&
      unit.unitClass.isWarrior && unit.canMove && ! unit.agent.isScout && ! unit.flying && ! Protoss.DarkTemplar(unit) &&
      ! unit.formationEngage.exists(_.flanking) && drilling)
      ApproachEnemyFormation.crescentSlotFor(unit) else None
    if (drillSlot.isDefined) {
      unit.agent.formationStep = true
      unit.agent.act("FormationPending")
    }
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
    val farWait = ! verdictRetreat && MarchOrders.farWaitHolding(unit)
    val farCreep = farCreepPixel(unit)
    val pack                   = ?(unit.flying, squad.centroidAir, squad.centroidGround)
    // Drill freeze (owner order, extraordinary formation): while the
    // squad drills, nobody walks at the enemy - the line forms in place
    // and the enemy closes the distance. Fallbacks step back, stragglers
    // rally home, everyone else holds. Strides, creeps and marches wait
    // for a formed line. Warriors only: eyes keep their jobs.
    val terminus = overwhelmFoe.map(_.pixel).getOrElse(templarPixel.getOrElse(cohesionHome.getOrElse(drillSlot.getOrElse(?(assembling, assemblePixel, ?(outliering, outlierPixel, ?(drillHold, unit.pixel, ?(umsHolding, umsPixel, ?(farWait, farCreep, ?(rallyingAll, pack, ?(holding, unit.pixel, ?(contactHold, unit.pixel, joinPixel.getOrElse(?(homing, pack, finalMarch))))))))))))))
    // Winning-leg census (owner order, drill-feet audit): every leg
    // above reports WaitingForPack, so the label never names the owner
    // while the terminus churns between them - the leg rides a separate
    // change-only key instead (the March note format stays untouched),
    // so a flap reads as an alternation, not an invisible stutter.
    val leg = if (overwhelmFoe.isDefined) "overwhelm" else if (templarPixel.isDefined) "templar" else if (recalling) recallRow.getOrElse("recall") else if (drillSlot.isDefined) "drillSlot" else if (assembling) "assemble" else if (outliering) "outlier" else if (drillHold) "drillHold" else if (umsHolding) "umsHold" else if (farWait) "farWait" else if (rallying) "rally" else if (holding) "hold" else if (contactHold) "contact" else if (joinPixel.isDefined) "join" else if (homing) "home" else "march"
    Debugging.Probe.note("MarchLeg", unit.id, leg)
    val label    = overwhelmFoe.map(_ => MarchLabel.OverwhelmingAttack).getOrElse(if (templarPixel.isDefined) MarchLabel.TemplarEscort else ?(drillSlot.isDefined || assembling || drillHold, MarchLabel.WaitingForPack, ?(rallyingAll, MarchLabel.RallyingToPack, ?(outliering, MarchLabel.RallyingToPack, ?(umsHolding, MarchLabel.UmsHold, ?(farWait || holding, MarchLabel.WaitingForPack, ?(homing, MarchLabel.RallyingToPack, ?(contactHold, MarchLabel.HoldingForDuel, ?(unit.flying, MarchLabel.FollowingArmy, MarchLabel.MarchingToSlot)))))))))
    (terminus, label, recalling)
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

  // Rally owns stragglers absolutely (owner order): past the centroid
  // radius with no enemy warrior inside five tiles the hull marches
  // home instead of milling - inside six the rally is banned, inside
  // five of a foe the duel owns the frame. Volley always wins first.
  private def rallyLeg(squad: Squad, unit: FriendlyUnitInfo, finalTravel: Pixel, suicide: Boolean, slotOpen: Boolean, overwhelm: Boolean, attacking: Boolean): (Pixel, Boolean) = {
    val pack     = ?(unit.flying, squad.centroidAir, squad.centroidGround)
    val matesNear = squad.units.count(o => o != unit && o.alive && o.unitClass.isWarrior && unit.tileDistanceCenter(o.pixel) < SquadRally.rallyPackMateTiles)
    val distCentroidTiles = unit.pixelDistanceCenter(pack) * Maff.inv32
    val distSlotTiles = unit.stationEngage.map(station => unit.pixelDistanceCenter(station) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val nearestFoeTiles = Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.isWarrior))(
      unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    // Solo doctrines keep today's feet: the Reaver ferry and lone blades
    // never rally home on anyone's order.
    val soloDoctrine = Protoss.Reaver(unit) || Protoss.DarkTemplar(unit)
    val rallying = ! overwhelm && ! suicide && unit.unitClass.isWarrior && slotOpen && ! (attacking && ! soloDoctrine) &&
      SquadRally.rallyClear(nearestFoeTiles) &&
      SquadRally.rallyHeld(unit.id, distCentroidTiles, matesNear, distSlotTiles, nearestFoeTiles, unit.matchups.targetsInRange.isEmpty)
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
  /**
   * Static keep-off (owner order): no Templar walks inside a
   * ground-hitting static defense - the escort anchor and the spearhead
   * push both bend past the 7.5-tile keep-out to the 8.5 release band.
   * Committed casts keep their pixel: the cast owns that frame.
   */
  private def keepOffStatic(unit: FriendlyUnitInfo, dest: Pixel): Pixel = {
    Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.unitClass.isStaticDefense && e.canAttackGround))(
      unit.pixelDistanceEdge(_)).filter(gun =>
      TemplarStaticKeepOff.insideKeepOut(unit.tileDistanceEdge(gun))).map(gun => {
      val pushed = TemplarStaticKeepOff.pushOut(
        dest.x / 32.0, dest.y / 32.0, gun.pixel.x / 32.0, gun.pixel.y / 32.0)
      Pixel((pushed._1 * 32).toInt, (pushed._2 * 32).toInt)
    }).getOrElse(dest)
  }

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
          Some(keepOffStatic(unit, front.map(_.pixel).getOrElse(SquadRally.templarAnchor(centroid, None))).walkablePixel)
        } else {
          val foe = Maff.minBy(unit.matchups.threats.view.filter(_.likelyStillThere))(_.pixelDistanceEdge(unit))
          Some(keepOffStatic(unit, SquadRally.templarAnchor(centroid, foe.map(_.pixel))).walkablePixel)
        }
    }
  }

  /**
   * Outlier rally (owner order): a hull far ahead of the pack and
   * locally outnumbered rejoins the centroid instead of dueling alone.
   * Ground blades and guns only: fliers dance their own dance, Dark
   * Templar duel alone by doctrine. Rally, never retreat.
   */
  private def outlierLeg(squad: Squad, unit: FriendlyUnitInfo, suicide: Boolean, slotOpen: Boolean, overwhelm: Boolean): (Boolean, Pixel) = {
    // Outlier rally, compact packs only (owner order, retry): a hull far
    // ahead of the pack that is already fighting while the pack's heart
    // is still clean rejoins the centroid instead of dueling alone -
    // but only inside a packed pack, or the walk home is the v2
    // donation (long walks veto the kite/duel while the hull mills
    // across the map). Ground blades and guns only; fliers dance their
    // own dance, Dark Templar duel alone by doctrine. Rally, never retreat.
    if (unit.flying || Protoss.DarkTemplar(unit)) return (false, unit.pixel)

    val pack = squad.centroidGround
    val spread = squad.units.view.filter(o => o != unit && o.alive && o.unitClass.isWarrior)
      .map(_.pixelDistanceCenter(pack) * Maff.inv32).foldLeft(0.0)(_ max _)
    // Mobile contact only: a hull dueling a lone static rejoins nothing -
    // the verdict owns lone masonry (walk home under cover, chew it when
    // abandoned), so the outlier leg stands down instead of rallying the
    // chew home every other frame against the brain that owns it.
    val ownContact = unit.matchups.targetsInRange.exists(t => ! t.unitClass.isStaticDefense) ||
      unit.matchups.threatsInRange.exists(t => ! t.unitClass.isStaticDefense)
    val outlier = ! overwhelm && ! suicide && slotOpen && SquadRally.packCompact(spread) && squad.fightConsensus && SquadRally.mayRally(unit.unitClass.isWarrior, unit.agent.shouldFight) &&
      SquadState.outlierYields(
        MarchDress.outlierHold(unit.id, MarchOrders.outlierAhead(squad, unit)),
        ownContact,
        SquadState.medianContact(squad, With.frame))
    (outlier, ?(outlier, pack, unit.pixel))
  }

  // Close ranks on the march: a unit adrift from its nearest ally
  // rejoins instead of milling alone. Consensus-only, so guards and
  // defenders keep their posts instead of bunching up.
  // Flying support never rejoins (owner order): a Shuttle or Observer
  // pulled back to its nearest ally ping-pongs against its own flee
  // and dies standing - support hulls hold while their brains work.
  private def joinLeg(squad: Squad, unit: FriendlyUnitInfo, suicide: Boolean, slotOpen: Boolean): Option[Pixel] = {
    val nearestAlly  = Maff.minBy(squad.units.view.filter(_ != unit))(_.pixelDistanceCenter(unit.pixel))
    val joiningAlly  = ! suicide && slotOpen && squad.fightConsensus && SquadRally.mayJoin(unit.unitClass.isWarrior, unit.flying, unit.agent.shouldFight) && nearestAlly.exists(a => SquadRally.shouldJoinAlly(unit.tileDistanceCenter(a.pixel)))
    // Blade rejoin (owner order, Steamhammer scatter): a zealot chasing
    // a melee victim with no enemy inside three tiles walks its nearest
    // blade instead of trickling alone across the map - the victim can
    // wait, the surround cannot. Consensus-gated like the close ranks
    // above (a milling pack goes home instead), but never slot-gated:
    // a cooling chaser is exactly who must turn back.
    val nearestBlade = Maff.minBy(squad.units.view.filter(o => o != unit && o.alive && Protoss.Zealot(o)))(_.pixelDistanceCenter(unit.pixel))
    val noFoeNear = ! unit.matchups.enemies.exists(e => e.alive && unit.tileDistanceCenter(e.pixel) <= SquadRally.bladeClearTiles)
    val chasingMelee = unit.agent.toAttack.exists(t => t.alive && t.unitClass.melee)
    val joiningBlade = ! suicide && squad.fightConsensus && Protoss.Zealot(unit) && noFoeNear && chasingMelee &&
      nearestBlade.exists(b => SquadRally.shouldJoinBlade(unit.tileDistanceCenter(b.pixel)))
    if (joiningBlade) nearestBlade.map(_.pixel)
    else if (joiningAlly) nearestAlly.map(_.pixel)
    else None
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
  /**
   * Mates fighting (one shared read for the pose legs and the assembly
   * verdict): a mate dueling, recently hit, or a hurt worker nearby means
   * the pack fights - no drill slots, no dress holds, no rear-rank
   * assembly poses while the duel owns feet. Squadless hulls keep
   * today's legs (no pack means no mate to answer for).
   */
  private[Squads] def matesFighting(squad: Squad, unit: FriendlyUnitInfo): Boolean =
    squad.units.exists(o => o != unit && o.alive && o.unitClass.isWarrior && SquadState.packFighting(o.matchups.engagedUpon, o.matchups.engagingOn, With.framesSince(o.lastFrameTakingDamage), With.framesSince(o.lastFrameStartingAttack))) ||
      Maff.minBy(With.units.ours.view.filter(o =>
        o.alive && o.unitClass.isWorker &&
        MarchDress.foughtRecently(With.framesSince(o.lastFrameTakingDamage), Int.MaxValue)))(
        o => unit.pixelDistanceEdge(o)).map(o => unit.pixelDistanceEdge(o) * Maff.inv32).exists(d =>
        SquadState.workersNeedHelp(workerDamagedRecently = true, workerDistTiles = d))

  private def dressLeg(squad: Squad, unit: FriendlyUnitInfo, meanDistToGoalTiles: Double, suicide: Boolean, slotOpen: Boolean, overwhelm: Boolean, attacking: Boolean, mateFighting: Boolean, foeClose: Boolean): (Boolean, Boolean) = {
    // Fresh reinforcements never dress on an empty battlefield: with no
    // enemy inside twenty tiles there is nothing to dress for, so the
    // line marches instead of posing at the spawn. A strong compact pack
    // with no armed enemy in sight marches through for the same reason.
    // Armed means warriors: Overlords, scouts and ghosts never own the
    // dress, so the column walks out instead of stepping forward and
    // back in front of them.
    val enemyNear = unit.matchups.enemies.exists(e =>
      e.alive && e.likelyStillThere && e.unitClass.isWarrior && HuntBehavior.isFresh(With.framesSince(e.lastSeen), e.unitClass.isBuilding) &&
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
    // No dressing while the squad fights (owner order, Drag_v_LingsUpg):
    // half the pack must never pose while the other half duels - a hot
    // gun fights instead of holding its slot, only a cooling one may
    // still adjust. Attacked or fired inside thirty frames means contact.
    val squadFighting = squad.units.exists(u => u.alive && u.unitClass.isWarrior &&
      MarchDress.foughtRecently(With.framesSince(u.lastFrameTakingDamage), With.framesSince(u.lastFrameStartingAttack)))
    // Hot guns never pose while the pack attacks: a loaded hull advances
    // or duels instead of waiting out the fight. Cooling guns keep
    // today's hold - the volley cycle walks them through slots, never
    // through the guns.
    val waiting      = ! overwhelm && ! suicide && ! foeClose && slotOpen && MarchDress.noDressWhilePackFights(mateFighting) && (! squadFighting || unit.cooldownLeft >= MarchDress.fightingCooldownFrames) && ! (attacking && unit.cooldownLeft < MarchDress.fightingCooldownFrames) && MarchDress.shouldHoldForPack(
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

  /** Creep step toward the nearest enemy, every couple dozen frames. */
  private[Squads] def farCreepPixel(unit: FriendlyUnitInfo): Pixel =
    if (MarchDress.creepNow(With.frame))
      Maff.minBy(With.units.enemy.view.filter(_.alive))(_.pixelDistanceEdge(unit))
        .map(foe => unit.pixel.project(foe.pixel, MarchDress.creepTiles * 32.0).walkablePixel)
        .getOrElse(unit.pixel)
    else unit.pixel

  private[Squads] def assembleFor(squad: Squad, unit: FriendlyUnitInfo, rallying: Boolean = false, mateFighting: Boolean = false): (Boolean, Pixel, Boolean) = {
    if ( ! unit.unitClass.isWarrior || ! unit.canMove || unit.agent.isScout || unit.flying) return (false, unit.pixel, false)

    // No posing while the pack fights (owner order, BetaStar retreat):
    // a rear-rank hold while mates duel is a Waiting for pack pose in
    // contact - the hull rallies, closes or marches instead. Same kernel
    // as the drill and dress legs above, one verdict for all poses.
    if (mateFighting) return (false, unit.pixel, false)

    // No forming at nothing (owner order, BetaStar march-out): same
    // fifteen-tile horizon as the drill legs above - without a visible
    // enemy warrior in sight the rear rank marches instead of holding a
    // line nobody threatens. Ladder only: UMS keeps today's forming.
    if ( ! With.umsMode && MarchDress.skipsFormation(Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.visible && e.unitClass.isWarrior))(
      unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity))) return (false, unit.pixel, false)

    // No posing under static guns (owner order, Steamhammer): a rear-rank
    // hold inside eight tiles of an enemy defensive building trades the
    // line under guns that never move - the duel owns those feet instead.
    // Same eight-tile bar the dress leg reads, one rule for every pose.
    val staticGunNear = unit.matchups.enemies.exists(e =>
      e.alive && e.likelyStillThere && e.unitClass.isStaticDefense && MarchDress.staticNear(unit.tileDistanceEdge(e)))
    if (staticGunNear) return (false, unit.pixel, false)

    // Rally owns stragglers (owner order, walk-stop-walk flap): a hull
    // walking home never holds the forming line - the march owns one
    // destination per frame, never a hold here and a walk there.
    if (rallying) return (false, unit.pixel, false)

    if (Protoss.DarkTemplar(unit)) return (false, unit.pixel, false)

    if (Micro.Actions.Combat.Decisioning.Skirmish.NoRetreat.holdsAny(unit)) return (false, unit.pixel, false)

    if (SuicideMission.assign(unit)) return (false, unit.pixel, false)

    if (unit.formationEngage.exists(_.flanking)) return (false, unit.pixel, false)

    if (SquadState.update(squad, With.frame) != SquadState.FormationPending) return (false, unit.pixel, false)

    if (unit.matchups.targetsInRange.nonEmpty || unit.matchups.threatsInRange.nonEmpty) return (false, unit.pixel, false)

    // Near-foe release (owner order): like the dress wait above, the
    // rear-rank hold dissolves at six tiles - the hull advances with
    // the line instead of posing behind it while the duel closes.
    val foeCloseAssemble = MarchDress.yieldsNearFoe(Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.isWarrior &&
      HuntBehavior.isFresh(With.framesSince(e.lastSeen), e.unitClass.isBuilding)))(
      unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32)
      .getOrElse(Double.PositiveInfinity))
    if (foeCloseAssemble) return (false, unit.pixel, false)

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
}
