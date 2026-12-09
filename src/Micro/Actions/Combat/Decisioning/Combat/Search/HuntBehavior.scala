package Micro.Actions.Combat.Decisioning.Combat.Search

import Lifecycle.{PerGame, With}
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Formation.FormationHold
import Micro.Agency.Commander
import Micro.Targeting.StickyAnchor
import Micro.Targeting.SearchSpots
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Time.Minutes

/**
 * Blind mop-up (owner order, 8Zeal_v_LingUp): a warrior with fight
 * consensus but no useful target walks the nearest remembered hittable
 * enemy down - with no live enemy in sight the timeout is the only
 * alternative, and the line dressed at ghosts until the clock ran out
 * (11/1 at 4820 frames). Gated on zero visible enemy warriors: any live
 * contact belongs to the duel and the formation, never to a ghost hunt -
 * hunting with visible enemies present walked the vanguard out of the
 * line from frame zero. UMS duels only: no economy and static
 * vicinities, so mop-up is always right; macro columns ride the march
 * and must not chase remembered contacts. Assigns the target and
 * yields - the pipeline below owns the move through the break
 * conditions, so the advance stays slot-bound and confidence-gated.
 * Reavers keep their pair doctrine (BeReaver owns their movement).
 */
object HuntBehavior extends PerGame with Micro.Actions.BehaviorContract {

  /** Sight margin past which an invisible target is a ghost, not a contact. */
  val sightMarginPixels: Double = 32.0

  /**
   * Roam latch (owner order, unit-state follow-up N1): one holder for
   * every mop-up roam - once blind, a hull keeps roaming its spot
   * through distant sighting blips instead of ping-ponging with the
   * terminus walk every few frames (ZealDrag_v_Lings mill: global
   * sightings flicker as edge lings pop in and out). Local contact
   * releases immediately: the duel owns live contacts, never the roam.
   * Per-unit, reset per game with the rest; stale holds self-correct
   * (blind refires, contact releases).
   */
  private val roamLatch = new Utilities.Latch

  override def reset(): Unit = roamLatch.reset()

  /**
   * Held roam read (one vintage for every mop-up leg and gate): blind
   * fires, local contact releases, distant blips hold. Walk and Hunt
   * read the same hold, so both roam the same spot through the same
   * flicker instead of trading destinations.
   */
  def roamHeld(unit: FriendlyUnitInfo): Boolean = {
    val blind =
      ! With.units.enemy.exists(e => e.alive && e.visible && e.unitClass.isWarrior) &&
      ! huntables(unit).exists(t => isFresh(With.framesSince(t.lastSeen), t.unitClass.isBuilding))
    val held = roamLatch(unit.id, fires = blind, releases = unit.matchups.threatsInRange.nonEmpty)
    // Flip ledger (owner order, unit-state follow-up N1): a held roam
    // flipping every few frames names the flickering input - distant
    // blips must hold, local contact must release. Unarmed by default,
    // change-only when armed.
    Debugging.Probe.note("RoamHold", unit.id, held.toString)

    held
  }

