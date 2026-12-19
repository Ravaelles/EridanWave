package Micro.Actions.Protoss.ReaverShuttle

import Micro.Actions.UnitControl
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Actions.Combat.Decisioning.Skirmish.FightOrFlee
import Micro.Actions.Combat.Maneuvering.ReaverTankKeepOff
import Micro.Agency.Commander
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

import scala.collection.mutable

/**
 * Reaver half of the pair doctrine: the arbiter picks one order per
 * frame, this brain executes it. Boarding, fighting, holding, walking
 * and landing are families now, never negotiating claims - the order
 * gates which family runs, each claim keeps its own trigger. Anything
 * else (kiting, chasing, marching) stays with the generic fighter,
 * which already knows how.
 */
object BeReaver extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Reaver(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    Protoss.Reaver(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  override def allowed(unit: FriendlyUnitInfo): Boolean = Protoss.Reaver(unit)

  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    if (unit.loaded) {
      // Landing is an order: the arbiter opens the attempt on the band
      // or the mission word, unload() refines it the way it always did.
      if (PairArbiter.reaverOrder(unit) == PairArbiter.UnloadHere) {
        unload(unit)
        loadedStillSince.remove(unit.id)
      } else {
        watchStalledUnload(unit)
      }

      return UnitControl.claimedIf(! unit.ready)
    }

    loadedStillSince.remove(unit.id)

    // Survival first, always: a hull inside a static's reach steps
    // out before any order moves or shoots it deeper in. WalkArmy
    // marched a fresh hull straight into a Sunken without firing.
    if (staticKeepOff(unit)) return UnitControl.claimedIf(! unit.ready)

    // Arbiter owns the what, claims own the how: the order gates which
    // family runs, so boarding and fighting never negotiate mid-frame.
    // A quiet crowded hull (ReaverBoardGate vocabulary, now an arbiter
    // fact) fights instead of freezing, and a walking hull shoots its
    // way to the ride instead of marching past the guns.
    val order = PairArbiter.reaverOrder(unit)
    // The order rides the probe chain beside the executing leg: a fetch
    // and a guard run the same legs, so without the label the Sunkens3
    // question (does the ride guard while the hull boards?) is invisible.
    unit.agent.act(order.label)
    val context = GroundContext(
      unit       = unit,
      foe        = Maff.minBy(unit.matchups.targets.view.filter(t => ! t.flying && unit.canAttack(t)))(_.pixelDistanceEdge(unit)),
      rideNearby = unit.agent.ride.exists(r => r.pixelDistanceEdge(unit) <= 64.0))
    val acted = order match {
      // Aboard the ride the loaded branch above owns the frame; the
      // order only opens landings, it never moves a loaded hull.
      case PairArbiter.RideAlong  => true
      case PairArbiter.UnloadHere => true
      case PairArbiter.BoardRide  => boardingClaims.exists(_.apply(context)) || walkToRide(unit)
      case PairArbiter.FightOnFoot => combatClaims.exists(_.apply(context))
      case PairArbiter.HoldShoot   =>
        if (standShoot(context)) true
        else {
          unit.agent.act("PairShoot")
          Commander.hold(unit)

          true
        }
      case PairArbiter.WalkToRide => combatClaims.exists(_.apply(context)) || walkToRide(unit)
      case PairArbiter.WalkToArmy => combatClaims.exists(_.apply(context)) || walkToArmy(unit)
    }
    if (acted) return UnitControl.claimedIf(! unit.ready)

    // Duelist walk (baseless maps, shuttle-less pairs only): with no contacts
    // the squad march stalls, so a Reaver with no ride at all walks at the
    // nearest known enemy instead of holding a stale HoldPosition until
    // timeout. With a live ride the hull holds for pickup instead - walking
    // off alone while its Shuttle ferries elsewhere is how Reavers die solo.
    if (With.geography.ourBases.isEmpty && ! With.units.ours.exists(u => u.alive && Protoss.Shuttle(u))) {
      duelWalk(unit)
    }
    UnitControl.claimedIf(! unit.ready)
  }

  /** One frame of context for the ground claims: the ride and the nearest reachable foe, measured once. */
  private final case class GroundContext(unit: FriendlyUnitInfo, foe: Option[UnitInfo], rideNearby: Boolean) {
    def ride: Option[FriendlyUnitInfo] = unit.agent.ride
  }

  /** Boarding family, in order; the arbiter gates it behind BoardRide. */
  private val boardingClaims: Seq[GroundContext => Boolean] = Seq(
    rescueScarab, boardShotless, backOffSiegedTanks, boardStalled, boardRide, boardIdle)

  /** Combat family, in order; the arbiter gates it behind the fight. */
  private val combatClaims: Seq[GroundContext => Boolean] = Seq(
    volleyFirst, backToPack, backOffOutrangedStatic, coolWalk, standShoot, staticHoldFire, closeStatic, backOffOutrangedInRange)

  /**
   * Loaded volleys own the frame (owner order): a gun with a hittable
   * non-masonry victim and a shot ready attacks instead of walking -
   * the pack anchor, the cooling walk and the ride home never outrank
   * a volley that is ready now. Statics keep their own game (launch
   * band, back-off, hold cadence); this is the open-field duel only.
   */
  private def volleyFirst(context: GroundContext): Boolean = {
    val target = Maff.minBy(context.unit.matchups.targets.view.filter(t =>
      ! t.unitClass.isBuilding && context.unit.inRangeToAttack(t)))(_.pixelDistanceEdge(context.unit))
    if ( ! ReaverVolley.mustShoot(context.unit.scarabs, context.unit.hasActiveScarab, context.unit.cooldownLeft, target.isDefined)) return false

    context.unit.agent.act("VolleyFirst")
    Commander.attack(context.unit, target.get)

    true
  }

  /**
   * Pack anchor (always first in the combat family): a hull standing
   * further from home than its pack line walks back to the centroid
   * instead of holding or closing ahead of the army - ahead of the pack
   * it is a free kill, with it it is a volley. Wounded hulls keep extra
   * distance home. Baseless maps have no main to measure from, so the
   * anchor stays off there and the duel walk below owns the frame.
   */
  private def backToPack(context: GroundContext): Boolean = {
    if (With.geography.ourBases.isEmpty) return false

    // Owner orders: a fresh hull holds and shoots, and in PvP/PvZ no
    // hull withdraws while no enemy ground weapon stands inside eleven
    // tiles - the flap log showed BackToPack trading frames with the
    // pack rally against nothing. Statics keep their own game below.
    if (neverWithdraws(context.unit)) return false

    val centroid = context.unit.squad.map(_.centroidGround).getOrElse(return false)
    val mainPx = With.geography.ourMain.heart.center
    val reaverMainTiles = context.unit.pixelDistanceTravelling(mainPx) * Maff.inv32
    val armyMainTiles = centroid.groundPixels(mainPx) * Maff.inv32
    if ( ! ReaverAnchor.shouldBackToPack(reaverMainTiles, armyMainTiles, context.unit.woundPercent())) return false

    context.unit.agent.act("BackToPack")
    context.unit.agent.forceTo(centroid)
    Commander.move(context.unit)

    true
  }

  /** Walk to the ride instead of waiting for it: the anti-paralysis leg. */
  private def walkToRide(unit: FriendlyUnitInfo): Boolean = {
    unit.agent.ride.orElse(ReaverShuttlePair.rideOf(unit)) match {
      case Some(ride) =>
        unit.agent.act("PairWalkRide")
        unit.agent.forceTo(ride.pixel)
        Commander.move(unit)

        true
      case None => false
    }
  }

  /** No ride anywhere: walk to the army, never hold for a pickup that is not coming. */
  private def walkToArmy(unit: FriendlyUnitInfo): Boolean = {
    // Same veto as the pack anchor above: fresh hulls hold and shoot,
    // and in PvP/PvZ no withdrawal while harmless.
    if (neverWithdraws(unit)) return false

    unit.agent.act("PairWalkArmy")
    unit.agent.forceTo(ReaverShuttlePair.armyGoal)
    Commander.move(unit)

    true
  }

  /**
   * Static keep-off (always, every on-foot order): the nearest defensive
   * static that can hit the hull inside the floor costs one step out,
   * away from its pixel, onto a walkable tile. One step per frame keeps
   * a hull sliding along the band instead of diving in or routing out.
   * A fresh hull with a shot to spend skips the floor: it walks in,
   * shoots, and withdraws after - a hull that yields before firing
   * never fires.
   */
  /** Keep-off threat (thin seam): the nearest defensive static that
    * can hit the hull inside the wound-scaled floor. The march
    * terminus reads the same threat (staticKeepOffNow below), so
    * brain and march never disagree about the band. */
  private def staticThreat(unit: FriendlyUnitInfo): Option[UnitInfo] = {
    // The floor breathes with the shields: fresh hulls hold 7.05, holed
    // ones back out up to 0.8 tiles earlier.
    val floorTiles = ReaverShuttleStaticAttack.keepOffTiles + unit.shieldWoundBonus(0.0, 0.8)
    Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.unitClass.isStaticDefense && e.likelyStillThere && e.canAttack(unit)))(unit.pixelDistanceEdge(_))
      .filter(t => ReaverShuttleStaticAttack.shouldStepOut(unit.tileDistanceEdge(t), floorTiles))
  }

  /** Keep-off owns the hull right now (thin seam, owner order,
    * BetaStar f25576): survival leg would fire this frame - the
    * march terminus stands down on the same read (all Reaver
    * behaviors before the Rallying order), so no march destination
    * walks the hull deeper into the guns between brain ticks. */
  def staticKeepOffNow(unit: FriendlyUnitInfo): Boolean =
    ! ReaverStaticStand.mayStand(unit.shieldWound, unit.scarabs, With.framesSince(unit.lastFrameStartingAttack)) &&
      staticThreat(unit).isDefined

  private def staticKeepOff(unit: FriendlyUnitInfo): Boolean = {
    if (ReaverStaticStand.mayStand(unit.shieldWound, unit.scarabs, With.framesSince(unit.lastFrameStartingAttack))) return false

    staticThreat(unit).exists(t => {
      unit.agent.act("StaticKeepOff")
      unit.agent.forceTo(unit.pixel.project(t.pixel, -32.0 * ReaverShuttleStaticAttack.stepTiles).walkablePixel)
      Commander.move(unit)

      true
    })
  }

  /** Pressured mid-shot with the ride at hand: the flying Scarab lands on its own, the hull does not need to tank for it. */
  private def rescueScarab(context: GroundContext): Boolean = {
    if ( ! context.rideNearby) return false

    if ( ! ReaverShuttleReboard.rescueScarab(
      loaded          = context.unit.loaded,
      committed       = context.unit.agent.commit,
      hasActiveScarab = context.unit.hasActiveScarab,
      cooldownLeft    = context.unit.cooldownLeft,
      latencyFrames   = With.latency.latencyFrames,
      threatened      = context.unit.matchups.threatsInRange.nonEmpty)) return false

    context.unit.agent.act("BoardRescue")
    Commander.rightClick(context.unit, context.ride.get)

    true
  }

  /** Inside the reach of a static we outrange (an escort melee dragged us in): step back out to our max reach, keep shooting for free. */
  private def backOffOutrangedStatic(context: GroundContext): Boolean = {
    // Fresh hulls hold and shoot (owner order): the back-off is a
    // withdrawal like the pack anchor, not survival.
    if (neverWithdraws(context.unit)) return false

    val backOff = context.foe.filter(t => t.unitClass.isStaticDefense && ReaverShuttleStaticAttack.advantageBackoff(
      context.unit.pixelRangeAgainst(t) * Maff.inv32,
      t.pixelRangeAgainst(context.unit) * Maff.inv32,
      context.unit.pixelDistanceEdge(t) * Maff.inv32))
    backOff.foreach(t => {
      context.unit.agent.act("BackOffStatic")
      val gap = context.unit.pixelRangeAgainst(t) + 8.0 - context.unit.pixelDistanceEdge(t)
      context.unit.agent.forceTo(context.unit.pixel.project(t.pixel, -Math.max(0.0, gap)).walkablePixel)
      Commander.move(context.unit)
    })
    backOff.isDefined
  }

  /** Dry under guns with the ride at hand: posing holds nothing, the shot is already spent - board now. */
  private def boardShotless(context: GroundContext): Boolean = {
    if ( ! context.rideNearby || ! shotlessPressured(context.unit)) return false

    context.unit.agent.act("BoardShotless")
    Commander.rightClick(context.unit, context.ride.get)

    true
  }

  /**
   * Siege line, after the rescue boardings and the outranged-static
   * step-back, before every shooting hold or close: a Reaver never
   * closes inside 12.5 tiles of a sieged tank, even to shoot - the hull
   * only hunts other units. Boarding rescues above keep their precedence
   * (an escaping hull boards instead of walking); with no siege on the
   * map this claim never fires, so the order below is untouched.
   */
  private def backOffSiegedTanks(context: GroundContext): Boolean =
    ReaverTankKeepOff.act(context.unit)

  /** Anything the scarab can reach dies from where we stand: holding is the whole plan. */
  private def standShoot(context: GroundContext): Boolean = {
    val hold = context.foe.filter(context.unit.inRangeToAttack)
    // Launch-band discipline vs Sunkens and Cannons: engine range claims
    // in-range, but the game only launches inside the band - holding at
    // eight tiles is how hulls die without firing. With a shot to spend,
    // close through instead of standing; the hold cadence owns the band.
    if (hold.exists(t =>
      (Zerg.SunkenColony(t) || Protoss.PhotonCannon(t))
      && context.unit.scarabs > 0
      && ! ReaverStaticHold.inHold(context.unit.tileDistanceEdge(t)))) return false
    if (hold.isEmpty) return false

    context.unit.agent.act("StandShoot")
    Commander.hold(context.unit)

    true
  }

  /**
   * Cooling walk: a hull with the shot still minutes out does not stand
   * under closing guns for it - it backs off the nearest mobile threat
   * instead, and the next volley lands from safety. Statics keep their
   * own game (keep-off above, close/back-off below); this is only the
   * cooling duel vs walkers.
   */
  private def coolWalk(context: GroundContext): Boolean = {
    val unit = context.unit
    val threat = Maff.minBy(unit.matchups.threats.view.filter(t =>
      ! t.unitClass.isStaticDefense && t.canAttack(unit)))(unit.pixelDistanceEdge(_))
    if ( ! threat.exists(t => ReaverCoolWalk.shouldWalk(unit.cooldownLeft, unit.pixelDistanceEdge(t) * Maff.inv32))) return false

    threat.foreach(t => {
      unit.agent.act("CoolWalk")
      unit.agent.forceTo(unit.pixel.project(t.pixel, -4.0 * 32.0).walkablePixel)
      Commander.move(unit)
    })

    true
  }

  /**
   * Launch-band hold vs Sunkens and Cannons (before the close): the game
   * only launches the scarab once the hull stands inside the static's
   * own reach, so a march straight through never fires. Inside the band
   * the hull holds every eighth frame and re-attacks between holds -
   * each hold forces a launch attempt. Outranged guns stay out: holding
   * under a longer gun trades hull for nothing, the back-off below owns
   * that case.
   */
  private def staticHoldFire(context: GroundContext): Boolean = {
    val unit = context.unit
    val hold = context.foe.filter(t =>
      (Zerg.SunkenColony(t) || Protoss.PhotonCannon(t))
      && unit.scarabs > 0
      && ! outranges(t, unit)
      && ReaverStaticHold.holdLatched(unit.id, unit.tileDistanceEdge(t)))
    hold.foreach(t => {
      if (ReaverStaticHold.holdFrame(With.frame, unit.id)) {
        unit.agent.act("StaticHoldFire")
        Commander.hold(unit)
      } else {
        unit.agent.act("StaticReattack")
        Commander.attack(unit, t)
      }
    })
    hold.isDefined
  }

  /** Close a static we can outwalk and outrange, so the next shot lands inside our reach. */
  private def closeStatic(context: GroundContext): Boolean = {    val close = context.foe.filter(t =>
      t.unitClass.isStaticDefense
      && context.unit.tileDistanceEdge(t) < ReaverShuttleStaticAttack.engageTiles
      && ! outranges(t, context.unit))
    close.foreach(t => {
      context.unit.agent.act("CloseStatic")
      context.unit.agent.forceTo(t.pixel)
      Commander.move(context.unit)
    })
    close.isDefined
  }

  /** Already inside the reach of a static that outranges us: back off to our own max reach instead of trading. */
  private def backOffOutrangedInRange(context: GroundContext): Boolean = {
    // Same veto as the outranged step-back above: fresh hulls hold.
    if (neverWithdraws(context.unit)) return false

    val backOff = context.foe.filter(t =>
      t.unitClass.isStaticDefense && outranges(t, context.unit) && context.unit.inRangeToAttack(t))
    backOff.foreach(t => {
      context.unit.agent.act("BackOffStatic")
      val gap = context.unit.pixelRangeAgainst(t) + 32.0 - context.unit.pixelDistanceEdge(t)
      context.unit.agent.forceTo(context.unit.pixel.project(t.pixel, -Math.max(0.0, gap)).walkablePixel)
      Commander.move(context.unit)
    })
    backOff.isDefined
  }

  /**
   * Stalled under a static with the ride at hand: the order votes BoardRide
   * here, but the rescue legs all decline (no active scarab, no wound
   * band, targets present), so without this leg the hull walks at a
   * hovering ride forever and never loads. Same facts the arbiter
   * resolves on - vote and leg agree by construction.
   */
  private def boardStalled(context: GroundContext): Boolean = {
    // The vote's own hull: reservation, loaded transport, then the
    // nearest free ride the order resolves - same precedence the
    // arbiter reads, so vote and leg board one hull.
    val ride = context.ride
      .orElse(ReaverShuttlePair.rideOf(context.unit))
      .orElse(ReaverShuttlePair.freeRideFor(context.unit))
      .getOrElse(return false)
    // Nearest foe, pixel metric, exactly like the vote: the order fires
    // on the nearest foe static inside the gun, so the leg reads the
    // same hull with the same ruler - engine range disagrees with pixel
    // range at the band edge, and the leg must not second-guess the vote.
    val staticInGun = context.foe.exists(t =>
      t.unitClass.isStaticDefense &&
      context.unit.pixelDistanceEdge(t) <= context.unit.pixelRangeAgainst(t))
    val stalled = With.framesSince(context.unit.lastFrameStartingAttack) >= ReaverStaticStand.quietFrames
    val inReach = ReaverShuttleReboard.rideInReach(context.unit.pixelDistanceEdge(ride) * Maff.inv32)
    if ( ! BoardStalled.shouldBoard(stalled, staticInGun, inReach)) return false

    context.unit.agent.act("BoardStalled")
    Commander.rightClick(context.unit, ride)

    true
  }

  /** Board for a real trip, or when the position is lost and the ride is the way out. */
  private def boardRide(context: GroundContext): Boolean = {
    // Rejoin reach, not pickup radius: a pressured hull walks to a ride
    // hovering just past the engine pickup radius instead of standing
    // under fire while it breathes at the edge. Rescue and shotless
    // boarding keep the immediate radius; this is the deliberate reboard.
    val ride = context.ride.getOrElse(return false)
    if ( ! ReaverShuttleReboard.rideInReach(context.unit.pixelDistanceEdge(ride) * Maff.inv32)) return false

    if ( ! ReaverShuttleReboard.mayReboard(threatDist(context.unit), context.unit.woundPercent()) && ! needsRide(context.unit)) return false

    context.unit.agent.act("BoardRide")
    Commander.rightClick(context.unit, context.ride.get)

    true
  }

  /** Stalled-unload watch, in frames (owner order): a hull riding a
    * parked shuttle that never opens the doors rots with its gun - after
    * twenty seconds still loaded and still, with something hittable from
    * the ramp, the hull gets out and fights instead of riding out the
    * clock. Moving rides and fresh boardings keep their own legs; only
    * the parked wait trips the wire. */
  val unloadStallFrames: Int = 480

  private val loadedStillSince = new mutable.HashMap[Int, Int]()

  /** Parked too long with a shot (pure frames for the suite): the still
    * count runs from the first parked-loaded frame, so a moving ride or
    * a fresh boarding never trips a stale count. */
  def shouldForceUnload(stillFrames: Int): Boolean =
    stillFrames >= unloadStallFrames

  /**
   * Stalled-unload watch (thin game seam): a loaded hull whose ride sits
   * still with hittable targets in reach gets out instead of waiting
   * for an unload order that never comes - the Sunkens stall parked a
   * loaded pair in gun range to the timeout. No order, no claim when
   * the ride moves, the hull is fresh aboard, or nothing answers.
   */
  private def watchStalledUnload(unit: FriendlyUnitInfo): Unit = {
    val parkedRide = ReaverShuttlePair.rideOf(unit).filter(_.speed < 1.0)
    if (parkedRide.isEmpty || unit.matchups.targetsInRange.isEmpty) {
      loadedStillSince.remove(unit.id)

      return
    }

    val since = loadedStillSince.getOrElseUpdate(unit.id, With.frame)
    if (shouldForceUnload(With.frame - since)) {
      unit.agent.act("UnloadStalled")
      Commander.unload(parkedRide.get, unit)
      loadedStillSince.remove(unit.id)
    }
  }

  /** Idle pair on a baseless map: the ride came for us, board it even with nowhere urgent to go. */
  private def boardIdle(context: GroundContext): Boolean = {

    val idle = ReaverShuttlePair.rideOf(context.unit).filter(r =>
      r.pixelDistanceEdge(context.unit) <= 64.0 && ReaverShuttlePair.pairIdle(r, context.unit))
    if (idle.isEmpty) return false

    context.unit.agent.act("BoardIdle")
    Commander.rightClick(context.unit, idle.get)

    true
  }

  private def unload(unit: FriendlyUnitInfo): Unit = {
    if (PairArbiter.landingReady(unit)) {
      Commander.requestUnload(unit)
      unit.agent.act("UnloadStatic")
    } else if (unit.agent.fightReason == FightOrFlee.Reave) {
      // Ordered to fight by the mission or the sim verdict: the loop and
      // the DropSafety veto below it handle the landing spot itself.
      Commander.requestUnload(unit)
      unit.agent.act("UnloadOrdered")
    }
  }

  private def duelWalk(unit: FriendlyUnitInfo): Unit = {
    // Siege tanks are never the walk: the hull only hunts other units,
    // the keep-off above holds the line when the road leads past guns.
    Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && ! e.flying && unit.canAttack(e) && ! Terran.SiegeTankSieged(e)))(_.pixelDistanceCenter(unit.pixel)).foreach(foe => {
      // Picked lurker under static cover: hold scarab range instead of
      // chasing it inside and dying there. The grind works around a
      // standoff; it cannot work around a donation.
      if (ReaverLurkerHold.shouldHold(Zerg.Lurker(foe), staticCovers(unit, foe))) {
        unit.agent.act("LurkerHold")
        Commander.hold(unit)
      } else {
        unit.agent.act("DuelWalk")
        unit.agent.forceTo(foe.pixel)
        Commander.move(unit)
      }
    })
  }

  /** Static guns covering the picked foe: the walk would end inside their reach. */
  private def staticCovers(unit: FriendlyUnitInfo, foe: UnitInfo): Boolean =
    With.units.enemy.exists(e =>
      e.alive && e.likelyStillThere && e.unitClass.isStaticDefense &&
        e.pixelDistanceEdge(foe) <= e.pixelRangeMax + unit.unitClass.dimensionMax)

  /**
   * Withdrawal veto (owner orders, thin game read over pure kernels):
   * a fresh hull holds and shoots, and in PvP/PvZ no hull withdraws
   * while no enemy ground weapon stands inside eleven tiles. Boards,
   * rides and the static keep-off keep their own game; this owns only
   * the withdrawals (pack anchor, army rejoin, static back-offs).
   */
  private def neverWithdraws(unit: FriendlyUnitInfo): Boolean =
    ReaverAnchor.freshHullHolds(unit.shieldWound) || harmlessNeighborhood(unit)

  /** Never walk onto guns that outrange us: the Reaver or the squad assignment handles those. */
  private def outranges(threat: UnitInfo, unit: FriendlyUnitInfo): Boolean =
    threat.pixelRangeAgainst(unit) > unit.pixelRangeAgainst(threat)

  /**
   * Harmless-neighborhood seam (owner order, thin game read over the
   * pure ReaverAnchor kernel): in PvP/PvZ no enemy ground weapon
   * inside eleven tiles means no withdrawal - Potshot spends, the
   * hull holds, the rally owns the feet.
   */
  private def harmlessNeighborhood(unit: FriendlyUnitInfo): Boolean = {
    val enemyIsProtoss = With.enemies.exists(_.isProtoss)
    val enemyIsZerg    = With.enemies.exists(_.isZerg)
    if ( ! enemyIsProtoss && ! enemyIsZerg) return false

    val nearestTiles = Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.canAttackGround))(e => unit.tileDistanceCenter(e.pixel))
      .map(e => unit.tileDistanceCenter(e.pixel))
      .getOrElse(Double.PositiveInfinity)
    ReaverAnchor.harmlessNeighborhood(enemyIsProtoss, enemyIsZerg, nearestTiles)
  }

  /** No scarab to spend while pressured: the hull is a target, not a threat. */
  private def shotlessPressured(unit: FriendlyUnitInfo): Boolean =
    unit.scarabs == 0 && unit.matchups.threatsInRange.nonEmpty

  /** Board only for a real trip: walking distance stays on foot. */
  private def needsRide(unit: FriendlyUnitInfo): Boolean =
    ReaverShuttleFerry.needsRide(unit.pixelDistanceCenter(unit.agent.destinationNext()) * Maff.inv32)

  private def threatDist(unit: FriendlyUnitInfo): Double =
    Maff.minBy(unit.matchups.threats.filter(_.canAttack(unit)))(_.pixelDistanceEdge(unit))
      .map(unit.pixelDistanceEdge(_)).getOrElse(Double.PositiveInfinity)
}
