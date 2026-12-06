package Micro.Actions.Combat.Decisioning.Combat.Dress
import Micro.Actions.Combat.Decisioning.Combat.Combat

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.Combat.Decisioning.Combat.Shared.VolleyHold
import Micro.Actions.Combat.Decisioning.Formation.AdjustLineBack
import Micro.Actions.Combat.Decisioning.Formation.AdjustLineForward
import Micro.Actions.Combat.Decisioning.Formation.AdjustLineMate
import Micro.Actions.Combat.Decisioning.Formation.AdjustLineVerdict
import Micro.Actions.Combat.Decisioning.Formation.CrescentLine
import Micro.Agency.Commander
import ProxyBwapi.Races.Terran
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}
import Tactic.Squads.Decisions.SquadState

/**
 * Formation approach (owner order: fight positions, never charges):
 * a warrior the duel sends to fight with nothing hittable and no
 * contact dresses the line instead of attack-moving - slots when
 * scattered, hold when slotted, creep when dressed with a target past
 * the gun. Melee closes anyway, retreats march home, active chases
 * stay with the duel, overwhelming lines charge as today. Returns true
 * when it moved or held the unit.
 */
object ApproachEnemyFormation extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWarrior && unit.canMove
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWarrior && unit.canMove
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /**
   * Formation distance, in tiles (owner order): dress the line once a
   * seen enemy stands inside it - fifteen against Terran siege tanks
   * (their shells outrange the line), twelve against everyone else.
   * Farther out the march owns the walk.
   */
  def formationRangeTiles(terranSieged: Boolean): Double =
    if (terranSieged) 15.0 else 12.0










  /**
   * AdjustLine seam (owner order: never pose ahead of the pack): a hull
   * ahead of the average walks straight back to average-minus-tolerance
   * instead of dueling alone. Shared by engage()'s first claim and the
   * Formation behavior so both draw the same line. Formation pending
   * only: the ban in the body never lets it own a fighting frame.
   */
  def adjustLine(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    val drilling = unit.squad.exists(squad => SquadState.update(squad, With.frame) == SquadState.FormationPending)
    val packFighting = DressSnapshot.packFighting(unit)
    if ( ! AdjustLineVerdict.ownsFormingFrame(drilling, packFighting)) {
      // Decline ledger (owner order, 4+3Zeal): name the closed gate so
      // the trace answers why a hull never dresses - same shape as the
      // CloseGate decline ledger below the duel. Change-only like every
      // other probe.
      Debugging.Probe.note("DressGate", unit.id, s"ban drill=$drilling fighting=$packFighting")

      return false
    }

    // True stragglers walk to the pack (owner order, 4+3Zeal): past the
    // pack leash the hull rejoins the centroid; inside the leash the
    // dress below owns the frame. Rallying to the nearest mate preempts
    // the dress forever - mates always stand past half a tile - so the
    // line never forms and split clusters never merge.
    if (DressSnapshot.farFromPack(unit)) return walkToPack(unit, combat)

    // One snapshot for both gaps (owner order): the vanguard and
    // the rear read the same line, never two vintages of it - a
    // foe that dies between the two reads used to dress one step
    // and yield the next. Yield first, then advance, like before.
    DressSnapshot.lineSnapshot(unit) match {
      case Some((snap, foe, own, avg)) if AdjustLineVerdict.appliesYield(snap, AdjustLineBack.vanguardGateTiles) =>
          // Ahead of the pack: yield back toward the line (unchanged).
          walkDressedStep(unit, combat, foe, AdjustLineBack.yieldStep(own, avg))
      case Some((snap, foe, own, avg)) if AdjustLineVerdict.appliesAdvance(snap, AdjustLineBack.vanguardGateTiles) =>
          // Behind the pack (owner order, Drag_v_HydraUpg): walk up to
          // the line - the forward twin of the yield above, same walk,
          // opposite step. Never the leash: aheadOfPack reads the
          // vanguard verdict only.
          walkDressedStep(unit, combat, foe, AdjustLineForward.advanceStep(own, avg))
      case Some((snap, foe, own, avg)) =>
        // Mate closeness second (owner order, 4+3Zeal): the line first,
        // then the pack - a hull past fifteen hundredths of edge from
        // its nearest mate steps in. Mate-first walking split the pack
        // into two lines, so the dress above always votes first. The
        // hold below names its numbers, so the trace answers why a
        // parked hull never tightens.
        DressSnapshot.rallyMate(unit) match {
          case Some(mate) if AdjustLineVerdict.appliesMateClose(unit.pixelDistanceEdge(mate) * Maff.inv32) =>
            walkMateClose(unit, combat, mate.pixel)
          case Some(mate) =>
            Debugging.Probe.note("DressGate", unit.id, f"hold own=$own%.1f avg=$avg%.1f mateEdge=${unit.pixelDistanceEdge(mate) * Maff.inv32}%.2f")

            false
          case _ =>
            Debugging.Probe.note("DressGate", unit.id, f"hold own=$own%.1f avg=$avg%.1f mate=-")

            false
        }
      case _ =>
        Debugging.Probe.note("DressGate", unit.id, "blind")

        false
    }
  }

  /**
   * Dressed walk (shared legs for both dress directions): loaded
   * volleys plant first, then the step walks. The direction lives in
   * the pinned step kernels, never here - this only executes.
   */
  private def walkDressedStep(unit: FriendlyUnitInfo, combat: Combat, foe: Pixel, stepTiles: Double): Boolean = {
    if (plantsVolley(unit)) return false

    val stepped = unit.pixel.project(foe, stepTiles * 32.0).walkablePixel
    unit.agent.decision.set(stepped)
    combat.maneuvers.move()
    unit.agent.act("AdjustLine")

    true
  }

  /** Loaded volleys plant first (owner order, ZDLH stand-off):
   * stepping a loaded gun out of its own firing solution donates
   * the volley for footwork. The duel owns the frame instead. One
   * check for every dress leg - the rally below plants like the
   * ladder above. */
  private def plantsVolley(unit: FriendlyUnitInfo): Boolean =
    VolleyHold.shouldVolley(
      retreating = false,
      unit.cooldownLeft,
      unit.matchups.targetsInRange.nonEmpty)

  /** Pack walk (shared legs for the dress approach): a scattered
   * hull walks to the pack centroid - the line advances as one, never
   * piecemeal through the forming gap. Same plant-first rule as the
   * dressed step above; the RallyPack act names the leg on the chain. */
  private def walkToPack(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    val pack = unit.squad.map(squad => if (unit.flying) squad.centroidAir else squad.centroidGround)
    if (pack.isEmpty) return false

    if (plantsVolley(unit)) return false

    unit.agent.decision.set(pack.get.walkablePixel)
    combat.maneuvers.move()
    unit.agent.act("RallyPack")

    true
  }

  /** Mate-close walk (shared legs for the dress approach): a hull past
   * the mate band walks the excess toward its nearest mate - tighten
   * the formed line, never pose at the enemy alone. Same plant-first
   * rule as the dressed step above, same act on the chain. */
  private def walkMateClose(unit: FriendlyUnitInfo, combat: Combat, mate: Pixel): Boolean = {
    if (plantsVolley(unit)) return false

    val edgeTiles = unit.pixelDistanceEdge(mate) * Maff.inv32
    val stepped = unit.pixel.project(mate, AdjustLineMate.closeStep(edgeTiles, AdjustLineVerdict.mateCloseBandTiles) * 32.0).walkablePixel
    unit.agent.decision.set(stepped)
    combat.maneuvers.move()
    unit.agent.act("AdjustLine")

    true
  }

  /** Dress release margin, in tiles: the line holds formation past the
   * edge it formed at, instead of flapping on sight flicker. */
  val releaseMarginTiles: Double = 1.5

  /** Screen hold, in tiles: a screened stride stops this past gun range,
   * so guns walk with the line but never enter contact before the blades. */
  val screenHoldTiles: Double = 1.0

  /**
   * Screened stride (pure tiles for the suite): an unscreened stride
   * walks whole; a screened one clamps so the gap stays past gun range
   * plus the hold instead of freezing the hull ten tiles out.
   */
  def screenedStride(screened: Boolean, strideTiles: Double, gapTiles: Double, rangeTiles: Double): Double =
    if ( ! screened) strideTiles
    else math.max(0.0, math.min(strideTiles, gapTiles - rangeTiles - screenHoldTiles))

  /** Pack contact, in tiles: an enemy this close to any blade means the pack brawls. */
  val packContactTiles: Double = 2.0

  /** Pack release, in tiles: the dress resumes only once every blade stands this clear. */
  val packReleaseTiles: Double = 3.5

  /**
   * Pack fight signs (pure booleans for the suite): one fighting mate
   * releases the dress - firing, engaged upon, holding a hittable
   * target, standing inside an enemy gun, or with an enemy inside
   * contact range. The 2.0 edge is the entry; the all-clear below is
   * the release.
   */
  def packMateFights(
    fired: Boolean,
    engagedUpon: Boolean,
    hasHittable: Boolean,
    hasThreatInRange: Boolean,
    nearestFoeTiles: Double): Boolean =
    fired || engagedUpon || hasHittable || hasThreatInRange || nearestFoeTiles <= packContactTiles

  /**
   * Pack all-clear (pure booleans for the suite): the dress resumes
   * only with no fight sign on the mate and every foe past the release
   * band - the 2.0/3.5 hysteresis never flaps the line on the edge.
   */
  def packClear(
    fired: Boolean,
    engagedUpon: Boolean,
    hasHittable: Boolean,
    hasThreatInRange: Boolean,
    nearestFoeTiles: Double): Boolean =
    ! fired && ! engagedUpon && ! hasHittable && ! hasThreatInRange && nearestFoeTiles > packReleaseTiles

  def run(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    if ( ! DressSnapshot.eligible(unit, combat)) return false

    // AdjustLine (owner order: never pose ahead of the pack): while the
    // line is still forming, a hull standing ahead of its squad average
    // walks back to average-minus-tolerance instead of dueling alone -
    // the alternative is exactly the donated vanguard we keep burying.
    if (adjustLine(unit, combat)) return true

    unit.agent.act("Dress")

    // Single-rank crescent (owner order, 15Drag_v_16Drag): one shared
    // anchor - the nearest tracked enemy to the pack centroid - and one
    // arc at twelve and a half tiles. Hulls take slots in tangent
    // order and never cross; arrived hulls hold the rank instead of
    // milling. The metronome, the march slots and the stall nudge each
    // read a different picture of the enemy - the arc replaces all
    // three with one vintage.
    if (crescentStep(unit, combat)) return true

    // Explicit hold, not the stationary skip: a standing hull keeps
    // whatever order it already holds (map attack-moves, stale
    // marches), so the freeze must own the order outright - one
    // hold through the door (MoveHold), never a bypass-then-hold
    // double.
    Commander.hold(unit)

    true
  }

  /**
   * Crescent step (one shared arc for the pack): the slot of this hull
   * on the twelve-and-a-half arc around the nearest tracked enemy to
   * the pack centroid, walked in tangent order. Arrived hulls hold the
   * rank; blind packs hold the line. None means hold above.
   */
  private def crescentStep(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    val mates = unit.squad.map(_.units.filter(u => u.alive && u.unitClass.isWarrior)).getOrElse(Seq.empty)
    if (mates.size < 2) return false

    val centroid = Maff.centroid(mates.map(_.pixel))
    val anchor = Maff.minBy(unit.matchups.threats.view.filter(t =>
      t.likelyStillThere && t.unitClass.isWarrior))(
      t => t.pixelDistanceCenter(centroid)).getOrElse(return false)
    val anchorPx = (anchor.pixel.x.toDouble, anchor.pixel.y.toDouble)
    val facingPx = (centroid.x.toDouble, centroid.y.toDouble)
    // Closing rank (owner order, Zeal_v_Lings): the arc walks down at
    // the enemy while out of contact instead of posing at twelve and
    // a half - slots are a direction, never a destination.
    val gaps = mates.map(m => (m.pixel.x.toDouble, m.pixel.y.toDouble))
    val avg = CrescentLine.packGapToAnchor(gaps, anchorPx)
    // Race split (owner order): the same crescent dresses outside
    // siege shells against sieged tanks, twelve and a half elsewhere.
    val sieged = unit.matchups.threats.exists(t =>
      t.likelyStillThere && Terran.SiegeTankSieged(t))
    val radius = CrescentLine.closingRadius(avg, CrescentLine.rankRadius(sieged))
    val slots = CrescentLine.slots(
      anchor = anchorPx,
      facing = facingPx,
      count = mates.size,
      radiusTiles = radius,
      spacingTiles = CrescentLine.spacingTiles)
    // Tangent order (no crossing): hulls and slots pair along the arc
    // tangent in the same order.
    val tx = -(facingPx._2 - anchorPx._2)
    val ty = facingPx._1 - anchorPx._1
    val order = mates.sortBy(m => m.pixel.x * tx + m.pixel.y * ty)
    val idx = order.indexWhere(_.id == unit.id)
    if (idx < 0) return false

    val slot = slots(idx)
    val slotPx = Pixel(slot._1.toInt, slot._2.toInt).walkablePixel
    if (unit.pixelDistanceCenter(slotPx) <= 16.0) {
      Commander.hold(unit)

      return true
    }

    unit.agent.decision.set(slotPx)
    combat.maneuvers.move()

    true
  }
}