  /**
   * Unit context gate (no game beyond the unit): hunting is warriors'
   * work - non-warriors, Reavers (pair doctrine) and immobile or
   * loaded hulls never reach here, whatever the map or the targets.
   * Map, targets and the verdict stay in the gate below; this answers
   * only which hulls may hunt at all. The run keeps its own checks
   * for direct callers, so both paths agree by construction.
   */
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isWarrior && ! Protoss.Reaver(unit) && unit.canMove && ! unit.loaded
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  def run(unit: FriendlyUnitInfo, roamHeld: Boolean = false, stuck: Boolean = false): Boolean = {
    val target = unit.agent.toAttack
    if ( ! shouldHunt(
      umsMode             = With.umsMode,
      hasVisibleEnemies   = With.units.enemy.exists(e => e.alive && e.visible && e.unitClass.isWarrior),
      isWarrior           = unit.unitClass.isWarrior,
      isReaver            = Protoss.Reaver(unit),
      canMove             = unit.canMove && ! unit.loaded,
      hasTarget           = target.isDefined,
      targetVisible       = target.forall(_.visible),
      targetBeyondPursuit = target.exists(t => unit.pixelsToGetInRange(t) > FormationHold.holdPursuitTiles * 32.0),
      targetBeyondSight   = target.exists(t => ! t.visible && unit.pixelsToGetInRange(t) > unit.sightPixels + sightMarginPixels),
      verdictDuel         = Tactic.Squads.Decisions.MotionVerdict.held(unit.id, With.frame) == Tactic.Squads.Decisions.MotionVerdict.Duel,
      dressHeld           = Tactic.Squads.Decisions.MotionVerdict.held(unit.id, With.frame) == Tactic.Squads.Decisions.MotionVerdict.Dress,
      roamHeld            = roamHeld,
      stuck               = stuck)) return false

    val foe = latchedTarget(unit)
    if (foe.isEmpty) return false

    // Busted memory (owner order 2026-12-09, Upg stare-down): the
    // memory's pixel is under live vision right now with nothing left
    // within ten tiles - the brown-background position is wrong, so
    // release the latch and let the roam below pick a new target
    // instead of attacking empty ground. Visible foes never bust:
    // live contact belongs to the duel, never to a ghost check.
    if ( ! foe.get.visible && SearchSpots.spotBusted(
      foe.get.pixel.tile.valid && foe.get.pixel.tile.visible,
      With.units.enemy.count(e => e.alive && e.totalHealth >= 1 && e.pixelDistanceCenter(foe.get.pixel) <= SearchSpots.bustTiles * 32.0))) {
      unit.agent.huntTarget = None

      return false
    }

    // Reachable prey only (owner order, UMS cliff ghosts): never
    // designate a target with no land path - an attack-move at a
    // memory behind a cliff clamps at the wall and hangs there,
    // re-issued forever while the hull never arrives and never fires.
    // Declining hands the frame to the roam below, which only walks
    // checked, reachable ground instead. Fliers skip the check, like
    // the walk-down beside it.
    if ( ! unit.hasLandPathTo(foe.get)) {
      Debugging.Probe.note("Hunt", unit.id, s"unreachable ${foe.get.pixel.x},${foe.get.pixel.y}")
      // Release the latch: an unreachable memory is huntable and fresh
      // forever, so holding it would pin this decline every frame -
      // the next frame roams or picks the next memory instead.
      unit.agent.huntTarget = None

      return false
    }

    unit.agent.act("Hunt")
    unit.agent.toAttack = Some(foe.get)
    unit.agent.toAttackSource = "hunt"
    // Visible prey belongs to the duel: it advances through the break
    // conditions, slot-bound and confidence-gated. An invisible memory
    // gets no such owner - the line would dress against the ghost
    // instead of walking it down (Goon_v_DT posed and died standing),
    // so the hunt keeps the old attack-move and the feet keep moving.
    if (foe.get.visible) return false

    Commander.attackMove(unit, foe.get.pixel)

    true
  }

  def huntables(unit: FriendlyUnitInfo): Seq[UnitInfo] =
    With.units.enemy.view.filter(e =>
      e.alive
      && ! e.busted
      && unit.canAttack(e)
      && (e.likelyStillThere
        || remembersMobile(With.framesSince(e.lastSeen))
        || (e.unitClass.isBuilding && e.lastSeen > 0))).toSeq

  /**
   * Latched mop-up pick (owner order, endgame Walk<->Hunt timeouts):
   * while the committed memory stays huntable AND fresh the hunt owns
   * its frame over the Walk gait - the two voted separately every few
   * frames and neither committed, so the clock ran out on won games.
   * Releases: target dead or forgotten, nothing huntable left, the
   * memory gone stale (unseen ghosts never die, so death alone cannot
   * release - staleness is the release), or a visible contact (the
   * duel owns live contacts outright - the run below assigns the pick
   * and yields, exactly like an unlatched frame). UMS duels only,
   * like the hunt itself: macro columns must never chase remembered
   * contacts.
   */
  def latchedTarget(unit: FriendlyUnitInfo): Option[UnitInfo] = {
    val held = resolveHeld(unit, huntables(unit), unit.agent.huntTarget)
    held.foreach(id => { unit.agent.huntTarget = Some(id); unit.agent.huntFrame = With.frame })
    if (held.isEmpty) unit.agent.huntTarget = None

    held.flatMap(id => huntables(unit).find(_.id == id))
  }

  /**
   * Read-only latched pick (no writes): what the hunt would walk -
   * shared by the run below and the fight snapshot, so prediction and
   * dispatch read one vintage. The writes stay in latchedTarget.
   */
  def pickLatched(unit: FriendlyUnitInfo): Option[UnitInfo] = {
    val held = resolveHeld(unit, huntables(unit), unit.agent.huntTarget)

    held.flatMap(id => huntables(unit).find(_.id == id))
  }

