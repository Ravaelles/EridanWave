package Micro.Actions.Combat.Decisionmaking

import Information.Battles.Types.JudgmentModifiers
import Lifecycle.With
import Micro.Actions.Basic.WorkerCombatSupport
import Mathematics.Maff
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Retreat exceptions roster (owner order 2026-12-30): the single
 * home listing every never-retreat exception. Both readers obey
 * this one verdict - the FightOrFlee decide chain's hard
 * `decide(true, ...)` entries and Combat's retreat latch /
 * squad-propagation exemption via holdsGround. A new exception
 * joins HERE (kernel + seam + holdsGround roster line + its
 * decide entry beside the other hard holds), never as a one-off
 * gate buried in a movement leg. The existing seams themselves
 * stay in FightOrFlee next to their deciders; this object owns
 * the roster aggregation and the two matchup guards below.
 */
object RetreatExceptions {

  /** Cover-fire hold band, in edge tiles (owner order
    * 2026-12-31): a ready healthy hull this close to one of
    * our defense buildings fights for it - BetaStar trace
    * f8448 cycled CoverFire/Retreat at our own Photon Cannon
    * under attack without ever firing. */
  val coverFireHoldTiles: Double = 4.0

  /** Cover-fire cooldown line, in frames: the gun is
    * essentially ready - the volley is imminent, not a farm. */
  val coverFireHoldMaxCooldown: Int = 6

  /** Cover-fire hull floor, in total HP. */
  val coverFireHoldMinTotalHp: Int = 40

  /** Cover-fire kernel (pure numbers for the suite). */
  def coverFireHoldApplies(distToDefenseTiles: Double, cooldownLeft: Int, totalHp: Int, attackingWarrior: Boolean): Boolean =
    attackingWarrior &&
      distToDefenseTiles <= coverFireHoldTiles &&
      cooldownLeft <= coverFireHoldMaxCooldown &&
      totalHp >= coverFireHoldMinTotalHp

  /** PvT no-siege hold lines (owner order 2026-12-31): at
    * reliable ASU 110+ with local eval 0.8+ and a healthy hull
    * (50+ total HP), retreat is off while no sieged tank
    * stands - Iron trace f7434+ (barracks down, ASU 307, army
    * still cycling AttackWalk/Retreat). Unsieged tanks do not
    * stop the press: without Siege Mode they cannot shell the
    * line from range, so numbers decide. */
  val pvtNoSiegeHoldMinArmyStrengthUnits: Double = 110.0
  val pvtNoSiegeHoldMinCombatEval: Double = 0.8
  val pvtNoSiegeHoldMinTotalHp: Int = 50

  /** PvT no-siege kernel (pure numbers for the suite). */
  def pvtNoSiegeHoldApplies(enemyIsTerran: Boolean, armyStrengthUnits: Double, combatEval: Double, totalHp: Int, hasSiegedTank: Boolean, isWarrior: Boolean, canFire: Boolean): Boolean =
    enemyIsTerran && isWarrior && canFire && ! hasSiegedTank &&
      armyStrengthUnits >= pvtNoSiegeHoldMinArmyStrengthUnits &&
      combatEval >= pvtNoSiegeHoldMinCombatEval &&
      totalHp >= pvtNoSiegeHoldMinTotalHp

  /** PvT healthy-dragoon hold lines (owner order 2027-01-01,
    * Iron trace GAME_3E7E34B7 f14913-15156: healthy dragoons
    * cycled Fight(No)/Retreat <-> Abuse <-> RallyToPack for
    * 1500+ frames on judgment flips at the range edge, never
    * trading): a dragoon at 80+ total HP with no tank inside
    * sixteen ground tiles does not retreat - unless a combat
    * unit stands inside nine tiles while the local eval says
    * losing (< 1.5). */
  val pvtDragoonHoldMinTotalHp: Int = 80
  val pvtDragoonHoldTankTiles: Double = 16.0
  val pvtDragoonHoldCombatTiles: Double = 9.0
  val pvtDragoonHoldMinCombatEval: Double = 1.5

  /** PvT healthy-dragoon kernel (pure numbers for the suite). */
  /** Crushing-eval hold line (owner order 2027-01-01,
    * BetaStar trace f16123: SquadChokeRetreat walked the whole
    * squad out of the choke at CE:10.00 - one fleeing hull
    * stamps the squad at the choke however crushing the local
    * fight reads): at this combat eval the retreat verdict
    * is off outright. */
  val crushingEvalMinCombatEval: Double = 5.0

