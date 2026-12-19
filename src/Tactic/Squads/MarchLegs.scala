package Tactic.Squads

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.{MarchDress, SquadState, MarchFacts, MarchLabel, SlotDiscipline, SquadRally, PackCohesion, RetreatHome, SuicideMission, UmsHold}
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
  // | softVerdict  | warriors only && !suicide && slotOpen (volley      | !entry (pack rejoined / mate nearby    |
  // |              | first) && no foe warrior inside 5 && (far past 6     | / foe closed in)                     |
  // |              | from centroid with <2 mates in 2 tiles, or past 8    |                                        |
  // |              | from centroid && past 4 from its station with        |                                        |
  // |              | nothing hittable): soft-clear row of the cohesion    |                                        |
  // |              | verdict instead of milling or chasing                |                                        |
  // | recallLeg    | warriors only && !suicide && !verdictRetreat &&        | !entry (pack rejoined / retreat /       |
  // |              | !overwhelm && !scout: supreme cohesion (past five   | suicide)            
  // |              | of the anchor, or mateless past one tile below a    |                     
  // |              | fifty-hot local - in-slot hulls exempt) walks the   |                      
  // |              | anchor instead of dueling alone - one latch,        |                     
  // |              | march and duel obey (rule 11)                     |                     
  // | dressLeg     | !suicide && slotOpen && shouldHoldForPack(consensus,    | !entry (pack formed / enemy in reach /|
  // |              | enemyNear, !skipCompactStrong, staticNear/massed,       | firing; Reaver branch walks home)      |
  // |              | holdDress leash, !targetsInRange, !threatInReach);       |                                        |
  // |              | Reaver branch: Reaver && holdDress leash walks home      |                                        |
  // | presetHoldLeg | baseless && warrior && (no known warriors -> hold; else | !entry (macro map / non-warrior)       |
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
    // instead of posing at nothing. Ladder and UMS legs alike.
    val foeVisibleTiles = Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.visible && e.unitClass.isWarrior))(
      unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32)
      .getOrElse(Double.PositiveInfinity)
    val skipFormation = MarchDress.skipsFormation(foeVisibleTiles)
    val foeClose = MarchDress.yieldsNearFoe(foeCloseTiles)
    val dressOpen            = SlotDiscipline.mayDress(
      firingNow         = unit.matchups.targetsInRange.nonEmpty && unit.cooldownLeft <= 0,
      framesSinceDamage = With.framesSince(unit.lastFrameTakingDamage),
      verdictHeld       = verdictRetreat,
      nearEnemyBuildingTiles = nearEnemyBuildingTiles,
      isMelee           = unit.unitClass.melee,
      nearEnemyTiles    = nearEnemyTiles)
    // Committed casts keep their pixel (minimal-core phase 3):
    // the templar escort leg is deleted - the spot is the
    // terminus while a cast is committed, everything else
    // marches with the pack through the legs below.
    val templarPixel           = if (suicide || ! unit.canMove || RetreatHome.baselessMap) None
      else unit.agent.spellIntent.map(_._2.walkablePixel)
    // Pack attack (owner order): consensus plus a live hittable duel in
    // the pack means the line joins the bite - rally-home and hot
    // posing stand down so half the pack never mills while the other
    // half duels. Without consensus the line forms; without contact
    // there is nothing to join.
    val attacking = SquadRally.packAttacking(
      squad.fightConsensus,
      squad.units.exists(u => u.alive && u.unitClass.isWarrior && u.matchups.targetsInRange.nonEmpty))
    // Soft-clear row of the one cohesion verdict (owner order): the
    // clear-ground straggler walk, latched inside PackCohesion and
    // walking the same recall destination as the hard rows. Inputs
    // stay on centroid distances exactly as the old rally latch read
    // them; eligibility (slot open, pack not attacking, solo
    // doctrines, no foe inside the clear radius) gates the tick.
    // Soft distances read the medoid anchor (owner order): the
    // same real hull the hard verdict walks to, never the mean
    // centroid a fresh hull can sit behind while the line fights.
    val packMedoid = PackCohesion.rallyAnchor(squad, unit)
    val matesNearSoft = squad.units.count(o => o != unit && o.alive && o.unitClass.isWarrior && unit.tileDistanceCenter(o.pixel) < SquadRally.rallyPackMateTiles)
    val nearestFoeTilesSoft = Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.isWarrior))(
      unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val soloDoctrine = Protoss.Reaver(unit) || Protoss.DarkTemplar(unit)
    val (softRallying, softHome) = PackCohesion.softVerdict(
      unit, squad,
      eligible = ! suicide && unit.unitClass.isWarrior && slotOpen && ! (attacking && ! soloDoctrine) &&
        SquadRally.rallyClear(nearestFoeTilesSoft),
      distMedoidTiles = unit.pixelDistanceCenter(packMedoid) * Maff.inv32,
      matesNear = matesNearSoft,
      distSlotTiles = unit.stationEngage.map(station => unit.pixelDistanceCenter(station) * Maff.inv32).getOrElse(Double.PositiveInfinity),
      nearestFoeTiles = nearestFoeTilesSoft,
      targetsInRangeEmpty = ! PackCohesion.hasApproachTarget(unit)) match {
      case PackCohesion.Verdict.WalkHome(_, destination) => (true, Some(destination))
      case PackCohesion.Verdict.StandDown                => (false, None)
    }
    val rallying = softRallying
    val finalMarch = finalTravel
    // Pack cohesion (owner order, the squad never splits): the one
    // hard-recall verdict - a hull past the pack-size radius of
    // the anchor, or mateless past one tile with the local duel
    // below fifty hot, walks the fighting front (median of cooling
    // packmates, centroid when nobody fights) instead of dueling
    // alone. A hull inside its formation station is in formation -
    // no walk. Second only to survival, ahead of every slot, dress
    // and attack; under a retreat verdict the verdict stands down
    // entirely (owner order, BetaStar f15604) - centering during a
    // retreat lives in the terminus regroup arm only. The march leg and the duel
    // behavior tick the same latch on the same anchor, so the phases
    // never disagree about who walks where (rule 11). Solo doctrines
    // keep today's feet, scouts keep their mission.
    // The one typed verdict (owner order): destination, slot read,
    // mate distance and local odds computed inside PackCohesion -
    // this leg only adds its own eligibility gates (solo doctrines
    // and scouts never recall, suicides and overwhelms march on).
    val recallEligible = ! suicide &&
      unit.unitClass.isWarrior && unit.canMove && ! unit.agent.isScout &&
      ! Protoss.Reaver(unit) && ! Protoss.DarkTemplar(unit)
    val recallVerdict =
      if (recallEligible) PackCohesion.verdict(
        unit, squad, verdictRetreat, PackCohesion.hasApproachTarget(unit))
      else PackCohesion.Verdict.StandDown
    val (recalling, recallRow, cohesionHome) = recallVerdict match {
      case PackCohesion.Verdict.WalkHome(row, destination) => (true, Some(row.label), Some(destination))
      case PackCohesion.Verdict.StandDown                  => (false, None, softHome)
    }
    val rallyingAll = rallying || recalling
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
    // Static-only contact (owner order, BetaStar Sunken mill): every
    // threat and hittable target in reach is a defensive building -
    // the colony cannot close, so the PvZ dragoon carve-out lifts
    // and the hold keeps the duel's volley cadence (no slot walk
    // between shots).
    val staticOnlyContact =
      unit.matchups.threatsInRange.nonEmpty &&
        unit.matchups.threatsInRange.forall(_.unitClass.isStaticDefense) &&
        unit.matchups.targetsInRange.forall(_.unitClass.isStaticDefense)
    val approachNow = PackCohesion.hasApproachTarget(unit)
    val contactHold = MarchDress.holdForContact(
      approachNow,
      // Undetected blades never hold the march (owner order,
      // Steamhammer f10619): a threat we cannot hit must not pin
      // the hull in place - AvoidDarkTemplar owns that ground.
      unit.matchups.threatsInRange.exists(t =>
        t.canAttack(unit) && (! Protoss.DarkTemplar(t) || t.detected))) &&
      MarchDress.holdsContactVsZerg(Protoss.Dragoon(unit), With.enemies.exists(_.isZerg), staticOnlyContact) &&
      unit.canAttack &&
      // Wall-in owns its frames outright (owner order, BetaStar):
      // while the wall mission is active the pose never alternates
      // with the chew - hulls keep the march/wall-in derivatives.
      ! Micro.Targeting.ProtossWallIn.active()
    val (_, homing)            = dressLeg(squad, unit, meanDistToGoalTiles, suicide, dressOpen, attacking, mateFighting, foeClose)
    val (presetHolding, umsPixel) = presetHoldLeg(squad, unit, facts)
    val (assembling, assemblePixel, assembleStepped) = assembleFor(squad, unit, rallyingAll, mateFighting)
    // One definition of drilling for march and technique alike (see
    // isDrilling): eyes and lone templars never drill.
    val drilling = MarchOrders.isDrilling(unit)
    // (Drill freeze retired (owner order): the in-place hold leg
    // is gone - drilling hulls fall through to rally/homing/march
    // and keep moving; CoherePack owns gathering, nobody waits.)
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
    val drillSlot = if ( ! suicide && ! verdictRetreat && templarPixel.isEmpty && ! mateFighting && ! contactHold && ! rallyingAll && ! foeClose && ! staticDefenseNear && ! skipFormation &&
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
    // (Far dress-and-wait retired with the drill freeze (owner
    // order): no leg waits for the pack any more - CoherePack
    // gathering owns stragglers, marches own everyone else.)
    val pack                   = ?(unit.flying, squad.centroidAir, squad.centroidGround)
    // No freeze legs (owner order): while the squad drills, hulls
    // walk their crescent slots (drillSlot above) or rally/march -
    // the in-place drill-hold and far dress-and-wait legs are gone,
    // CoherePack owns gathering. Warriors only on the slot leg:
    // eyes keep their jobs.
    // Slot fallthrough ban (owner order, review): retreating or
    // with a victim in approach reach, the deepest fallthrough
    // holds the pixel - no slot walk between volleys, no dress
    // destination overwriting a flee (BetaStar f16582/f30526).
    val holdFallthroughNow = MarchDress.holdFallthrough(verdictRetreat, approachNow)
    val terminus = templarPixel.getOrElse(cohesionHome.getOrElse(drillSlot.getOrElse(?(assembling, assemblePixel, ?(presetHolding, umsPixel, ?(rallyingAll, pack, ?(contactHold, unit.pixel, ?(homing, pack, ?(holdFallthroughNow, unit.pixel, finalMarch)))))))))
    // Winning-leg census (owner order, drill-feet audit): the leg
    // rides a separate change-only key (the March note format stays
    // untouched), so a terminus churn reads as an alternation, not
    // an invisible stutter.
    val leg = if (templarPixel.isDefined) "templar" else if (recalling) s"${recallRow.getOrElse("cohere")}(${(unit.pixelDistanceCenter(packMedoid) * Maff.inv32).toInt})" else if (drillSlot.isDefined) "drillSlot" else if (assembling) "assemble" else if (presetHolding) "presetHold" else if (rallying) "rally" else if (contactHold) "contact" else if (homing) "home" else if (holdFallthroughNow) "holdFallthrough" else "march"
    Debugging.Probe.note("MarchLeg", unit.id, leg)
    val rallyLabel = MarchLabel.RallyingToPack((unit.pixelDistanceCenter(terminus) * Maff.inv32).toInt)
    val label    = if (templarPixel.isDefined) MarchLabel.TemplarEscort else ?(drillSlot.isDefined, MarchLabel.MarchingToSlot, ?(assembling, rallyLabel, ?(rallyingAll, rallyLabel, ?(presetHolding, MarchLabel.UmsHold, ?(homing, rallyLabel, ?(contactHold, MarchLabel.HoldingForDuel, ?(holdFallthroughNow, MarchLabel.HoldingForDuel, ?(unit.flying, MarchLabel.FollowingArmy, MarchLabel.MarchingToSlot))))))))
    (terminus, label, recalling)
  }

  /**
   * Preset hold (thin game seam over the pure pace): on baseless
   * maps the line stands
   * in formation and shrinks the range instead of freezing or
   * trickling. The stride scales with the strength score and issues at
   * most every third frame, and only while four in five hulls stand
   * still - between strides the formation stands motionless. Warriors
   * only, and only toward known warriors: eyes and guns never set the
   * pace. No known warriors, no stride - the line stands.
   */
  private def presetHoldLeg(squad: Squad, unit: FriendlyUnitInfo, facts: MarchFacts): (Boolean, Pixel) = {
    if ( ! RetreatHome.baselessMap || ! unit.unitClass.isWarrior) return (false, unit.pixel)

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

  private def dressLeg(squad: Squad, unit: FriendlyUnitInfo, meanDistToGoalTiles: Double, suicide: Boolean, slotOpen: Boolean, attacking: Boolean, mateFighting: Boolean, foeClose: Boolean): (Boolean, Boolean) = {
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
    val waiting      = ! suicide && ! foeClose && slotOpen && MarchDress.noDressWhilePackFights(mateFighting) && (! squadFighting || unit.cooldownLeft >= MarchDress.fightingCooldownFrames) && ! (attacking && unit.cooldownLeft < MarchDress.fightingCooldownFrames) && MarchDress.shouldHoldForPack(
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

  private[Squads] def assembleFor(squad: Squad, unit: FriendlyUnitInfo, rallying: Boolean = false, mateFighting: Boolean = false): (Boolean, Pixel, Boolean) = {
    if ( ! unit.unitClass.isWarrior || ! unit.canMove || unit.agent.isScout || unit.flying) return (false, unit.pixel, false)

    // No posing while the pack fights (owner order, BetaStar retreat):
    // a rear-rank hold while mates duel is a pose in contact - the
    // hull rallies, closes or marches instead. Same kernel as the
    // drill and dress legs above, one verdict for all poses.
    if (mateFighting) return (false, unit.pixel, false)

    // No forming at nothing (owner order, BetaStar march-out): same
    // fifteen-tile horizon as the drill legs above - without a visible
    // enemy warrior in sight the rear rank marches instead of holding a
    // line nobody threatens. Ladder and UMS forming alike.
    if (MarchDress.skipsFormation(Maff.minBy(unit.matchups.enemies.view.filter(e =>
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