  /** Held-id resolution (one home for the latch math): the fresh
    * challenger nearest the hull, or the sticky incumbent when it is
    * still alive, fresh and legal. No writes - callers own the pins. */
  private def resolveHeld(unit: FriendlyUnitInfo, cands: Seq[UnitInfo], mem: Option[Int]): Option[Int] = {
    val alive = mem.flatMap(id => With.units.getId(id)).exists(_.alive)
    val legal = mem.exists(id => cands.exists(_.id == id))
    val challenger = Maff.minBy(cands.filter(t => isFresh(With.framesSince(t.lastSeen), t.unitClass.isBuilding)))(unit.pixelDistanceCenter(_)).map(_.id)
    challenger match {
      case Some(pid) => Micro.Targeting.StickyAnchor.next(mem, alive && freshMem(unit, mem), legal, pid)
      case None      => None
    }
  }

  /** The incumbent memory is still fresh enough to hold (or a building). */
  private def freshMem(unit: FriendlyUnitInfo, mem: Option[Int]): Boolean =
    mem.flatMap(id => With.units.getId(id)).exists(t => isFresh(With.framesSince(t.lastSeen), t.unitClass.isBuilding))

  /**
   * Mop-up hold gate (read-only): a latched huntable memory owns the
   * march gait for the frame - but only while it is fresh. A stale
   * latch releases inside latchedTarget, so the gate must not hold
   * the march for a ghost the hunt itself already dropped, or Walk
   * stands down for nothing while the cooling slide owns every frame.
   * No side effects: WalkStage calls this before deciding, the write
   * happens in latchedTarget beside the pick, never in a gate.
   */
  def huntLatched(unit: FriendlyUnitInfo): Boolean =
    With.umsMode && unit.agent.huntTarget.exists(id =>
      With.units.getId(id).exists(t =>
        isFresh(With.framesSince(t.lastSeen), t.unitClass.isBuilding) &&
        huntables(unit).exists(_.id == id)))

  /**
   * Memory horizon (pure frames for the suite): mobiles go stale three
   * minutes after contact (squad HuntContact parity) - they walk away.
   * Buildings never move, so a seen-once hall stays huntable until it
   * dies instead of stranding the line on a forgotten pin.
   */
  def remembersMobile(framesSinceSeen: Int): Boolean =
    framesSinceSeen < Minutes(3)()

  /**
   * Hold freshness, in frames: a committed pick stays held only while
   * it was seen this recently (buildings excepted - they never move,
   * so a seen-once hall is always fresh enough to walk down). Without
   * this the latch hugs ghosts: a stale memory never dies, so the
   * death-release never fires and the line chases a phantom while
   * real guns kill it (4Drag_v_Zeal: 329f move-waste, spread-out
   * deaths, 1 kill). Sight flicker at the edge is frames, not
   * seconds, so a seconds-scale bar never flaps on it - and staleness
   * is monotonic (unseen stays unseen), so the edge is crossed once.
   */
  val holdFreshFrames: Int = 72

  /** Fresh enough to hold (pure frames for the suite): seen recently, or a building. */
  def isFresh(framesSinceSeen: Int, isBuilding: Boolean): Boolean =
    isBuilding || framesSinceSeen <= holdFreshFrames

  /**
   * Hunt gate (pure booleans for the suite): blind walkers with no
   * target mop up, and so do blind walkers whose target is useless -
   * past the pursuit horizon the line would pose instead of fighting,
   * and an invisible target past sight plus a margin is a ghost, not a
   * contact (sight-edge flicker inside the margin keeps the line steady
   * instead of flapping). Blind means no visible enemy warriors
   * anywhere: any live contact owns the frame through the duel and the
   * formation, and hunting beside it walked the vanguard out from frame
   * zero. Reavers keep the pair doctrine; immobile, loaded and
   * non-warrior hulls never reach here. A latched duel pins the hull: the
   * march already holds a live duel under its feet, so chasing a memory
   * beside it is the flap, not mop-up.
   */
  def shouldHunt(
    umsMode             : Boolean,
    hasVisibleEnemies   : Boolean,
    isWarrior           : Boolean,
    isReaver            : Boolean,
    canMove             : Boolean,
    hasTarget           : Boolean,
    targetVisible       : Boolean,
    targetBeyondPursuit : Boolean,
    targetBeyondSight   : Boolean,
    verdictDuel         : Boolean,
    dressHeld           : Boolean,
    roamHeld            : Boolean = false,
    stuck               : Boolean = false): Boolean =
    // A latched duel pins the hull only beside a live duel: with no
    // target there is no live duel to protect, only a stale latch, so
    // the fresh trail owns the frame instead of the march mill
    // (1DragWounded f176-189: 13 blind frames milling while the volley
    // window rotted).
    umsMode && (roamHeld || stuck || ! hasVisibleEnemies) && isWarrior && ! isReaver && canMove && ! (verdictDuel && hasTarget) && ! dressHeld && (
      ! hasTarget || targetBeyondPursuit || ( ! targetVisible && targetBeyondSight))
}