  /** Crushing-eval kernel (pure numbers for the suite):
    * warriors that can fire, ground hulls, not brain-owned -
    * scarabless Reavers still reload, DTs keep their own
    * survival legs, flyers keep air doctrines. */
  def crushingEvalHoldApplies(isWarrior: Boolean, canFire: Boolean, brainOwned: Boolean,
                              isFlying: Boolean, combatEval: Double): Boolean =
    isWarrior && canFire && ! brainOwned && ! isFlying &&
      combatEval >= crushingEvalMinCombatEval

  def pvtDragoonHoldApplies(isDragoon: Boolean, enemyIsTerran: Boolean, totalHp: Int,
                            nearestTankGroundTiles: Double, nearestCombatTiles: Double, combatEval: Double): Boolean =
    isDragoon && enemyIsTerran && totalHp >= pvtDragoonHoldMinTotalHp &&
      nearestTankGroundTiles > pvtDragoonHoldTankTiles &&
      (nearestCombatTiles > pvtDragoonHoldCombatTiles || combatEval >= pvtDragoonHoldMinCombatEval)

  /** PvZ base-guard band, in edge tiles (owner order
    * 2026-12-30): no retreat while any Zerg stands closer than
    * this to any of our buildings - the defense happens at the
    * base line, not backed through the mineral line. */
  val pvzBaseGuardTiles: Double = 6.0

  /** PvZ base-guard kernel (pure flags for the suite). */
  def pvzBaseGuardApplies(enemyIsZerg: Boolean, nearestOurBuildingTiles: Double): Boolean =
    enemyIsZerg && nearestOurBuildingTiles < pvzBaseGuardTiles

  /** PvT natural tank-guard band, in tiles (owner order
    * 2026-12-30): a Siege Tank this close to our natural choke
    * is shelling the expansion itself. */
  val pvtNaturalTankGuardTiles: Double = 18.0

  /** PvT natural tank-guard army floor: strictly more combat
    * units than this must stand and answer the tank. */
  val pvtNaturalTankGuardMinCombatUnits: Int = 10

  /** PvT natural tank-guard kernel (pure numbers for the suite). */
  def pvtNaturalTankGuardApplies(enemyIsTerran: Boolean, combatUnits: Int, nearestTankToNaturalChokeTiles: Double): Boolean =
    enemyIsTerran && combatUnits > pvtNaturalTankGuardMinCombatUnits &&
      nearestTankToNaturalChokeTiles < pvtNaturalTankGuardTiles

  /** Strong-advance static band, in edge tiles: farther than
    * this from the nearest enemy ground-defense building, no
    * static field justifies a retreat. Army-floor and ASU lines
    * are ArmyStrength.strongAdvantage (single home, review fix). */
  val strongAdvanceStaticDistTiles: Double = 12.0

  /** Strong-advance kernel (pure numbers for the suite):
    * big army, strong reliable ASU (ArmyStrength.strongAdvantage),
    * clear of static defense - no retreat. */
  def strongAdvanceApplies(combatUnits: Int, armyStrengthUnits: Double, nearestStaticTiles: Double): Boolean =
    Information.Battles.ArmyStrength.strongAdvantage(combatUnits, armyStrengthUnits) &&
      nearestStaticTiles > strongAdvanceStaticDistTiles

  /** Strong-advance seam: squad-uniform like the static
    * standoff (band from the squad centroid, army-wide ASU and
    * combat counts) - one verdict per squad, so a strong army
    * never splits into retreating front and advancing rear. */
  def strongAdvanceHold(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Information.Battles.ArmyStrength.strongAdvantage(
        combatUnits = PvZFightGate.combatUnits,
        armyStrengthUnits = Information.Battles.Army.strengthUnitsReliable)) return false

