package Tactic.Squads.Decisions

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.BehaviorContract
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Latch
import Utilities.?

/**
 * Pack cohesion (owner order, the squad never splits): the one hard-recall
 * verdict for the whole line - a hull that must abandon its business
 * and walk home now, not when the ground is clear. One door: every
 * reader (march legs, terminus, duel behavior, standing swing, the
 * rush gate) asks `verdict` below and matches the typed answer -
 * nobody recomputes the inputs or ticks the latch behind its back
 * (registry-pinned, BehaviorContractRegistrySuite).
 * Two rows, one destination, first row wins:
 * - supreme-medoid: past the pack-size cohesion radius of the
 *   destination the hull walks it, company or not - a detached
 *   pair (or trio) is still detached, the split snake never
 *   coheres by itself;
 * - supreme-mate: with no squadmate inside a tile and a half the hull
 *   walks the anchor, however close to it - the duel there would be
 *   fought alone.
 * While retreating this verdict never fires at all (owner order,
 * BetaStar f15604): centering during a retreat lives only in the
 * march terminus regroup arm (past eight tiles of the medoid) -
 * cohesion rally orders trading against the flee was the flap.
 * The soft
 * rally (clear ground only), the vanguard outlier, the battle drift and
 * the close-ranks join keep their own gates beside it - this owns the
 * unconditional walk home, never their frames.
 * Pure rows decide, one shared latch holds - both the march leg and
 * the duel behavior tick the same memory, so the phases never disagree
 * about who walks (rule 11). The walk releases inside a tile and a
 * half of the anchor, never on the entry edge.
 */
