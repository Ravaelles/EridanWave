package Micro.Actions.Protoss

import Debugging.Visualizations.Forces
import Lifecycle.With
import Macro.Facts.MacroFacts
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Actions.Combat.Decisionmaking.Combat
import Micro.Actions.Combat.Maneuvering.HoldToShoot
import Micro.Agency.{Commander, UnitBehavior}
import Micro.Coordination.Pathing.MicroPathing
import Micro.Coordination.Pushing.TrafficPriorities
import Micro.Heuristics.Potential
import Micro.Targeting.Target
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.?
import Utilities.Time.Minutes
import Utilities.UnitFilters.IsSlowlot

object BeDragoonVsSlowlot extends Action with UnitBehavior {

  /** Slowlot-branch read (pure flags/counts for the suite, owner
    * order 2026-12-26): PvP only, early game only, and only with
    * an actual slow zealot among the threats - the old forall-only
    * gate fired vacuously whenever the threat set was empty,
    * hijacking opening dragoon movement vs Terran and Zerg. */
  def slowlotBranchApplies(isDragoon: Boolean, frame: Int, enemyIsProtoss: Boolean,
                           threatCount: Int, slowlotCount: Int,
                           allThreatsProbeOrZealot: Boolean, enemyHasZealotSpeed: Boolean): Boolean =
    isDragoon && frame < Minutes(7)() && enemyIsProtoss &&
      threatCount > 0 && slowlotCount > 0 && allThreatsProbeOrZealot && ! enemyHasZealotSpeed

  /** Wounded-kite health ceiling (owner order 2026-12-28,
    * 1DragWounded_v_1Zeal trace: the rendezvous plant stood a
    * 12-HP dragoon still while the zealot closed - moved 0px in
    * its last 25 frames and died without a trading chance):
    * at or below this total health the slowlot plant stands
    * down - the dragoon fires only with a ready gun in range
    * and otherwise kites directly away, maximizing distance. */
  val slowlotKiteMaxHealth: Int = 40

  /** Wounded-kite kernel (pure numbers for the suite): heavily
    * wounded AND a melee enemy actually close - with no melee
    * threat inside the trigger radius the wounded dragoon keeps
    * the normal plant/margin duel (owner order 2026-12-28: the
    * ungated kite fled from spawn and did nothing while no
    * zealot was near). */
  def slowlotKiteApplies(totalHealth: Int, nearestMeleeTiles: Double): Boolean =
    totalHealth <= slowlotKiteMaxHealth && nearestMeleeTiles <= slowlotKiteTriggerTiles

  /** Kite trigger radius, in edge tiles: melee contact threat. */
  val slowlotKiteTriggerTiles: Double = 3.0

  /** Minimum firing distance while kiting, in edge tiles: firing
    * point-blank stops the hull (turn + shot) while the zealot
    * keeps closing - volleys only from outside this band. */
  val slowlotKiteMinFireTiles: Double = 3.5

  /** Kite-fire kernel (pure numbers for the suite). */
  def slowlotKiteFireApplies(cooldownLeft: Int, distTiles: Double): Boolean =
    cooldownLeft == 0 && distTiles >= slowlotKiteMinFireTiles

  override def allowed(unit: FriendlyUnitInfo): Boolean = {
    val threats = unit.matchups.threats
    slowlotBranchApplies(
      isDragoon = Protoss.Dragoon(unit),
      frame = With.frame,
      enemyIsProtoss = With.enemies.exists(_.isProtoss),
      threatCount = threats.size,
      slowlotCount = threats.count(IsSlowlot(_)),
      allThreatsProbeOrZealot = threats.forall(_.isAny(Protoss.Probe, Protoss.Zealot)),
      enemyHasZealotSpeed = MacroFacts.enemyHasUpgrade(Protoss.ZealotSpeed))
  }

