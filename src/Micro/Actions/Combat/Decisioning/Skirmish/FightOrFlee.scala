
package Micro.Actions.Combat.Decisioning.Skirmish

import Micro.Actions.UnitControl
import Debugging.Probe
import Information.Battles.ArmyStrength
import Lifecycle.{Enemy, With}
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Actions.Protoss.Dragoon.DragoonPvpRetreat
import Micro.Actions.Protoss.Zealot.DuelDecision
import Micro.Targeting.CarrierTankHuntSeam
import Micro.Targeting.FiltersRequired.TargetFilterScout
import Tactic.Squads.Decisions.ClusterPosture
import Tactic.Squads.Decisions.SquadState
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.?
import Utilities.Time.Minutes
import Utilities.UnitFilters.{IsSlowling, IsTank, IsWarrior, IsWorker}

object FightOrFlee extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = unit.canMove
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.canMove
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)
  override def isContainer: Boolean = true

  val Reave = "Reave"

  override def allowed(unit: FriendlyUnitInfo): Boolean = unit.canMove

  //noinspection NameBooleanParameters
  override def perform(u: FriendlyUnitInfo): UnitControl = {
    applyVerdict(u, gatherFacts(u))
    // Line-gap ledger (owner order, 4+3Zeal): every frame's foe gap per
    // warrior, observability only - the first-3s forming metric reads it.
    Debugging.LineGap.bump(u)

    if (With.configuration.debugging && With.configuration.logCombatForecasts) Debugging.CombatForecastDiagnostics.decision(u)
    UnitControl.Declined
  }

  // The verdict reason (rule label or sim Yes/No) rides the change-only
  // Verdict probe so traceless games can answer "why is it retreating".
  private def applyVerdict(u: FriendlyUnitInfo, facts: FightFacts): Unit = {
    FightRules.decide(facts) match {
      case Some((fight, reason)) =>
        u.agent.decideFight(fight, reason)
        Probe.note("Verdict", u.id, ?(fight, "+", "-") + reason)
        if (With.configuration.formationAudit) Debugging.FormationAudit.tallyVerdict(?(fight, "+", "-") + reason)
      case None =>
        applyEstimation(u)
        Probe.note("Verdict", u.id, ?(u.agent.shouldFight, "+Sim", "-Sim") + ":" + u.agent.fightReason)
        if (With.configuration.formationAudit) Debugging.FormationAudit.tallyVerdict(?(u.agent.shouldFight, "+Sim", "-Sim"))
    }
  }

  private def gatherFacts(u: FriendlyUnitInfo): FightFacts =
    zealotDuelFacts(u, errandsFacts(u, ordnanceFacts(u, cloakFacts(u, contactFacts(u, personalFacts(u))))))

  /**
   * Zealot mirror duel facts (verbatim port of BeZealotVsZealot's reads):
   * the early-mirror duel table moves into the vote instead of
   * overwriting it from a later brain. Gate (frame, zealot, Protoss
   * foe, zealot/probe contact, drill mayFight) and the four DuelFacts
   * read the brain's formulas exactly, so the merged verdict fires on
   * the same frames the overwrite used to. The pick stays in the brain
   * until the target stage owns picks (Etap 3).
   */
  private def zealotDuelFacts(u: FriendlyUnitInfo, base: FightFacts): FightFacts = {
    val inMirror = Protoss.Zealot(u) &&
      With.frame < Minutes(5)() &&
      With.enemies.exists(_.isProtoss) &&
      u.matchups.threatsInPixels(128).forall(_.isAny(Protoss.Zealot, Protoss.Probe)) &&
      u.squad.map(s => SquadState.mayFight(s, With.frame)).getOrElse(true)
    if ( ! inMirror) return base

    // Scoring windows (owner order): the facts bill the 16px obvious
    // target while the brain designates inside two tiles - the verdict
    // names a victim, never the pick, so both read the same focusedBy
    // definition over different bands. Unifying the bands is a
    // doctrine change (designation range), never cleanup.
    val obviousTarget = Maff.minBy(u.matchups.targetsInPixels(16))(t => t.totalHealth / (1.0 + t.matchups.threatsInRange.count(u !=)))
    val target = obviousTarget.orElse(u.matchups.targetNearest)
    // Army share for the UMS fallback floor (owner order,
    // 4+3Zeal_v_4+3Zeal): the local grind's skim split - on a duel map
    // the whole army shares one grind, so the local vintage reads like
    // the global one without drifting on multi-battle macro maps.
    // Duels without a local battle read the global grind instead.
    val duelBattle = u.battle.getOrElse(With.battles.globalAttack)
    val usSkim = duelBattle.us.skimStrengthUnits
    val foeSkim = duelBattle.enemy.skimStrengthUnits
    DuelDecision.decide(DuelDecision.DuelFacts(
      outnumbered = DuelDecision.outnumberedBy(
        u.matchups.threatsInPixels(24).filter(Protoss.Zealot).count(_.presumptiveTarget.contains(u)),
        With.umsMode),
      dying       = u.totalHealth < DuelDecision.dyingBelowHp(With.umsMode) && u.matchups.threatsInPixels(64).exists(t => t.totalHealth > 14 || t.cooldownLeft < u.cooldownLeft),
      duelling    = target.exists(t => u.matchups.threatsInPixels(u.pixelsToGetInRange(t) + 32).forall(t ==) && u.totalHealth * (1 + u.confidence11) > t.totalHealth),
      outnumbering = ! u.matchups.threatsInPixels(64).exists(_.presumptiveTarget.contains(u))
        && target.exists(enemy =>
        enemy.presumptiveTarget.exists(ally =>
          ally.friendly.exists(_.agent.shouldFight)
            || u.totalHealth * (1 + u.confidence11) > enemy.totalHealth)),
      umsDuel = With.umsMode,
      armyShare = Maff.nanToZero(usSkim / Math.max(1, usSkim + foeSkim)))) match {
      case DuelDecision.FallbackOutnumbered => base.copy(zealotOutnumbered = true)
      case DuelDecision.FallbackDying      => base.copy(zealotDying = true)
      case DuelDecision.EngageEven         => base.copy(zealotEven = true)
      case DuelDecision.EngageAsNumerous   => base.copy(zealotNumerous = true)
      case DuelDecision.Undecided          => base
    }
  }

  private def personalFacts(u: FriendlyUnitInfo): FightFacts = FightFacts(
    pacifist    = ! u.canAttack && ! u.unitClass.castsSpells,
    cantFight   = ! u.squadIntent.canFight,
    cantFlee    = ! u.squadIntent.canFlee,
    static      = ! u.canMove,
    committed   = u.agent.commit,
    hallTargeted = u.agent.toAttack.exists(_.unitClass.isTownHall),
    loneScout = Protoss.Scout(u) && Enemy.protoss() && ! TargetFilterScout.hasWingmate(u),
    outmatchedGoon = Protoss.Dragoon(u) && Enemy.protoss() && u.squad.map(s =>
      Tactic.Squads.Decisions.SquadState.mayFight(s, With.frame)).getOrElse(true) && {
      val global = With.battles.globalAttack
      DragoonPvpRetreat.shouldRetreat(
        true,
        true,
        With.units.ours.count(o => o.alive && Protoss.Dragoon(o)),
        With.units.enemy.exists(e => e.alive && Protoss.Dragoon(e)),
        global.us.units.count(_.unitClass.isWarrior).toDouble,
        global.enemy.units.count(_.unitClass.isWarrior).toDouble,
        With.umsMode)
    },
    tankHunt    = Protoss.Carrier(u) && CarrierTankHuntSeam.huntFor(u),
    carrierBrawl = Protoss.Carrier(u) && CarrierTankHuntSeam.brawlingFor(u),
    yolo        = With.yolo.active && IsWarrior(u),
    irradiated  = u.painfullyIrradiated,
    dragoonBrave  = NoRetreat.dragoonBrave(u),
    dragoonPack   = NoRetreat.dragoonPack(u),
    homeStand     = NoRetreat.homeStand(u),
    tanksAtNatural = NoRetreat.tanksAtNatural(u),
    reaverBrave   = NoRetreat.reaverBrave(u))
  private def contactFacts(u: FriendlyUnitInfo, base: FightFacts): FightFacts = {
    // Shared reads for the cannon gates below: keep-off and the press
    // draft read the same vintage, or the duel flaps between leaving
    // the gun and joining the blades every other frame. The Sunken gate
    // reads the same vintage too - same flap, same fix.
    val cannonTiles = cannonNear(u)
    val localUs = u.matchups.alliesInclSelf.view.filter(o =>
      o.alive && o.unitClass.isWarrior &&
        u.pixelDistanceEdge(o) <= Tactic.Squads.Decisions.MarchDress.pushLocalTiles * 32.0).map(_.subjectiveValue).sum
    val localFoe = u.matchups.enemies.view.filter(e =>
      e.alive && (e.unitClass.isWarrior || e.unitClass.isStaticDefense) &&
        u.pixelDistanceEdge(e) <= Tactic.Squads.Decisions.MarchDress.pushLocalTiles * 32.0).map(_.subjectiveValue).sum
    val localScore = ArmyStrength.score(localUs, localFoe)
    val globalScore = ArmyStrength.score(
      With.battles.globalAttack.us.skimStrengthUnits,
      With.battles.globalAttack.enemy.skimStrengthUnits)
    val globalWeak = Tactic.ForceGlobalAttack.globallyWeak(globalScore)
    // Sunkens cannot hit air, so the band owns ground hulls only -
    // every older static rule in this family gates flyers out the same
    // way (staticCovered, melee, dragoon), and a Corsair over a Sunken
    // line has no reason to stand down its air fight.
    val sunkenKeep = ! u.flying && Micro.Targeting.SunkenDiscipline.shouldKeepOff(
      u.effectivelyCloaked,
      sunkenColonyNear(u),
      globalScore,
      localScore)
    val advantaged = Tactic.ForceGlobalAttack.staticAdvantaged(
      globalWeak,
      Micro.Targeting.CannonDiscipline.advantaged(localScore),
      localScore)
    val cannonKeep = Protoss.Dragoon(u) && Micro.Targeting.CannonDiscipline.shouldLeave(
      cannonTiles,
      u.woundPercent(),
      advantaged)
    // Covered chase (owner order, BetaStar even-fight grind): the nearest
    // hittable warrior sitting under a live shooting gun is not walked at
    // without +50% - an even fight under cannon cover is a donation, not
    // a duel. Same vintage and advantage as the keep-off above, so the
    // two never disagree about who owns the frame.
    val coverTarget = Maff.minBy(u.matchups.targets.view.filter(t =>
      t.alive && t.unitClass.isWarrior && u.canAttack(t)))(u.pixelDistanceEdge(_))
    val targetCovered = coverTarget.exists(t =>
      With.units.enemy.exists(g =>
        g.alive && g.likelyStillThere && Protoss.PhotonCannon(g) && g.canAttack(t) &&
          ! Micro.Targeting.StaticPower.unpowered(g.isEnemy, g.unitClass.isBuilding, g.unitClass.isProtoss, g.powered) &&
          t.pixelDistanceEdge(g) <= g.pixelRangeAgainst(t) + FightRules.staticCoverMarginTiles * 32.0))
    val coveredChase = Micro.Targeting.CannonDiscipline.coveredChase(
      Protoss.Dragoon(u),
      targetCovered,
      advantaged)
    base.copy(
    safe        = u.battle.exists(! _.enemy.canAttackIfVisible(u)),
    // Cluster-level contact: no enemy within firing range plus margin of ANY
    // squad unit means the fight is over - disengage unconditionally and
    // reform instead of milling around scattered. Falls back to the lone
    // unit when it has no squad.
    outOfContact = ! u.squad.map(_.units).getOrElse(Seq(u)).exists(_.canAnyEnemyAttackUsWithMargin(FightRules.contactMarginTiles)),
    detonated   = u.unitClass.suicides && u.matchups.targetsInRange.exists(_.canAttack(u)),
    hugTank     = ! u.flying && u.agent.ride.isEmpty && With.enemies.exists(_.isTerran) && u.matchups.targetsInRange.exists(t => Terran.SiegeTankSieged(t) && t.visible && t.canAttack(u)),
    archon      = Protoss.Archon(u) && u.matchups.targetsInRange.exists(_.unitClass.attacksOrCastsOrDetectsOrTransports),
    coverFire   = u.unitClass.supportsAnchor && u.combatAllies.exists(ally => ! ally.loaded && ally.unitClass.isAnchor && u.matchups.threatDeepest.exists(enemy => u.canAttack(enemy) && ally.canAttack(enemy) && enemy.pixelsToGetInRange(ally) <= Math.min(32 * 8, 16 + u.pixelsToGetInRange(enemy)) && u.pixelDistanceEdge(ally) < 32 * 10)),
    berzerk     = With.frame < Minutes(6)() && u.isAny(Protoss.Zealot, IsSlowling) && ! u.team.exists(_.catchesGround) && u.matchups.threatDeepest.exists(td => Terran.Vulture(td) && td.matchups.targetNearest.exists(tn => td.pixelsToGetInRange(tn) < 32 && tn.unitClass == u.unitClass)),
    // Outgunned under cover: an enemy static that can already hit us, local
    // warriors outnumbering ours, and no reach edge over the nearest one -
    // standing in trades the hull for the cover's DPS (BetaStar: 1 goon
    // into 2 goons under cannons). Range advantage still fights.
    staticOutgunned = staticCovered(u) && locallyOutnumbered(u) && ! outrangesNearest(u),
    // Sunken trap: a blade inside the colony's reach cannot trade with
    // it at all - the pack math above needs outnumbering, but a solo
    // hull dies the same, so it walks home instead of planting volleys
    // against masonry (PvZ KiteHold/March flap till death). Only under
    // mobile cover: a lone colony stands to be chewed, not fled.
    sunkenTrap = FightRules.sunkenTrap(
      u.unitClass.melee,
      sunkenNear(u),
      u.matchups.threatsInRange.exists(t => ! t.unitClass.isStaticDefense)),
    // Cannon keep-off (owner order, BetaStar grind): a dragoon inside
    // a live Cannon's wound-scaled reach walks out instead of planting
    // volleys into an outranging gun - an advantaged line grinds
    // instead, the same +50% that owns the cannon pick. The Sunken
    // keep-off below owns the same frames in PvZ: twelve tiles off a
    // live colony without a +100% local edge, whatever the mirror says.
    sunkenKeepOff = sunkenKeep,
    cannonKeepOff = cannonKeep,
    coveredChase = coveredChase,
    // Pressing blades draft the guns (owner order): a zealot already
    // fighting means the line is in it - every Dragoon spends its
    // volley instead of dressing through the pack's fight. Never into
    // an outranging gun and never into covered ground without +50%:
    // the keep-off and the covered chase above own those frames, so
    // the draft reads their verdict instead of re-voting it. Same for
    // the Sunken band: the draft never re-votes that either.
    zealotPress = Protoss.Dragoon(u) && ! cannonKeep && ! coveredChase && ! sunkenKeep && bladesPressing(u),
    // Wall contact (owner order, BetaStar wall grind): a mission dragoon
    // with a hittable warrior in range votes to answer it - the mission
    // writes that designation, so the vote upgrades instead of flapping
    // against it. cannotFight still outranks it above, like every
    // enthusiasm.
    wallContact = Protoss.Dragoon(u) && Micro.Targeting.ProtossWallIn.active() &&
      u.matchups.targetsInRange.exists(t => t.alive && t.unitClass.isWarrior && u.canAttack(t)))
  }

  /** A zealot of our squad already fighting: designated victim or live contact. */
  private def bladesPressing(u: FriendlyUnitInfo): Boolean =
    u.squad.exists(squad => squad.units.exists(z =>
      z.alive && z != u && Protoss.Zealot(z) &&
        (z.agent.toAttack.isDefined || z.matchups.engagedUpon || z.matchups.engagingOn)))

  private def staticCovered(u: FriendlyUnitInfo): Boolean =
    u.unitClass.isWarrior && ! u.flying && u.matchups.enemies.exists(e =>
      e.alive && e.likelyStillThere && e.unitClass.isStaticDefense && e.canAttack(u) &&
      ! Micro.Targeting.StaticPower.unpowered(e.isEnemy, e.unitClass.isBuilding, e.unitClass.isProtoss, e.powered) &&
      u.pixelDistanceEdge(e) <= e.pixelRangeAgainst(u) + FightRules.staticCoverMarginTiles * 32.0)

  /** Nearest live Sunken that can hit us, in tiles - the trap the blade walks home from. */
  private def sunkenNear(u: FriendlyUnitInfo): Double =
    Maff.minBy(u.matchups.enemies.view.filter(e =>
      e.alive && e.likelyStillThere && Zerg.SunkenColony(e) && e.canAttack(u)))(
      u.pixelDistanceEdge(_)).map(u.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)

  /** Nearest live Sunken Colony, in tiles - the gun the weak line keeps
    * off. Hittable or not: the twelve-tile approach ban owns the walk
    * up, not just the trade, so out-of-range masonry counts too. */
  private def sunkenColonyNear(u: FriendlyUnitInfo): Double =
    Maff.minBy(u.matchups.enemies.view.filter(e =>
      e.alive && e.likelyStillThere && Zerg.SunkenColony(e)))(
      u.pixelDistanceEdge(_)).map(u.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)

  /** Nearest live Cannon that can hit us, in tiles - the gun the dragoon walks out of. */
  private def cannonNear(u: FriendlyUnitInfo): Double =
    Maff.minBy(u.matchups.enemies.view.filter(e =>
      e.alive && e.likelyStillThere && Protoss.PhotonCannon(e) && e.canAttack(u) &&
      ! Micro.Targeting.StaticPower.unpowered(e.isEnemy, e.unitClass.isBuilding, e.unitClass.isProtoss, e.powered)))(
      u.pixelDistanceEdge(_)).map(u.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)

  private def locallyOutnumbered(u: FriendlyUnitInfo): Boolean = {
    // allies excludes self by construction, so the hull counts itself.
    val foes = u.matchups.threats.count(t => t.alive && t.unitClass.isWarrior && t.canAttack(u))
    val ours = u.matchups.allies.count(a => a.alive && a.unitClass.isWarrior) + 1
    foes > ours
  }

  private def outrangesNearest(u: FriendlyUnitInfo): Boolean =
    Maff.minBy(u.matchups.threats.view.filter(t => t.alive && t.unitClass.isWarrior && t.canAttack(u)))(
      u.pixelDistanceEdge(_)).exists(foe =>
      u.pixelRangeAgainst(foe) > foe.pixelRangeAgainst(u))

  private def cloakFacts(u: FriendlyUnitInfo, base: FightFacts): FightFacts = base.copy(
    cloaked     = u.effectivelyCloaked && u.isAny(Terran.Wraith, Protoss.DarkTemplar) && ( ! Terran.Wraith(u) || u.energy > 10),
    cloakable   = Terran.Wraith(u) && Terran.WraithCloak() && u.energy >= 50 && u.matchups.groupVs.detectors.isEmpty,
    lurking     = Zerg.Lurker(u) && u.matchups.groupVs.detectors.isEmpty,
    towers      = With.frame < Minutes(8)() && u.matchups.allies.exists(a => a.unitClass.isBuilding && a.unitClass.canAttack && (a.matchups.targetNearest.exists(t => u.canAttack(t) && a.inRangeToAttack(t)) || a.matchups.threatNearest.exists(t => u.canAttack(t) && t.canAttack(a) && t.framesToGetInRange(a) <= u.framesToGetInRange(a) && ((t.tileDistanceEdge(a) < 6) || t.inRangeToAttack(a))))),
    scourge     = u.flying && With.enemies.exists(_.isZerg) && u.matchups.groupVs.has(Zerg.Scourge) && u.matchups.threats.exists(t => Zerg.Scourge(t) && t.pixelDistanceEdge(u) < 128 && t.matchups.threatsInRange.map(_.damageOnNextHitAgainst(t)).sum < t.hitPoints))

  private def ordnanceFacts(u: FriendlyUnitInfo, base: FightFacts): FightFacts = base.copy(
    scarabless  = Protoss.Reaver(u) && u.scarabs == 0 && ! u.trainee.exists(_.remainingCompletionFrames < Math.max(u.matchups.framesOfSafety, u.cooldownLeft)),
    birdless    = Protoss.Carrier(u) && ! u.interceptors.exists(_.complete),
    noEnergy    = ! u.canAttack && u.energyMax > 0 && u.unitClass.spells.forall(s => s.energyCost > u.energy || ! With.self.hasTech(s)),
    disrupted   = ! u.flying && u.underDisruptionWeb && u.matchups.groupVs.canAttack(u),
    bideSiege   = Terran.SiegeTankUnsieged(u) && ! With.blackboard.wantToAttack() && ! With.self.hasTech(Terran.SiegeMode) && u.matchups.groupVs.has(Protoss.Dragoon) && With.units.ours.exists(_.techProducing.contains(Terran.SiegeMode)) && u.alliesBattle.exists(a => Terran.Bunker(a) && a.complete),
    carrierVuln = Protoss.Carrier(u) && u.matchups.threats.exists(t => ! t.flying && t.pixelsToGetInRange(u) < 32))

  private def errandsFacts(u: FriendlyUnitInfo, base: FightFacts): FightFacts = base.copy(
    raze        = ((IsTank(u) && Terran.SiegeMode()) || u.isAny(Protoss.Reaver, Zerg.Guardian)) && u.matchups.threats.forall(t => t.unitClass.isWorker || t.unitClass.isBuilding),
    miners      = ! u.isAny(IsWorker, Protoss.Carrier) && u.canAttack && u.battle.exists(_.us.minersThreatened) && u.presumptiveTarget.exists(t => t.isEnemyOf(u) && t.matchups.threateningMiners),
    reave       = Protoss.Reaver(u) && u.scarabs > 0 && u.agent.ride.isDefined && u.confidence01 > 0.45 - Maff.or0(0.05, u.loaded) - Maff.or0(0.1, Protoss.ShuttleSpeed()) && u.matchups.threatNearest.exists(t => u.canAttack(t) && t.speedApproaching(u) > Protoss.Reaver.topSpeed) && (u.matchups.framesOfSafety >= ?(u.loaded, 30, 0) && (u.loaded || u.cooldownLeft <= 31)),
    energized   = u.unitClass.maxShields > 20
      && With.frame < Minutes(10)()
      && u.alliesBattle.exists(ally =>
        Protoss.ShieldBattery(ally)
        && ally.complete
        && ally.energy > 20
        && ally.pixelDistanceEdge(u, u.presumptiveTarget.map(u.pixelToFireAtSimple).getOrElse(u.pixel)) < 72))

  private def applyEstimation(unit: FriendlyUnitInfo): Unit = {
    unit.squad.flatMap(_.battlePosture) match {
      case Some(posture) =>
        // The cluster already voted from these same sims: SquadAttack feeds
        // the fighting fraction and the penalized advantage into
        // ClusterPosture.next, so re-asking each sim here would only
        // re-split the vote it just settled. Obey the posture instead.
        // Explicit rules above (commitments first) already spoke for units
        // with their own orders; this fallback serves the line.
        val fight = ClusterPosture.advances(posture)
        unit.agent.decideFight(fight, ?(fight, "Posture", "PostureHold"))
      case None =>
        if (unit.combatForecast.isEmpty) {
          // Important for things which care about unit willingness to trot around
          unit.agent.decideFight(true, "")
        } else {
          val simFight = unit.combatForecast.get.judgement.get.unitShouldFight(unit)
          // Slowlot press (owner order, DragZeal): the shared NoRetreat
          // read - a dragoon with only slowlots on the field presses
          // instead of withdrawing. Same kernel the bus arms below, so
          // the technique vote and the bus never disagree about it.
          val pressSlowlot = NoRetreat.dragoonPressesSlowlot(unit)
          val fight = simFight || pressSlowlot
          unit.agent.decideFight(fight, if (pressSlowlot && ! simFight) "PressSlowlot" else ?(simFight, "Yes", "No"))
        }
    }
  }
}
