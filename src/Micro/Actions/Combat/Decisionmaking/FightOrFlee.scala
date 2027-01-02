
package Micro.Actions.Combat.Decisionmaking

import Information.Battles.Types.RetreatPenalties
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Action
import Micro.Actions.Basic.WorkerCombatSupport
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.?
import Utilities.Latch
import Utilities.Time.Minutes
import Utilities.UnitFilters.{IsSlowling, IsTank, IsWarrior, IsWorker}

object FightOrFlee extends Action {

  val Reave = "Reave"

  override def allowed(unit: FriendlyUnitInfo): Boolean = unit.canMove

  //noinspection NameBooleanParameters
  override def perform(u: FriendlyUnitInfo): Unit = {

    var decision: Option[Boolean] = None

    // Re-engagement gate (owner order 2027-01-02): a hull whose
    // last frame ran Flee does not take a true-decide (attack
    // again) until its local combatEval reads past the
    // crushing line - the Retreat<->Approach zero-swing cycle
    // (trace f12111-12182) came from per-frame true-decides
    // (WorkerGuard/MeleeParity) flipping retreating zealots
    // back into fire alone. False-decides (retreat keeps) and
    // committed stands (CantFlee/Static/Committed, decided
    // before any gate could read) are untouched: those hulls
    // are not free to retreat in the first place.
    val wasRetreating = wasRetreatingApplies(
      lastIsFlee = u.agent.combat.lastFrameTechnique == Techniques.Flee,
      lastIsWalk = u.agent.combat.lastFrameTechnique == Techniques.Walk,
      hardHold = RetreatExceptions.hardRetreatHold(u))
    val reengageBlocked = ! reengageAllowedGlobal(u.combatEvalGlobal(), wasRetreating)

    def decide(shouldEngage: Boolean, description: String, condition: () => Boolean): Unit = {
      if (decision.isEmpty && condition()) {
        if (shouldEngage && reengageBlocked && ! gateExempt(description)) {
          // suppressed: hull keeps retreating this frame (no
          // decision recorded; later false-decides may still
          // own it, estimation falls through otherwise)
        } else {
          decision = Some(shouldEngage)
          u.agent.fightReason = description
        }
      }
    }

    val berzerkCutoff = Minutes(6)()

    // A unit with no weapon and no spells can contribute nothing by engaging:
    // never let it pick the Fight technique (it would approach enemies it
    // cannot harm and flip-flop with Walk). It still follows the army via
    // Walk and still runs away via Flee - only the engage path is closed.
    decide(false, "Pacifist", () => ! u.canAttack && ! u.unitClass.castsSpells)
    decide(false, "CantFight",  () => ! u.intent.canFight)
    decide(true,  "CantFlee",   () => ! u.intent.canFlee)
    decide(true,  "Static",     () => ! u.canMove)
    decide(true,  "Committed",  () => u.agent.commit)
    // Rich-army no-retreat (owner order 2026-12-25, HaoPan trace:
    // 199 supply / 2000+ minerals and the army still retreated):
    // at 190+ supply and 1200+ minerals no unit retreats, for any
    // reason - this decide sits above every false decide below
    // (Scarabless/Birdless/Disrupted/CarrierVuln/Scourge), which
    // is where the old RichHold (scale == 0, further down) lost.
    // Combat's technique layer reads the same seam: no Flee
    // selection, no retreat latch, no Fallback stepping.
    decide(true,  "RichArmyHold", () => Superiority.richArmyHold(u))
    // No-retreat crush (owner order 2026-12-29, review fix): both
    // reliability reads at 700+ with the combat floor - local
    // sims do not talk a measured crush out of its fights. Sits
    // beside RichArmyHold ABOVE the false decides (Scarabless/
    // Birdless/...): below them, a scarabless reaver still left
    // a crushing army to reload and "retreat off entirely" was
    // false. holdsGround carries the same seam into the retreat
    // latch and squad propagation.
    decide(true,  "CrushHold",  () => Superiority.crushHold(u))
    decide(true,  "CrushingEvalHold", () => RetreatExceptions.crushingEvalHold(u))
    // Absolute no-retreat (owner order 2026-12-31): display
    // ASU 800+ - the foe is beaten by measure, retreat is off
    // entirely, including when reliability reads collapse to
    // even-100 on the dark foe (the hole this closes).
    decide(true,  "AbsoluteNoRetreat", () => Superiority.neverRetreat)
    decide(true,  "AbsoluteSuperiority", () => Superiority.absoluteSuperiority)
    // PvT no-siege hold (owner order 2026-12-31): Terran,
    // ASU 110+, eval 0.8+, healthy hull, no sieged tank
    // standing - press, never retreat (roster in
    // RetreatExceptions).
    decide(true,  "PvTNoSiegeHold", () => RetreatExceptions.pvtNoSiegeHold(u))
    decide(true,  "PvTHealthyDragoonHold", () => RetreatExceptions.pvtHealthyDragoonHold(u))
    decide(true,  "StaticCommit", () => committedToStatic(u))
    decide(true,  "SuicideVsBuilding", () => suicideVsBuilding(u))
    decide(true,  "YOLO",       () => With.yolo.active && IsWarrior(u))
    decide(true,  "Irradiated", () => u.painfullyIrradiated)
    decide(true,  "Safe",       () => u.battle.exists( ! _.enemy.canAttackIfVisible(u)))
    decide(true,  "Detonated",  () => u.unitClass.suicides && u.matchups.targetsInRange.exists(_.canAttack(u)))
    decide(true,  "HugTank",    () => ! u.flying && u.agent.ride.isEmpty && With.enemies.exists(_.isTerran) && u.matchups.targetsInRange.exists(t => Terran.SiegeTankSieged(t) && t.visible && t.canAttack(u)))
    decide(true,  "Archon",     () => Protoss.Archon(u) && u.matchups.targetsInRange.exists(_.unitClass.attacksOrCastsOrDetectsOrTransports))
    decide(true,  "CoverFire",  () => u.unitClass.supportsAnchor && u.combatAllies.exists(ally => ! ally.loaded && ally.unitClass.isAnchor && u.matchups.threatDeepest.exists(enemy => u.canAttack(enemy) && ally.canAttack(enemy) && enemy.pixelsToGetInRange(ally) <= Math.min(32 * 8, 16 + u.pixelsToGetInRange(enemy)) && u.pixelDistanceEdge(ally) < 32 * 10)))
    // Cover-fire hold (owner order 2026-12-31): ready and
    // healthy beside our own defense building - the hull
    // fights for the building instead of cycling retreats
    // around it (BetaStar trace f8448). Roster: RetreatExceptions.
    decide(true,  "CoverFireHold", () => RetreatExceptions.coverFireHold(u))
    decide(true,  "Berzerk",    () => With.frame < berzerkCutoff && u.isAny(Protoss.Zealot, IsSlowling) && ! u.team.exists(_.catchesGround) && u.matchups.threatDeepest.exists(td => Terran.Vulture(td) && td.matchups.targetNearest.exists(tn => td.pixelsToGetInRange(tn) < 32 && tn.unitClass == u.unitClass)))
    decide(true,  "Cloaked",    () => u.effectivelyCloaked && u.isAny(Terran.Wraith, Protoss.DarkTemplar) && ( ! Terran.Wraith(u) || u.energy > 10))
    decide(true,  "Cloakable",  () => Terran.Wraith(u) && Terran.WraithCloak() && u.energy >= 50  && u.matchups.groupVs.detectors.isEmpty)
    decide(true,  "Lurking",    () => Zerg.Lurker(u)                                              && u.matchups.groupVs.detectors.isEmpty)
    decide(true,  "Towers",     () => With.frame < Minutes(8)() && u.matchups.allies.exists(a => a.unitClass.isBuilding && a.unitClass.canAttack && (a.matchups.targetNearest.exists(t => u.canAttack(t) && a.inRangeToAttack(t)) || a.matchups.threatNearest.exists(t => u.canAttack(t) && t.canAttack(a) && t.framesToGetInRange(a) <= u.framesToGetInRange(a) && ((t.pixelDistanceEdge(a) < 6 * 32) || t.inRangeToAttack(a))))))
    decide(false, "Scourge",    () => u.flying && With.enemies.exists(_.isZerg) && u.matchups.groupVs.has(Zerg.Scourge) && u.matchups.threats.exists(t => Zerg.Scourge(t) && t.pixelDistanceEdge(u) < 128 && t.matchups.threatsInRange.map(_.damageOnNextHitAgainst(t)).sum < t.hitPoints))
    decide(false, "Scarabless", () => Protoss.Reaver(u) && u.scarabs == 0 && ! u.trainee.exists(_.remainingCompletionFrames < Math.max(u.matchups.framesOfSafety, u.cooldownLeft)))
    decide(false, "Birdless",   () => Protoss.Carrier(u) && ! u.interceptors.exists(_.complete))
    decide(false, "NoEnergy",   () => ! u.canAttack && u.energyMax > 0 && u.unitClass.spells.forall(s => s.energyCost > u.energy || ! With.self.hasTech(s)))
    decide(false, "Disrupted",  () => ! u.flying && u.underDisruptionWeb && u.matchups.groupVs.canAttack(u))
    decide(false, "BideSiege",  () => Terran.SiegeTankUnsieged(u) && ! With.blackboard.wantToAttack()  && ! With.self.hasTech(Terran.SiegeMode) && u.matchups.groupVs.has(Protoss.Dragoon) && With.units.ours.exists(_.techProducing.contains(Terran.SiegeMode)) && u.alliesBattle.exists(a => Terran.Bunker(a) && a.complete))
    decide(false, "CarrierVuln",() => Protoss.Carrier(u) && u.matchups.threats.exists(t => ! t.flying &&
      Micro.Actions.Protoss.BeCarrier.carrierVulnApplies(
        isCarrier = true,
        pixelsToGetInRange = t.pixelsToGetInRange(u),
        woundBonusTiles = u.woundPercentBonus(0.0, 11.0))))
    decide(true,  "Raze",       () => ((IsTank(u) && Terran.SiegeMode()) || u.isAny(Protoss.Reaver, Zerg.Guardian)) && u.matchups.threats.forall(t => t.isWorker || t.unitClass.isBuilding))
    decide(true,  "Miners",     () => ! u.isAny(IsWorker, Protoss.Carrier) && u.canAttack && u.battle.exists(_.us.minersThreatened) && u.presumptiveTarget.exists(t => t.isEnemyOf(u) && t.matchups.threateningMiners))
    decide(true,  Reave,        () => Protoss.Reaver(u) && u.scarabs > 0 && u.agent.ride.isDefined && u.confidence01 > 0.45 - Maff.or0(0.05, u.loaded) - Maff.or0(0.1, Protoss.ShuttleSpeed()) && u.matchups.threatNearest.exists(t => u.canAttack(t) && t.speedApproaching(u) > Protoss.Reaver.topSpeed) && (u.matchups.framesOfSafety >= ?(u.loaded, 30, 0) && (u.loaded || u.cooldownLeft <= 31)))

    decide(true,  "Energized",  () =>
      u.unitClass.maxShields > 20
      && With.frame < Minutes(10)()
      && u.alliesBattle.exists(ally =>
        Protoss.ShieldBattery(ally)
        && ally.complete
        && ally.energy > 20
        && ally.pixelDistanceEdge(u, u.presumptiveTarget.map(u.pixelToFireAtSimple).getOrElse(u.pixel)) < 72))

    // Reaver hold (owner order 2026-12-23): a healthy-shield Reaver
    // beside our warriors with no enemy ground unit (statics aside)
    // within fifteen tiles stands and shells instead of chaining
    // retreats home. Scarabless reavers already decided false
    // above and still go reload.
    decide(true,  "ReaverHold", () => reaverHold(u))

    // Reaver backline (owner order 2026-12-24): a healthy, loaded
    // Reaver sitting BEHIND the squad centroid (farther from the
    // enemy main than the centroid is) is out of the fight - taking
    // the retreat order there only drags the pack backward. It
    // keeps shelling instead. Combat's Fallback transition reads
    // the same seam (reaverBackline) so no side door pulls it out.
    decide(true,  "ReaverBackline", () => reaverBackline(u))

    // Reaver ready (owner order 2026-12-28): a fully healthy
    // Reaver with its scarab cycle ready, shoulder-to-shoulder
    // with a friendly warrior (within one tile) and NOT the
    // foremost hull toward the enemy attacks instead of cycling
    // Settle/Push/Retreat (trace f15905-15953 ReloadScarabs
    // flicker). Stricter sibling of ReaverBackline: wound==0
    // (not <=17), cooldown==0 (not <=5), ally within 1 tile
    // (not 4), local front position (not centroid-vs-enemy-main).
    // Combat's Fallback guard and retreat latch read the same
    // seam. Scarabless already decided false above.
    decide(true,  "ReaverReady", () => reaverReady(u))

    // Reaver stand (owner order 2026-12-29, BetaStar trace
    // GAME_BFD717E5): a near-whole, ready Reaver that nothing is
    // shooting at and no enemy weapon reaches, with a friendly
    // combat unit within one tile, does not retreat - even as
    // the foremost hull (ReaverReady's frontness term stood it
    // down, judgment fled, Retreat hailed the shuttle and the
    // gun left the fight as cargo while the shuttle Hover/Parked
    // far off). Sits below ReaverReady: stricter safety terms,
    // looser shield/frontness terms. Scarabless already decided
    // false above.
    decide(true,  "ReaverStand", () => reaverStand(u))

    // Rich-army hold (owner order 2026-12-23): at the no-retreat
    // resource lines the army stands and fights (scale 0 in
    // JudgmentModifiers; this decide takes the hull-level half).
    decide(true,  "RichHold",   () => Information.Battles.Types.JudgmentModifiers.retreatScale(With.self.supplyUsed200, With.self.minerals) == 0.0)

    // Home last line (owner order 2026-12-25, Crona trace f7227+:
    // zealots in our own base trading DuelCommit <-> Retreat while
    // the lings walked in): in PvZ with fewer than eight combat
    // units the army AT home is the only line of defense - a hull
    // at 30+ HP within fifteen ground tiles of main stands and
    // fights instead of retreating through the base it guards.
    // Sits before SquadRetreatFollow/BaseHug below (the follow-our-
    // dragoons-out reads lose at home) and overrides the Combat
    // retreat latch like the static commit (homeLastLine seam).
    decide(true,  "HomeLastLine", () => homeLastLine(u))

    // Worker guard (owner order 2026-12-29, GAME_D9280E88
    // f4219-4607: zealots oscillated Push<->Retreat beside a
    // fighting mineral line while lings killed the miners):
    // a zealot with fighting workers (above the worker fight
    // floor, inside a battle) within twenty tiles does not
    // retreat - it stands with the line it is defending and
    // hit-and-runs (ZealotKiteAway) instead of abandoning the
    // miners mid-fight. Sits beside HomeLastLine, above
    // TooHurtToFight: even a hurt zealot guards here, through
    // the kite leg, not the trade. holdsGround carries the
    // same seam into the retreat latch and propagation.
    decide(true,  "WorkerGuard", () => workerGuard(u))

    // Worker swarm (owner order 2026-12-30, Steamhammer trace
    // GAME_0777D1F9: 21 gas workers at f7663 went Fight/Retreat
    // and stood taking ling hits - judgment skim reads workers
    // near-worthless, so unsupported miners always fled token
    // presence): healthy workers at better than two-to-one over
    // enemy combat units in their battle fight instead - the
    // swarm IS the support, no warrior anchor required. Kernel:
    // WorkerCombatSupport.swarmApplies. Roster: RetreatExceptions.
    decide(true,  "WorkerSwarm", () => WorkerCombatSupport.swarm(u))

    // Reaver guard (owner order 2026-12-29): in PvP/PvZ a ground
    // warrior inside five tiles of a friendly Reaver, with no
    // friendly shuttle within ten tiles, does not retreat - the
    // Reaver is the pack's center unit and its escorts defend it
    // in place (hit-and-run legs like ZealotKiteAway still own
    // the step-off; only the retreat verdict is forbidden).
    // With a shuttle near, the Reaver's own escape doctrine
    // stands and escorts may fall back. holdsGround carries the
    // same seam into the latch and propagation.
    decide(true,  "ReaverGuard", () => reaverGuard(u))

    // Baseless hold (owner order 2026-12-29, EriWave2 UMS
    // endgame restored): holding no base anywhere, past the
    // opening ten seconds, with nothing in weapon range - the
    // hull holds instead of withdrawing (on a baseless duel map
    // a retreat loses the scenario outright; the judgment-scale
    // sibling in JudgmentModifiers.baselessRetreatScale only
    // dampens bars). Sits beside WorkerGuard/ReaverGuard, above
    // TooHurtToFight; holdsGround carries the same seam into
    // the latch and propagation above.
    decide(true,  "BaselessHold", () => baselessHold(u))

    // PvZ base guard (owner order 2026-12-30): a Zerg closer
    // than six tiles to any of our buildings - the defense is
    // at the base line, never a retreat through the mineral
    // line being guarded. Roster: RetreatExceptions.
    decide(true,  "PvZBaseGuard", () => RetreatExceptions.pvzBaseGuard(u))

    // PvT natural tank guard (owner order 2026-12-30): with
    // more than ten combat units, a Siege Tank inside eighteen
    // tiles of our natural choke is shelling the expansion
    // itself - the line stands and answers. Roster:
    // RetreatExceptions.
    decide(true,  "PvTNaturalTankGuard", () => RetreatExceptions.pvtNaturalTankGuard(u))

    // Strong advance (owner order 2026-12-30): 15+ combat
    // units at ASU > 300, farther than twelve tiles from any
    // enemy ground-defense building - no retreat in the open
    // field; the army that strong does not march home from
    // token local flips. Roster: RetreatExceptions.
    decide(true,  "StrongAdvanceHold", () => RetreatExceptions.strongAdvanceHold(u))

    // Too hurt to trade (owner order 2026-12-23): below the race
    // floor the warrior stands down instead of feeding the fight.
    decide(false, "TooHurtToFight", () => tooHurtToFight(
      isWarrior = u.unitClass.isWarrior,
      totalHealth = u.totalHealth,
      enemyIsProtoss = With.enemies.exists(_.isProtoss),
      enemyIsZerg = With.enemies.exists(_.isZerg)))


    // PvP far withdraw (owner order 2026-12-24, RetreatPenalties):
    // weak army (ASU <= 110) this far from main does not trade -
    // it leaves. Sits after the hard gates (static commit,
    // suicide-vs-building, reaver holds above still win) and
    // before the parity/kite stands below.
    decide(false, "PvpFarWithdraw", () => {
      // Total main read (review fix): ourMain throws on baseless
      // maps; eager distance evaluation aborted UMS performs.
      // Absolute block (owner order 2026-12-31): at board ASU
      // 400+ with twenty combat units the withdraw never fires
      // (BetaStar trace f18444: board 1000 after the foe went
      // dark - reliable collapses to even-100 exactly then).
      if ( ! u.unitClass.isWarrior || ! With.enemies.exists(_.isProtoss)) false
      else if (RetreatPenalties.pvpFarWithdrawBlockedApplies(
          Information.Battles.Army.strengthUnits, PvZFightGate.combatUnits,
          Information.Battles.Army.rememberedPeakFoeUnits)) false
      else With.geography.mainBaseOrBuilding.exists(main =>
        RetreatPenalties.pvpFarWithdrawApplies(
          enemyIsProtoss = true,
          armyStrengthUnits = Information.Battles.Army.strengthUnitsReliable,
          distToMainTiles = u.tile.groundTiles(main.heart.center).toDouble))
    })

    // Melee parity stand (owner order 2026-12-24): a melee warrior
    // whose local enemies are melee at near parity (at most one
    // extra) fights the straight trade instead of judgment-
    // retreating into a split loss (UMS 2Zeal_v_LingUp: 2v3
    // upgraded lings, both zealots drained alone in retreat).
    if (u.unitClass.isWarrior && u.unitClass.melee && Debugging.Probe.on("MeleeParity")) {
      val friendly = friendlyMeleeCount(u)
      val enemy = enemyMeleeCount(u)
      Debugging.Probe.note("MeleeParity", u.id,
        s"squad=${u.squad.map(s => s.toString + " units=" + s.units.size + " targets=" + s.targets.map(_.size).getOrElse(-1)).getOrElse("none")} f=$friendly e=$enemy applies=${meleeStandApplies(isMeleeWarrior = true, friendly, enemy)}")
    }
    decide(true,  "MeleeParity", () => u.unitClass.isWarrior && u.unitClass.melee
      && meleeStandApplies(isMeleeWarrior = true, friendlyMelee = friendlyMeleeCount(u), enemyMelee = enemyMeleeCount(u)))

    // Dragoon kite (owner order 2026-12-24): a dragoon outranging
    // its deepest threat by a full tile keeps the Reposition kite
    // cycle instead of judgment-fleeing into a faster army
    // (UMS 3Drag_v_HydraUpg: fleeing dragoons get caught).
    decide(true,  "DragoonKite", () => Protoss.Dragoon(u)
      && u.matchups.threatDeepest.exists(threat => dragoonKiteApplies(isDragoon = true,
        rangeAdvantageTiles = (u.pixelRangeAgainst(threat) - threat.pixelRangeAgainst(u)) * Maff.inv32)))

    // Squad choke retreat (owner order 2026-12-25, PvP choke deaths:
    // back units kept fighting while front units blocked and died
    // in the lane): in PvP, with the squad centroid inside ten
    // tiles of a choke center, ONE warrior already fleeing takes
    // the whole squad out - a stacked lane cannot shoot past its
    // own retreating front. The Excuse technique was considered
    // and rejected here: it has no execution branch of its own in
    // this tree (shouldRetreat routes it to Retreat), so a squad
    // verdict is the same behavior through one decider (rule 23).
    // HomeLastLine above is PvZ-only and still wins at home.
    decide(false, "SquadChokeRetreat", () => squadChokeRetreat(u))

    // Squad retreat follow (owner order 2026-12-24): when every
    // ranged warrior in this squad is already in the Flee
    // technique, the melee followers leave with them instead of
    // fighting on stranded (zealot DuelCommit/Engage flicker
    // while its dragoons withdrew). Fallback potshot steps are
    // not retreats - only the Flee technique counts, so a kiting
    // dragoon does not drag its zealots around.
    decide(false, "SquadRetreatFollow", () => squadRetreatFollow(u))

    // Base anchor: far from the main base with a small weak army,
    // walk home instead of fighting at the choke.
    decide(false, "BaseHug", () => BaseHug.active && BaseHug.farFromAnchor(BaseHug.anchorDistanceTiles(u)))

    if (decision.isDefined) {
      u.agent.shouldFight = decision.get
    } else if (reengageBlocked) {
      // Gate-suppressed (review fix): estimation would re-approve
      // the attack the gate just refused (no-forecast default
      // true) - the hull keeps retreating this frame instead.
      u.agent.shouldFight = false
      u.agent.fightReason = "ReengageGate"
    } else {
      applyEstimation(u)
    }
    if (u.unitClass.isWarrior && u.unitClass.melee && Debugging.Probe.on("MeleeParity"))
      Debugging.Probe.note("MeleeParityVerdict", u.id, s"shouldFight=${u.agent.shouldFight} reason=${u.agent.fightReason}")
    if (With.configuration.debugging && With.configuration.logCombatForecasts) Debugging.CombatForecastDiagnostics.decision(u)
  }
  