    val from = unit.squad.map(_.centroidGround).getOrElse(unit.pixel)
    strongAdvanceApplies(
      combatUnits = PvZFightGate.combatUnits,
      armyStrengthUnits = Information.Battles.Army.strengthUnitsReliable,
      nearestStaticTiles = FightOrFlee.nearestStaticTilesFrom(from))
  }

  // Per-frame memos: both guards are army-wide reads (every hull
  // gets the same verdict this frame), so the pair scans run at
  // most once per frame however many hulls ask.
  // Friendly defense statics, memoized per frame (holdsGround
  // asks per hull; the pool is army-wide and frame-invariant).
  private var defenseMemoFrame: Int = Int.MinValue
  private var defenseMemoStatics: Seq[ProxyBwapi.UnitInfo.UnitInfo] = Seq.empty

  private def defenseStatics(): Seq[ProxyBwapi.UnitInfo.UnitInfo] = {
    if (defenseMemoFrame != With.frame) {
      // Stamp AFTER the scan (review fix): an exception mid-scan
      // must not leave a half-computed memo stamped fresh.
      val computed = With.units.ours.view
        .filter(u => u.alive && u.unitClass.isStaticDefense).toSeq
      defenseMemoStatics = computed
      defenseMemoFrame = With.frame
    }
    defenseMemoStatics
  }

  /** Cover-fire seam: nearest friendly defense building
    * within the band, gun essentially ready, hull healthy. */
  def coverFireHold(unit: FriendlyUnitInfo): Boolean = {
    val nearestTiles = defenseStatics()
      .map(d => unit.pixelDistanceEdge(d) * Maff.inv32)
      .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    coverFireHoldApplies(nearestTiles, unit.cooldownLeft, unit.totalHp,
      attackingWarrior = unit.unitClass.isWarrior && unit.canAttack)
  }

  private var pvzMemoFrame: Int = Int.MinValue
  private var pvzMemoResult: Boolean = false
  private var pvtMemoFrame: Int = Int.MinValue
  private var pvtMemoResult: Boolean = false

  // Sieged-tank read, memoized per frame (holdsGround asks
  // per hull; the scan is army-wide and frame-invariant).
  private var siegeMemoFrame: Int = Int.MinValue
  private var siegeMemoResult: Boolean = false

  private def hasSiegedTank(): Boolean = {
    if (siegeMemoFrame != With.frame) {
      val computed = With.units.enemy.exists(e =>
        e.alive && e.likelyStillThere && Terran.SiegeTankSieged(e))
      siegeMemoResult = computed
      siegeMemoFrame = With.frame
    }
    siegeMemoResult
  }

  /** Per-game memo reset (review fix): wired beside
    * PvZFightGate.resetMemo() in CherryVis.initialize - frame
    * counters restart per game, stale memo frames must not
    * serve a previous game's pools. */
  def resetMemo(): Unit = {
    pvzMemoFrame = Int.MinValue
    pvzMemoResult = false
    pvtMemoFrame = Int.MinValue
    pvtMemoResult = false
    siegeMemoFrame = Int.MinValue
    siegeMemoResult = false
    defenseMemoFrame = Int.MinValue
    defenseMemoStatics = Seq.empty
  }

  /** PvT no-siege seam: Terran foe, reliability-floored ASU and
    * this hull's local eval/health, no sieged tank standing. */
  def pvtNoSiegeHold(unit: FriendlyUnitInfo): Boolean =
    pvtNoSiegeHoldApplies(
      enemyIsTerran = With.enemyIsTerran,
      armyStrengthUnits = Information.Battles.Army.strengthUnitsReliable,
      combatEval = unit.combatEval(),
      totalHp = unit.totalHp,
      hasSiegedTank = hasSiegedTank(),
      isWarrior = unit.unitClass.isWarrior,
      // A scarabless Reaver reloads instead of standing to
      // fight (review fix): hulls that cannot fire never hold.
      canFire = unit.canAttack && !(Protoss.Reaver(unit) && unit.scarabs == 0))

  /** PvT healthy-dragoon seam: dragoons only (cheap gate
    * first); tank distance is ground (travelling) tiles with
    * an edge prefilter at the same radius (ground distance
    * never reads below edge distance), combat distance is
    * edge tiles over enemy warriors. */
  def pvtHealthyDragoonHold(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Dragoon(unit)) return false

    val nearestTankGroundTiles = With.units.enemy.view
      .filter(e => e.alive && e.likelyStillThere &&
        (Terran.SiegeTankSieged(e) || Terran.SiegeTankUnsieged(e)) &&
        unit.pixelDistanceEdge(e) <= pvtDragoonHoldTankTiles * 32.0)
      .map(t => unit.pixelDistanceTravelling(t.pixel) * Maff.inv32)
      .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    val nearestCombatTiles = With.units.enemy.view
      .filter(e => e.alive && e.likelyStillThere && e.unitClass.isWarrior)
      .map(e => unit.pixelDistanceEdge(e) * Maff.inv32)
      .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    pvtDragoonHoldApplies(
      isDragoon = true,
      enemyIsTerran = With.enemyIsTerran,
      totalHp = unit.totalHp,
      nearestTankGroundTiles = nearestTankGroundTiles,
      nearestCombatTiles = nearestCombatTiles,
      combatEval = unit.combatEval())
  }

  /** Crushing-eval seam: global-pool eval (the label vintage
    * the owner reads), live guns only. */
  def crushingEvalHold(unit: FriendlyUnitInfo): Boolean =
    crushingEvalHoldApplies(
      isWarrior = unit.unitClass.isWarrior,
      canFire = unit.canAttack && !(Protoss.Reaver(unit) && unit.scarabs == 0),
      brainOwned = Micro.Formation.FormationExempt.brainOwned(unit),
      isFlying = unit.flying,
      combatEval = unit.combatEvalGlobal())

  /** PvZ base-guard seam: any live Zerg (believed present)
    * inside the band of any of our buildings. */
  def pvzBaseGuard(unit: FriendlyUnitInfo): Boolean = {
    if (pvzMemoFrame != With.frame) {
      // Stamp AFTER the scan (review fix, mirror defenseStatics).
      val computed =
        With.enemies.exists(_.isZerg) && {
          val buildings = With.units.ours.view.filter(u => u.alive && u.unitClass.isBuilding).toSeq
          With.units.enemy.view
            .filter(e => e.alive && e.likelyStillThere && e.unitClass.isZerg)
            .exists(zerg => buildings.exists(b =>
              zerg.pixelDistanceEdge(b) < pvzBaseGuardTiles * 32.0))
        }
      pvzMemoResult = computed
      pvzMemoFrame = With.frame
    }
    pvzMemoResult
  }

  /** PvT natural tank-guard seam: any live Terran Siege Tank
    * (sieged or unsieged) inside the band of our natural choke,
    * with a real army (>10 combat units) to answer it. */
  def pvtNaturalTankGuard(unit: FriendlyUnitInfo): Boolean = {
    if (pvtMemoFrame != With.frame) {
      // Stamp AFTER the scan (review fix, mirror defenseStatics).
      val computed =
        With.enemyIsTerran &&
          Information.Geography.Chokes.naturalChoke.exists(choke =>
            pvtNaturalTankGuardApplies(
              enemyIsTerran = true,
              combatUnits = PvZFightGate.combatUnits,
              nearestTankToNaturalChokeTiles =
                With.units.enemy.view
                  .filter(e => e.alive && e.likelyStillThere &&
                    (Terran.SiegeTankSieged(e) || Terran.SiegeTankUnsieged(e)))
                  .map(t => t.pixel.pixelDistance(choke.pixelCenter) * Maff.inv32)
                  .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)))
      pvtMemoResult = computed
      pvtMemoFrame = With.frame
    }
    pvtMemoResult
  }

  /** Hard never-retreat subset (review fix 2027-01-01): THE
    * single disjunction every step-back gate reads (Combat
    * Walk branch + transitions, Stealth, Fight worker gate) -
    * add new hard holds HERE only. holdsGround below is the
    * wider roster for latch/propagation; this subset is what
    * also suppresses step-back techniques. */
  def hardRetreatHold(unit: FriendlyUnitInfo): Boolean =
    Superiority.richArmyHold(unit) || Superiority.crushHold(unit) || Superiority.neverRetreat ||
      Superiority.absoluteSuperiority || crushingEvalHold(unit) || pvtHealthyDragoonHold(unit)

  /** Never-retreat roster (owner order 2026-12-30): every
    * exception in one disjunction - static commit, home last
    * line, rich-army hold, crush hold, baseless hold, the PvZ
    * base guard and PvT natural tank guard, the Reaver holds,
    * worker/reaver guards, building suicide, and ordered
    * canFlee=false stands. FightOrFlee.holdsGround delegates
    * here so latch, propagation and decide reads share it. */
  def holdsGround(unit: FriendlyUnitInfo): Boolean =
    // Committed + rich-scale-zero (review fix 2027-01-02): both
    // hard decides were missing from this roster - Combat
    // side-doors (retreat latch, squad stamp, static standoff)
    // could flip such hulls into Flee for a latch floor despite
    // their hard stand decides.
    FightOrFlee.neverRetreatRosterApplies(
      committed = unit.agent.commit,
      richScaleZero = JudgmentModifiers.retreatScale(With.self.supplyUsed200, With.self.minerals) == 0.0) ||
      FightOrFlee.committedToStatic(unit) || FightOrFlee.homeLastLine(unit) ||
      Superiority.richArmyHold(unit) || Superiority.crushHold(unit) || FightOrFlee.baselessHold(unit) ||
      pvzBaseGuard(unit) || pvtNaturalTankGuard(unit) || strongAdvanceHold(unit) ||
      coverFireHold(unit) || Superiority.absoluteSuperiority || Superiority.neverRetreat ||
      pvtNoSiegeHold(unit) || pvtHealthyDragoonHold(unit) || crushingEvalHold(unit) ||
      FightOrFlee.reaverReady(unit) || FightOrFlee.reaverStand(unit) || FightOrFlee.reaverHold(unit) ||
      FightOrFlee.reaverBackline(unit) || FightOrFlee.workerGuard(unit) || WorkerCombatSupport.swarm(unit) || FightOrFlee.reaverGuard(unit) ||
      FightOrFlee.suicideVsBuilding(unit) || ! unit.intent.canFlee
}
