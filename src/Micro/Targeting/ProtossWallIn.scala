package Micro.Targeting

import Information.Geography.Chokes
import Information.Battles.ArmyStrength
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.BehaviorContract
import Micro.Actions.Combat.Decisioning.Combat.Shared.NearestShot
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Squads.Decisions.{MarchDress, RetreatVerdict}
import Utilities.Latch
import Utilities.Time.Minutes
import Micro.Actions.BehaviorContract

/**
 * Protoss wall-in fight (thin seam over pure predicates): when three or
 * more Protoss buildings sit on the enemy natural choke early, the wall
 * is the fight - dragoons chew the building nearest the cluster instead
 * of milling in front of it, and a shared pick keeps the whole line on
 * one piece instead of each hull re-picking. A chewed hull steps off at
 * fifteen wound and comes back at thirteen (or with the bank behind it),
 * so the line grinds the wall down instead of donating dragoons one at
 * a time. Zealots are never claimed: blades have no business chewing
 * into cannons. Dark Templars keep their own brain.
 */
object ProtossWallIn extends BehaviorContract {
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

  /** Kite band: below this many shields the chewer steps off while cooling. */
  val kiteShields: Int = 40

  /** Kite while this far from ready, in frames: stepping off with a hot gun wastes the volley. */
  val kiteCooldownFrames: Int = 5

  /** Shields up to fight at all: below the floor the hull stands down. */
  def shieldsUp(shieldPoints: Int): Boolean =
    shieldPoints >= fightShieldFloor

  /**
   * Kite while cooling (pure flags for the suite, owner order): chewing
   * with low shields and a cold gun plants volleys into the answer -
   * step off instead, the way KiteAway spends movement, never fire.
   */
  def shouldKite(shieldPoints: Int, cooldownLeft: Int): Boolean =
    shieldPoints < kiteShields && cooldownLeft >= kiteCooldownFrames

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

  /**
   * Hold and chew only this close to a wall piece, in tiles: marching
   * twenty tiles to a chew through live guns donates the hull before
   * it ever shoots. Out of reach the march owns the approach.
   */
  val maxEngageTiles: Double = 9.0

  def inReach(distTiles: Double): Boolean = distTiles <= maxEngageTiles

  /** Holders need shields up: below this the hull retreats instead of
    * standing under the guns. */
  val minHoldShields: Int = 20

  def shieldsHold(shieldPoints: Int): Boolean = shieldPoints >= minHoldShields

  /** Detection only runs this early, in frames: late walls are sieges. */
  def detectFrames: Int = Minutes(9)()

  def detected(buildingCount: Int, frame: Int): Boolean =
    buildingCount >= enterBuildings && frame <= detectFrames

  def released(buildingCount: Int, frame: Int): Boolean =
    buildingCount <= releaseBuildings || frame > detectFrames

  def overrideNow(supplyUsed: Int, minerals: Int): Boolean =
    supplyUsed >= fightSupply || minerals >= fightMinerals

  def shouldFightWall(withdrawing: Boolean, supplyUsed: Int, minerals: Int): Boolean =
    ! withdrawing || overrideNow(supplyUsed, minerals)

  private val missionLatch = new Latch
  private val woundLatch = new Latch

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

  /** Outgunned (pure numbers for the suite): without a local edge the
    * wall mission stands down - retreat owns the frame outright and
    * the duel kites instead of planting into a losing grind. */
  def outgunned(wallUs: Double, wallFoe: Double): Boolean =
    wallFoe >= wallUs

