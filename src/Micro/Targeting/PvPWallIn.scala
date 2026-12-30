package Micro.Targeting

import Information.Geography.Chokes
import Information.Battles.ArmyStrength
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.BehaviorContract
import Micro.Actions.Combat.Maneuvering.NearestShot
import Micro.Agency.Commander
import ProxyBwapi.Orders
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Latch

/**
 * PvP wall-in fight (thin seam over pure predicates; renamed from
 * ProtossWallIn, owner order 2026-12-30, mirror of PvTWallIn): when
 * three or more Protoss buildings sit on the enemy natural choke
 * early, the wall
 * is the fight - dragoons chew the building nearest the cluster instead
 * of milling in front of it, and a shared pick keeps the whole line on
 * one piece instead of each hull re-picking. A chewed hull steps off at
 * fifteen wound and comes back at thirteen (or with the bank behind it),
 * so the line grinds the wall down instead of donating dragoons one at
 * a time. Zealots never chew: they hold fifteen tiles off the cannons,
 * flee straight back out to fifteen if they cross inside eight, and
 * close inside fifteen only shielded, defending dragoons from enemy
 * melee. Dark Templars keep their own brain.
 * The leg runs above retreat (WallIn pre-gate): combat
 * evaluation at a wall prices the cannons in and orders the
 * retreat this mission exists to refuse, so the fight is priced
 * in dragoons instead - strictly more dragoons than theirs, or
 * the bank behind it.
 */