  /** Fight HP floors (owner order 2026-12-23): below these total
    * health points a warrior stands down - 33 against Protoss,
    * 22 against Zerg. Non-warriors are Gather's supported() gate. */
  val fightHpVsProtoss: Int = 33
  val fightHpVsZerg: Int = 22

  /** Too-hurt kernel (pure flags for the suite). */
  def tooHurtToFight(isWarrior: Boolean, totalHealth: Int, enemyIsProtoss: Boolean, enemyIsZerg: Boolean): Boolean =
    isWarrior && ((enemyIsProtoss && totalHealth < fightHpVsProtoss) || (enemyIsZerg && totalHealth < fightHpVsZerg))

  /** Home-last-line lines (owner order 2026-12-25): combat-unit
    * ceiling, main-base radius in ground tiles, hull HP floor. */
  val homeLastLineMaxCombatUnits: Int = 8
  val homeLastLineMaxDistTiles: Double = 15.0
  val homeLastLineMinTotalHp: Int = 30

  /** Home-last-line kernel (pure flags for the suite): PvZ, a small
    * army (fewer than eight combat units - these hulls ARE the
    * defense), this close to main, healthy enough to trade. */
  def homeLastLineApplies(isWarrior: Boolean, enemyIsZerg: Boolean, combatUnits: Int, distToMainTiles: Double, totalHp: Int): Boolean =
    isWarrior && enemyIsZerg && combatUnits < homeLastLineMaxCombatUnits &&
      distToMainTiles <= homeLastLineMaxDistTiles && totalHp >= homeLastLineMinTotalHp