  def check(unit: FriendlyUnitInfo): Boolean = {
    if ( ! unit.unitClass.isWarrior || unit.flying) return false
    if ( ! Protoss.Dragoon(unit)) return false
    if ( ! active()) return false
    // Retreat owns the frame when it is held: the wall mission never
    // outvotes a retreat, it only grinds walls nobody is dying on. The
    // verdict counts units, never masonry.
    if (RetreatVerdict.held(unit.id, With.frame)) return false
    // Stripped hulls never grind (owner order): below twenty shields
    // pressing hard means donating - the hull stands down instead.
    if ( ! shieldsUp(unit.shieldPoints)) return false

    val centroid = unit.squad.map(_.centroidGround).getOrElse(unit.pixel)
    val pieces = Chokes.enemyNaturalChoke.map(wallPiecesNear).getOrElse(Seq.empty)
      .filter(piece => unit.pixelDistanceEdge(piece) * Maff.inv32 <= maxEngageTiles)
    // Out of reach the march owns the approach: holding or chewing
    // twenty tiles out fights the enemy army with a wall mission.
    if (pieces.isEmpty) return false

    val withdrawing = woundLatched(unit.id, woundOf(unit))
    if ( ! shouldFightWall(withdrawing, With.self.supplyUsed200, With.self.minerals)) {
      // Holders stand only unpressured and shielded: mobile guns on top
      // or collapsed shields lift the mission - the hull retreats
      // instead of donating itself under the wall. Static fire alone
      // never lifts it: grinding under it is the job.
      val pressedByUnits = unit.matchups.threatsInRange.exists(t => ! t.unitClass.isBuilding)
      if (pressedByUnits || ! shieldsHold(unit.shieldPoints)) return false

      unit.agent.act("ProtossWallHold")
      Commander.hold(unit)

      return true
    }

    // No local edge, no grind (owner order, Drag_v_LingsUpg): without
    // the advantage the wall mission stands the frame down and retreat
    // owns it outright, while the duel kites instead of planting into
    // a losing trade. Maxed and banked lines keep their brute force.
    val (wallUs, wallFoe) = MarchDress.localSkim(unit, With.units.ours.view)
    if (outgunned(wallUs, wallFoe) && ! overrideNow(With.self.supplyUsed200, With.self.minerals)) return false

    // Near-side chew (owner order): whatever is in range and closer to
    // our main, by ground, than the nearest cannon is the near side -
    // the line chews toward home, never past the guns.
    val home = With.geography.ourMain.heart
    val cannonGround = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && Protoss.PhotonCannon(e)))(
      _.tile.groundTiles(home)).map(_.tile.groundTiles(home).toDouble).getOrElse(Double.PositiveInfinity)
    // Local +50% (owner order): the cannon bar reads the wall fight,
    // not the map - globally weak lines grind it only with a crushing
    // +100% local edge. Guns answer on the foe side (same warrior-plus-
    // statics skim as the duel and the pick filters): an empty warrior
    // window must never read as advantage in front of the gun it fears.
    // (localSkim above stays warriors-only: it feeds the outgunned bar,
    // which has its own suite-pinned meaning.)
    val localFoe = With.units.enemy.view.filter(e =>
      e.alive && (e.unitClass.isWarrior || e.unitClass.isStaticDefense) &&
        unit.pixelDistanceEdge(e) <= MarchDress.pushLocalTiles * 32.0).map(_.subjectiveValue).sum
    val localScore = ArmyStrength.score(wallUs, localFoe)
    val advantaged = Tactic.ForceGlobalAttack.staticAdvantaged(
      Tactic.ForceGlobalAttack.globallyWeak(ArmyStrength.score(
        With.battles.globalAttack.us.skimStrengthUnits,
        With.battles.globalAttack.enemy.skimStrengthUnits)),
      CannonDiscipline.advantaged(localScore),
      localScore)
    // Keep-off owns contact with the gun (owner order, BetaStar grind):
    // a dragoon inside its wound-scaled reach walks out instead of
    // designating anything - a designation the duel will not honor is
    // a flap seed, so the Retreat owns those frames outright. Weak
    // chewers keep their standoff outside the trigger.
    val nearestCannonTiles = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && Protoss.PhotonCannon(e)))(unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    if (CannonDiscipline.shouldLeave(nearestCannonTiles, unit.woundPercent(), advantaged)) return false

    // Units first (owner order, Drag_v_LingsUpg): a hittable warrior in
    // range outranks the masonry - designate the nearest one instead
    // of the wall piece, so the line answers contact instead of
    // chewing past it. Never a covered chase without +50%: walking a
    // covered warrior in is the same donation through a different
    // target, so the veto owns those frames exactly like the keep-off.
    val closeWarrior = Maff.minBy(unit.matchups.targetsInRange.view.filter(t =>
      t.alive && t.unitClass.isWarrior && unit.canAttack(t)))(unit.pixelDistanceEdge(_))
    val coverTarget = closeWarrior.filter(t =>
      With.units.enemy.exists(g =>
        g.alive && g.likelyStillThere && Protoss.PhotonCannon(g) && g.canAttack(t) &&
          ! Micro.Targeting.StaticPower.unpowered(g.isEnemy, g.unitClass.isBuilding, g.unitClass.isProtoss, g.powered) &&
          t.pixelDistanceEdge(g) <= g.pixelRangeAgainst(t) + Micro.Actions.Combat.Decisioning.Skirmish.FightRules.staticCoverMarginTiles * 32.0))
    if ( ! CannonDiscipline.coveredChase(isDragoon = true, targetCovered = coverTarget.isDefined, advantaged)) {
      closeWarrior.foreach(w => {
        unit.agent.toAttack = Some(w)
        unit.agent.toAttackSource = "wall-in"
        unit.agent.act("ProtossWallUnits")
        Commander.attack(unit, w)
      })
      if (closeWarrior.isDefined) return true
    }

    val chewable = pieces.view.filter(p =>
      unit.inRangeToAttack(p) &&
      p.tile.groundTiles(home) < cannonGround &&
      CannonDiscipline.mayPickCannon(Protoss.PhotonCannon(p), advantaged, inOurRange = true)).toSeq
    val hittableGuns = chewable.filter(p =>
      p.unitClass.isStaticDefense)
    // The approach tier obeys the same pick rule: walking at a vetoed
    // cannon to stand next to it is the same donation one frame later,
    // so far masonry owns the walk in and nothing owns a vetoed gun.
    // No pick means no order: the duel owns a quiet frame outright
    // instead of holding a stale destination under the guns.
    val approachable = pieces.view.filter(p =>
      p.tile.groundTiles(home) < cannonGround &&
        CannonDiscipline.mayPickCannon(Protoss.PhotonCannon(p), advantaged, inOurRange = false)).toSeq
    val pick = NearestShot.weakestGun(hittableGuns)
      .orElse(Maff.minBy(chewable)(_.pixelDistanceCenter(centroid)))
      .orElse(Maff.minBy(approachable)(_.pixelDistanceCenter(centroid)))
    pick.foreach(piece => {
      unit.agent.toAttack = Some(piece)
        unit.agent.toAttackSource = "wall-in"
      // Kite while cooling (owner order): chewing with low shields and
      // a cold gun plants volleys into the answer - step off to the
      // standoff instead, the way KiteAway spends movement, never fire.
      // Hot guns still spend; the weak standoff below owns the rest.
      // Out of range the approach below still owns the walk in.
      if (unit.inRangeToAttack(piece) && shouldKite(unit.shieldPoints, unit.cooldownLeft)) {
        unit.agent.act("ProtossWallKite")
        val standTiles = ProtossWallIn.weakStandTiles(unit.pixelRangeAgainst(piece) * Maff.inv32)
        Commander.move(unit, piece.pixel.project(unit.pixel, standTiles * 32.0).walkablePixel)
      }
      // Weak chewers stand a tile and a half further out (owner order):
      // below sixty HP the hull holds past its own reach instead of
      // grinding inside cannon range. In range it still spends - with
      // Singularity that outranges the cannons; out of range it backs
      // off to the standoff or holds it instead of donating.
      if (unit.totalHealth < ProtossWallIn.weakHp) {
        unit.agent.act("ProtossWallWeak")
        val standTiles = ProtossWallIn.weakStandTiles(unit.pixelRangeAgainst(piece) * Maff.inv32)
        if (unit.inRangeToAttack(piece)) Commander.attack(unit, piece)
        else if (unit.pixelDistanceEdge(piece) * Maff.inv32 < standTiles)
          Commander.move(unit, piece.pixel.project(unit.pixel, standTiles * 32.0).walkablePixel)
        else Commander.hold(unit)
      } else {
        unit.agent.act("ProtossWallIn")
        Commander.attack(unit, piece)
      }
    })

    pick.isDefined
  }
}