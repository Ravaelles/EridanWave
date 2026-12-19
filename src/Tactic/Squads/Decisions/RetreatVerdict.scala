package Tactic.Squads.Decisions

import Lifecycle.PerGame

import scala.collection.mutable
import Micro.Actions.BehaviorContract
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.?
import Utilities.Time.Minutes

/**
 * Unified retreat verdict (no game access): one object owning the question
 * "is this unit retreating", updated by every reader on its own tick and
 * read by every consumer. Today the march arm and the technique march arm
 * re-derive the answer from overlapping but different inputs (the technique
 * arm adds canFlee and the storm hold; the march arm ignores both), on
 * different phases, from different vintages of shouldFight - so a
 * committed hull (canFlee=false) marches Retreating while its technique
 * walks or duels, and the audit counts a mixed frame neither reader can
 * see. The kernel below is the union of both arms; the memory beside it is
 * the shared bus both phases tick (sharp enter, timed release), so a
 * verdict that flickers fight for a frame or two - or a reader that ticks
 * late under a Planning skip - cannot drag the march home and back.
 * Keyed by unit id like the Latch family and swept per game the same way.
 */
object RetreatVerdict extends PerGame with BehaviorContract {
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)


  /** Release lag past the last fight edge, in frames (StarEngine answer). */
  val holdFrames: Int = 24

  /**
   * UMS opening grace, in frames (ten seconds at 24fps): even odds in
   * the first seconds of a micro map never rout the line - the UMS duel
   * is always joined, never judged before contact. Ladder games keep
   * their own verdict from frame zero.
   */
  val umsNoRetreatFrames: Int = 240

  def suppressUmsOpening(umsMode: Boolean, frame: Int): Boolean =
    umsMode && frame < umsNoRetreatFrames

  /**
   * No visible enemy ground warriors inside this, in tiles of the squad
   * centroid, and there is nothing to retreat from: the vote stays fight
   * no matter what the skirmish verdict just said, so Reinforcements
   * marching through empty ground never route on fog flicker or stale
   * news - and one hull's unseen ghost never routes the whole army
   * through the shared bus. Fog memories and fliers never count: only
   * live visible ground contact justifies a withdrawal.
   */
  val lonelyTiles: Double = 20.0

  def lonely(nearestEnemyWarriorTiles: Double): Boolean =
    nearestEnemyWarriorTiles > lonelyTiles

  /**
   * Visible-contact bar, in tiles (owner order, BetaStar f7825 flap):
   * with no VISIBLE enemy inside twenty tiles of the hull there is
   * nothing to retreat from, so retreat is not considered at all - the
   * bus neither enters nor sustains a verdict on fog memories, however
   * the release hysteresis reads the last fight. The pack stood dozens
   * of tiles from the nearest enemy while Rallying to pack medoid and
   * Retreat traded every planning tick, cohesion never closing,
   * because a remembered foe inside the eval window kept the advantage
   * under the release bar forever. One bar for every reader: entry,
   * sustain and the technique flee all read it.
   */
  val visibleContactTiles: Double = 20.0

  def visibleContact(nearestVisibleEnemyTiles: Double): Boolean =
    nearestVisibleEnemyTiles <= visibleContactTiles

  /**
   * Formation ban under retreat (pure flag for the suite, owner
   * order, BetaStar f16582): while retreating, NO formation leg
   * executes - Returning to slot overwrote the flee every
   * planning tick and the hull died between the two orders. Slot
   * returns and Guard-slot destinations stand down together; the
   * retreat walks the choke chain or the medoid only.
   */
  def blocksFormation(retreating: Boolean): Boolean =
    retreating

  /**
   * No-contact bar, in tiles (owner order): with no enemy unit inside
   * fifteen ground tiles of the hull there is nothing to retreat from -
   * back-line dragoons never route while the army fights ahead of them.
   * Ground path, not air: across a cliff the enemy is no pressure.
   * Visible non-buildings only: fog ghosts never route (like lonely),
   * and masonry does not chase - statics keep their own game.
   */
  val noContactTiles: Double = 15.0

  def noContact(nearestEnemyGroundTiles: Double): Boolean =
    nearestEnemyGroundTiles > noContactTiles

  /**
   * Clear-skies eval (owner order): with no live armed enemy inside
   * fifteen tiles of the hull there is nothing to run from - the eval
   * reads max instead of the global skim, so the release lets go the
   * same frame instead of holding the retreat into a death spiral at
   * parity. Same fifteen as every other far-from-contact read. Air and
   * ground warriors count (a Muta overhead is armed); static defense
   * keeps its own game (the Sunken shadow votes separately).
   */
  val evalClearTiles: Double = 15.0

  /** Max advantage, in ratio: clear skies mean nothing to run from. */
  val maxAdvantageRatio: Double = 9.99

  /** Clear-skies eval, in ratio: quiet means max, contact reads the skim. */
  def advantageOrMax(advantageRatio: Double, noArmedFoeNear: Boolean): Double =
    ?(noArmedFoeNear, maxAdvantageRatio, advantageRatio)

  /**
   * Quiet front (owner order, Crona scatter): against Zerg, a hull with
   * no live armed enemy inside fifteen tiles never retreats - neither
   * votes nor obeys one. Stragglers far from the grind used to ride the
   * army bus home while the pack fought on, scattering the line across
   * dozens of tiles with every hull owning a different frame.
   */
  def quietFront(vsZerg: Boolean, noArmedFoeNear: Boolean): Boolean =
    vsZerg && noArmedFoeNear

  /**
   * Early-cannon hold, in frames (owner order, PvP): before nine minutes,
   * with Dragoons out and a known enemy Cannon, the line holds instead of
   * routing - cannons are chewed, not fled. Only a badly holed Dragoon
   * (shields down past sixty) earns its way out - and never while the
   * wall mission is on: the wall grinds, nobody retreats from masonry.
   */
  val earlyCannonFrames: Int = Minutes(9)()

  /** Past this shield wound a Dragoon may route from early cannons. */
  val cannonHoldWound: Int = 60

  def holdsVsEarlyCannons(
    enemyIsProtoss: Boolean,
    dragoons: Int,
    frame: Int,
    enemyCannonKnown: Boolean,
    maxDragoonShieldWound: Int,
    wallInActive: Boolean): Boolean =
    enemyIsProtoss &&
      dragoons >= 1 &&
      frame < earlyCannonFrames &&
      enemyCannonKnown &&
      (maxDragoonShieldWound <= cannonHoldWound || wallInActive)

  /**
   * Unified verdict (pure numbers for the suite): a warrior that may flee,
   * holds no storm cast, lost the skirmish verdict and may retreat, holds
   * the retreat - unless no enemy warrior is near enough to run from, no
   * enemy unit at all stands inside fifteen ground tiles of the hull, or
   * fresh Dragoons face known early cannons in a mirror. Reavers keep
   * their own brain and Corsairs keep their hunt: neither
   * ever holds the shared verdict, so no bus vote drags them home. A
   * pressing dragoon never holds (owner order, DragZeal slowlots):
   * same kernel the sim vote reads, so the bus and the technique never
   * disagree about it. Matches the march arm where the arms agree; where
   * they differ (committed hulls, casting Templars) it sides with the
   * technique arm and the disagreement probes out against the march label.
   */
  def shouldHold(
    isWarrior: Boolean,
    isReaver: Boolean,
    isCorsair: Boolean,
    canFlee: Boolean,
    stormHold: Boolean,
    shouldFight: Boolean,
    totalHp: Int,
    unitsScore: Double,
    nearestArmedTiles: Double,
    proxyRush: Boolean,
    hardCounterKnown: Boolean,
    nearestEnemyWarriorTiles: Double = 0.0,
    pressSlowlot: Boolean = false,
    nearestEnemyGroundTiles: Double = 0.0,
    enemyIsProtoss: Boolean = false,
    dragoons: Int = 0,
    frame: Int = Int.MaxValue,
    enemyCannonKnown: Boolean = false,
    maxDragoonShieldWound: Int = Int.MaxValue,
    wallInActive: Boolean = false): Boolean =
    isWarrior &&
      ! isReaver &&
      ! isCorsair &&
      canFlee &&
      ! stormHold &&
      ! shouldFight &&
      ! lonely(nearestEnemyWarriorTiles) &&
      ! noContact(nearestEnemyGroundTiles) &&
      ! holdsVsEarlyCannons(enemyIsProtoss, dragoons, frame, enemyCannonKnown, maxDragoonShieldWound, wallInActive) &&
      ! pressSlowlot &&
      RetreatAllowed.forUnit(totalHp, unitsScore, nearestArmedTiles, proxyRush, hardCounterKnown)

  private val lastRaw = new mutable.HashMap[Int, Boolean]()
  private val fightEdgeFrame = new mutable.HashMap[Int, Int]()

  /**
   * Army-wide bus: one warrior's retreat retreats the whole army - a
   * split line feeds half its hulls into the grinder while the other
   * half walks home. Folded from the per-unit ticks below, one frame
   * behind (a frame's OR is final only once every reader ticked it).
   * Dead hulls stop ticking, so corpses fall out of the OR by
   * themselves. Same sharp-enter, timed-release shape as the unit bus.
   */
  private var armyFrame = Int.MinValue
  private var armyRaw = false
  private var closedRaw = false
  private var armyEdgeFrame = Int.MinValue

  /**
   * Retreat token (effectively private verdict): only the verdict mints
   * retreat permission, and only while the army holds the retreat. The
   * Retreating march label takes one to construct, so no other level
   * can route the army home - the compiler rejects it. Read the token
   * in the same frame as the guard that allowed the construction.
   */
  final class RetreatToken private[Decisions] ()

  object RetreatToken {
    private[Decisions] val held: RetreatToken = new RetreatToken()
  }

  def token(frame: Int): Option[RetreatToken] =
    if (heldArmy(frame)) Some(RetreatToken.held) else None

  // F3: no throwing mint. The only caller mints the token beside the
  // heldArmy read that guards it (MarchTerminus), so a second read at
  // the label can never split the frame or crash the march.

  /**
   * Verdict tick (one call per reader per tick): records the raw verdict
   * for the unit. Both phases call this on their own schedule; the last
   * writer wins the raw side, the hold below absorbs the skew. The tick
   * also folds into the army-wide OR, closed one frame behind - unless
   * toArmy is false (owner order, 4+3Zeal): a per-hull UMS fallback routes
   * only its own hull through the unit bus, never the army.
   * The release is hysteretic (owner order, BetaStar f18729): a held
   * retreat lets go only into fifteen percent advantage or better, so a
   * sim verdict flickering Yes/No on noise at parity cannot re-arm the
   * whole army every dozen frames. Same advantage read on both arms.
   */
  def update(id: Int, rawHold: Boolean, frame: Int, toArmy: Boolean = true, advantageRatio: Double = Double.PositiveInfinity, distMainTiles: Double = Double.PositiveInfinity, nearestVisibleEnemyTiles: Double = 0.0): Unit = {
    val wasHolding = lastRaw.getOrElse(id, rawHold)
    // Visible-contact gate (owner order): no visible enemy inside
    // twenty tiles means no retreat at all - neither a fresh vote nor
    // a hysteresis-sustained one. Fog memories never hold the bus.
    // The zero default reads as contact, same convention as the
    // shouldHold distance defaults; both production arms pass the
    // live read every tick.
    val effectiveHold = visibleContact(nearestVisibleEnemyTiles) &&
      RetreatRelease.keepHolding(wasHolding, rawHold, advantageRatio, distMainTiles)
    if (frame != armyFrame) {
      if (armyFrame != Int.MinValue && armyRaw != closedRaw) {
        if ( ! armyRaw) armyEdgeFrame = armyFrame
        closedRaw = armyRaw
      }
      armyFrame = frame
      armyRaw = false
    }
    armyRaw ||= effectiveHold && toArmy
    if (lastRaw.get(id).contains(effectiveHold)) return

    lastRaw(id) = effectiveHold
    if ( ! effectiveHold) fightEdgeFrame(id) = frame
  }

  /**
   * Retreat label (pure format for the suite): the verdict reason plus
   * both skim shares in tens, so a traceless game answers why it
   * retreated and at what odds - Retreat(OutOfContact 80vs20). Tens,
   * not units: the chain stays readable instead of exploding into a
   * distinct string per point of skim.
   */
  def retreatLabel(reason: String, usSkim: Double, foeSkim: Double): String = {
    val total = usSkim + foeSkim
    if (total <= 0) return reason

    val us = Math.round(10 * usSkim / total) * 10
    val shares = f"$us%.0fvs${100 - us}%.0f"
    if (reason.isEmpty) shares else s"$reason $shares"
  }

  /** Held verdict both readers obey: sharp enter, timed release. */
  def held(id: Int, frame: Int): Boolean =
    lastRaw.get(id) match {
      case None       => false
      case Some(raw)  => RetreatHold.held(raw, frame - fightEdgeFrame.getOrElse(id, frame), holdFrames)
    }

  /**
   * Held army verdict: the last closed frame's OR with the same timed
   * release. Every warrior retreats together or nobody does; a lone
   * corpse's stale vote never reaches a closed frame. Before the first
   * all-clear close there is no edge yet - the closed OR alone decides,
   * so an army nobody routed reads fight instead of wrapping around
   * through the minimum integer below the hold window.
   */
  def heldArmy(frame: Int): Boolean =
    if (armyEdgeFrame == Int.MinValue) closedRaw
    else RetreatHold.held(closedRaw, (frame - 1) - armyEdgeFrame, holdFrames)

  override def reset(): Unit = {
    lastRaw.clear()
    fightEdgeFrame.clear()
    armyFrame = Int.MinValue
    armyRaw = false
    closedRaw = false
    armyEdgeFrame = Int.MinValue
  }
}