object PackCohesion extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Supreme centroid, in tiles: past this of the anchor any warrior walks it, company or not. */
  val supremeCentroidTiles: Double = 5.0

  /** Supreme mate, in tiles: with no squadmate inside this the hull walks
    * the anchor - unless the local duel runs at least fifty percent hot.
    * Stays above the physical stacking floor (hulls cannot hold centers
    * inside half a tile): tenths like Stardust wait for march slots, so
    * slotless hulls always have a reachable release. */
  val supremeMateTiles: Double = 1.0

  /** Supreme local, in ArmyStrength points (100 is even): at or above
    * this the mate row stands down - a won fight may spread, chase and
    * surround instead of clumping. The centroid row never stands down:
    * distance is physical truth, not odds. */
  val supremeLocalAdvantage: Double = 150.0

  /** Slot exemption, in tiles (owner order, BetaStar ball): inside
    * this of its formation station the hull is in formation by
    * definition - no cohesion walk, whatever the anchor and the
    * mates say. Two tiles, not a hair: a formed line poses at slot
    * edges in natural spacing, and the old 0.7 exemption read every
    * posed hull as lost, so the recall kept dragging the line into
    * a ball on the anchor instead of letting it stand formed.
    * Hulls with no station never read as in slot. */
  val slotExemptTiles: Double = 2.0

  /** Rejoin arrival, in tiles: inside this of the recall destination
    * the hull is home - the walk releases past the entry edge, never
    * on it, so a breathing destination never trades the walk for a
    * slot mid-stride. */
  val rejoinArriveTiles: Double = 1.5

  /**
   * Arrived home (pure tiles for the suite, owner order, BetaStar
   * f8718): inside the arrival band of the destination the walk
   * executes NOTHING - packed hulls sit ~1-1.5 tiles center-to-
   * center, and the mate row kept firing rally orders at a mate
   * already there (the latch's fires edge beat its release edge),
   * trading Rallying against the retreat duel every planning
   * tick. The band is a hard gate now: entry needs distance at
   * or past it, whatever row fires.
   */
  def arrived(distTiles: Double): Boolean =
    distTiles < rejoinArriveTiles

  /** Minimum rally walk, in tiles (owner order, BetaStar f15604):
    * a rally order only ever fires when the destination stands
    * at least this far - sub-1.2-tile walks are pure order churn
    * between Rallying and Retreat labels. Applies to every rally
    * writer (verdict rows and the FixRetreat friend walk). */
  val minWalkTiles: Double = 1.2

  /** Worth walking (pure tiles for the suite). */
  def worthWalking(distTiles: Double): Boolean =
    distTiles >= minWalkTiles

  /** Armed-foe rally radius, in tiles (owner order): with no
    * armed enemy inside this of the hull, no rally to the medoid
    * fires at all - empty ground marches the legs instead. */
  val armedFoeTiles: Double = 20.0

  /** Armed foe near (pure tiles for the suite). */
  def armedFoeNear(distTiles: Double): Boolean =
    distTiles <= armedFoeTiles

  /** Nearest-neighbour suppression, in edge tiles (owner order):
    * a combat unit this close (edge-to-edge) means the hull is
    * already packed against somebody - no rally order fires. */
  val neighbourTiles: Double = 0.3

  /** Neighbour within suppression (pure tiles for the suite). */
  def neighbourWithin(edgeTiles: Double): Boolean =
    edgeTiles < neighbourTiles

  /**
   * Near warriors (shared counter): live warriors within tiles of the
   * hull - one loop so no caller drifts into its own radius or
   * membership. Self counts: the hull is its own closest company.
   */
  def countNear(center: FriendlyUnitInfo, units: Iterable[UnitInfo], tiles: Double): Int =
    units.count(u => u.alive && u.unitClass.isWarrior && center.tileDistanceCenter(u.pixel) <= tiles)

  /**
   * Hard-recall verdict (pure flags for the suite, owner order: the squad
   * never splits): which walk-home rule fires, if any. A hull inside its
   * formation station is in formation by definition - no walk,
   * unless no squadmate stands within a tile of it (owner order,
   * Steamhammer trailing zealot): the mate row then owns the walk
   * and its destination is that nearest mate himself, closing the
   * hull to one tile of a living friendly instead of posing alone
   * on a rear slot. A hull with a hittable enemy already inside
   * its own weapon reach never walks either (owner order,
   * BetaStar): standing next to the enemy it swings - the rally
   * walk turned its back and donated free shots while the duel
   * stages never got the frame. Otherwise the centroid row:
   * past five tiles of the fighting-front anchor the hull walks
   * it, company or not (a detached pair is still detached) -
   * even retreating, because fresh reinforcements rejoin the
   * median before any homeward answer (Steamhammer f6423). The
   * mate row keeps the retreat exemption: rallying into the guns
   * just fled feeds them. Ladder and UMS alike: distance is
   * physical truth, not matchup doctrine.
   */
  /** Recall rows, typed (owner order): which table line owns a walk
    * home - past the destination band, mateless inside it, or held
    * by the latch between edges with no row firing this frame. The
    * label keeps the trace vocabulary byte-for-byte. */
  sealed trait Row { def label: String }
  object Row {

    case object Centroid extends Row { val label = "supreme-medoid" }

    case object Mate extends Row { val label = "supreme-mate" }

    case object Latched extends Row { val label = "latched" }

    /** Soft clear-ground straggler walk (owner order): far past the
      * centroid with no company, or far off its station with nothing
      * hittable, on ground no enemy warrior closes on - same verdict
      * enum, same destination, its own latch edges below. */
    case object SoftClear extends Row { val label = "soft-clear" }

    /** Far-medoid return (owner order): past fifteen tiles of
      * the anchor a ready hull walks straight back to the
      * medoid, whatever company or station says - see
      * farReturn below. */
    case object Far extends Row { val label = "far-medoid" }
  }

  def row(
    retreating: Boolean,
    inSlot: Boolean,
    distCentroidTiles: Double,
    nearestMateTiles: Double,
    localAdvantage: Double,
    hasTargetInRange: Boolean = false,
    cohesionTiles: Double = supremeCentroidTiles): Option[Row] =
    if (hasTargetInRange) None
    else if ( ! retreating && nearestMateTiles > supremeMateTiles && localAdvantage < supremeLocalAdvantage) Some(Row.Mate)
    else if (inSlot) None
    else if (distCentroidTiles > cohesionTiles) Some(Row.Centroid)
    else None

  /** Hard recall (pure flags over the rows): any row fires, the hull walks. */
  def shouldRejoin(
    retreating: Boolean,
    inSlot: Boolean,
    distCentroidTiles: Double,
    nearestMateTiles: Double,
    localAdvantage: Double,
    hasTargetInRange: Boolean = false,
    cohesionTiles: Double = supremeCentroidTiles): Boolean =
    row(retreating, inSlot, distCentroidTiles, nearestMateTiles, localAdvantage, hasTargetInRange, cohesionTiles).isDefined

  private val rejoinHold = new Latch

  /**
   * Rally anchor (owner order): the medoid of the squad - the
   * living warrior closest to the component-wise median position
   * of ALL squad warriors. A real hull at the army's mass center,
   * never a bare centroid pixel behind the base: fresh
   * reinforcements walk to a teammate standing with the line,
   * not backward to an empty average. No mates falls back to the
   * centroid as before, and a hull never rallies to itself: a
   * lone blade trading alone still walks the pack. One anchor
   * for both phases (rule 11): the march leg and the duel
   * behavior read this, never their own mates list. Air and
   * ground packs keep their own skies and soil, like the
   * centroids they fall back to.
   */
  /** Medoid stickiness, in frames (owner order): the chosen
    * anchor hull stays the anchor for this long - the median
    * pixel itself is stable, but the closest hull to it can
    * flip frame to frame as the line mills, and a flipping
    * anchor re-picks every walk-home destination with it. */
  val medoidHoldFrames: Int = 20

  private val medoidBySquad = scala.collection.mutable.HashMap.empty[Int, (Int, FriendlyUnitInfo)]

  def rallyAnchor(squad: Tactic.Squads.Squad, unit: FriendlyUnitInfo): Pixel = {
    // Medoid anchor (owner order, Steamhammer fresh-dragoon retreat):
    // the living warrior closest to the component-wise median of
    // ALL squad warriors - a real hull the army mass actually
    // stands on, never a bare centroid pixel behind the base that
    // fresh reinforcements walk backward to while the line fights
    // ahead. The choice sticks for medoidHoldFrames (or until the
    // hull dies): one anchor unit per squad, remembered, so the
    // walk home leads at a teammate and not at a statistic.
    // No mates: the centroid stands in as before.
    val mates = squad.units.view.filter(o =>
      o != unit && o.alive && o.unitClass.isWarrior && o.flying == unit.flying).toSeq
    // Dragoon pool (owner order, Steamhammer split-snake): with
    // 2+ dragoons in the squad the median reads dragoon
    // positions only - everyone rallies to the dragoon core,
    // never to a median the zealot vanguard dragged forward.
    val dragoonMates = mates.filter(Protoss.Dragoon(_))
    val pool =
      if (useDragoonPool(dragoonMates.size + (if (Protoss.Dragoon(unit)) 1 else 0), dragoonMates.size)) dragoonMates
      else mates
    if (pool.isEmpty) ?(unit.flying, squad.centroidAir, squad.centroidGround)
    else {
      val key = System.identityHashCode(squad)
      medoidBySquad.get(key) match {
        case Some((stamp, anchorUnit)) if With.frame - stamp < medoidHoldFrames && pool.contains(anchorUnit) =>
          anchorUnit.pixel
        case _ =>
          val median = medianPixel(pool.map(_.pixel))
          val pick = pool.minBy(_.pixel.pixelDistanceSquared(median))
          medoidBySquad(key) = (With.frame, pick)
          pick.pixel
      }
    }
  }

  /** Medoid (pure pixels for the suite): the input pixel closest
    * to the component-wise median of the inputs. */
  def medoid(pixels: Seq[Pixel]): Pixel = {
    val median = medianPixel(pixels)
    pixels.minBy(_.pixelDistanceSquared(median))
  }

  /**
   * Recall destination (owner order, BetaStar ball): the hull's own
   * formation station when it has one, the fighting-front anchor
   * only when it does not. Every recalling hull used to walk the
   * same anchor pixel and stack into a ball on it; walking to
   * distinct stations spreads the same verdict over the formation
   * the squad already owns. All three recall readers (march legs,
   * terminus rejoin-first, duel behavior) measure and walk this
   * one destination, so the phases never disagree about home.
   */
  def recallDestination(squad: Tactic.Squads.Squad, unit: FriendlyUnitInfo): Pixel =
    unit.stationEngage.getOrElse(rallyAnchor(squad, unit))

  /**
   * Component-wise median (pure pixels for the suite): the middle x
   * with the middle y - the upper middle on even counts, deterministic
   * either way. Callers guarantee a non-empty pack; the anchor above
   * owns the empty side.
   */
  def medianPixel(pixels: Seq[Pixel]): Pixel = {
    require(pixels.nonEmpty, "median of no pixels - the anchor owns the empty side")
    val xs = pixels.map(_.x).sorted
    val ys = pixels.map(_.y).sorted
    Pixel(xs(xs.size / 2), ys(ys.size / 2))
  }

  /**
   * Latched recall (per-unit state, rule 11): the march leg and the
   * duel behavior tick the same memory, so a hull breathing on an entry
   * edge or read across two phase vintages walks one road home instead
   * of trading the walk for a duel every other frame. Entry is the
   * table above; release is the arrival alone - plus a hittable enemy
   * stepping inside weapon reach (owner order): the standing swing
   * owns those frames, and the walk re-enters once the reach is clear.
   */
  def holdRejoin(
    unitId: Int,
    retreating: Boolean,
    inSlot: Boolean,
    distCentroidTiles: Double,
    nearestMateTiles: Double,
    localAdvantage: Double,
    hasTargetInRange: Boolean = false,
    cohesionTiles: Double = supremeCentroidTiles): Boolean =
    rejoinHold(
      unitId,
      // Arrived gate (owner order): inside the arrival band no row
      // entry fires - the latch's fires edge otherwise beats its
      // release edge and rally orders chase a mate already there.
      fires    = shouldRejoin(retreating, inSlot, distCentroidTiles, nearestMateTiles, localAdvantage, hasTargetInRange, cohesionTiles) &&
        ! arrived(distCentroidTiles),
      releases = distCentroidTiles < rejoinArriveTiles || hasTargetInRange,
      initial  = shouldRejoin(retreating, inSlot, distCentroidTiles, nearestMateTiles, localAdvantage, hasTargetInRange, cohesionTiles) &&
        ! arrived(distCentroidTiles))

  /** Recall verdict, typed (owner order): the one answer every reader
    * matches on - stand down (in slot, victim in reach, or no row)
    * or walk home to this destination under this row. */
  sealed trait Verdict
  object Verdict {

    case object StandDown extends Verdict

    final case class WalkHome(row: Row, destination: Pixel) extends Verdict
  }

  /** Approach margin past weapon reach, in tiles (owner order,
    * Steamhammer Sunken oscillation): a hull this close to a
    * hittable enemy is already engaging - recall standing down
    * only inside weapon reach walked melee hulls away one step
    * before the swing, forever trading walk-out/walk-in at the
    * colony's edge. */
  val approachTiles: Double = 2.0

  /** In approach (pure pixels for the suite): edge distance within
    * own reach plus the approach margin. */
  def inApproach(distEdgePx: Double, rangePx: Double): Boolean =
    distEdgePx <= rangePx + approachTiles * 32.0

  /** Approach target (thin game seam): a hittable enemy in weapon
    * reach or inside the approach margin - the read every
    * cohesion caller passes as the victim flag, so no writer
    * recalls a hull that is already walking onto its target. */
  def hasApproachTarget(unit: FriendlyUnitInfo): Boolean =
    unit.matchups.targetsInRange.nonEmpty ||
      unit.matchups.targets.exists(t => unit.canAttackWithBonus(approachTiles, t))

  /** Cohesion needs a pack, in living warriors (owner order): below
    * two there is nobody to cohere with - a lone hull's anchor is
    * itself, and CoherePack rally-walking it to its own centroid is
    * pure jitter. Every cohesion read stands down under this. */
  val minCombatUnits: Int = 2

  /**
   * Rally exemption (pure flags for the suite, owner order): no
   * rally to the medoid AT ALL for special hulls - Reavers (their
   * brain owns the feet against statics), Observers (eyes keep
   * their posts), and every flying hull (air packs keep their own
   * skies; the medoid walk is a ground shape). Every cohesion
   * read stands down under this, far return included.
   */
  def rallyExempt(isReaver: Boolean, isObserver: Boolean, flying: Boolean): Boolean =
    isReaver || isObserver || flying

  /** Rally exemption (thin seam): the unit reads for the kernel above. */
  def rallyExempt(unit: FriendlyUnitInfo): Boolean =
    rallyExempt(Protoss.Reaver(unit), Protoss.Observer(unit), unit.flying)

  /**
   * Dragoon medoid pool (pure counts for the suite, owner order):
   * with two or more dragoons in the squad the medoid is computed
   * from dragoon positions exclusively - zealots and others
   * rally to the dragoon core, never to a median their own
   * vanguard dragged forward (the split snake). Below two
   * dragoons, or none beside this hull, the whole warrior pool
   * stands.
   */
  def useDragoonPool(squadDragoons: Int, dragoonMates: Int): Boolean =
    squadDragoons >= 2 && dragoonMates > 0

  /** Pack present (pure count for the suite). */
  def hasPack(combatUnits: Int): Boolean = combatUnits >= minCombatUnits

  private def packReady(squad: Tactic.Squads.Squad): Boolean =
    hasPack(squad.units.count(u => u.alive && u.unitClass.isWarrior))

  /** Main ground radius, in ground tiles from the main heart
    * (owner order, Steamhammer circle): inside this the army
    * poses and defends where it stands - recall walks near home
    * only traded destinations with the dress legs while the
    * mineral line fought alone. */
  val mainGroundTiles: Double = 6.0

  /** Inside the main ground (pure tiles for the suite). */
  def insideMainGround(distMainTiles: Double): Boolean =
    distMainTiles <= mainGroundTiles

  /**
   * Cohesion radius by pack size, in tiles (owner order,
   * Steamhammer split-snake): hulls pack ~1 tile each, so the
   * allowed spread from the medoid scales with the square root
   * of the pack - five hulls fit a 3x3 patch (radius two, no
   * hull past it), a hundred spread to nine. The old fixed
   * six-tile stand-down plus the company stand-down let a front
   * trio cohere among itself nine tiles out while the rear
   * trailed - the split snake with the smallest clash chance.
   * Fighting hulls still stand down on the approach target;
   * merely marching near mates no longer exempts a straggler.
   */
  def cohesionRadiusTiles(warriors: Int): Double =
    math.max(2.0, 0.9 * math.sqrt(math.max(1, warriors).toDouble))

  /** Near the medoid (pure tiles/count for the suite): inside
    * the size-scaled radius the hull is already home. */
  def nearCentroid(distTiles: Double, warriors: Int): Boolean =
    distTiles <= cohesionRadiusTiles(warriors)

  /** Far-medoid radius, in tiles (owner order): past this from
    * the rally anchor (the medoid) a ready hull always returns
    * - slot and main-ground stand-downs do not apply that far out. */
  val farMedoidTiles: Double = 15.0

  /** Far from the medoid (pure tiles for the suite). */
  def farEnough(distTiles: Double): Boolean =
    distTiles > farMedoidTiles

  /** Gun ready (pure cooldown for the suite). */
  def gunReady(cooldownLeft: Int): Boolean =
    cooldownLeft == 0

  /** Far return (pure flags for the suite, owner order): past
    * fifteen of the medoid, not retreating, gun ready - the
    * unconditional walk home. Retreat and a cooling gun are
    * the only exemptions. */
  def farReturn(distTiles: Double, retreating: Boolean, cooldownLeft: Int): Boolean =
    farEnough(distTiles) && ! retreating && gunReady(cooldownLeft)

  /** Retreat-regroup radius, in tiles from the medoid (owner
    * order, BetaStar f16561): while retreating past this from the
    * squad center, hulls walk the medoid first - rear hulls
    * forward, front hulls back in - and only inside the band may
    * the retreat continue toward the base. */
  val retreatRegroupTiles: Double = 8.0

  /** Retreat regroup (pure tiles for the suite): retreating and
    * still outside the regroup band - the medoid owns the feet,
    * never the homeward road. */
  def retreatRegroups(retreating: Boolean, distToMedoidTiles: Double): Boolean =
    retreating && distToMedoidTiles >= retreatRegroupTiles

  /** Armed foe near (thin seam): nearest live armed enemy -
    * warriors and shooting statics, fog memories included - in
    * edge tiles. The rally gate below reads it (owner order):
    * no armed enemy inside twenty tiles, no rally at all. */
  private def armedFoeNear(unit: FriendlyUnitInfo): Boolean = {
    val distTiles = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere &&
        (e.unitClass.isWarrior || (e.unitClass.isStaticDefense && e.unitClass.canAttack))))(
      unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    armedFoeNear(distTiles)
  }

  /** Cohesion applies (thin seam): a pack exists, the hull is past
    * six ground tiles from the main, outside the pack-size
    * radius of the medoid (cohesionRadiusTiles) - or inside its
    * own formation slot (the row reads that itself) - and an
    * armed enemy stands inside twenty tiles (owner order: no
    * armed foe, no rally). Local company no longer stands
    * cohesion down (owner order, Steamhammer split-snake): a
    * front trio nine tiles out is the split, not cohesion.
    * Baseless maps read infinitely far from main, so preset
    * duels keep cohesion. */
  private def cohesionApplies(unit: FriendlyUnitInfo, squad: Tactic.Squads.Squad): Boolean = {
    val packSize = squad.units.count(u => u.alive && u.unitClass.isWarrior)
    ! rallyExempt(unit) &&
    armedFoeNear(unit) &&
    hasPack(packSize) &&
      ! insideMainGround(RetreatHome.distMainTiles(unit)) &&
      ! nearCentroid(unit.pixelDistanceCenter(rallyAnchor(squad, unit)) * Maff.inv32, packSize)
  }

  /**
   * The verdict (thin game seam, owner order): destination, slot
   * read, nearest mate and local odds computed here, from the hull
   * and its squad - the five readers used to recompute all of them
   * (and drift: different retreat vintages, different bases).
   * Computed ONCE per hull per frame (owner order, predictability):
   * the first caller of the frame - the tactic phase in practice -
   * ticks the shared latch and stamps the answer; every later
   * reader that frame (march legs, terminus, duel behavior, rush
   * gate) reads the same verdict, so no reader can flip the latch
   * mid-frame with its own input vintage. `retreating` is therefore
   * the first caller's vintage (the army verdict on the march
   * side); duel-side readers keep their own retreat gates ahead of
   * this read, as ForceRally always did. Hypothetical reads that
   * must not tick go through `wouldWalkHome` instead.
   */
  def verdict(
    unit: FriendlyUnitInfo,
    squad: Tactic.Squads.Squad,
    retreating: Boolean,
    hasTargetInRange: Boolean): Verdict = {
    if (verdictFrame != With.frame) {
      verdictFrame = With.frame
      frameVerdicts.clear()
    }
    frameVerdicts.getOrElseUpdate(unit.id, computeVerdict(unit, squad, retreating, hasTargetInRange))
  }

  private var verdictFrame: Int = -1
  private val frameVerdicts = new scala.collection.mutable.HashMap[Int, Verdict]()

  private def computeVerdict(
    unit: FriendlyUnitInfo,
    squad: Tactic.Squads.Squad,
    retreating: Boolean,
    hasTargetInRange: Boolean): Verdict = {
    // Rally exemption (owner order): Reavers, Observers and every
    // flying hull never rally to the medoid - ahead of even the
    // far return below.
    if (rallyExempt(unit)) return Verdict.StandDown

    // Retreat owns the feet (owner order, BetaStar f15604):
    // while retreating the cohesion verdict never fires - the
    // centering behavior is OFF, Rallying trading against
    // Retreat every tick was the flap. Centering during a
    // retreat lives only in the terminus regroup arm (past
    // eight tiles of the medoid), never in this verdict.
    if (retreating) return Verdict.StandDown

    // Armed-foe gate (owner order): no armed enemy within twenty
    // tiles - no rally at all, far return included.
    if ( ! armedFoeNear(unit)) return Verdict.StandDown

    // Far-medoid return (owner order): past fifteen tiles of
    // the anchor a ready hull walks straight back to the
    // medoid - ahead of every stand-down below (slot, main
    // ground); retreat and a cooling gun exempt.
    // A pack must exist to return to (hasPack), as everywhere.
    val anchor = rallyAnchor(squad, unit)
    val anchorDistTiles = unit.pixelDistanceCenter(anchor) * Maff.inv32
    if (packReady(squad) && farReturn(anchorDistTiles, retreating, unit.cooldownLeft))
      return Verdict.WalkHome(Row.Far, anchor)

    if ( ! cohesionApplies(unit, squad)) return Verdict.StandDown

    val localAdvantage = unit.combatEval() * 100.0
    // Mate destination (owner order, Steamhammer trailing zealot):
    // when the mate row owns the walk, home is the nearest living
    // warrior himself - closing to one tile of him - not the slot
    // or anchor the old destination posed hulls alone on.
    val nearestMate = Maff.minBy(squad.units.view.filter(o => o != unit && o.alive && o.unitClass.isWarrior))(
      o => unit.pixelDistanceCenter(o.pixel))
    val nearestMateTiles = nearestMate.map(o => unit.tileDistanceCenter(o.pixel)).getOrElse(Double.PositiveInfinity)
    // Neighbour suppression (owner order, BetaStar f15604): a
    // combat unit already packed against this hull (edge under
    // 0.3 tiles) - no rally order fires at all.
    if (nearestMate.exists(m => neighbourWithin(unit.pixelDistanceEdge(m) * Maff.inv32)))
      return Verdict.StandDown

    val mateRowFires = ! retreating && nearestMateTiles > supremeMateTiles && localAdvantage < supremeLocalAdvantage
    val destination = if (mateRowFires) nearestMate.get.pixel else recallDestination(squad, unit)
    val distTiles = unit.pixelDistanceCenter(destination) * Maff.inv32
    // Minimum walk (owner order): under 1.2 tiles to the
    // destination the order is ignored - no rally churn.
    if ( ! worthWalking(distTiles)) return Verdict.StandDown

    val inSlot = unit.stationEngage.exists(station =>
      unit.pixelDistanceCenter(station) * Maff.inv32 <= slotExemptTiles)
    // Size-scaled band (owner order, Steamhammer split-snake):
    // the centroid row fires past the pack's own radius, not a
    // fixed five - small packs stay tight, big packs spread.
    val cohesionTiles = cohesionRadiusTiles(
      squad.units.count(u => u.alive && u.unitClass.isWarrior))
    if ( ! holdRejoin(
      unit.id, retreating, inSlot, distTiles, nearestMateTiles, localAdvantage, hasTargetInRange, cohesionTiles)) Verdict.StandDown
    else Verdict.WalkHome(
      row(retreating, inSlot, distTiles, nearestMateTiles, localAdvantage, hasTargetInRange, cohesionTiles).getOrElse(Row.Latched),
      destination)
  }

  /**
   * Would-be walk-home (pure read, owner order): would the recall
   * own this hull if no victim stood in reach? Same inputs and
   * latch semantics as a tick with hasTargetInRange = false, but
   * reads the latch instead of ticking it - the standing swing
   * asks this every frame it probes, and asking must never move
   * the memory the real verdict depends on.
   */
  def wouldWalkHome(unit: FriendlyUnitInfo, squad: Tactic.Squads.Squad): Boolean = {
    // Rally exemption (owner order): special hulls never walk home.
    if (rallyExempt(unit)) return false

    // Armed-foe gate (owner order): same read as the verdict.
    if ( ! armedFoeNear(unit)) return false

    // Far-medoid return (owner order), same read as the verdict:
    // past fifteen of the anchor with a ready gun the walk owns
    // the hull even where the gates below would stand it down.
    val anchor = rallyAnchor(squad, unit)
    if (packReady(squad) && farReturn(unit.pixelDistanceCenter(anchor) * Maff.inv32, retreating = false, unit.cooldownLeft))
      return true

    if ( ! cohesionApplies(unit, squad)) return false

    val localAdvantage = unit.combatEval() * 100.0
    val nearestMate = Maff.minBy(squad.units.view.filter(o => o != unit && o.alive && o.unitClass.isWarrior))(
      o => unit.pixelDistanceCenter(o.pixel))
    val nearestMateTiles = nearestMate.map(o => unit.tileDistanceCenter(o.pixel)).getOrElse(Double.PositiveInfinity)
    // Mate destination, same choice as the real verdict (owner order).
    val destination =
      if (nearestMateTiles > supremeMateTiles && localAdvantage < supremeLocalAdvantage)
        nearestMate.get.pixel
      else recallDestination(squad, unit)
    val distTiles = unit.pixelDistanceCenter(destination) * Maff.inv32
    // Arrived gate (owner order): inside the band, nothing walks -
    // same read as the real verdict's latch entry above.
    if (arrived(distTiles)) return false

    val inSlot = unit.stationEngage.exists(station =>
      unit.pixelDistanceCenter(station) * Maff.inv32 <= slotExemptTiles)
    val fires = shouldRejoin(
      retreating = false, inSlot, distTiles, nearestMateTiles, localAdvantage, hasTargetInRange = false,
      cohesionTiles = cohesionRadiusTiles(squad.units.count(u => u.alive && u.unitClass.isWarrior)))
    fires || (distTiles >= rejoinArriveTiles && rejoinHold.peek(unit.id))
  }

  private val softHold = new Latch

  /**
   * Soft-clear latch (pure flags over the moved SquadRally gates,
   * owner order, walk-stop-walk march flap): once soft-rallying,
   * the hull keeps walking home until an enemy warrior closes
   * inside fifteen or it arrives inside six of the centroid - a
   * breathing destination never trades the walk for a slot
   * mid-stride. Entry mirrors the pure gates beside it; the hold
   * is this latch. Ticked only by `softVerdict` below.
   */
  def softLatched(
    unitId: Int,
    distMedoidTiles: Double,
    matesNear: Int,
    distSlotTiles: Double,
    nearestFoeTiles: Double,
    targetsInRangeEmpty: Boolean): Boolean =
    softHold(
      unitId,
      fires    = (SquadRally.shouldRallyPack(distMedoidTiles, matesNear) ||
          (targetsInRangeEmpty && SquadRally.shouldRallyFar(distMedoidTiles, distSlotTiles))) &&
        nearestFoeTiles >= SquadRally.rallyFoeReleaseTiles,
      releases = nearestFoeTiles < SquadRally.rallyFoeReleaseTiles || distMedoidTiles < SquadRally.rallyArriveTiles,
      initial  = (SquadRally.shouldRallyPack(distMedoidTiles, matesNear) ||
          (targetsInRangeEmpty && SquadRally.shouldRallyFar(distMedoidTiles, distSlotTiles))) &&
        nearestFoeTiles >= SquadRally.rallyFoeReleaseTiles)

  /**
   * Soft-clear verdict (thin game seam, owner order): the
   * clear-ground row of the one cohesion verdict - WalkHome under
   * Row.SoftClear to the same recall destination the hard rows
   * walk, or StandDown. Eligibility (slot open, pack not attacking,
   * solo doctrines, no foe inside the clear radius) is the march
   * leg's gate and must pass before this is asked, exactly as the
   * soft latch was ticked before: ineligible reads never tick.
   */
  def softVerdict(
    unit: FriendlyUnitInfo,
    squad: Tactic.Squads.Squad,
    eligible: Boolean,
    distMedoidTiles: Double,
    matesNear: Int,
    distSlotTiles: Double,
    nearestFoeTiles: Double,
    targetsInRangeEmpty: Boolean): Verdict =
    if (eligible && cohesionApplies(unit, squad) && softLatched(
      unit.id, distMedoidTiles, matesNear, distSlotTiles, nearestFoeTiles, targetsInRangeEmpty)) {
      val destination = recallDestination(squad, unit)
      // Arrived gate (owner order): already at the destination -
      // the soft walk executes nothing, same band as the hard rows.
      if (arrived(unit.pixelDistanceCenter(destination) * Maff.inv32)) Verdict.StandDown
      else Verdict.WalkHome(Row.SoftClear, destination)
    } else Verdict.StandDown
}