object PvPWallIn extends BehaviorContract {
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)


  /** Wall pieces sit this close to the choke, in tiles. */
  val wallRadiusTiles: Double = 4.0

  /** This many buildings on the choke means a wall, not a base. */
  val enterBuildings: Int = 3

  /** Chew down to this many and the lane is open: mission over. */
  val releaseBuildings: Int = 1

  /** Step off the wall at this much wound (shields plus hull). */
  val withdrawWound: Int = 15

  /** Come back at this much wound: the 15/13 band never flaps. */
  val reenterWound: Int = 13

  /** A maxed line fights wounded: brute force outvalues the chew. */
  val fightSupply: Int = 180

  /** A banked line fights wounded: replacements outvalue shields. */
  val fightMinerals: Int = 1000

  /** Weak-hull standoff (owner order): below this HP a chewer stands
    * further out instead of grinding inside cannon range - with
    * Singularity it still shoots while the cannons cannot answer;
    * without it the hull holds instead of donating. */
  val weakHp: Int = 60

  /** Weak chewers hold this past their own reach, in tiles. */
  val weakExtraTiles: Double = 1.5

  /**
   * Never fight under this many shields (owner order): a stripped hull
   * leaves instead of grinding - pressing hard never means donating.
   */
  val fightShieldFloor: Int = 20

  /** Kite band: at or below this many shields the chewer steps
    * off while cooling (owner order). */
  val kiteShields: Int = 30

  /** Kite while this far from ready, in frames: stepping off with a hot gun wastes the volley. */
  val kiteCooldownFrames: Int = 6

  /** Shields up to fight at all: below the floor the hull stands down. */
  def shieldsUp(shieldPoints: Int): Boolean =
    shieldPoints >= fightShieldFloor

  /**
   * Kite while cooling (pure flags for the suite, owner order): chewing
   * with low shields and a cold gun plants volleys into the answer -
   * step off instead, the way KiteAway spends movement, never fire.
   */
  def shouldKite(shieldPoints: Int, cooldownLeft: Int): Boolean =
    shieldPoints <= kiteShields && cooldownLeft >= kiteCooldownFrames

  /**
   * Near-side chew (owner order): a piece closer to our main, by ground,
   * than the nearest cannon is the near side - the line chews toward
   * home, never past the guns.
   */
  def nearSide(pieceGroundTiles: Double, cannonGroundTiles: Double): Boolean =
    pieceGroundTiles < cannonGroundTiles

  /** Standoff tiles for a weak chewer (pure numbers for the suite):
    * its own reach plus the weak margin. */
  def weakStandTiles(rangeTiles: Double): Double =
    rangeTiles + weakExtraTiles

  /** Cannon trigger, in tiles (owner order): the mission engages
    * only inside this of a live enemy Photon Cannon - outside it
    * the march owns the walk in like any other objective. */
  val cannonTriggerTiles: Double = 15.0

  /** Kite-zone main distance, in ground tiles (owner order,
    * BetaStar): PvPWallKite only ever fires deep - past
    * fifty ground tiles from our main. Nearer home the generic
    * fighter owns the ground (StaticDefenseRepel, duel), never
    * the wall label. */
  val kiteZoneMainTiles: Double = 50.0

  /** Kite zone (pure tiles for the suite): an enemy Photon Cannon
    * inside the trigger ring AND the hull past fifty ground
    * tiles from our main - both, or no kite executes. */
  def kiteZone(edgeTilesToCannon: Double, groundTilesFromMain: Double): Boolean =
    edgeTilesToCannon < cannonTriggerTiles && groundTilesFromMain > kiteZoneMainTiles

  /**
   * Wall wrapper zone (pure flags/tiles for the suite, owner
   * order): the ONE door for every Protoss Wall-In behavior -
   * through `WallIn.act` only, and only when the enemy is
   * Protoss, at least one completed enemy cannon is known, the
   * hull stands past fifty ground tiles from our main, and
   * inside fifteen edge tiles of an enemy cannon. Any condition
   * failing: no wall leg executes at all.
   */
  def zoneOpen(
      enemyIsProtoss: Boolean,
      knownCompletedCannon: Boolean,
      groundTilesFromMain: Double,
      edgeToCannonTiles: Double): Boolean =
    enemyIsProtoss && knownCompletedCannon &&
      groundTilesFromMain > kiteZoneMainTiles &&
      edgeToCannonTiles < cannonTriggerTiles

  /** Cannon stand floor, in tiles (owner order): chewers never
    * close inside this of a live cannon - past the guns' reach
    * (7) by the army keep-out margin (0.3) to chew the near side.
    * Beyond the floor the line advances and hunts inside the
    * trigger band; inside it the chewer steps straight back out. */
  val cannonStandTiles: Double = 7.3

  /** Zealot cannon hold ring, in tiles (owner order): blades
    * escort at the trigger ring and never chew - inside this
    * of a live cannon a zealot steps back out to the ring,
    * unless the approach exception below applies. */
  val zealotHoldTiles: Double = cannonTriggerTiles

  /** Zealot hard floor, in tiles (owner order): never inside
    * this of a live cannon (the guns reach seven) - crossing
    * it latches a flee straight back out to the hold ring
    * (the 8 -> 15 latch). */
  val zealotFloorTiles: Double = 8.0

  /** Zealot approach shields (owner order): below this shield
    * floor a blade never closes inside the hold ring either. */
  val zealotApproachShields: Int = 30

  /** Enemy melee guard radius, in tiles (owner order): an
    * enemy melee warrior this close to one of our dragoons is
    * the second approach condition - blades close to defend
    * the dragoons, never to chew. */
  val zealotMeleeGuardTiles: Double = 3.0

  /** Zealot inside the hold ring (pure tiles for the suite). */
  def zealotInsideHold(distTiles: Double): Boolean =
    distTiles < zealotHoldTiles

  /** Zealot inside the hard floor (pure tiles for the suite). */
  def zealotInsideFloor(distTiles: Double): Boolean =
    distTiles < zealotFloorTiles

  /** Zealot approach exception (pure numbers/flags for the
    * suite, owner order): shields up AND enemy melee hard on
    * a friendly dragoon - only then may a blade close inside
    * the hold ring (the floor latch still guards eight). */
  def zealotMayApproach(shieldPoints: Int, meleeNearDragoon: Boolean): Boolean =
    shieldPoints >= zealotApproachShields && meleeNearDragoon

  /** Foe-close step-off, in tiles (owner order): any enemy this
    * close steps the chewer off instead of trading the volley. */
  val closeFoeTiles: Double = 3.0

  /** Foe too close (pure tiles for the suite). */
  def foeTooClose(distTiles: Double): Boolean =
    distTiles <= closeFoeTiles

  /**
   * Below the squad mean (pure numbers for the suite, owner
   * order): this hull's health against the average of its own
   * type in the squad. Attacked hulls below the mean kite off;
   * at or above it they keep chewing with the line.
   */
  def belowSquadAverage(hp: Int, squadHp: Seq[Int]): Boolean =
    squadHp.nonEmpty && hp.toDouble < squadHp.sum.toDouble / squadHp.size

  /** Kite-home choke radius, in tiles (owner order): at the wall
    * choke itself, a step-off heads for home, not sideways. */
  val kiteHomeChokeTiles: Double = 5.0

  /** Kite-home main exemption, in ground tiles from our main:
    * already this close to home the radial step-off stands. */
  val kiteHomeMainTiles: Double = 15.0

  /** Kite home (pure tiles for the suite): inside the choke band
    * and still far from main - the step-off walks the main road
    * instead of milling sideways at the wall. */
  def kitesHome(distToChokeTiles: Double, distMainTiles: Double): Boolean =
    distToChokeTiles < kiteHomeChokeTiles && distMainTiles > kiteHomeMainTiles

  /** Kite step-back, in tiles (owner order): every
    * PvPWallKite step-off gives ground a full tile - the
    * attacked step-back and the step-out floor both honour it
    * as their minimum instead of quarter-tile shuffles. */
  val kiteStepTiles: Double = 1.0

  /** Attacked step-back, in tiles (owner order): a chewer taking
    * fire inside the stand floor steps straight back a full
    * tile until out - planting at the ring point donated
    * volleys (the floor destination used to be measured from
    * the cannon center, landing hulls back inside range). */
  val attackedStepBackTiles: Double = kiteStepTiles

  /** Attacked inside the floor (pure tiles/flags for the suite). */
  def stepBackWhenAttacked(underAttack: Boolean, edgeTilesToCannon: Double): Boolean =
    underAttack && edgeTilesToCannon < cannonStandTiles

  /** Step-out distance, in tiles (pure tiles for the suite):
    * back to the ring edge, but never less than the full kite
    * tile - a shuffled toe over the line re-enters next frame. */
  def stepOutDelta(edgeTilesToCannon: Double, targetEdgeTiles: Double): Double =
    math.max(targetEdgeTiles - edgeTilesToCannon, kiteStepTiles)

  /** Creep quiet window, in frames (owner order): no attack
    * started inside this window reads as a planted gun. */
  val creepQuietFrames: Int = 35

  /** Creep stillness window, in frames (owner order): the hull
    * must not have changed position inside this window. */
  val creepStillFrames: Int = 5

  /** Creep step, in tiles (owner order): one step toward
    * the nearest ground enemy per ready frame instead of
    * planting forever (0.2 since the BetaStar wall stall -
    * dragoons stood at the wall doing nothing at 0.1; 0.35 since
    * the f10830 formation/creep trade; 0.6 now - a real stride
    * forward instead of shuffling at the wall). */
  val creepStepTiles: Double = 0.6

  /** Creep zone, in tiles to the nearest enemy Photon Cannon
    * (owner order): inside this the fifth-tile creep owns the
    * approach; past it the hull just advances on its pick at
    * full walk. No advance pick at all still creeps anywhere
    * (the frame stays claimed instead of handing to dress). */
  val creepCannonTiles: Double = 8.0

  /** Creep forward (pure flags/numbers for the suite, owner
    * order): shields up at the hold floor, gun quiet past the
    * window, not attacking now, position unchanged across the
    * stillness window - then a creep-step (0.2 tiles) at the foe. */
  def creepReady(shieldPoints: Int, framesSinceAttack: Int, attackingNow: Boolean, movedTiles: Double): Boolean =
    shieldsHold(shieldPoints) && framesSinceAttack > creepQuietFrames && ! attackingNow && movedTiles <= 0.0

  /** Loaded gun (pure cooldown for the suite, owner order vs
    * the BetaStar creep flap): a chewer standing with nothing
    * hittable and a ready gun steps forward instead of
    * planting - the creep step no longer waits on
    * parity, wounds or the quiet window. */
  def gunLoaded(cooldownLeft: Int): Boolean = cooldownLeft == 0

  /** Weak static-defense standoff, in tiles (owner order): at or
    * below the weak threshold the hull never trades with
    * defensive buildings and keeps past this edge distance -
    * the cannon floor plus a fifth of a tile, same margin the
    * Dark Templar ring grew by. */
  val weakStaticStandTiles: Double = 7.5

  /** Weak vs static defense (pure numbers for the suite). */
  def weakStaticStands(totalHealth: Int): Boolean = totalHealth <= weakHp

  /** Inside the weak standoff (pure tiles for the suite). */
  def weakStaticTooClose(edgeTiles: Double): Boolean = edgeTiles < weakStaticStandTiles

  /**
   * Wall-in verdict (owner order, one decider): the situation of
   * a dragoon in the wall fight, read top-first by check() - the
   * leg used to be a chain of early returns whose accidental
   * order let gates steal frames from engagement (holds and
   * formation dress flapping while a zealot walked past).
   *
   * 1. inside the cannon floor: step back out - attacked a
   *    quarter tile a frame, quiet to the ring edge;
   * 2. a hittable target in reach: kite away ONLY against a
   *    melee foe inside three tiles (owner order - ranged units
   *    are skipped, wounded/cooling reads stand and shoot);
   * 3. nothing hittable: creep a fifth-tile at the nearest ground foe while
   *    the mission stands (parity, wounded, quiet, a loaded
   *    gun, or no advance pick - standing dragoons with
   *    cooldown zero step forward every ready frame, never
   *    plant) - retreat and
   *    formation never own a mission dragoon;
   * 4. otherwise advance on the pick (masonry walk-in).
   * Only a stripped hull with nothing to shoot, a hull outside
   * the trigger, or a pieceless choke declines.
   */
  sealed trait Verdict
  object Verdict {

    case object StepBackAttacked extends Verdict

    case object StepOutOfCannon extends Verdict

    case object KiteAway extends Verdict

    case object Shoot extends Verdict

    case object CreepForward extends Verdict

    case object Advance extends Verdict

    case object Decline extends Verdict
  }

  def decide(
      underAttack: Boolean,
      edgeTilesToCannon: Double,
      shields: Int,
      cooldownLeft: Int,
      canFight: Boolean,
      hittableWorker: Boolean,
      hittableWarrior: Boolean,
      pieceInRange: Boolean,
      wounded: Boolean,
      belowMeanAttacked: Boolean,
      foeTooCloseNow: Boolean,
      shieldsUpNow: Boolean,
      insideTrigger: Boolean,
      hasPieces: Boolean,
      atParity: Boolean,
      quietReady: Boolean,
      weakNearStatic: Boolean = false,
      hasAdvancePick: Boolean = true,
      distMainGroundTiles: Double = Double.PositiveInfinity): Verdict = {
    // Kite zone (owner order, BetaStar): every PvPWallKite
    // verdict needs the cannon inside the trigger ring AND the
    // hull past fifty ground tiles from our main - outside the
    // zone the generic fighter owns the ground instead.
    val inKiteZone = kiteZone(edgeTilesToCannon, distMainGroundTiles)
    if (stepBackWhenAttacked(underAttack, edgeTilesToCannon) && inKiteZone) return Verdict.StepBackAttacked
    if (edgeTilesToCannon < cannonStandTiles && inKiteZone) return Verdict.StepOutOfCannon
    if (weakNearStatic && inKiteZone) return Verdict.StepOutOfCannon

    val hittable = canFight && (hittableWorker || hittableWarrior || pieceInRange)
    if (hittable) {
      // Kite-away only vs melee inside three tiles (owner order):
      // the seam feeds foeTooCloseNow melee-only - ranged victims
      // are skipped entirely, wounded/cooling reads stand and shoot.
      val kite = foeTooCloseNow && inKiteZone

      return if (kite) Verdict.KiteAway else Verdict.Shoot
    }

    if ( ! shieldsUpNow || ! insideTrigger || ! hasPieces) return Verdict.Decline
    // Creep zone (owner order): fifth-tile steps are the
    // near-guns gait (<=8 tiles off the nearest cannon); past
    // eight the hull just advances on its pick - except with
    // no pick at all, where creep still claims the frame.
    val creepNow = atParity || wounded || quietReady || gunLoaded(cooldownLeft) || ! hasAdvancePick
    if (creepNow && (edgeTilesToCannon <= creepCannonTiles || ! hasAdvancePick)) return Verdict.CreepForward

    Verdict.Advance
  }

  /**
   * Idle fallback zone (pure tiles/flags for the suite, owner
   * order, BetaStar f10830): reaching the end of the wall-in
   * sequence inside the mission zone claims the frame outright
   * (PvPWallInIdle) instead of declining to formation dress -
   * the creep/formation trade stood hulls at the wall doing
   * nothing. The fallback pushes at the nearest enemy building;
   * the floor verdicts in decide() run before it every frame, so
   * a push at a cannon stops at the stand floor and the step-out
   * owns the crossing - the idle leg can never walk a hull inside
   * cannon range on its own. Outside the zone (no pieces, or
   * neither cannon nor piece inside the trigger) the march owns
   * the walk-in as before.
   */
  def idleClaims(hasPieces: Boolean, nearMissionTiles: Double): Boolean =
    hasPieces && nearMissionTiles < cannonTriggerTiles

  /** Holders need shields up: below this the hull retreats instead of
    * standing under the guns. */
  val minHoldShields: Int = 20

  def shieldsHold(shieldPoints: Int): Boolean = shieldPoints >= minHoldShields

  /** Detection has no clock (owner order 2026-12-29, BetaStar game
    * with zero wall acts: the old nine-minute window lapsed before
    * our army ever reached the wall on current openings, and
    * released() also killed latched missions mid-chew at 9:00
    * sharp. The building count alone now opens and closes it;
    * the zone gates in check() still bound where it may fight. */
  def detected(buildingCount: Int, frame: Int): Boolean =
    buildingCount >= enterBuildings

  def released(buildingCount: Int, frame: Int): Boolean =
    buildingCount <= releaseBuildings

  def overrideNow(supplyUsed: Int, minerals: Int): Boolean =
    supplyUsed >= fightSupply || minerals >= fightMinerals

  def shouldFightWall(withdrawing: Boolean, supplyUsed: Int, minerals: Int): Boolean =
    ! withdrawing || overrideNow(supplyUsed, minerals)

  private val missionLatch = new Latch
  private val woundLatch = new Latch
  private val zealotFleeLatch = new Latch

  def missionLatched(buildingCount: Int, frame: Int): Boolean =
    missionLatch(
      0,
      fires    = detected(buildingCount, frame),
      releases = released(buildingCount, frame),
      initial  = false)

  def woundLatched(unitId: Int, wound: Int): Boolean =
    woundLatch(
      unitId,
      fires    = wound >= withdrawWound,
      releases = wound <= reenterWound,
      initial  = false)

  /** Enemy Protoss buildings standing on the choke, alive and close. */
  def wallPiecesNear(choke: Information.Geography.Types.Edge): Seq[UnitInfo] =
    With.units.enemy.view.filter(e =>
      e.alive && e.unitClass.isBuilding && e.unitClass.isProtoss
        && TerranWallIn.distToChokeTiles(e.pixel, choke) <= wallRadiusTiles).toSeq

  /** The mission is on: detected once, held until the lane opens. */
  def active(): Boolean =
    Chokes.enemyNaturalChoke.exists(choke => {
      val count = wallPiecesNear(choke).size
      missionLatched(count, With.frame)
    })

  def woundOf(unit: FriendlyUnitInfo): Int =
    unit.unitClass.maxTotalHealth - unit.totalHealth

  /** Dragoon advantage (pure counts for the suite, owner order):
    * the wall fight is priced in dragoons, never in combat
    * evaluation - cannons poison every skim near them, so the
    * mission walks in only strictly outnumbering enemy dragoons. */
  def dragoonAdvantage(oursDragoons: Int, foeDragoons: Int): Boolean =
    oursDragoons > foeDragoons

  def check(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.unitClass.isWarrior || unit.flying) return false

    // Wrapper zone (owner order): ONE door for every wall leg -
    // reached only through WallIn.act. First condition: the
    // enemy is Protoss. Then the mission latch, a known completed
    // cannon, past fifty ground tiles from our main, and inside
    // fifteen edge tiles of an enemy cannon. Any failing: no
    // wall behavior executes at all this frame.
    val enemyIsProtoss = With.enemies.exists(_.isProtoss)
    if ( ! enemyIsProtoss) return false
    if ( ! active()) return false

    val knownCompletedCannon = With.units.enemy.exists(e =>
      e.alive && e.likelyStillThere && e.complete && Protoss.PhotonCannon(e))
    val groundFromMainTiles =
      Information.Geography.Bases.main.map(m => unit.tile.groundTiles(m.heart).toDouble)
        .getOrElse(Double.PositiveInfinity)

    val nearestCannon = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && Protoss.PhotonCannon(e)))(unit.pixelDistanceEdge(_))
    val nearestCannonTiles = nearestCannon.map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)

    if ( ! zoneOpen(enemyIsProtoss, knownCompletedCannon, groundFromMainTiles, nearestCannonTiles)) return false

    // Zealot ring (owner order): hold at fifteen tiles off
    // the nearest live cannon and never inside eight -
    // crossing the floor latches a flee straight back out to
    // fifteen (8 -> 15). Inside the ring the blade may close
    // only with shields up and an enemy melee warrior hard on
    // one of our dragoons (inside three tiles): then this leg
    // stands down and the fight legs own the approach, the
    // latch still guarding the floor.
    if (Protoss.Zealot(unit)) {
      if (nearestCannon.isEmpty) return false

      val cannon = nearestCannon.get
      val distTiles = nearestCannonTiles
      val fleeing = zealotFleeLatch(unit.id,
        fires    = zealotInsideFloor(distTiles),
        releases = ! zealotInsideHold(distTiles),
        initial  = false)
      if (fleeing || zealotInsideHold(distTiles)) {
        val meleeNearDragoon = With.units.ours.exists(o =>
          o.alive && Protoss.Dragoon(o) && With.units.enemy.exists(e =>
            e.alive && e.visible && e.unitClass.melee && e.unitClass.isWarrior &&
              e.pixelDistanceEdge(o) * Maff.inv32 < zealotMeleeGuardTiles))
        if ( ! fleeing && zealotMayApproach(unit.shieldPoints, meleeNearDragoon)) return false

        unit.agent.act("PvPWallZealot")
        Commander.move(unit, cannon.pixel.project(unit.pixel,
          unit.pixelDistanceCenter(cannon.pixel) + (zealotHoldTiles - distTiles) * 32.0).walkablePixel)

        return true
      }

      return false
    }

    if ( ! Protoss.Dragoon(unit)) return false

    // Gather (one vintage): every read the verdict needs, once -
    // the old chain recomputed each leg on its own vintage and
    // drifted (owner order, one decider).
    val centroid = unit.squad.map(_.centroidGround).getOrElse(unit.pixel)
    val choke = Chokes.enemyNaturalChoke
    val pieces = choke.map(wallPiecesNear).getOrElse(Seq.empty)
    // Idle-fallback zone (owner order): nearest cannon or piece,
    // edge tiles - one vintage for the terminal leg below.
    val nearMissionTiles = math.min(
      nearestCannonTiles,
      Maff.minBy(pieces)(unit.pixelDistanceEdge(_))
        .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity))
    val home = With.geography.mainBaseOrBuilding.map(_.heart).getOrElse(unit.tile)
    val cannonGround = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && Protoss.PhotonCannon(e)))(
      _.tile.groundTiles(home)).map(_.tile.groundTiles(home).toDouble).getOrElse(Double.PositiveInfinity)
    val localScore = unit.combatEval() * 100.0
    val advantaged = Tactic.ForceGlobalAttack.staticAdvantaged(
      Tactic.ForceGlobalAttack.globallyWeak(ArmyStrength.score(
        With.battles.globalAttack.us.skimStrengthUnits,
        With.battles.globalAttack.enemy.skimStrengthUnits)),
      CannonDiscipline.advantaged(localScore),
      localScore)
    val softestWorkerNow = Maff.minBy(unit.matchups.targetsInRange.view.filter(t =>
      t.alive && t.unitClass.isWorker && unit.canAttack(t)))(_.totalHealth)
    val weakestFoeNow = Maff.minBy(unit.matchups.targetsInRange.view.filter(t =>
      t.alive && t.unitClass.isWarrior && unit.canAttack(t)))(_.totalHealth)

    // (Shields/trigger/pieces gates are verdict inputs now -
    // see decide() below: stripped hulls decline there, holders
    // inside the trigger with pieces to chew never stand down.
    // Wall-in outranks retreat in the pre-gate as before.)
    val withdrawing = woundLatched(unit.id, woundOf(unit))
    val wounded = ! shouldFightWall(withdrawing, With.self.supplyUsed200, With.self.minerals)
    // (The old wound-hold branch retired into the verdict:
    // wounded feeds KiteAway when a target is hittable and
    // CreepForward when none is - decide() below owns it.)

    // Dragoon count, LOCAL (owner order, BetaStar wall-in delay):
    // combat evaluation at a wall is poisoned by the cannons
    // themselves, and the GLOBAL dragoon count priced the wall
    // fight by dragoons across the map - parity globally (4v4)
    // stood the mission down for two thousand frames while the
    // local fight at the wall was already ours to take. The
    // fight is priced in dragoons near the WALL: strictly more
    // of ours than theirs inside the trigger ring of the choke
    // walks in - one shared ring center for every hull, so the
    // whole line reads one verdict instead of per-unit rings
    // disagreeing at the edge. Maxed and banked lines keep
    // their brute force.
    val chokePx = choke.map(_.pixelCenter).getOrElse(unit.pixel)
    val oursDragoons = With.units.ours.count(u =>
      u.alive && Protoss.Dragoon(u) && chokePx.pixelDistance(u.pixel) <= cannonTriggerTiles * 32.0)
    val foeDragoons = With.units.enemy.count(e =>
      e.alive && Protoss.Dragoon(e) && chokePx.pixelDistance(e.pixel) <= cannonTriggerTiles * 32.0)
    // Parity flag (owner order): at dragoon parity the masonry
    // chew stays gated below, but the hull still claims its
    // frame with a creep step (after the floor/kite legs) -
    // declining here handed the dragoon to duel retreat and
    // formation flaps while the wall stood (f10440 series).
    val atParity = ! dragoonAdvantage(oursDragoons, foeDragoons) && ! overrideNow(With.self.supplyUsed200, With.self.minerals)

    // (Near-side home/cannonGround and the local +50% cannon bar
    // are gathered above with the rest of the verdict inputs.)
    // Remaining gathers for the verdict (kite reference, quiet
    // creep readiness, chewable pieces in reach).
    val squadDragoonHp = unit.squad.toSeq.flatMap(_.units.view
      .filter(o => o.alive && Protoss.Dragoon(o)).map(_.totalHealth))
    val attacker = Maff.minBy(unit.matchups.threatsInRange)(unit.pixelDistanceEdge(_))
    val belowMeanAttacked = unit.bwapiUnit.isUnderAttack && belowSquadAverage(unit.totalHealth, squadDragoonHp) && attacker.isDefined
    val nearestFoe = Maff.minBy(unit.matchups.threats.view.filter(t =>
      t.alive && t.unitClass.isWarrior && ! t.unitClass.isBuilding))(unit.pixelDistanceEdge(_))
    // Melee-close only (owner order): the kite-away trigger reads
    // MELEE foes inside the three-tile band - ranged warriors at
    // the same distance never kite the line off its volley.
    val foeCloseNow = nearestFoe.exists(foe => foe.unitClass.melee && foeTooClose(unit.pixelDistanceEdge(foe) * Maff.inv32))
    val chewable = pieces.view.filter(p =>
      unit.inRangeToAttack(p) &&
      p.tile.groundTiles(home) < cannonGround &&
      CannonDiscipline.mayPickCannon(Protoss.PhotonCannon(p), advantaged, inOurRange = true)).toSeq
    // Weak static standoff (owner order): at the weak threshold
    // the hull never trades with defensive buildings and keeps
    // past 7.5 edge tiles of the nearest one.
    val weakVsStatic = weakStaticStands(unit.totalHealth)
    val nearestStatic = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.isStaticDefense))(unit.pixelDistanceEdge(_))
    val weakNearStatic = weakVsStatic && nearestStatic.exists(s =>
      weakStaticTooClose(unit.pixelDistanceEdge(s) * Maff.inv32))
    val quietReady = creepReady(
      unit.shieldPoints,
      With.framesSince(unit.lastFrameStartingAttack),
      unit.order == Orders.AttackUnit,
      unit.pixelDistanceCenter(unit.previousPixel(creepStillFrames)) * Maff.inv32)
    // Advance pick (one vintage, gathered for the verdict):
    // the masonry the Advance leg would attack - guns in reach
    // first, then the nearest chewable piece, then approachable
    // far masonry. The approach tier obeys the same pick rule:
    // walking at a vetoed cannon to stand next to it is the same
    // donation one frame later, so far masonry owns the walk in
    // and nothing owns a vetoed gun. Approach floor: a piece
    // inside the cannon ring is never walked at - the walk-in
    // crosses the floor, the floor steps back out, and the hull
    // flaps on the ring edge (chewable, already in range, is
    // exempt: standing at the ring shooting inward costs no
    // walk). No pick at all: decide() reads CreepForward -
    // Advance declining handed the frame to formation dress
    // and the hull planted (BetaStar f7803 flap).
    val hittableGuns = if (weakVsStatic) Seq.empty else chewable.filter(_.unitClass.isStaticDefense)
    val approachable = pieces.view.filter(p =>
      (! weakVsStatic || ! p.unitClass.isStaticDefense) &&
      p.tile.groundTiles(home) < cannonGround &&
        Maff.minBy(With.units.enemy.view.filter(e =>
          e.alive && e.likelyStillThere && Protoss.PhotonCannon(e)))(p.pixelDistanceEdge(_))
          .forall(cannon => p.pixelDistanceEdge(cannon) * Maff.inv32 >= cannonStandTiles) &&
        CannonDiscipline.mayPickCannon(Protoss.PhotonCannon(p), advantaged, inOurRange = false)).toSeq
    val advancePick = NearestShot.weakestGun(hittableGuns)
      .orElse(Maff.minBy(chewable)(_.pixelDistanceCenter(centroid)))
      .orElse(Maff.minBy(approachable)(_.pixelDistanceCenter(centroid)))

    // One verdict (decide above); this match only executes it.
    val verdict = decide(
      underAttack = unit.bwapiUnit.isUnderAttack,
      edgeTilesToCannon = nearestCannonTiles,
      shields = unit.shieldPoints,
      cooldownLeft = unit.cooldownLeft,
      canFight = unit.intent.canFight,
      hittableWorker = softestWorkerNow.isDefined,
      hittableWarrior = weakestFoeNow.isDefined,
      pieceInRange = chewable.exists(p => ! weakVsStatic || ! p.unitClass.isStaticDefense),
      wounded = wounded,
      belowMeanAttacked = belowMeanAttacked,
      foeTooCloseNow = foeCloseNow,
      shieldsUpNow = shieldsUp(unit.shieldPoints),
      insideTrigger = nearestCannonTiles < cannonTriggerTiles,
      hasPieces = pieces.nonEmpty,
      atParity = atParity,
      quietReady = quietReady,
      weakNearStatic = weakNearStatic,
      hasAdvancePick = advancePick.isDefined,
      distMainGroundTiles = groundFromMainTiles)

    // Idle fallback (owner order, BetaStar f10830): end of the
    // wall-in sequence - a declined verdict or an executor that
    // produced no order inside the mission zone claims the frame
    // here instead of handing the hull to formation dress. Force
    // a walk at the nearest enemy building to break the stall.
    // Decide()'s floor legs already ran this frame above: pushed
    // at a cannon, the hull stops where the step-out takes over,
    // never inside the guns on the idle leg's own order.
    def idleTowardBuilding(): Boolean =
      idleClaims(pieces.nonEmpty, nearMissionTiles) &&
        Maff.minBy(With.units.enemy.view.filter(e =>
          e.alive && e.likelyStillThere && e.unitClass.isBuilding))(
          unit.pixelDistanceEdge(_)).exists(building => {
            unit.agent.act("PvPWallIdle")
            Commander.move(unit, building.pixel.walkablePixel)
            true
          })

    val claimed = verdict match {
      case Verdict.Decline => false
      case Verdict.StepBackAttacked =>
        // Attacked step-back (owner order): inside the floor and
        // taking fire, the chewer steps straight back a full
        // tile until out. Focus stays on non-cannon targets;
        // survival walks out of range.
        val cannon = nearestCannon.get
        unit.agent.act("PvPWallKite")
        Commander.move(unit, cannon.pixel.project(unit.pixel,
          unit.pixelDistanceCenter(cannon.pixel) + attackedStepBackTiles * 32.0).walkablePixel)
        true
      case Verdict.StepOutOfCannon =>
        // Cannon floor / weak static standoff (owner order):
        // never inside 7.3 tiles of a live cannon (edge-to-edge,
        // like the trigger) - and a hull at the weak threshold
        // keeps past 7.5 of any static defense and never trades
        // with it. Step off to the ring instead of returning
        // the frame to retreat over whose edge it is.
        val (ref, targetEdge) =
          if (weakNearStatic) (nearestStatic.get, weakStaticStandTiles)
          else (nearestCannon.get, cannonStandTiles)
        val edgeNow = unit.pixelDistanceEdge(ref) * Maff.inv32
        unit.agent.act("PvPWallKite")
        Commander.move(unit, ref.pixel.project(unit.pixel,
          unit.pixelDistanceCenter(ref.pixel) + stepOutDelta(edgeNow, targetEdge) * 32.0).walkablePixel)
        true
      case Verdict.KiteAway =>

        // Kite away (owner order): wounded / cooling-low /
        // below-mean-under-fire / pressed-close hulls step off
        // the volley instead of trading - toward home at the
        // choke itself (kite home), else radial off the
        // reference foe; piece references keep the weak
        // standoff distance. One executor for every trigger.
        val kiteHome = kitesHome(
          unit.pixelDistanceCenter(chokePx) * Maff.inv32,
          groundFromMainTiles)
        val kiteRef = attacker.orElse(nearestFoe).orElse(softestWorkerNow).orElse(weakestFoeNow)
          .orElse(Maff.minBy(chewable)(unit.pixelDistanceEdge(_)))
        kiteRef.exists(foe => {
          unit.agent.act("PvPWallKite")
          val dest =
            if (kiteHome) home.center
            else if (foe.unitClass.isBuilding)
              foe.pixel.project(unit.pixel, weakStandTiles(unit.pixelRangeAgainst(foe) * Maff.inv32) * 32.0).walkablePixel
            else foe.pixel.project(unit.pixel, unit.pixelRangeAgainst(foe) + 32.0).walkablePixel
          Commander.move(unit, dest)
          true
        })

      case Verdict.Shoot =>
        // Stand and shoot (owner order): workers first, then
        // the weakest warrior, then the nearest chewable piece -
        // the healthy line's volley, no movement away.
        val shot = softestWorkerNow.map(w => ("PvPWallWorkers", w))
          .orElse(weakestFoeNow.map(w => ("PvPWallUnits", w)))
          .orElse(Maff.minBy(chewable.view.filter(p => ! weakVsStatic || ! p.unitClass.isStaticDefense))(_.pixelDistanceCenter(centroid)).map(p => ("PvPWallBreach", p)))
        shot.exists { case (label, target) =>
          unit.agent.toAttack = Some(target)
          unit.agent.toAttackSource = "wall-in"
          unit.agent.act(label)
          Commander.attack(unit, target)
          true
        }
      case Verdict.CreepForward =>
        // Creep (owner order): nothing hittable - a creep step
        // (0.6 tiles, reissued every ready frame) at the nearest
        // GROUND enemy, building or warrior, instead of planting
        // (parity, wounded, quiet, loaded-gun and no-pick hulls
        // all land here; the floor legs above already guarded
        // this frame's ground). Far hulls walk themselves in a
        // fifth-tile at a time; near ones close on the piece they
        // came to chew.
        val groundFoes = pieces.view ++ With.units.enemy.view.filter(e =>
          e.alive && e.visible && ! e.flying && e.unitClass.isWarrior)
        Maff.minBy(groundFoes)(unit.pixelDistanceEdge(_)).exists(foe => {
          unit.agent.act("PvPWallCreep")
          Commander.move(unit, unit.pixel.project(foe.pixel, creepStepTiles * 32.0).walkablePixel)
          true
        })
      case Verdict.Advance =>

        // Advance preference (owner order): nothing hittable in
        // reach yet - walk at the nearest worker or warrior
        // standing outside the ring before walking at masonry.
        // Foes inside the ring are never approached (reaching
        // them crosses the floor), and the building pick below
        // still owns pieces the line can chew.
        val approachFoe = Maff.minBy(unit.matchups.targets.view.filter(t =>
          t.alive && t.visible && ! t.unitClass.isBuilding && unit.canAttack(t) &&
            t.pixelDistanceEdge(nearestCannon.get) * Maff.inv32 >= cannonStandTiles))(
          unit.pixelDistanceEdge(_))
        if (approachFoe.isDefined && unit.intent.canFight) {
          approachFoe.foreach(w => {
            unit.agent.toAttack = Some(w)
            unit.agent.toAttackSource = "wall-in"
            unit.agent.act("PvPWallApproach")
            Commander.attack(unit, w)
          })
          true
        } else {

        // (Quiet creep retired into CreepForward via quietReady.)

        // No shouldFight gate (owner order, BetaStar flap): the sim
        // vote prices the cannons in and stands the duel down every
        // frame the mission designates - the flap this leg exists to
        // end. Called from the WallIn pre-gate, this leg claims the frame
        // outright and issues the attack itself.
        // The pick was gathered above for the verdict (advancePick):
        // reaching this branch with no pick cannot happen - decide()
        // reads a missing pick as CreepForward, so the frame is
        // never declined back to formation dress from here.
        advancePick.foreach(piece => {
          unit.agent.toAttack = Some(piece)
          unit.agent.toAttackSource = "wall-in"
          // Weak chewers stand a tile and a half further out (owner
          // order): below sixty HP the hull backs off to its
          // standoff instead of grinding inside cannon range; past
          // the standoff it creeps a fifth-tile at the piece -
          // never plants (owner order vs BetaStar hold flap). In
          // range it still spends - with Singularity that outranges
          // the cannons.
          if (unit.totalHealth < PvPWallIn.weakHp) {
            unit.agent.act("PvPWallWeak")
            val standTiles = PvPWallIn.weakStandTiles(unit.pixelRangeAgainst(piece) * Maff.inv32)
            if (unit.inRangeToAttack(piece)) Commander.attack(unit, piece)
            else if (unit.pixelDistanceEdge(piece) * Maff.inv32 < standTiles)
              Commander.move(unit, piece.pixel.project(unit.pixel, standTiles * 32.0).walkablePixel)
            else Commander.move(unit, unit.pixel.project(piece.pixel, creepStepTiles * 32.0).walkablePixel)
          } else {
            unit.agent.act("PvPWallBreach")
            Commander.attack(unit, piece)
          }
        })
        advancePick.isDefined
        }
    }
    claimed || idleTowardBuilding()
  }
}