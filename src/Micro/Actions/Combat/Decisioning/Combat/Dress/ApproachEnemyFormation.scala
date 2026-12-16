package Micro.Actions.Combat.Decisioning.Combat.Dress
import Micro.Actions.Combat.Decisioning.Combat.Combat

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.Combat.Decisioning.Combat.Shared.VolleyHold
import Micro.Actions.Combat.Decisioning.Formation.CrescentLine
import Micro.Agency.Commander
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo}

/**
 * Formation approach (owner order: fight positions, never charges):
 * a warrior the duel sends to fight with nothing hittable and no
 * contact takes its formation slot instead of attack-moving - slots
 * when scattered, hold when slotted, creep when dressed with a target
 * past the gun. Melee closes anyway, retreats march home, active
 * chases stay with the duel, overwhelming lines charge as today.
 * Returns true when it moved or held the unit.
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

  /** Clear ground for the rally walk (thin read for the gate above):
    * no enemy warrior inside five tiles - the walk home never crosses
    * contact. Same foe radius the march rally reads, so both phases
    * agree on whose feet these are. */
  private def rallyClearOfFoes(unit: FriendlyUnitInfo): Boolean = {
    val nearestFoeTiles = Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.isWarrior))(
      unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)

    Tactic.Squads.Decisions.SquadRally.rallyClear(nearestFoeTiles)
  }

  /** Pack walk (shared legs for the dress approach): a scattered
   * hull walks to the pack centroid - the line advances as one, never
   * piecemeal through the forming gap. Same plant-first rule as the
   * dressed step above; the RallyPack act names the leg on the chain. */
  private def walkToPack(unit: FriendlyUnitInfo, combat: Combat): Boolean = {    val pack = unit.squad.map(squad => if (unit.flying) squad.centroidAir else squad.centroidGround)
    if (pack.isEmpty) return false

    if (plantsVolley(unit)) return false

    unit.agent.decision.set(pack.get.walkablePixel)
    combat.maneuvers.move()
    unit.agent.act("RallyPack")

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

    // Rally owns stragglers (owner order): past the pack leash the hull
    // rejoins the centroid instead of dressing - slots dress packs,
    // never scattered hulls. The dress walk below owns every other
    // frame: slots when scattered, hold when slotted, creep when
    // dressed with a target past the gun. Only on clear ground (owner
    // order): with an enemy warrior inside five tiles the duel owns
    // the frame - the rally never walks through contact.
    if (DressSnapshot.farFromPackHeld(unit) && rallyClearOfFoes(unit)) return walkToPack(unit, combat)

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
  /**
   * Crescent slot of this hull (pure read, no orders): the same slot
   * the dress walk below walks - shared so the debug view draws exactly
   * the formation the behavior owns, never a second vintage of it.
   * None means hold above (lone, blind or slotless packs).
   */
  /** Shared pack read: mates centroid and the nearest tracked
    * enemy warrior to it - the one anchor the crescent dresses on
    * and the push walks at. None means lone or blind pack. */
  private def matesAnchor(unit: FriendlyUnitInfo): Option[(Seq[FriendlyUnitInfo], Pixel, Pixel)] = {
    // Dark Templars never form up (owner order, BetaStar
    // stop-start): excluded from the arc's mates entirely, so
    // no slot is reserved for them and they never take one.
    val mates = unit.squad.map(_.units.filter(u => u.alive && u.unitClass.isWarrior && ! Protoss.DarkTemplar(u))).getOrElse(Seq.empty)
    if (mates.size < 2) return None

    val centroid = Maff.centroid(mates.map(_.pixel))
    val anchor = Maff.minBy(unit.matchups.threats.view.filter(t =>
      t.likelyStillThere && t.unitClass.isWarrior))(
      t => t.pixelDistanceCenter(centroid)).getOrElse(return None)

    Some((mates, centroid, anchor.pixel))
  }

  /** Pack anchor (shared read): where the pack's fight is - the
    * destination a hull with nothing hittable pushes at instead
    * of walking a slot. Walkable form of the crescent anchor. */
  def packAnchorFor(unit: FriendlyUnitInfo): Option[Pixel] =
    matesAnchor(unit).map(_._3.walkablePixel)

  def crescentSlotFor(unit: FriendlyUnitInfo): Option[Pixel] = {
    val (mates, centroid, anchorPixel) = matesAnchor(unit).getOrElse(return None)
    val anchorPx = (anchorPixel.x.toDouble, anchorPixel.y.toDouble)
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
    // Anchor floor per kind (owner order, 15Drag_v_16Drag): guns never
    // dress their rank inside seven of the anchor, blades never inside
    // four - a rank smaller than this stands under fire (guns) or
    // balls up (blades) instead of lining out. Contact still belongs
    // to the duel, never to the dress.
    val floorTiles = if (unit.unitClass.melee) CrescentLine.meleeFloorTiles else CrescentLine.rangedFloorTiles
    val radius = CrescentLine.closingRadius(avg, CrescentLine.rankRadius(sieged), floorTiles = floorTiles)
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
    if (idx < 0) return None

    val slot = slots(idx)
    Some(Pixel(slot._1.toInt, slot._2.toInt).walkablePixel)
  }

  private def crescentStep(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    val slotPx = crescentSlotFor(unit).getOrElse(return false)
    // Formation-owned feet (owner order): the drill freeze in the move
    // below stands down for this walk - the slot is the plan, not a
    // march order to veto.
    unit.agent.formationStep = true
    if (unit.pixelDistanceCenter(slotPx) <= 16.0) {
      Commander.hold(unit)

      return true
    }

    unit.agent.decision.set(slotPx)
    combat.maneuvers.move()

    true
  }
}