  override protected def perform(unit: FriendlyUnitInfo): Unit = {
    val margin    = Maff.min(unit.matchups.threatsInPixels(160).map(t => t.pixelsToGetInRange(unit) + 32 - Maff.or0(16, t.presumptiveTarget.contains(unit)) - 16 * t.dot(unit.pixel))).getOrElse(320d).toInt
    val buffer    = margin / 32
    val hitsLeft  = unit.totalHealth / 14
    val safety    = buffer + hitsLeft

    // Wounded kite (owner order 2026-12-28): a heavily wounded
    // dragoon never plants - it fires only with a ready gun at
    // kite distance and otherwise runs directly away, maximizing
    // distance to the zealot (the plant standing still at 12 HP
    // died without moving in the Wounded trace). Gated on an
    // actual melee threat close by: with none inside the trigger
    // radius the normal plant/margin duel below owns the hull.
    val nearestMelee = Maff.minBy(unit.matchups.threats.view.filter(t => t.alive && ! t.flying && t.unitClass.melee).toSeq)(t => unit.pixelDistanceEdge(t))
    val nearestMeleeTiles = nearestMelee.map(t => unit.pixelDistanceEdge(t) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    if (slowlotKiteApplies(unit.totalHealth, nearestMeleeTiles)) {
      kiteAway(unit, nearestMelee.get)
      return
    }

    // Vector hold race v2 (owner order 2026-12-27): this brain owns
    // the early-PvP zealot duel, so the Combat plant never sees
    // those frames. When the race says the gun beats the arrival,
    // plant here (rendezvous track, BWAPI-gated fire - see
    // holdShotSlowlotPlant) instead of the margin step-in below
    // donating closing distance every volley.
    if (Combat.holdToShootV2Enabled && holdShotSlowlotPlant(unit)) return

    unit.agent.escalatePriority(
      ?(safety < 3, TrafficPriorities.Shove,
      ?(safety < 5, TrafficPriorities.Bump,
      ?(safety < 7, TrafficPriorities.Nudge,
                    TrafficPriorities.Pardon))))

    val marginRequired  = Math.max(32, 128 - 8 * hitsLeft)
    val marginDelta     = margin - marginRequired

    unit.agent.forces.put(Forces.spacing,  Potential.preferSpacing(unit))
    unit.agent.forces.put(Forces.pushing,  Potential.followPushes(unit))
    unit.agent.forces.put(Forces.threat,   Potential.hardAvoidThreatRange(unit, Math.max(32, marginDelta)))

    if (marginDelta >= 0) {
      Target.choose(unit)
      if (unit.agent.toAttack.isDefined) {
        if (unit.readyForAttackOrder(unit.agent.toAttack.get)) {
          unit.agent.act(this)
          Commander.attack(unit)
        } else if (marginDelta > 32 && ! unit.matchups.threatsInPixels(160).exists(_.presumptiveTarget.contains(unit))) {
          unit.agent.forces.put(Forces.target, Potential.towards(unit, unit.pixelToFireAtExhaustive(unit.agent.toAttack.get)))
          unit.agent.forced.set(MicroPathing.getWaypointInDirection(unit, unit.agent.forces.sum.radians).orElse(unit.agent.destinationNext.pixel))
          unit.agent.act(this)
          Commander.move(unit)
        } else if (unit.pixelsToGetInRange(unit.agent.toAttack.get) < -32) {
          retreat(unit)
        } else {
          unit.agent.act(this)
          Commander.attack(unit)
        }
      }
      // Allow default movement to take over
    } else {
      retreat(unit)
    }
  }

  /** V2 plant claim for the slowlot duel: nearest hittable threat
    * committed head-on, gun ready before its speed-scaled arrival.
    * Claims the frame (attack or stop sleeps the hull); false
    * leaves the margin logic untouched. */
  private def holdShotSlowlotPlant(unit: FriendlyUnitInfo): Boolean = {
    // Multi-threat veto (review fix Major 4): the two nearest
    // approaching threats must BOTH pass the race - planting
    // beside a second closer whose arrival beats the gun is the
    // pack over-hold shape iter2 died on.
    val threatsNear = unit.matchups.threats.view
      .filter(t => t.alive && ! t.flying && t.canAttack(unit))
      .toSeq.sortBy(t => unit.pixelDistanceEdge(t)).take(2)
    def racePasses(t: UnitInfo): Boolean = {
      val approachRaw = t.speedApproaching(unit.pixel)
      val closing = HoldToShoot.closingAfterDeadband(approachRaw)
      HoldToShoot.alignedApproach(approachRaw, t.speed) &&
        HoldToShoot.shouldStandRace(
          gapPx = unit.pixelDistanceEdge(t),
          effectiveRangePx = unit.pixelRangeAgainst(t) +
            HoldToShoot.approachBonusPx(closing, t.topSpeed),
          cooldownLeft = unit.cooldownLeft,
          latencyFrames = With.latency.latencyFrames,
          enemyApproachPxPerFrame = closing,
          ourTowardEnemyPxPerFrame = unit.speedApproaching(t.pixel),
          brakingFrames = HoldToShoot.brakingFrames,
          holdMarginFrames = HoldToShoot.holdMarginFrames)
    }
    if ( ! HoldToShoot.plantClears(threatsNear.map(racePasses))) return false

    val target = threatsNear.head
    unit.agent.toAttack = Some(target)
    unit.agent.act("HoldShotSlowlot")
    // Fire only on the game's own range read (owner order
    // 2026-12-27): an attack order issued while BWAPI still
    // considers the target out of range makes the hull step
    // forward (chase) instead of shooting - wasted frames and a
    // closer stamp. Out of BWAPI range we only ever move (the
    // rendezvous track below); the moment BWAPI says in range
    // and the gun is nearly ready, the attack order cannot move
    // the hull, it fires - then the kite resumes next frame.
    if (unit.cooldownLeft <= HoldToShoot.attackCooldownFrames && unit.bwapiInWeaponRange(target)) {
      Commander.attack(unit)
    } else if (Combat.holdRendezvousEnabled) {
      // Rendezvous plant (owner order 2026-12-27): track the
      // firing point vs the enemy's predicted position when the
      // gun is ready, so the volley lands at effective range on
      // arrival instead of donating closing distance standing
      // still. Unreachable in time (faster closer): emergency
      // stop - the <=8-frame grace the owner allows.
      val readyIn = unit.cooldownLeft + With.latency.latencyFrames
      val foeFuture = Mathematics.Points.Pixel(
        (target.pixel.x + target.velocity.x * readyIn).toInt,
        (target.pixel.y + target.velocity.y * readyIn).toInt)
      val closingPx = math.max(0.0, target.speedApproaching(unit.pixel) - 0.25)
      val effectiveRangePx = HoldToShoot.aimRangePx(
        unit.pixelRangeAgainst(target), closingPx, Combat.rendezvousAimFrames)
      // Edge allowance -> center distance (review fix Major 2):
      // project() lands center-to-center, pixelRangeAgainst is an
      // edge allowance - bridge via half-dims, then one exact
      // box-distance correction step along the ray.
      val centerPx = HoldToShoot.rendezvousCenterPx(
        effectiveRangePx, unit.unitClass.dimensionMax, target.unitClass.dimensionMax)
      var rendezvous = foeFuture.project(unit.pixel, centerPx)
      val edgeErr = unit.pixelDistanceEdge(target, rendezvous, foeFuture) - effectiveRangePx
      if (edgeErr != 0.0) rendezvous = foeFuture.project(unit.pixel, math.max(0.0, centerPx - edgeErr))
      // Review guard: a predicted point on top of the target (foe
      // about to overlap us) must never walk the hull into it -
      // emergency stop instead (the margin logic next frame owns
      // the now-inside geometry). Reachability counts movement
      // frames only (latency frames cannot move the hull).
      if (HoldToShoot.rendezvousReachable(
          distPx = unit.pixelDistanceCenter(rendezvous),
          topSpeedPxPerFrame = unit.topSpeed,
          cooldownLeft = unit.cooldownLeft,
          latencyFrames = With.latency.latencyFrames) &&
        target.pixelDistanceCenter(rendezvous) >= 32.0) {
        unit.agent.decision.set(rendezvous)
        Commander.move(unit)
      } else {
        Commander.stop(unit)
      }
    } else {
      Commander.stop(unit)
    }

    true
  }

  /** Wounded kite step: ready gun at kite distance fires;
    * otherwise run directly away (threat force + the shared
    * retreat waypoint above, which routes around barriers).
    * Firing point-blank is refused (slowlotKiteFireApplies):
    * the stop-turn-shot at melee range donates the closing
    * frames the zealot needed to land its swings. */
  private def kiteAway(unit: FriendlyUnitInfo, zealot: UnitInfo): Unit = {
    val distTiles = unit.pixelDistanceEdge(zealot) * Maff.inv32
    if (slowlotKiteFireApplies(unit.cooldownLeft, distTiles) && unit.bwapiInWeaponRange(zealot)) {
      unit.agent.toAttack = Some(zealot)
      unit.agent.act("SlowlotKite")
      Commander.attack(unit)
    } else {
      unit.agent.forces.put(Forces.threat, Potential.hardAvoidThreatRange(unit, 320))
      unit.agent.act("SlowlotKite")
      retreat(unit)
    }
  }

  def retreat(unit: FriendlyUnitInfo): Unit = {
    val force = unit.agent.forces.sum.radians
    MicroPathing.getWaypointInDirection(unit, force, requireSafety = true)

    lazy val waypointSimple   = MicroPathing.getWaypointInDirection(unit, force, requireSafety = true)
    lazy val waypointPath     = MicroPathing.getWaypointAlongTilePath(unit, tilePath).map(_.add(unit.pixel.offsetFromTileCenter))
    lazy val waypointForces   = Seq(true, false).view.map(safety => MicroPathing.getWaypointInDirection(unit, force, requireSafety = safety)).find(_.nonEmpty).flatten
    lazy val tilePath         = MicroPathing.getThreatAwarePath(unit, preferHome = false)
    val waypoint              = waypointSimple.orElse(waypointPath).orElse(waypointForces)

    waypoint.foreach(p => {
      unit.agent.decision.set(p)
      unit.agent.act(this)
      Commander.move(unit)
    })
  }
}