  /** Worker-guard band, in edge tiles (owner order 2026-12-29):
    * fighting miners this close to a zealot conscript it as
    * their guard - no retreat while they fight. */
  val workerGuardTiles: Double = 20.0

  /** Worker-guard kernel (pure tiles for the suite). */
  def workerGuardApplies(isZealot: Boolean, nearestFightingWorkerTiles: Double): Boolean =
    isZealot && nearestFightingWorkerTiles <= workerGuardTiles

  /** Worker-guard pack closure (pure sets for the suite, owner
    * order 2027-01-01): transitive closure of the seed zealots
    * over twenty-tile mate links - either the whole pack
    * answers or none of it does. */
  def workerGuardPackMembers(seedIds: Set[Int], links: Map[Int, Set[Int]]): Set[Int] = {
    var members = seedIds
    var frontier = seedIds
    while (frontier.nonEmpty) {
      val next = frontier.flatMap(id => links.getOrElse(id, Set.empty)) -- members
      members ++= next
      frontier = next
    }
    members
  }

  /** Worker-guard seam (shared with holdsGround): a "fighting
    * worker" is a live miner inside a battle that
    * WorkerCombatSupport.supported() actually endorses to
    * fight (review fix: the old alive+HP+battle pool conscripted
    * any zealot near any merely-present miner). Reads allies at
    * use time (rule 43): no stored flag to go stale. */
  private var workerGuardPackFrame: Int = Int.MinValue
  private var workerGuardPackMemo: Set[Int] = Set.empty

  /** Per-game memo reset (CherryVis.initialize seam, beside the
    * other frame memos): frame numbers restart every game. */
  def resetWorkerGuardMemo(): Unit = {
    workerGuardPackFrame = Int.MinValue
    workerGuardPackMemo = Set.empty
  }

  /**
   * Worker-guard seam (shared with holdsGround), pack-uniform
   * (owner order 2027-01-01, Steamhammer trace f9582: one scout
   * zealot qualified beside fighting workers and fought alone
   * 300 frames while the defense pack stood at its slots - it
   * died f9719): seeds are zealots inside the twenty-tile band
   * of a fighting worker (supported() endorsed, review fix
   * above); every zealot chained to a seed by twenty-tile mate
   * links guards with them - all stand or all fight. The pack
   * is computed once per frame (memo) from live reads.
   */
  def workerGuard(unit: FriendlyUnitInfo): Boolean =
    Protoss.Zealot(unit) && workerGuardPackIds.contains(unit.id)

  private def workerGuardPackIds: Set[Int] = {
    if (workerGuardPackFrame != With.frame) {
      // Stamp AFTER the scan (review fix 2027-01-02, mirror
      // RetreatExceptions.defenseStatics): an exception mid-scan
      // must not leave the frame stamped with a stale memo.
      val computed = computeWorkerGuardPack()
      workerGuardPackMemo = computed
      workerGuardPackFrame = With.frame
    }
    workerGuardPackMemo
  }

  private def computeWorkerGuardPack(): Set[Int] = {
    val fightingWorkers = With.units.ours.view
      .filter(w => w.alive && w.unitClass.isWorker && w.friendly.exists(f => f.battle.isDefined && WorkerCombatSupport.supported(f)))
      .toSeq
    if (fightingWorkers.isEmpty) return Set.empty

    val zealots = With.units.ours.view.filter(u => u.alive && Protoss.Zealot(u)).toSeq
    val seeds = zealots.view
      .filter(z => workerGuardApplies(
        isZealot = true,
        nearestFightingWorkerTiles = fightingWorkers
          .map(z.pixelDistanceEdge(_) * Maff.inv32)
          .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)))
      .map(_.id).toSet
    if (seeds.isEmpty) return Set.empty

