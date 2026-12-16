package Micro.Actions.Protoss.ReaverShuttle

import Micro.Actions.UnitControl
import Lifecycle.With
import Mathematics.Points.Pixel
import Mathematics.Points.Tile
import Mathematics.{Maff, WoundMargin}
import Micro.Actions.Action
import Micro.Actions.Idle
import Micro.Actions.Combat.Maneuvering.AirFlee
import Micro.Actions.Combat.Maneuvering.AvoidDangerousUnits
import Micro.Actions.Combat.Maneuvering.CornerAntiStuckGuard
import Micro.Agency.Commander
import Macro.Facts.MacroFacts
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Shuttle half of the pair doctrine: the arbiter picks one order per
 * frame, this brain executes it. Lockdown dodge and the supreme
 * latched flee stay ahead of everything (owner order - a fleeing
 * ride takes no other order until the latch releases); hitchhiker
 * ditch follows; every other leg below is an executor, never
 * a decider - fetch/guards no longer compete with await each frame,
 * which was the every-other-frame flap. Leg labels stay granular so
 * the probe log keeps its vocabulary; the order gated them here.
 */
object BeShuttle extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Shuttle(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    Protoss.Shuttle(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  override def allowed(unit: FriendlyUnitInfo): Boolean = Protoss.Shuttle(unit)

  override protected def perform(shuttle: FriendlyUnitInfo): UnitControl = {
    // Lockdown is instant death for a mechanical hull, loaded or not:
    // a charged Ghost turns the ride before every order leg - a frozen
    // Shuttle ferries nothing, so the hull never stands inside lockdown
    // reach, whatever the arbiter ordered.
    if (AvoidDangerousUnits.act(shuttle)) return UnitControl.claimedIf(! shuttle.ready)

    // Supreme flee (owner order, trace f14521-f14581: PairFlee,
    // Following army, PairFlee... dead): while any attacker sits
    // inside its reach plus the wound bonus (2 + woundBonus(0, 6))
    // the escape latch owns the hull outright - ahead of the
    // mission intent, the march and the arbiter. A fleeing ride
    // that took a Following-army step toward the guns between
    // latch frames stopped dead in the pack's reach; now no other
    // behavior class takes control until the latch releases.
    if (flee(shuttle)) return UnitControl.claimedIf(! shuttle.ready)

    // One owner per frame: a mission squadIntent (ferry, drop) owns the frame
    // outright - the pair brain never outvotes it. Unclaimed hulls (Idle)
    // stay with the arbiter below, so the two never split a frame.
    if (shuttle.squadIntent.action != Idle) return UnitControl.Declined

    // One order per hull per frame (the arbiter decided, the brain
    // executes - never negotiates). Arm order is load-bearing: ditch
    // hitchhikers first, then the order's own legs from most to least
    // urgent, with the support post as the catch-all at the end of
    // every leg. Reorder an arm only with its order.
    if (ditch(shuttle)) return UnitControl.claimedIf(! shuttle.ready)

    val order = PairArbiter.shuttleOrder(shuttle)
    shuttle.agent.act(order.label)

    order match {
      // The latch above already declined this frame: support, never
      // a second flee evaluation (one latch call per frame).
      case PairArbiter.Flee       => support(shuttle)
      // Glued retreat: hold the mate first (escort/rejoin fly it back
      // into board reach); support when no mate lock remains.
      case order @ PairArbiter.FleeToMate => shuttle.agent.act(order.label); if ( ! escort(shuttle) && ! rejoin(shuttle)) support(shuttle)
      case order @ PairArbiter.FetchMate  => shuttle.agent.act(order.label); if ( ! adopt(shuttle) && ! rejoin(shuttle)) support(shuttle)
      case order @ PairArbiter.GuardMate  => shuttle.agent.act(order.label); if ( ! escort(shuttle) && ! rejoin(shuttle)) support(shuttle)
      case order @ PairArbiter.RaidCarry  => shuttle.agent.act(order.label); if ( ! raid(shuttle)) support(shuttle)
      case order @ PairArbiter.FollowArmy => shuttle.agent.act(order.label); support(shuttle)
      case order @ PairArbiter.Bait       => shuttle.agent.act(order.label); bait(shuttle)
      case order @ PairArbiter.AwaitPost  =>
        shuttle.agent.act(order.label)
        // No mate, but someone else may hail (a storm-ready Templar):
        // the old chain adopted every frame, so the post keeps one
        // opportunistic adopt before holding.
        if ( ! adopt(shuttle)) awaitPost(shuttle)
    }
    UnitControl.claimedIf(! shuttle.ready)
  }

  /**
   * Arrival move (no overshoot): the flyer fast-transit projects every
   * destination 288px past itself to hold acceleration, so a leg that
   * must arrive - rejoin the mate, fetch a hailer, hold the escort
   * hover, park on the drop ring - orbits at 288px forever instead of
   * closing. A Sunkens run watched the ride track its mate at 285px
   * for three minutes while the timeout ran out. These legs park, so
   * they opt out of the XY correction for one move, like Search does.
   */
  private def movePrecise(shuttle: FriendlyUnitInfo): Unit = {
    val correctXY = shuttle.squadIntent.shouldAdjustXY
    shuttle.squadIntent.shouldAdjustXY = false
    Commander.move(shuttle)
    shuttle.squadIntent.shouldAdjustXY = correctXY
  }

  /** Drop passengers that are not ours to ferry. */
  private def ditch(shuttle: FriendlyUnitInfo): Boolean = {
    if (shuttle.base.exists(_.owner.isEnemy) && ! shuttle.agent.destinationFinal().base.exists(_.owner.isEnemy)) return false

    val hitchhikers = (shuttle.agent.passengers ++ shuttle.loadedUnits)
      .distinct
      .filter(p => p.isNone(Protoss.Reaver, Protoss.HighTemplar) && ! p.squad.exists(shuttle.squad.contains))
      .toVector
    if (hitchhikers.isEmpty) return false
    // Never dump cargo under guns: a hitchhiker dropped into an army
    // dies on the pad, while aboard a flying hull it lives. The dump
    // waits for clear ground instead of donating the rescue.
    val nearestGroundThreatTiles = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && ! e.flying && e.unitClass.attacksGround))(
      _.pixelDistanceEdge(shuttle)).map(_.pixelDistanceEdge(shuttle) * Maff.inv32)
      .getOrElse(Double.PositiveInfinity)
    if ( ! ShuttleDitch.clearToLand(nearestGroundThreatTiles)) return false

    hitchhikers.foreach(shuttle.agent.removePassenger)
    hitchhikers.foreach(Commander.unload(shuttle, _))
    shuttle.agent.act("ShuttleDitch")

    true
  }

  /** Pick up the neediest hailer, plus newborn Reavers for an army squad. */
  private def adopt(shuttle: FriendlyUnitInfo): Boolean = {
    // No delivery, no pickup: a bait ride (empty hull, no pair cargo
    // anywhere) collects hailers it can only ditch over the enemy - the
    // fetch becomes a donation run. Missions recruit their own rides.
    if (ReaverShuttlePair.isBaitRide(shuttle)) return false

    // A Shuttle already carrying a Reaver belongs to the pair: never fetch
    // other passengers for it (no travel/assemble for other units' sake).
    if (shuttle.loadedUnits.exists(Protoss.Reaver(_))) return false

    val pickupCandidates =
      Maff.orElse(
        shuttle.alliesSquad.view.filter(shouldAdopt(shuttle, _)),
        shuttle.alliesBattle.view.filter(shouldAdopt(shuttle, _)),
        With.units.ours.filter(shouldAdopt(shuttle, _)))

    var acted = false
    // Fetch the neediest unboarded hailer; adoption alone strands it.
    Maff.maxBy(pickupCandidates.filter(_.complete))(
      c => pickupNeed(shuttle, c) / (1.0 + c.pixelDistanceSquared(shuttle))).foreach(passenger => {
      shuttle.agent.addPassenger(passenger)
      shuttle.agent.act("FetchPassenger")
      shuttle.agent.forceTo(passenger.pixel)
      movePrecise(shuttle)
      acted = true
    })

    if (shuttle.squad.exists(_.wantsNewbornReavers)) {
      val newborns = With.units.ours
        .filter(u => ! u.complete && Protoss.Reaver(u) && u.remainingCompletionFrames < shuttle.framesToTravelTo(u.pixel))
        .toVector
      Maff.minBy(newborns)(_.remainingCompletionFrames).foreach(newborn => {
        shuttle.agent.addPassenger(newborn)
        acted = true
      })
    }
    if (acted) shuttle.agent.act("ShuttleAdopt")

    acted
  }

  private def shouldAdopt(shuttle: FriendlyUnitInfo, passenger: FriendlyUnitInfo): Boolean = (
    shuttle.canTransport(passenger)
      && shuttle.squad.forall(_.assignedTransport(passenger).forall(t => t == shuttle))
      && passenger.transport.isEmpty
      && passenger.agent.ride.forall(shuttle==)
      && passenger.unitClass.spaceRequired + shuttle.agent.passengerSize <= shuttle.unitClass.spaceProvided
      // A healthy Reaver holding its ground is not a pickup: adopting it
      // glues the ride to a hull that will never board, and the chase
      // claims every frame below, starving escort, park and await. Fetch
      // only hailing, endangered, travelling or Scarab-targeted Reavers -
      // and never one already fighting something hittable unless it is
      // explicitly hailing: a fighting hull holds its ground instead of
      // boarding, so the ride escorts (hovering boardable) instead of
      // fetching past it forever.
      && (passenger.matchups.targetedByScarab
        || passenger.agent.wantsPickup
        || (Protoss.Reaver(passenger)
          && ShuttleFetch.shouldFetchReaver(
            hasTargets    = passenger.matchups.targets.nonEmpty,
            wantsPickup   = false,
            scarabTargeted = false,
            endangered    = endangered(shuttle, passenger),
            travelsFar    = travelsFar(passenger),
            pairIdle      = ReaverShuttlePair.pairIdle(shuttle, passenger),
            strandedFetch = strandedFetch(shuttle, passenger),
            reserved      = shuttle.agent.passengers.contains(passenger)))
        || (Protoss.HighTemplar(passenger) && MacroFacts.techStarted(Protoss.PsionicStorm)))
      && (shuttle.agent.passengers.isEmpty || shuttle.agent.passengers.headOption.map(_.squad).getOrElse(shuttle.squad).forall(passenger.squad.contains))
    )

  /**
   * Idle hull, stranded Reaver: a Shuttle standing still by the main while
   * a Reaver sits within twenty tiles and no ground enemy is inside
   * eleven goes and picks it up. The empty hull otherwise awaited the
   * army while the Reaver walked into the same choke all game. Once the
   * fetch is committed the reservation keeps the hail alive as the hull
   * moves off its idle spot.
   */
  private def strandedFetch(shuttle: FriendlyUnitInfo, passenger: FriendlyUnitInfo): Boolean = {
    if (With.geography.ourBases.isEmpty) return false

    FerryFetch.shouldFetch(
      shuttleToMainTiles = shuttle.pixelDistanceCenter(With.geography.ourMain.heart.center) * Maff.inv32,
      stationary         = shuttle.speed < FerryFetch.stationarySpeed,
      reaverDistTiles  = shuttle.pixelDistanceEdge(passenger) * Maff.inv32,
      groundFoeTiles     = Maff.minBy(
        With.units.enemy.view.filter(e => ! e.flying && e.likelyStillThere))(_.pixelDistanceEdge(shuttle))
        .map(_.pixelDistanceEdge(shuttle) * Maff.inv32)
        .getOrElse(Double.PositiveInfinity))
  }

  private def endangered(shuttle: FriendlyUnitInfo, hailer: FriendlyUnitInfo): Boolean =
    hailer.matchups.framesOfSafety < shuttle.framesToTravelTo(hailer.pixel) + 2 * shuttle.unitClass.framesToTurn180

  private def sojourning(hailer: FriendlyUnitInfo): Boolean =
    hailer.agent.destinationFinal().pixelDistance(hailer.pixel) > 32.0 * 20

  /**
   * Travelling far: the same trip length that makes the Reaver board
   * (ReaverShuttleFerry.needsRide) makes the Shuttle come and fetch it.
   * Without the shared definition the pair deadlocks one tile past it:
   * the ride waits for a hail the hull only raises at boarding range,
   * and the hull walks into guns it meant to fly over.
   */
  private def travelsFar(passenger: FriendlyUnitInfo): Boolean =
    ReaverShuttleFerry.needsRide(passenger.pixelDistanceCenter(passenger.agent.destinationNext()) * Maff.inv32)

  private def pickupNeed(shuttle: FriendlyUnitInfo, hailer: FriendlyUnitInfo): Double = {
    var output = 1.0
    if (Protoss.Reaver(hailer))                     output *= 1000
    if (hailer.matchups.targetedByScarab)           output *= 100
    if (shuttle.squad.exists(hailer.squad.contains)) output *= 10
    if (shuttle.battle.exists(hailer.battle.contains)) output *= 5
    if (endangered(shuttle, hailer))                output *= 10
    if (sojourning(hailer))                         output *= 2
    output
  }

  /** Run from Scourge to the rear, or from anything that can hit the hull. */
  private def flee(shuttle: FriendlyUnitInfo): Boolean = {
    val scourgeRear = shuttle.matchups.threats.exists(t =>
      Zerg.Scourge(t) && t.alive && t.pixelDistanceEdge(shuttle) < ReaverShuttleFlight.scourgeDistTiles * 32.0)
    if (scourgeRear) {
      val members = shuttle.matchups.allies.view.filter(a => a.flying && a != shuttle && a.pixelDistanceCenter(shuttle) < 20 * 32).map(_.pixel).toSeq :+ shuttle.pixel
      // Baseless maps (UMS duels) have no main: fall back to map home.
      val home = if (With.geography.ourBases.isEmpty) With.geography.home.center else With.geography.ourMain.heart.center
      val rear = ReaverShuttleFlight.rearOfCluster(members, home)
      shuttle.agent.act("FleeScourge")
      shuttle.agent.forceTo(CornerAntiStuckGuard.guard(
        rear,
        With.mapPixelWidth,
        With.mapPixelHeight,
        CornerAntiStuckGuard.shuttleTiles))
      Commander.move(shuttle)

      return true
    }

    // Bait rides flee shorter when hurt (they are the provocation, not the
    // cargo): a wound-scaled 4-to-9 band instead of the pair's trigger.
    // Pair rides use the supreme-flee formula (owner order): reach
    // plus 2 tiles, wound-scaled by up to 6 more.
    val preemptPixels = (if (ReaverShuttlePair.isBaitRide(shuttle)) WoundMargin(4.0, 9.0).tiles(shuttle.woundPercent())
      else ReaverShuttleFlight.fleeTriggerBonusTiles(shuttle.woundPercent())) * 32.0
    // Latched on the worst penetration across every attacker: a sharp
    // per-threat edge flips each time the pack breathes, so the ferry
    // never delivers. Melee that cannot reach still counts nothing, and
    // the flee runs from the worst threat, not the nearest pixel.
    val attackers = shuttle.matchups.threats.view.filter(t => t.canAttack(shuttle) && t.likelyStillThere).toVector
    val scored = attackers.view.flatMap(t =>
      if (Zerg.Scourge(t))
        Some((t.pixel, ReaverShuttleFlight.penetrationPixels(t.pixelDistanceEdge(shuttle), math.max(
          ReaverShuttleFlight.scourgeDistTiles * 32.0,
          ReaverShuttleFlight.airTriggerTiles * 32.0))))
      else {
        val reach = t.pixelRangeAgainst(shuttle)
        if (Micro.Actions.Combat.Maneuvering.RangedReach.isRanged(reach)) {
          // Air floor (owner order): the ferry flees air attackers from
          // at least fifteen tiles out - a ground-priced band parks the
          // hull inside Mutalisk reach. Ground threats keep today's
          // reach-plus-band.
          val triggerPixels = if (t.flying) math.max(
            reach + preemptPixels,
            ReaverShuttleFlight.airTriggerTiles * 32.0)
          else reach + preemptPixels
          Some((t.pixel, ReaverShuttleFlight.penetrationPixels(t.pixelDistanceEdge(shuttle), triggerPixels)))
        }
        else None
      }).toVector
    // Corner-guarded on the Shuttle width: a 4->13-tile flee leg ending
    // in a corner trap strands the hull until something kills it, so a
    // destination inside the 15x15 squares slides along the nearest edge.
    // One mechanism for every air doctrine (AirFlee.fleeScored): the scores
    // above ride the exit latch, the worst threat sets the focus.
    AirFlee.fleeScored(
      shuttle.pixel,
      scored,
      ReaverShuttleFlight.fleeLatched(shuttle.id, _),
      preemptPixels,
      With.mapPixelWidth,
      With.mapPixelHeight,
      CornerAntiStuckGuard.shuttleTiles,
      _.walkablePixel).map(away => {
      shuttle.agent.act("AirFlee")
      shuttle.agent.forceTo(away)
      Commander.move(shuttle)

      true
    }).getOrElse(false)
  }

  /** Raid status with a loaded hull: fly the pair at the enemy base. */
  private def raid(shuttle: FriendlyUnitInfo): Boolean = {
    if (shuttle.loadedUnitCount == 0) return false

    val goal = ReaverShuttlePair.raidGoal(shuttle)
    shuttle.agent.act("RaidFerry")
    shuttle.agent.forceTo(goal)
    Commander.move(shuttle)

    true
  }

  /** Otherwise stick with the army: park with passengers, escort the unloaded mate, rejoin a mate left on foot, or await the next one. */
  private def support(shuttle: FriendlyUnitInfo): Unit = {
    if (ReaverShuttlePair.passengerOf(shuttle).isDefined) {
      if (With.geography.ourBases.isEmpty) duel(shuttle) else park(shuttle)
    } else if (escort(shuttle)) {
    } else if (ReaverShuttlePair.isBaitRide(shuttle)) {
      bait(shuttle)
    } else if (rejoin(shuttle)) {
    } else {
      awaitPost(shuttle)
    }
  }

  /** Hold the post for the next mate: the army goal, never a drift. */
  private def awaitPost(shuttle: FriendlyUnitInfo): Unit = {
    shuttle.agent.act("AwaitRide")
    shuttle.agent.forceTo(ReaverShuttlePair.armyGoal)
    Commander.move(shuttle)
  }

  /** Bait: no pair cargo exists anywhere, so the empty hull flies at the
    * enemy main and pulls combat units out of position instead of hovering
    * over our own army. */
  private def bait(shuttle: FriendlyUnitInfo): Unit = {
    shuttle.agent.act("BaitRide")
    shuttle.agent.forceTo(ReaverShuttlePair.baitGoal)
    Commander.move(shuttle)
  }

  /** Hover over the live cargo near its centroid, off the threat. Only the
    * loaded hulls count: unboarded hailers (stale reservations included)
    * drag the centroid to places the cargo never goes - a shuttle has sat
    * out a fight in its natural this way instead of hovering its Reaver. */
  private def park(shuttle: FriendlyUnitInfo): Unit = {
    val cargo = shuttle.loadedUnits.view.filterNot(_.airborne)
    val centroid = Maff.centroid(Maff.orElse(cargo.map(_.pixel), Seq(shuttle.pixel)))
    shuttle.agent.act("ParkRide")
    shuttle.agent.forceTo(standoff(shuttle, centroid))
    Commander.move(shuttle)
  }

  /**
   * Escort the unloaded mate: after a static-attack unload the bond is
   * no bond in code (passengerOf reads loaded hulls only), so the empty
   * ride awaited at the army goal while its Reaver died alone. Hover the
   * fighting mate at board reach instead, off the threat - the rescue
   * and reboard below it assume the ride inside 64 pixels. The hover is
   * capped at the glue band (PairGlue.hoverCapTiles): with no threats it
   * is the mate itself, under fire it never drifts past board reach. The
   * hold is latched in the pair (escortLatched): the escort/await choice
   * flapped every other frame, so once the ride commits to its mate it
   * holds until the mate is gone or walks out of board reach plus a margin.
   */
  private def escort(shuttle: FriendlyUnitInfo): Boolean = {
    ReaverShuttlePair.mateOnFoot(shuttle)
      .filter(mate => ReaverShuttlePair.escortLatched(
        shuttle.id,
        mate.pixelDistanceCenter(shuttle.pixel) * Maff.inv32))
      .map(mate => {
        shuttle.agent.act("EscortRide")
        val hover = standoff(shuttle, mate.pixel)
        val (hx, hy) = PairGlue.capHover(
          mate.pixel.x * Maff.inv32, mate.pixel.y * Maff.inv32,
          hover.x * Maff.inv32, hover.y * Maff.inv32)
        shuttle.agent.forceTo(Pixel((hx * 32).toInt, (hy * 32).toInt))
        movePrecise(shuttle)
        true
      }).getOrElse(false)
  }

  /**
   * Rejoin a mate left on foot: an empty ride with an unboarded mate
   * elsewhere awaits forward alone while the mate dies alone - the
   * Sunkens game watched exactly that. Close with the mate instead;
   * the escort above takes over at board reach, boarding completes on
   * the way in. Never fires without a mate (that is what await is for).
   */
  private def rejoin(shuttle: FriendlyUnitInfo): Boolean = {
    ReaverShuttlePair.mateOnFoot(shuttle).exists(mate => {
      shuttle.agent.act("RejoinRide")
      shuttle.agent.forceTo(mate.pixel)
      movePrecise(shuttle)
      true
    })
  }

  /** Board-reach hover off the threat: stand off past pickup reach so the ride stays boardable under fire. */
  private def standoff(shuttle: FriendlyUnitInfo, point: Mathematics.Points.Pixel): Mathematics.Points.Pixel = {
    val threat = Maff.minBy(shuttle.matchups.threats)(t => t.pixelDistanceCenter(point) - t.pixelRangeAgainst(shuttle))
    threat
      .map(t => t.pixel.project(point, t.pixelDistanceCenter(point) + 64.0).walkablePixel)
      .getOrElse(point)
  }

  /**
   * Duelist ferry (baseless maps only): no bases means no mission and no
   * army to support, so the loaded pair flies at a designated drop spot
   * instead of parking in place - the static-attack unload fires the
   * landing, flee answers the danger. With nothing known, park.
   */
  private def duel(shuttle: FriendlyUnitInfo): Unit = {
    dropSpot(shuttle) match {
      case Some(spot) =>
        shuttle.agent.act("DuelDropSpot")
        shuttle.agent.forceTo(spot)
        movePrecise(shuttle)
      case None =>
        ReaverShuttlePair.duelTarget(shuttle.pixel).map(target => {
          shuttle.agent.act("DuelFerry")
          shuttle.agent.forceTo(target)
          Commander.move(shuttle)
        }).getOrElse(park(shuttle))
    }
  }

  /**
   * Designated drop (the old ferry flew at the static itself and circled
   * over it until something died): eight ring points past the drop
   * berth around the nearest static, each holding the static floor and
   * the mobile margin, nearest our side wins. The unload order fires on
   * arrival and the hull walks the last tiles instead of the ride
   * improvising overhead. Nothing when no static anchors the fight or
   * every ring point breaks a margin - the old ferry below stays.
   */
  private def dropSpot(shuttle: FriendlyUnitInfo): Option[Pixel] = {
    val static = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.isStaticDefense))(
      _.pixelDistanceCenter(shuttle.pixel))

    static.flatMap(s => {
      val home =
        if (With.geography.ourBases.nonEmpty) With.geography.ourMain.heart.center
        else With.geography.home.center
      val candidates = ReaverDropSpot.ring((s.tile.x.toDouble, s.tile.y.toDouble)).flatMap { case (x, y) =>
        val tile = Tile(x.round.toInt, y.round.toInt)
        if ( ! tile.walkable) None
        else {
          val px = tile.center
          val mobileTiles = Maff.minBy(With.units.enemy.view.filter(e =>
            e.alive && e.likelyStillThere && e.unitClass.isWarrior))(
            _.pixelDistanceCenter(px))
            .map(_.pixelDistanceCenter(px) * Maff.inv32)
            .getOrElse(Double.PositiveInfinity)
          // Nearest static of any kind (owner order): the unload veto
          // reads every gun, so the berth is measured against all of
          // them - an anchor-only ring parks inside a second gun's
          // berth and the pair never unloads.
          val nearestTiles = Maff.minBy(With.units.enemy.view.filter(e =>
            e.alive && e.likelyStillThere && e.unitClass.isStaticDefense && e.canAttackGround))(
            _.pixelDistanceCenter(px))
            .map(_.tileDistanceEdge(px))
            .getOrElse(Double.PositiveInfinity)
          Some(ReaverDropSpot.Candidate(
            x,
            y,
            px.pixelDistance(s.pixel) * Maff.inv32,
            mobileTiles,
            px.pixelDistance(home) * Maff.inv32,
            nearestTiles))
        }
      }
      ReaverDropSpot.pick(candidates).map(c =>
        Tile(c.xTiles.round.toInt, c.yTiles.round.toInt).center)
    })
  }
}