    val links = zealots.map(z => z.id -> zealots.view
      .filter(o => o.id != z.id && z.pixelDistanceEdge(o) * Maff.inv32 <= workerGuardTiles)
      .map(_.id).toSet).toMap
    workerGuardPackMembers(seeds, links)
  }

  /** Reaver-guard band (owner order 2026-12-29): a ground
    * warrior this close to a friendly Reaver stands with it -
    * the Reaver is the pack's center and its escorts do not
    * peel off mid-fight. Strictly inside the band. */
  val reaverGuardTiles: Double = 5.0

  /** Shuttle-rescue radius, in edge tiles: with a shuttle this
    * close the Reaver keeps its own escape-by-shuttle doctrine
    * (Hop/boarding stays legal), so escorts may retreat. */
  val reaverGuardShuttleTiles: Double = 10.0

  /** Reaver-guard kernel (pure tiles/flags for the suite). */
  def reaverGuardApplies(eligible: Boolean, distToReaverTiles: Double, shuttleWithin10: Boolean): Boolean =
    eligible && distToReaverTiles < reaverGuardTiles && ! shuttleWithin10

  /** Reaver-guard seam (shared with holdsGround): PvP/PvZ only,
    * ground warriors only (the Reaver itself, DTs, workers and
    * flyers keep their own doctrines). Distance reads live
    * allies at use time - no stored flag. */
  def reaverGuard(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.unitClass.isWarrior || unit.unitClass.isWorker || unit.flying
      || Protoss.Reaver(unit) || Protoss.DarkTemplar(unit)) return false

    // Local race gate (review fix): the battle at hand is
    // Protoss/Zerg, not whatever the junkyard knows globally.
    if ( ! unit.matchups.enemies.exists(e => e.unitClass.isProtoss || e.unitClass.isZerg)) return false

    val allies = unit.matchups.allies
    // Ground anchor only (review fix): a loaded Reaver rides
    // its shuttle - escorts cluster on the shuttle, not on a
    // hull that is not on the field.
    val anchor = Maff.minBy(allies.view.filter(a => a.alive && Protoss.Reaver(a) && ! a.loaded))(
      a => a.pixelDistanceEdge(unit))
    val nearestReaverTiles = anchor.map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    // Shuttle rescue reads from the REAVER (review fix): the
    // doctrine is "a shuttle near the Reaver can lift it", not
    // near the escort.
    val shuttleNear = anchor.exists(reaver => allies.exists(a => a.alive && Protoss.Shuttle(a) &&
      reaver.pixelDistanceEdge(a) <= reaverGuardShuttleTiles * 32.0))
    reaverGuardApplies(eligible = true, distToReaverTiles = nearestReaverTiles, shuttleWithin10 = shuttleNear)
  }

  /** Ranged-race home line margin, in center tiles beyond the
    * main-choke distance (owner order 2026-12-28). */
  val homeLastLineMarginTiles: Double = 1.0

  /** Ranged home-last-line kernel (pure numbers for the suite):
    * PvP/PvT, the nearest enemy combat unit stands within the
    * main-choke distance from our main (plus the margin tile)
    * AND this hull itself stands inside that same line -
    * retreating from there concedes the base, so the hull stands.
    * Locality is part of the rule (review fix): a crippled scout
    * across the map does not get forced to fight because an enemy
    * poked our choke. No choke read (infinite distance) never
    * fires. Race-blind to army size and hull health by design:
    * the line is about WHERE everyone is, not the trade read. */
  def homeLastLineRangedApplies(isWarrior: Boolean, enemyIsProtossOrTerran: Boolean, unitDistToMainTiles: Double, nearestEnemyCombatToMainTiles: Double, mainChokeDistTiles: Double): Boolean =
    isWarrior && enemyIsProtossOrTerran && ! mainChokeDistTiles.isInfinity &&
      unitDistToMainTiles <= mainChokeDistTiles + homeLastLineMarginTiles &&
      nearestEnemyCombatToMainTiles <= mainChokeDistTiles + homeLastLineMarginTiles

  // Per-frame memo for the unit-independent half of the ranged
  // branch (review fix): the scan ran once per warrior per frame.
  private var homeLineMemoFrame: Int = Int.MinValue
  private var homeLineEnemyDist: Double = Double.PositiveInfinity
  private var homeLineChokeDist: Double = Double.PositiveInfinity

  private def homeLineDistances(mainHeart: Pixel): (Double, Double) = {
    if (homeLineMemoFrame != With.frame) {
      // Stamp after the scan (review fix, mirror above).
      val enemyDist = With.units.enemy.view
        .filter(e => e.alive && e.likelyStillThere && IsWarrior(e))
        .map(e => e.pixelDistanceCenter(mainHeart) * Maff.inv32)
        .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
      val chokeDist = Information.Geography.Chokes.mainChoke
        .map(choke => mainHeart.pixelDistance(choke.pixelCenter) * Maff.inv32)
        .getOrElse(Double.PositiveInfinity)
      homeLineEnemyDist = enemyDist
      homeLineChokeDist = chokeDist
      homeLineMemoFrame = With.frame
    }
    (homeLineEnemyDist, homeLineChokeDist)
  }

  /** Home-last-line seam (shared with Combat's retreat latch,
    * which it overrides like the static commit). Total accessor
    * (review fix): ourMain throws on baseless UMS maps (empty
    * minBy) and this seam evaluates every Combat frame - the
    * exception aborted every perform from frame 0. No main held
    * means no home line, full stop.
    *
    * Two branches under the one decide: the PvZ small-army line
    * (above) and the ranged-race choke line (owner order
    * 2026-12-28, PurpleWave early loss: the army retreated while
    * the enemy stood at our main choke - in PvP/PvT an enemy
    * combat unit that close to main forbids Retreat outright). */
  def homeLastLine(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.unitClass.isWarrior) return false

    val main = With.geography.mainBaseOrBuilding.getOrElse(return false)
    val distToMainTiles = unit.tile.groundTiles(main.heart.center).toDouble

    val vsZerg =
      With.enemies.exists(_.isZerg) && homeLastLineApplies(
        isWarrior = true,
        enemyIsZerg = true,
        combatUnits = With.units.countOurs(IsWarrior),
        distToMainTiles = distToMainTiles,
        totalHp = unit.totalHealth)

    val (enemyDistToMain, mainChokeDist) = homeLineDistances(main.heart.center)
    val vsRanged =
      With.enemies.exists(e => e.isProtoss || e.isTerran) && homeLastLineRangedApplies(
        isWarrior = true,
        enemyIsProtossOrTerran = true,
        unitDistToMainTiles = distToMainTiles,
        nearestEnemyCombatToMainTiles = enemyDistToMain,
        mainChokeDistTiles = mainChokeDist)

    vsZerg || vsRanged
  }

  /** Friendly-combat proximity line for the reaver hold, in edge tiles. */
  val reaverHoldFriendlyTiles: Double = 4.0

  /** Enemy-ground exclusion radius for the reaver hold, in edge tiles. */
  val reaverHoldEnemyTiles: Double = 15.0

  /** Reaver-hold kernel (pure flags for the suite; the seam guards
    * with Protoss.Reaver first so non-reavers never pay the scans):
    * shields whole, a friendly warrior within four tiles, and no
    * enemy ground unit (buildings excluded) within fifteen.
    * Air term (review fix M6): a mutalisk flock beside the Reaver
    * also breaks the hold - it cannot shoot up, and the ground-only
    * read decided(hold) under air it cannot answer. */
  // By-name distances (review fix): the seam passes matchup scans
  // that must not run at all once an earlier conjunct has failed - 
  // a wounded Reaver skipped both scans, a lonely one the enemy scan.
  def reaverHoldApplies(shieldsHealthy: Boolean, nearestFriendlyCombatTiles: => Double, nearestEnemyGroundTiles: => Double,
                        nearestEnemyAirTiles: => Double = Double.PositiveInfinity): Boolean =
    shieldsHealthy && nearestFriendlyCombatTiles <= reaverHoldFriendlyTiles && nearestEnemyGroundTiles > reaverHoldEnemyTiles &&
      nearestEnemyAirTiles > reaverHoldEnemyTiles

  /** Reaver-hold seam (shared with Combat's Fallback guard and
    * retreat latch, review fix: the latch/Fallback side doors
    * previously read Backline/Ready but not Hold, so a held
    * Reaver could still be latch-flipped to Flee). */
  def reaverHold(unit: FriendlyUnitInfo): Boolean =
    Protoss.Reaver(unit) && reaverHoldApplies(
      shieldsHealthy = unit.shieldHealthy,
      nearestFriendlyCombatTiles = nearestFriendlyCombatTiles(unit),
      nearestEnemyGroundTiles = nearestEnemyGroundTiles(unit),
      nearestEnemyAirTiles = nearestEnemyAirTiles(unit))

  /** Reaver-backline lines (owner order 2026-12-24). */
  val reaverBacklineMaxShieldWound: Int = 17
  val reaverBacklineMaxCooldown: Int = 5

  /** Reaver-backline kernel (pure numbers for the suite): healthy
    * shields, scarab essentially ready, and strictly behind the
    * squad centroid relative to the enemy main. */
  def reaverBacklineApplies(isReaver: Boolean, shieldWound: Int, cooldownLeft: Int,
                            reaverDistToEnemyBase: Double, centroidDistToEnemyBase: Double): Boolean =
    isReaver && shieldWound <= reaverBacklineMaxShieldWound && cooldownLeft <= reaverBacklineMaxCooldown &&
      reaverDistToEnemyBase > centroidDistToEnemyBase

  /** Reaver-ready lines (owner order 2026-12-28): fully healthy
    * means shields whole (wound zero), cycle exactly ready, and a
    * friendly warrior shoulder-to-shoulder within one tile. */
  val reaverReadyMaxShieldWound: Int = 0
  val reaverReadyAllyTiles: Double = 1.0

  /** Reaver-ready kernel (pure numbers for the suite): the hull
    * stands and shells when it is not the foremost friendly
    * combat unit toward the enemy (its nearest-enemy distance is
    * at least the closest ally's - ties hold the line together).
    *
    * Reaver mechanism matrix (review fix - six mechanisms, one
    * family): ReaverHold decide (shields whole, ally <=4t, no
    * enemy <=15t ground/air); ReaverBackline decide (wound<=17,
    * cd<=5, behind centroid vs enemy main); ReaverReady decide
    * (wound==0, cd==0, ally<=1t, not foremost - NOT a subset of
    * Backline, different geometry term); ReaverStand decide
    * (shields>=25, cd==0, ally<=1t, not attacked, no enemy weapon in
    * range - safety terms traded for Ready's frontness term);
    * ReaverAlwaysAttackInRange
    * (fires ready scarabs at hittable enemies <=7.9t even while
    * retreating, wound<=30); JudgmentModifiers retreat bonus
    * (wound<=15, cd==0, no >5-range enemy <=14t, battle scale).
    * Hard decides share Combat guards (Fallback + retreat latch
    * read Hold/Backline/Ready/Stand); soft scale and AAIR compose. */
  def reaverReadyApplies(isReaver: Boolean, shieldWound: Int, cooldownLeft: Int, hasScarabs: Boolean,
                         nearestFriendlyCombatTiles: Double, reaverDistToEnemyTiles: Double,
                         minFriendlyCombatDistToEnemyTiles: Double): Boolean =
    isReaver && hasScarabs && shieldWound <= reaverReadyMaxShieldWound && cooldownLeft == 0 &&
      nearestFriendlyCombatTiles <= reaverReadyAllyTiles &&
      reaverDistToEnemyTiles >= minFriendlyCombatDistToEnemyTiles

  /** Reaver-ready seam (shared with Combat's Fallback guard and
    * retreat latch). Local reads only: battle allies for the
    * shoulder-to-shoulder mate, tracked enemies for frontness.
    * Cheap gates first (review fix): wounded/cooling/scarabless
    * hulls - and reavers with no ally in reach - pay no enemy
    * scans at all. Frontness pool is hittable ground enemies
    * only (review fix): buildings, flyers and observers the
    * Reaver cannot trade with neither veto nor advance it. */
  def reaverReady(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Reaver(unit)) return false

    if (unit.shieldWound > reaverReadyMaxShieldWound || unit.cooldownLeft > 0 || unit.scarabs <= 0) return false

    val combatAllies = unit.matchups.allies.view
      .filter(a => a.alive && a.unitClass.isWarrior && a.id != unit.id)
      .toSeq
    val nearestAllyTiles = combatAllies
      .map(a => unit.pixelDistanceEdge(a) * Maff.inv32)
      .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    if (nearestAllyTiles > reaverReadyAllyTiles) return false

    def nearestEnemyEdgeTiles(u: UnitInfo): Double =
      u.matchups.enemies.view
        .filter(e => e.alive && ! e.flying && ! e.unitClass.isBuilding && (u.canAttack(e) || e.canAttack(u)))
        .map(e => u.pixelDistanceEdge(e) * Maff.inv32)
        .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    reaverReadyApplies(
      isReaver = true,
      shieldWound = unit.shieldWound,
      cooldownLeft = unit.cooldownLeft,
      hasScarabs = true,
      nearestFriendlyCombatTiles = nearestAllyTiles,
      reaverDistToEnemyTiles = nearestEnemyEdgeTiles(unit),
      minFriendlyCombatDistToEnemyTiles = combatAllies
        .map(nearestEnemyEdgeTiles)
        .reduceOption(_ min _).getOrElse(Double.PositiveInfinity))
  }

  /** Reaver-stand lines (owner orders 2026-12-29): shields at
    * or above the floor, cycle exactly ready, nobody shooting
    * at the hull and no enemy weapon in range of it, with a
    * friendly combat unit within one tile. The shield line was
    * wound<=3 (near-whole); raised to shields>=25 the same day -
    * the Reaver fights aggressively while it still holds a
    * 25 shield points (the old line was too cautious).
    * The frontness term is traded for the explicit safety
    * terms: when nothing can hit the hull this frame, being
    * the foremost hull costs nothing - a retreat here only
    * converts a ready gun into shuttle cargo (BetaStar trace
    * GAME_BFD717E5: healthy Reaver Hop-hoisted f16370/f16562
    * while the shuttle Hover/Parked far off f16405+). */
  val reaverStandMinShield: Int = 25
  val reaverStandAllyTiles: Double = 1.0

  /** Reaver-stand kernel (pure numbers/flags for the suite). */
  def reaverStandApplies(isReaver: Boolean, shields: Int, cooldownLeft: Int, hasScarabs: Boolean,
                         underAttack: Boolean, enemyInRange: Boolean,
                         nearestFriendlyCombatTiles: Double): Boolean =
    isReaver && hasScarabs && shields >= reaverStandMinShield && cooldownLeft == 0 &&
      ! underAttack && ! enemyInRange &&
      nearestFriendlyCombatTiles <= reaverStandAllyTiles

  /** Reaver-stand seam (shared with Combat's Fallback guard and
    * holdsGround). Cheap gates first like reaverReady: wounded,
    * cooling or scarabless hulls pay no scans. `underAttack`
    * folds engagedUpon with an inbound scarab (either means the
    * hull is being shot at); `enemyInRange` reads threatsInRange
    * - an enemy whose weapon reaches the hull this frame - so
    * enemies outranged by our scarab never veto the stand. */
  def reaverStand(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Reaver(unit)) return false

    if (unit.shields() < reaverStandMinShield || unit.cooldownLeft > 0 || unit.scarabs <= 0) return false

    reaverStandApplies(
      isReaver = true,
      shields = unit.shields(),
      cooldownLeft = unit.cooldownLeft,
      hasScarabs = true,
      underAttack = unit.matchups.engagedUpon || unit.matchups.targetedByScarab,
      enemyInRange = unit.matchups.threatsInRange.nonEmpty,
      nearestFriendlyCombatTiles = nearestFriendlyCombatTiles(unit))
  }

  /** Reaver-backline seam (shared with Combat's Fallback guard). */
  def reaverBackline(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Reaver(unit)) return false
    unit.squad.exists(squad =>
      reaverBacklineApplies(
        isReaver = true,
        shieldWound = unit.shieldWound,
        cooldownLeft = unit.cooldownLeft,
        reaverDistToEnemyBase = unit.tile.groundTiles(enemyMainPixel(unit)).toDouble,
        centroidDistToEnemyBase = squad.centroidGround.tile.groundTiles(enemyMainPixel(unit)).toDouble))
  }

  private def enemyMainPixel(unit: FriendlyUnitInfo): Mathematics.Points.Pixel =
    With.scouting.enemyMain.map(_.heart.center).getOrElse(With.scouting.enemyHome.center)

  /** Reaver-cohesion band, in ground tiles (owner order 2026-12-24). */
  val reaverCohesionMinTiles: Double = 5.0
  val reaverCohesionMaxTiles: Double = 20.0

  /** Reaver-cohesion kernel (pure tiles for the suite): the squad
    * has a reaver and its centroid sits strictly inside the band
    * behind it - pull the vicinity onto the reaver. */
  def reaverCohesionApplies(hasReaver: Boolean, centroidToReaverTiles: Double): Boolean =
    hasReaver && centroidToReaverTiles > reaverCohesionMinTiles && centroidToReaverTiles < reaverCohesionMaxTiles

  /** Lagging-reaver pick (pure tiles for the suite, review fix):
    * the FARTHEST reaver distance inside the cohesion band - the
    * nearest-reaver read hid a lagging second reaver behind a
    * punctual first one. None when nobody lags inside the band. */
  def laggingReaverDistance(centroidToReaverTiles: Seq[Double]): Option[Double] =
    centroidToReaverTiles
      .filter(d => reaverCohesionApplies(hasReaver = true, d))
      .reduceOption(_ max _)

  /** Cohesion release band (pure tiles for the suite): the latched
    * pull holds until the lagger closes to four tiles or falls
    * beyond twenty-one - one tile of hysteresis past the entry
    * band, so the vicinity never flips on the boundary. */
  def reaverCohesionReleases(farthestReaverTiles: Double): Boolean =
    farthestReaverTiles <= reaverCohesionMinTiles - 1.0 || farthestReaverTiles >= reaverCohesionMaxTiles + 1.0

  private def nearestFriendlyCombatTiles(unit: FriendlyUnitInfo): Double =
    unit.matchups.allies.view
      .filter(a => a.alive && a.unitClass.isWarrior && ! a.unitClass.isWorker)
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)

  private def nearestEnemyGroundTiles(unit: FriendlyUnitInfo): Double =
    unit.matchups.enemies.view
      .filter(e => e.alive && ! e.unitClass.isFlyer && ! e.unitClass.isBuilding)
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)

  /** Nearest enemy flyer that can hurt ground hulls (M6 air term). */
  private def nearestEnemyAirTiles(unit: FriendlyUnitInfo): Double =
    unit.matchups.enemies.view
      .filter(e => e.alive && e.unitClass.isFlyer && ! e.unitClass.isBuilding && e.unitClass.attacksGround)
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)

  /** Suicide-behavior health ceiling, in total hit points (owner
    * order 2026-12-27, Crona f11490 trace: a healthy zealot went
    * Approach -> Brawl -> Died against the static line).
    * Above it, a hull does not fight buildings to the death -
    * StaticCommit and SuicideVsBuilding both stand down and the
    * normal judgment retreat owns the hull instead. At or below
    * it the old sacrificial bonds hold: a crippled hull finishes
    * the building rather than flickering off its wall. */
  val suicideMaxTotalHp: Int = 50

  /** Static-commit radius, in edge tiles (owner order 2026-12-24). */
  val staticCommitTiles: Double = 2.5

  /** Static-commit kernel (pure flags for the suite): a melee
    * warrior this close to enemy static defense fights to the
    * death - no approach/retreat oscillation at the static's range
    * edge. Stateless per frame: the bond holds exactly while the
    * distance does (building falls or hull falls first), and only
    * for hulls at or below the suicide health ceiling. */
  def staticCommitApplies(isMeleeWarrior: Boolean, nearestStaticTiles: Double, totalHp: Int): Boolean =
    isMeleeWarrior && totalHp <= suicideMaxTotalHp && nearestStaticTiles < staticCommitTiles

  /** Static-commit seam: melee warrior with a completed enemy
    * static defense that can shoot ground inside the commit radius.
    * Read by Combat as well (same package): committed hulls keep
    * the Fight technique and skip the Fallback/Scavenge transitions
    * that would otherwise walk them out mid-commit. */
  def committedToStatic(unit: FriendlyUnitInfo): Boolean = {
    // Early return (review fix): the nearest-static scan is a full
    // enemy sweep - non-melee hulls never pay it (the kernel's first
    // conjunct already excluded them, the eager argument did not),
    // and neither do healthy hulls above the suicide ceiling -
    // they are the majority and the kernel would only say no.
    if ( ! unit.unitClass.isWarrior || ! unit.unitClass.melee || unit.totalHp > suicideMaxTotalHp) return false

    staticCommitApplies(isMeleeWarrior = true, nearestStaticTiles(unit), unit.totalHp)
  }

  /** Retreat latch floor, in frames (owner order 2026-12-24). */
  val retreatLatchFrames: Int = 50

  /** Melee retreat-latch floor (owner order 2026-12-27, Steamhammer
    * trace f5818-6374: zealots cycled Approach/Retreat every ~140
    * frames at the marine range edge - judgment is favorable at
    * retreat distance and unfavorable inside it, so the 50-frame
    * floor expired mid-cycle and the hull re-entered fire alone,
    * repeatedly. Melee holds the retreat three times longer -
    * long enough to reach the guns' support before re-engaging. */
  val meleeRetreatLatchFrames: Int = 150

  /** Retreat-latch kernel (pure flags for the suite): inside the
    * floor the Flee technique holds regardless of the per-frame
    * judgment - early zealots jittered Fight/Retreat every 2-8
    * frames at a marine range edge (MadMixT trace f5652-5680),
    * never escaping, never closing. The latch releases early only
    * when no threat remains in range terms or a static commit
    * overrides the retreat entirely. */
  /** Re-engagement eval line (owner order 2027-01-02):
    * a hull that was retreating does not attack again until
    * its local combatEval reads past this crushing edge. */
  val reengageEvalLine: Double = 7.0

  /** Re-engagement kernel (pure numbers for the suite): only a
    * hull that was retreating is gated - never-retreated hulls
    * keep the ordinary judgment. Strictly past the line. */
  def reengageAllowed(combatEval: Double, wasRetreating: Boolean): Boolean =
    ! wasRetreating || combatEval > reengageEvalLine

  /** Label-vintage re-engagement kernel (review fix 2027-01-02):
    * the gate reads combatEvalGlobal (the 480px pool the CE
    * label prints and CrushingEvalHold gates on), not the
    * battle pool - mismatched vintages suppressed the hold
    * across cliffs while the label read crushing. */
  def reengageAllowedGlobal(combatEvalGlobal: Double, wasRetreating: Boolean): Boolean =
    ! wasRetreating || combatEvalGlobal > reengageEvalLine

  /** Was-retreating read (review fix 2027-01-02): last frame
    * Flee, or last frame Walk under a hard hold (the hard-hold
    * Walk selections cleared the gate one frame later). */
  def wasRetreatingApplies(lastIsFlee: Boolean, lastIsWalk: Boolean, hardHold: Boolean): Boolean =
    lastIsFlee || (lastIsWalk && hardHold)

  /** Gate-exempt decides (review fix 2027-01-02): stands a hull
    * cannot choose to leave - CantFlee/Static/Committed and
    * BaselessHold (functionally CantFlee on a baseless map). */
  def gateExempt(description: String): Boolean =
    description == "CantFlee" || description == "Static" || description == "Committed" || description == "BaselessHold"

  /** Never-retreat roster kernel (review fix 2027-01-02):
    * Committed hulls and rich-scale-zero hulls hold ground in
    * holdsGround beside the other hard decides. */
  def neverRetreatRosterApplies(committed: Boolean, richScaleZero: Boolean): Boolean =
    committed || richScaleZero

  def retreatLatched(framesSinceFleeStart: Int, threatsRemain: Boolean, committed: Boolean, isMeleeWarrior: Boolean = false): Boolean = {
    val floor = if (isMeleeWarrior) meleeRetreatLatchFrames else retreatLatchFrames
    framesSinceFleeStart < floor && threatsRemain && ! committed
  }

  /** Crush-release age, in frames (owner order 2026-12-30):
    * past this a retreat stops being a maneuver and becomes
    * parking - the army sat at the natural for ~900 frames in
    * GAME_C58B7F14 unit 259 while token anti-ground presence
    * remained. */
  val crushRetreatReleaseFrames: Int = 90

  /** Crush-release anti-ground ceiling: at most this many
    * enemies that can hit ground units inside the band. */
  val crushRetreatReleaseMaxAntiGround: Int = 2

  /** Crush-release local-eval line: combatEval at/above this
    * (8x local skim ratio) reads as a measured crush. */
  val crushRetreatReleaseMinCombatEval: Double = 8.0

  /** Crush-release band, in edge tiles (owner order 2026-12-30). */
  val crushRetreatReleaseTiles: Double = 15.0

  /** Crush-release kernel (pure flags for the suite): retreat
    * older than the age line, token anti-ground presence, and
    * a crushing local eval - the retreat releases. */
  def crushRetreatReleaseApplies(retreatFrames: Int, antiGroundWithin15: Int, combatEval: Double): Boolean =
    retreatFrames > crushRetreatReleaseFrames && antiGroundWithin15 <= crushRetreatReleaseMaxAntiGround &&
      combatEval >= crushRetreatReleaseMinCombatEval

  /** Fight-latch floor, in frames (owner order 2026-12-28,
    * 1Drag_v_1Drag trace: at equal volley trade the judgment
    * flipped to Flee on a one-volley HP deficit - the turn
    * donated free volleys and spiraled (Fight->Retreat x5 in a
    * 16-second duel). Mirror of the retreat latch: a hull that
    * started fighting this engagement keeps Fight for the floor
    * while its target stays in weapon reach). */
  val fightLatchFrames: Int = 150

  /** Fight-latch kernel (pure flags for the suite): the third
    * term is target-in-SIGHT (Combat seam), not weapon range -
    * a target kiting at the range edge must not release the
    * latch mid-duel (1Drag_v_1Drag trace: flip at 4.3 tiles with
    * the enemy just out of our reach donated the killing
    * volleys during the retreat latch walk-off). */
  def fightLatched(framesSinceFightStart: Int, threatsRemain: Boolean, targetInSight: Boolean): Boolean =
    framesSinceFightStart < fightLatchFrames && threatsRemain && targetInSight

  /** Fight-latch local-loss margin (owner trace 2026-12-28,
    * PurpleWave f8432/f9407: fragments of two-three dragoons
    * held Fight vs four-five by the volley-refreshed latch while
    * the main army regrouped across the map - the latch was
    * built for the PARITY one-volley swing but short-circuited
    * judgment at ANY local deficit, so Retreat never fired):
    * past this effective-strength ratio the latch releases and
    * judgment owns the verdict again. 1.25 sits below a 3v4
    * deficit (33%). HP ratio alone must NOT release: at low
    * hull HP one volley is a >25% swing, so the release also
    * requires a skim deficit (next) - parity counts never
    * release at any HP level. */
  val fightLatchLocalMargin: Double = 1.25

  /** Local-outmatch kernel (pure numbers for the suite): HP-blind
    * skim of the unit's local battle (counts) AND HP-weighted
    * effective skim past the margin. Zero-vs-zero (no battle)
    * never releases. */
  def locallyOutmatched(localUsSkim: Double, localFoeSkim: Double, localUsEffective: Double, localFoeEffective: Double): Boolean =
    localFoeSkim > localUsSkim && localFoeEffective > localUsEffective * fightLatchLocalMargin

  /** Local skim deficit (pure numbers for the suite, owner order
    * 2026-12-28): the foe skim of the unit's local battle strictly
    * exceeds ours - no advantage anywhere locally, so the pack
    * holds its formation slots and lets the enemy close instead
    * of charging into a stronger force. Any deficit counts (the
    * 15v16 pack case: 16 > 15); parity or better advances. */
  def locallyBehind(localUsSkim: Double, localFoeSkim: Double): Boolean =
    localFoeSkim > localUsSkim

  /** Baseless endgame line, in frames (owner order 2026-12-29):
    * ten seconds - the opening trade keeps its duel votes. */
  val baselessHoldFrames: Int = 240

  /** Baseless-hold kernel (pure flags for the suite): holding
    * no base anywhere and past the opening line - hold ground
    * instead of withdrawing. Ranged hulls keep the
    * nothing-in-range clause (measured dragoon-duel gains,
    * 2026-12-29); melee warriors hold through contact too
    * (review fix 2026-12-30, Zeal_v_Lings trace: the clause
    * dropped the hold exactly as lings arrived, judgment
    * voted retreat, and zealots oscillated Retreat<->Push
    * swinging never - a melee hull walking away from a horde
    * on a baseless map only dies walking). */
  def baselessHoldApplies(holdsNoBase: Boolean, frame: Int, hasTargetInRange: Boolean, isMeleeWarrior: Boolean): Boolean =
    holdsNoBase && frame >= baselessHoldFrames && (isMeleeWarrior || ! hasTargetInRange)

  /** Baseless-hold seam: the situation read is main held
    * nowhere (baseless duel maps, or a wiped position with no
    * expansion left) - conventions rule 31's sanctioned
    * baseless read, never a map-kind flag. */
  def baselessHold(unit: FriendlyUnitInfo): Boolean =
    baselessHoldApplies(
      holdsNoBase = With.geography.mainBaseOrBuilding.isEmpty,
      frame = With.frame,
      hasTargetInRange = unit.matchups.targetsInRange.nonEmpty,
      isMeleeWarrior = unit.unitClass.isWarrior && unit.unitClass.melee)

  /** Static-standoff band, in edge tiles (owner order
    * 2026-12-30): no closing inside ten tiles of Sunken/Cannon
    * fields while weak. */
  val staticStandoffTiles: Double = 10.0

  /** Static-standoff army line: ArmyStrengthUnits at or below
    * this reads weak (the slow-approach family line). */
  val staticStandoffMaxArmyStrengthUnits: Double = 125.0

  /** Static-standoff local-eval line: above this the local
    * fight is a measured crush and the approach is allowed. */
  val staticStandoffMaxCombatEval: Double = 2.5

  /** Static-standoff kernel (pure flags for the suite): inside
    * the band (past touching distance, where suicide-commit
    * owns the hull), weak army, no local crush - do not close.
    * Reavers exempt: range 8 outranges sunken 5 / cannon 7 and
    * the siege is their designed answer. StaticCommit hulls
    * (crippled melee inside 2.5 tiles) are exempt too: the
    * standoff bans the APPROACH, the commit finishes the kill. */
  def staticStandoffApplies(isReaver: Boolean, nearestStaticTiles: Double, armyStrengthUnits: Double, combatEval: Double,
                            staticCommitted: Boolean = false, isZealot: Boolean = false, dragoonShare: Double = 1.0): Boolean = {
    val inBand = nearestStaticTiles <= staticStandoffTiles && nearestStaticTiles > suicideVsBuildingTiles
    // Classic weak band (125/2.5); dragoon-rich packs contain
    // instead of standoff-fleeing their own blades (owner
    // order 2026-12-31 via the merged zealot verdict below).
    val baseWeak = armyStrengthUnits <= staticStandoffMaxArmyStrengthUnits && combatEval <= staticStandoffMaxCombatEval &&
      ! (isZealot && dragoonShare >= Micro.Targeting.Target.zealotStaticRetreatDragoonShare)
    // Zealot weak band (130/3.0, Target ban lines): blades
    // retreat from the band only when dragoons are under
    // forty percent - at forty the pack contains.
    val zealotWeak = isZealot && armyStrengthUnits <= Micro.Targeting.Target.zealotStaticBanMaxArmyStrengthUnits &&
      combatEval <= Micro.Targeting.Target.zealotStaticBanMaxCombatEval &&
      dragoonShare < Micro.Targeting.Target.zealotStaticRetreatDragoonShare
    ! isReaver && ! staticCommitted && inBand && (baseWeak || zealotWeak)
  }

  /** Static-retreat latch release radius, in edge tiles (owner
    * order 2027-01-01): once the standoff has fired a retreat,
    * the hull does not attack again until every enemy static
    * defense stands past this clear radius. */
  val staticRetreatReleaseTiles: Double = 15.0

  /** Static-retreat release kernel (pure tiles for the suite). */
  def staticRetreatReleaseApplies(nearestStaticTiles: Double): Boolean =
    nearestStaticTiles > staticRetreatReleaseTiles

  private val staticRetreating = new Latch

  /**
   * Latched static retreat (owner order 2027-01-01,
   * Steamhammer trace f13013+: zealots yo-yoed
   * Push<->Retreat at the sunken band for 600+ frames - Push
   * legs took band-edge shots, Retreat legs stepped out,
   * nothing fought and nothing left; 154 died f13816). Entry
   * is the standoff verdict itself; the latch holds (Flee
   * technique owns movement - no attack orders, no Push back
   * in) until the clear radius releases it. Inputs are the
   * squad-uniform standoff reads, so a squad latches and
   * releases together.
   */
  def staticRetreatLatched(unitId: Int, standoffNow: Boolean, nearestStaticTiles: Double): Boolean =
    staticRetreating(
      unitId,
      fires    = standoffNow,
      releases = staticRetreatReleaseApplies(nearestStaticTiles),
      initial  = standoffNow)

  /** Static-standoff seam: ground warriors only (air hulls keep
    * their dance/flee doctrines); reads the shared
    * nearest-static pool (complete, ground-shooting, believed
    * defenses - the static-tax pool shape).
    *
    * Squad-uniform verdict (owner order 2026-12-30, GAME_907637C9
    * f16295-16426 + f18489-19073: front third Flee'd out of the
    * band while rear two-thirds kept Sliding/Approaching into
    * it, and synchronized Retreat waves hit hulls whose local
    * band/eval flipped at different frames as the pack crept):
    * every squad member reads the SAME inputs - band from the
    * squad centroid, eval from the squad medoid - so the squad
    * holds/retreats together or attacks together, never split.
    * Squadless hulls keep per-unit reads. A hull already at
    * touching distance keeps its suicide-commit finish (the
    * band exemption, per-hull). Reavers stay individually
    * exempt - their siege around a holding line is the shape. */
  /** Squad-uniform standoff inputs (nearest static from the
    * squad centroid, eval from the squad medoid; squadless
    * hulls read themselves) - shared by the standoff verdict
    * and its retreat latch so both read one vintage. */
  private def staticStandoffInputs(unit: FriendlyUnitInfo): (Double, Double) =
    unit.squad match {
      case Some(squad) =>
        (nearestStaticTilesFrom(squad.centroidGround),
          Combat.squadMedoid(squad).map(_.combatEval()).getOrElse(unit.combatEval()))
      case None =>
        (nearestStaticTiles(unit), unit.combatEval())
    }

  def staticStandoff(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.unitClass.isWarrior || unit.flying) return false

    if (nearestStaticTiles(unit) <= suicideVsBuildingTiles) return false

    val (nearestTiles, eval) = staticStandoffInputs(unit)
    staticStandoffApplies(
      isReaver = Protoss.Reaver(unit),
      nearestStaticTiles = nearestTiles,
      armyStrengthUnits = Information.Battles.Army.strengthUnitsReliable,
      combatEval = eval,
      staticCommitted = committedToStatic(unit),
      isZealot = Protoss.Zealot(unit),
      dragoonShare = PvZFightGate.dragoonShare)
  }

  /**
   * Static-standoff retreat latch seam (owner order
   * 2027-01-01): the standoff verdict latched per hull until
   * the shared clear radius releases it - Combat's technique
   * chain reads this in place of the bare verdict, so a
   * latched hull keeps retreating (no attack, no Push) while
   * the band that fired the retreat is still within fifteen
   * tiles. Touching-distance hulls keep the suicide-commit
   * finish (the same no-vote exemption as the bare verdict);
   * Reavers and flyers never latch (the kernel exempts them).
   */
  def staticStandoffLatched(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.unitClass.isWarrior || unit.flying || Protoss.Reaver(unit)) return false

    if (nearestStaticTiles(unit) <= suicideVsBuildingTiles) return false

    val (nearestTiles, eval) = staticStandoffInputs(unit)
    val standoffNow = staticStandoffApplies(
      isReaver = false,
      nearestStaticTiles = nearestTiles,
      armyStrengthUnits = Information.Battles.Army.strengthUnitsReliable,
      combatEval = eval,
      staticCommitted = committedToStatic(unit),
      isZealot = Protoss.Zealot(unit),
      dragoonShare = PvZFightGate.dragoonShare)
    staticRetreatLatched(unit.id, standoffNow, nearestTiles)
  }

  /** Nearest static-defense edge distance from a point (the
    * squad-uniform band read): center distance less the static's
    * own box extent, in edge tiles. */
  def nearestStaticTilesFrom(from: Pixel): Double =
    With.units.enemy.view
      .filter(e => e.alive && e.complete && e.unitClass.isStaticDefense && e.unitClass.attacksGround)
      .map(e => (from.pixelDistance(e.pixel) - e.unitClass.dimensionMax) * Maff.inv32)
      .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)

  /** Never-retreat holds: delegates to RetreatExceptions, the
    * single roster every "do not complete a retreat" gate
    * reads (owner order 2026-12-30 extraction - new exceptions
    * join there, plus their decide entry below). */
  def holdsGround(unit: FriendlyUnitInfo): Boolean =
    RetreatExceptions.holdsGround(unit)


  /** Global-retreat propagation radius, in tiles (owner order
    * 2026-12-29, GAME_D0A51A92 f10480: back zealots fled unanimously
    * while the front dragoon and two zealots fought alone and died
    * - the 6-tile density thinned below threshold as the fleeing
    * blob dispersed, the stamp died, and the front hulls'
    * judgments flipped back to Fight alone. Unanimity band is now
    * ten tiles: within it, all flee or all fight together). */
  val retreatPropagationTiles: Double = 10.0

  /** Global-retreat propagation density (pure counts for the
    * suite, owner order 2026-12-28): a fleeing hull embedded in
    * the squad body - more than four friendly squadmates within
    * retreatPropagationTiles, or at least a quarter of the squad
    * within it - drags the whole squad out with it. Below the
    * density the army is dispersed by definition and no global
    * retreat is forced (each hull's own verdict stands). */
  def retreatPropagates(friendliesWithin10Tiles: Int, squadSize: Int): Boolean =
    friendliesWithin10Tiles > 4 || (squadSize > 0 && friendliesWithin10Tiles * 4 >= squadSize)

  /** Forced-retreat stamp freshness (pure frames for the suite,
    * owner order 2026-12-29): the squad stamp holds for the
    * retreat-latch floor after the last fleeing hull stamped it,
    * so a member whose judgment flips Fight inside the window is
    * still forced out with the squad instead of re-engaging alone
    * the moment the stampers' density thins. */
  def retreatForcedFresh(lastForcedFrame: Int, frame: Int): Boolean =
    lastForcedFrame > frame - retreatLatchFrames

  /** Forced-flip scope kernel (pure tiles/flags for the suite,
    * review fix 2026-12-29): a stamped squadmate only flips
    * this hull to Flee when the hull is inside the same
    * ten-tile band around the medoid (a distant fragment never
    * flees a stamp it cannot see) and threats actually remain
    * (the stamp releases early when the fight is gone instead
    * of expiring on a timer). */
  def retreatForcedApplies(distToMedoidTiles: Double, threatsRemain: Boolean): Boolean =
    threatsRemain && distToMedoidTiles <= retreatPropagationTiles

  /** Melee-parity stand kernel (pure counts for the suite): a melee
    * warrior stands when local enemy melee outnumbers friendly
    * melee by at most one - the straight trade is winnable together,
    * judgment retreat splits the hulls into losing duels. */
  def meleeStandApplies(isMeleeWarrior: Boolean, friendlyMelee: Int, enemyMelee: Int): Boolean =
    isMeleeWarrior && friendlyMelee >= 1 && enemyMelee >= 1 && enemyMelee <= friendlyMelee + 1

  /** Dragoon-kite kernel (pure tiles for the suite): a full tile of
    * range advantage over the deepest threat keeps the hull in the
    * Reposition kite cycle; less than that, judgment owns the call. */
  def dragoonKiteApplies(isDragoon: Boolean, rangeAdvantageTiles: Double): Boolean =
    isDragoon && rangeAdvantageTiles >= 1.0

  // Parity counts are squad-scoped (review fix): battle membership
  // flickers at zone edges frame-to-frame, which flipped the parity
  // verdict on/off in 2-frame Engage windows (UMS 2Zeal focus log
  // after the first parity cut). Squad rosters are stable between
  // staffing rounds, so the stand verdict holds while the duel does.
  def friendlyMeleeCount(unit: FriendlyUnitInfo): Int =
    unit.squad.map(_.units.count(u2 => u2.alive && u2.unitClass.isWarrior && u2.unitClass.melee && ! u2.unitClass.isWorker))
      .filter(_ > 0)
      .getOrElse(1 + unit.matchups.allies.count(a => a.alive && a.unitClass.isWarrior && a.unitClass.melee))

  def enemyMeleeCount(unit: FriendlyUnitInfo): Int = {
    // ONE pool per squad availability (review fix M3): squad TARGETS
    // (ranked around the vicinity) when in a squad - stable while
    // the vicinity is, unlike flickering battle membership (the
    // 3-frame Engage windows in the UMS rerun) - else the global
    // matchup pool. The old availability switch (squad count 0 ->
    // global pool) flipped the verdict as targets emptied/refilled
    // mid-duel. isEnemyOf filters every pool alike.
    unit.squad.map(squad => squad.targets.getOrElse(squad.enemies)
      .count(e => e.alive && e.isEnemyOf(unit) && ! e.unitClass.isFlyer && e.unitClass.melee))
      .getOrElse(unit.matchups.enemies.count(e =>
        e.alive && e.isEnemyOf(unit) && ! e.unitClass.isFlyer && e.unitClass.melee))
  }

  /** Squad-retreat-follow kernel (pure counts for the suite):
    * melee warrior whose ranged squadmates are ALL already in the
    * Flee technique - unanimity is the gate, so one kiting or
    * potshotting dragoon never drags the zealots. */
  def squadRetreatFollowApplies(isMeleeWarrior: Boolean, rangedSquadmates: Int, rangedRetreating: Int): Boolean =
    isMeleeWarrior && rangedSquadmates >= 1 && rangedRetreating == rangedSquadmates

  /** Squad-choke-retreat radius, in ground tiles from the choke
    * center (owner order 2026-12-25). */
  val squadChokeRetreatTiles: Double = 10.0

  /** Squad-choke-retreat kernel (pure flags for the suite): PvP,
    * squad centroid inside the choke radius, at least one warrior
    * of the squad already in the Flee technique. */
  def squadChokeRetreatApplies(enemyIsProtoss: Boolean, centroidToChokeTiles: Double, retreatingWarriors: Int): Boolean =
    enemyIsProtoss && centroidToChokeTiles < squadChokeRetreatTiles && retreatingWarriors >= 1

  /** Squad-choke-retreat seam: nearest named choke center to the
    * squad centroid (main/natural/middle/enemy chokes), warriors
    * only - an observer's privacy trip never drags the army. */
  def squadChokeRetreat(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.unitClass.isWarrior || ! With.enemies.exists(_.isProtoss)) return false

    val squad = unit.squad.getOrElse(return false)

    // Last-frame technique vintage for every mate (review fix M2),
    // and OTHER warriors only: the evaluating hull's own last-frame
    // Flee must not self-sustain the squad verdict.
    val retreating = squad.units.count(u2 =>
      u2.id != unit.id && u2.alive && u2.unitClass.isWarrior && u2.agent.combat.lastFrameTechnique == Techniques.Flee)
    if (retreating < 1) return false

    val centroid = squad.centroidGround
    val chokes = Seq(
      Information.Geography.Chokes.mainChoke,
      Information.Geography.Chokes.naturalChoke,
      Information.Geography.Chokes.middleChoke,
      Information.Geography.Chokes.enemyMainChoke,
      Information.Geography.Chokes.enemyNaturalChoke).flatten.distinct
    val nearestTiles = chokes.view
      .map(_.pixelCenter.pixelDistance(centroid) * Maff.inv32)
      .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    squadChokeRetreatApplies(enemyIsProtoss = true, centroidToChokeTiles = nearestTiles, retreatingWarriors = retreating)
  }

  /** Squad-retreat-follow seam: melee hull in a squad whose ranged
    * warriors are unanimously fleeing. */
  def squadRetreatFollow(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.unitClass.isWarrior || ! unit.unitClass.melee) return false
    val ranged = unit.squad.map(_.units.view
      .filter(u2 => u2.alive && u2.unitClass.isWarrior && u2.unitClass.ranged && u2.id != unit.id)).getOrElse(Seq.empty)
    // Last-frame vintage (review fix M2): uniform across mates
    // regardless of this-frame processing order.
    val retreating = ranged.count(_.agent.combat.lastFrameTechnique == Techniques.Flee)
    squadRetreatFollowApplies(isMeleeWarrior = true, rangedSquadmates = ranged.size, rangedRetreating = retreating)
  }

  /** Suicide-vs-building radius, in edge tiles (owner order
    * 2026-12-24): touching distance to any enemy building. */
  val suicideVsBuildingTiles: Double = 0.5

  /** SuicideVsBuilding kernel (pure tiles for the suite): a melee
    * warrior already at an enemy building's wall finishes it -
    * no retreat verdict flickers it off the face. Healthy hulls
    * (above suicideMaxTotalHp) keep the normal retreat instead. */
  def suicideVsBuildingApplies(isMeleeWarrior: Boolean, nearestEnemyBuildingTiles: Double, totalHp: Int): Boolean =
    isMeleeWarrior && totalHp <= suicideMaxTotalHp && nearestEnemyBuildingTiles <= suicideVsBuildingTiles

  /** SuicideVsBuilding seam (shared with Combat's guards). */
  def suicideVsBuilding(unit: FriendlyUnitInfo): Boolean = {
    // Early return (review fix): same eager-scan shape as the static
    // commit above - ranged/non-warrior hulls skip the building sweep,
    // and healthy hulls above the suicide ceiling skip it too.
    if ( ! unit.unitClass.isWarrior || ! unit.unitClass.melee || unit.totalHp > suicideMaxTotalHp) return false

    suicideVsBuildingApplies(isMeleeWarrior = true, nearestEnemyBuildingTiles(unit), unit.totalHp)
  }

  private def nearestEnemyBuildingTiles(unit: FriendlyUnitInfo): Double =
    unit.matchups.enemies.view
      .filter(e => e.alive && e.isEnemyOf(unit) && e.unitClass.isBuilding)
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)

  private def nearestStaticTiles(unit: FriendlyUnitInfo): Double =
    unit.matchups.enemies.view
      .filter(e => e.alive && e.complete && e.isEnemyOf(unit) && e.unitClass.isStaticDefense && e.unitClass.attacksGround)
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)

  private def applyEstimation(unit: FriendlyUnitInfo): Unit = {
    if (unit.combatForecast.isEmpty) {
      // Important for things which care about unit willingness to trot around
      unit.agent.shouldFight = true
      unit.agent.fightReason = ""
    } else {
      unit.agent.shouldFight = unit.combatForecast.get.judgement.get.unitShouldFight(unit)
      unit.agent.fightReason = ?(unit.agent.shouldFight, "Yes", "No")
    }
  }
}
