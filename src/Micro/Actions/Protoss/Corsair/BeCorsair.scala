package Micro.Actions.Protoss.Corsair

import Lifecycle.With
import Mathematics.{Maff, Separation}
import Mathematics.Points.Pixel
import Micro.Actions.Combat.Maneuvering.{AirFlee, CornerAntiStuckGuard}
import Micro.Actions.Protoss.DarkTemplar.DTAvoidCannon
import Micro.Agency.Commander
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import ProxyBwapi.UnitTracking.AliveEnemyTargets
import Tactic.Squads.SquadAcePilots
import Utilities.?
import Utilities.Latch

/**
 * Corsair survival driver (hybrid per STATUS4): the Agent-level
 * claims that must outrank Combat - ranged-threat flee, wing
 * spread, the overlord dance standoff, anti-idle relocation -
 * live here below Combat.tryDodge. Hunting moved to intent legs
 * in SquadAcePilots.run so Combat executes its own Dogfight/
 * Reposition micro on the chosen prey instead of a bypassing
 * attackMove (the slice that shipped before STATUS4 did exactly
 * that wrong thing; F3 in the f/i review caught it).
 */
object BeCorsair {

  /** Flee focus collection radius, in tiles. */
  val fleeFocusTiles: Double = 10.0

  /** Flee focus hull count: the three nearest guns set the run. */
  val fleeFocusFoes: Int = 3

  /**
   * Flee trigger (pure tiles for the suite, owner order 2026-12-25,
   * widened 2026-12-27): the worst answering gun's reach plus a
   * full two tiles of base margin plus a shield-scaled margin
   * (unit.shieldPercentBonus(0, 6) at the seam - shield-only, hull
   * damage does not widen it). The old hull-state turn lines
   * (3t fresh / 10t dying, range-blind) let a fresh Corsair skate
   * INSIDE a hydralisk's four-tile reach before turning - and it
   * turned back in the moment the turn line released. Fleeing
   * starts two tiles before the gun's edge now, earlier the more
   * shield it has lost, and the latch below holds the run until
   * clear past the trigger.
   */
  val fleeBaseTiles: Double = 2.0

  def fleeTriggerTiles(worstThreatRangeTiles: Double, shieldMarginTiles: Double): Double =
    worstThreatRangeTiles + fleeBaseTiles + shieldMarginTiles

  def fleeApplies(nearestThreatTiles: Double, triggerTiles: Double): Boolean =
    nearestThreatTiles <= triggerTiles

  /** Flee latch release margin past the trigger, in tiles. */
  val fleeReleaseMarginTiles: Double = 2.0

  private val fleeingLatch = new Latch

  /** Latched flee (per-unit state): enters at the trigger, holds
    * until clear past trigger + margin - no two-frame alternation
    * between the flee claim and the Fight chain walking back in. */
  def fleeLatched(unitId: Int, nearestThreatTiles: Double, triggerTiles: Double): Boolean =
    fleeingLatch(unitId,
      fires = fleeApplies(nearestThreatTiles, triggerTiles),
      releases = nearestThreatTiles > triggerTiles + fleeReleaseMarginTiles,
      initial = fleeApplies(nearestThreatTiles, triggerTiles))

  /** Flee focus (pure pixels for the suite): centroid of the
    * three nearest foes inside ten tiles; none in range, no flee. */
  def fleeFocus(ownPixel: Pixel, foePixels: Seq[Pixel]): Option[Pixel] = {
    val near = foePixels
      .filter(p => ownPixel.pixelDistance(p) <= fleeFocusTiles * 32.0)
      .sortBy(p => ownPixel.pixelDistance(p))
      .take(fleeFocusFoes)
    if (near.isEmpty) None else Some(Maff.centroid(near))
  }

  /** Flee-orbit exit margin, in pixels (owner order 2026-12-28):
    * the same ten tiles the radial flee projects past the hull -
    * the orbit ring rides that much beyond the current distance
    * to the threat focus, so the tangent leg never closes. */
  val fleeOrbitMarginPx: Double = 10 * 32.0

  /** Tangent-orbit flee destination (pure pixels for the suite):
    * the Dark Templar ring-slide kernel (DTAvoidCannon.tangentPoint)
    * re-centered on the threat focus - the point on the exit ring
    * one capped slide toward the GOAL's angle around the focus.
    * The old radial flee ran straight away from the centroid and
    * the latch released back into the same approach, oscillating
    * BeFlier/CorsairFlee forever (Crona f18030 trace) while the
    * overlord hunt lost the time. Orbiting toward the goal side
    * gains angle around the guns every cycle: left or right by
    * where the prey actually is, never a coin flip. */
  def orbitDest(own: Pixel, focus: Pixel, goal: Pixel): Pixel =
    // Goal standing on the focus itself (the duel target IS the
    // threat centroid) has no bearing to orbit toward - the
    // tangent kernel's atan2(0,0) would pick an arbitrary east
    // step (review fix): fall back to the pure radial exit point.
    if (goal.pixelDistance(focus) < 1.0) own.project(focus, -fleeOrbitMarginPx)
    else DTAvoidCannon.tangentPoint(own, focus, own.pixelDistance(focus) + fleeOrbitMarginPx, goal)

  /** Dance cooldown line: at most this many frames left on the gun,
    * the corsair goes for the kill instead of holding standoff. */
  val danceCooldown: Int = 11

  /** Static AA cover radius around an overlord, in center tiles. */
  val sporeCoverTiles: Double = 9.0

  /** Spore clearance for hunting (pure tiles for the suite): an
    * overlord at least this far from the nearest spore is attackable. */
  val sporeClearTiles: Double = 4.0

  def sporeClear(distToNearestSporeTiles: Double): Boolean =
    distToNearestSporeTiles >= sporeClearTiles

  /** Wing spacing, in CENTER tiles: closer wings turn as one wide target. */
  val spreadMinTiles: Double = 5.0

  /** Relocate base pick (pure ints for the suite): stable per hull -
    * the same enemy base every frame, so a prey-less Corsair commits
    * to one base and stays to harass instead of re-rolling a random
    * offset every six seconds and circling the map (owner order). */
  def relocateBaseIndex(unitId: Int, baseCount: Int): Int =
    if (baseCount <= 0) -1
    else ((unitId * 31) % baseCount + baseCount) % baseCount

  /** Relocate destination (pure pixels for the suite): the picked
    * enemy base, or None when no enemy base is known at all. */
  def relocateDest(unitId: Int, basePixels: Seq[Pixel]): Option[Pixel] =
    basePixels.lift(relocateBaseIndex(unitId, basePixels.size))

  /** Dance predicate (pure flags for the suite): cooling long
    * enough, far enough out, spore-covered overlord. */
  def shouldDance(cooldownLeft: Int, distTiles: Double, wound01: Double, sporeCover: Boolean): Boolean =
    sporeCover && cooldownLeft >= danceCooldown && distTiles >= 3.0 + wound01 * 2.0

  /** A duel is on while cooling or within three seconds of a shot. */
  def dueling(cooldownLeft: Int, framesSinceAttack: Int): Boolean =
    cooldownLeft > 0 || framesSinceAttack <= 3 * 24

  private val dancing = new Latch

  /** Anti-stall watchdog (owner order 2026-12-24): consecutive
    * frames with the hull pixel unchanged. */
  val stallFramesRequired: Int = 2

  def nextStillFrames(previousStillFrames: Int, moved: Boolean): Int =
    if (moved) 0 else previousStillFrames + 1

  def stallApplies(stillFrames: Int): Boolean =
    stillFrames >= stallFramesRequired

  /** Forced-relocate gate (pure flags for the suite, owner
    * order 2026-12-30): standing still two frames is itself the
    * violation; the old hunt/metro gates parked the fleet at the
    * natural in GAME_907637C9 unit 202 (Follow/Spread
    * f8963-19307) and stay removed. Exemptions that remain are
    * deliberate work, not idle: the dance hold, AceChill shelter
    * (relocation stands down with the hunt legs), an ordered
    * hunt target, and targets in weapon range (a stationary
    * attack does not move the hull, so stillness alone cannot
    * mean idle). */
  def forcedRelocateApplies(stillFrames: Int, dancingNow: Boolean,
                            chilled: Boolean = false, hasOrderedTarget: Boolean = false,
                            targetsInRangeEmpty: Boolean = true): Boolean =
    stallApplies(stillFrames) && ! dancingNow && ! chilled && ! hasOrderedTarget && targetsInRangeEmpty

  /** Stall destination (pure pixels for the suite): hunt real prey
    * when the sky has any; search toward the picked enemy base
    * only when it does not. */
  def stallDestination(preyPixel: Option[Pixel], relocatePixel: Option[Pixel]): Option[Pixel] =
    preyPixel.orElse(relocatePixel)

  /** Re-hunt distance floor, in tiles (owner order 2026-12-29,
    * trace f9165-9317: CorsairFlee <-> Fight/Cast/BeFlier loop -
    * the hunt re-picked the same gun-covered overlord every latch
    * release): after a flee, the next overlord pick must stand at
    * least this far from the position fled from; with no such
    * candidate the remembered one is accepted anyway. */
  val rehuntMinTiles: Double = 12.0

  /** Re-hunt distance gate (pure tiles for the suite). */
  def rehuntFarEnough(distTiles: Double): Boolean =
    distTiles >= rehuntMinTiles

  /** Stall destination distance floor, in tiles (pure tiles for
    * the suite, review fix): a hull already parked AT its stall
    * destination has arrived, not stalled - refiring the full
    * hunt scan + move order to its own pixel every sleep cycle
    * only churned claimants. The leg fires en route only. */
  val stallDestinationMinTiles: Double = 2.0

  def stallDestinationFarEnough(distTiles: Double): Boolean =
    distTiles > stallDestinationMinTiles

  /** Hunt prey pick (seam, shared with SquadAcePilots hunt legs):
    * mutas first (healthy hulls only - close ones most-wounded
    * first, otherwise the pack nearest our main, otherwise
    * nearest), then spore-clear overlords for cold hulls. */
  def huntPreyFor(unit: FriendlyUnitInfo): Option[UnitInfo] = {
    val mutaPick =
      if (unit.totalHealth > 42 && With.enemies.exists(_.isZerg)) {
        val mutas = With.units.enemy.view.filter(m => Zerg.Mutalisk(m) && m.likelyStillThere).toSeq
        val close = mutas.filter(_.pixelDistanceSquared(unit.pixel) <= 6 * 6 * 32 * 32)
        if (close.nonEmpty) Maff.minBy(close)(m => (-m.woundPercent(), m.pixelDistanceSquared(unit.pixel)))
        else Maff.minBy(mutas)(_.pixelDistanceSquared(
          // Total main read (review fix): ourMain throws with no
          // bases held (baseless corsair maps).
          With.geography.mainBaseOrBuilding.map(_.heart.center).getOrElse(With.geography.home.center)))
      } else None
    mutaPick.orElse {
      if (With.framesSince(unit.lastFrameTakingDamage) <= 3 * 24) None
      else {
        val overlords = With.units.enemy.view.filter(o =>
          Zerg.Overlord(o) && o.likelyStillThere && sporeClear(nearestSporeTiles(o))).toSeq
        // Re-hunt spacing (owner order 2026-12-29): prefer an
        // overlord at least rehuntMinTiles from the position this
        // hull last fled from - re-picking the gun-covered duel
        // overlord looped flee<->cast forever. No far candidate:
        // the remembered one is accepted anyway (tough luck).
        val remembered = lastFledPixelByUnit.get(unit.id)
        val pool = remembered match {
          case Some(pos) =>
            val far = overlords.filter(o =>
              rehuntFarEnough(o.pixel.pixelDistance(pos) * Maff.inv32))
            if (far.nonEmpty) far else overlords
          case None => overlords
        }
        val close = pool.filter(_.pixelDistanceSquared(unit.pixel) <= 6 * 6 * 32 * 32)
        val pick =
          if (close.nonEmpty) Maff.minBy(close)(o => (-o.woundPercent(), o.pixelDistanceSquared(unit.pixel)))
          else Maff.minBy(pool)(_.pixelDistanceSquared(unit.pixel))
        // Memory expires on the successful re-hunt (review fix):
        // the spacing preference shapes THIS pick only - a stale
        // fled point held for the whole game dragged corsairs
        // cross-map past close wounded overlords long after the
        // flee. A fresh flee writes a fresh memory.
        if (pick.isDefined) lastFledPixelByUnit.remove(unit.id)
        pick
      }
    }
  }

  private def nearestSporeTiles(overlord: UnitInfo): Double = {
    val spores = With.units.enemy.view.filter(e => e.likelyStillThere && Zerg.SporeColony(e))
    spores.map(e => e.pixelDistanceCenter(overlord.pixel) * Maff.inv32)
      .reduceOption((a: Double, b: Double) => Math.min(a, b)).getOrElse(Double.PositiveInfinity)
  }

  private val stillByUnit = scala.collection.mutable.HashMap.empty[Int, Int]
  private val lastPixelByUnit = scala.collection.mutable.HashMap.empty[Int, Pixel]
  private val lastFledPixelByUnit = scala.collection.mutable.HashMap.empty[Int, Pixel]

  /** Per-game watchdog reset (CherryVis.initialize seam). */
  def reset(): Unit = {
    stillByUnit.clear()
    lastPixelByUnit.clear()
    lastFledPixelByUnit.clear()
    fleeingLatch.reset()
    dancing.reset()
  }

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Corsair(unit) || ! unit.ready || ! unit.intent.canFight) return false

    // Anti-stall bookkeeping: consecutive frames at the same pixel.
    val stillFrames = lastPixelByUnit.get(unit.id) match {
      case Some(previousPixel) => nextStillFrames(stillByUnit.getOrElse(unit.id, 0), moved = previousPixel != unit.pixel)
      case None => 0
    }
    stillByUnit(unit.id) = stillFrames
    lastPixelByUnit(unit.id) = unit.pixel

    // Ranged-threat flee first: break off at the gun's reach plus
    // the wound-scaled margin (owner order 2026-12-25), latched
    // until clear past it. The claim fires only with a focus to
    // run from - never claim without issuing an order.
    val threats = unit.matchups.enemies.view.filter(e =>
      e.alive && AliveEnemyTargets.isValidTargetFor(unit, e) && e.canAttack(unit)).toSeq
    val nearestThreatTiles = threats.view
      .map(e => unit.pixelDistanceEdge(e) * Maff.inv32)
      .reduceOption((a: Double, b: Double) => Math.min(a, b)).getOrElse(Double.PositiveInfinity)
    val worstThreatRangeTiles = threats.view
      .map(e => e.pixelRangeAgainst(unit) * Maff.inv32)
      .reduceOption(_ max _).getOrElse(0.0)
    val triggerTiles = fleeTriggerTiles(worstThreatRangeTiles, unit.shieldPercentBonus(0.0, 6.0))
    val focus = fleeFocus(unit.pixel, threats.map(_.pixel))
    // Corner-guarded flee through the shared AirFlee mechanism
    // (review fix M19): same centroid focus and margin as the old
    // hand-rolled ray, now slid out of map-corner trap squares.
    // Zero distance to the focus never claims a move-to-self.
    // Orbit variant (owner order 2026-12-28): with a hunt goal the
    // exit leg slides TANGENTIALLY around the threat centroid
    // toward the goal side (the DT ring kernel) instead of pure
    // radial - each flee cycle gains angle on the guns instead of
    // re-approaching them head-on when the latch releases. The
    // orbit only owns the leg when the goal stands BEYOND the
    // exit ring (the DT slideAlongRing guard shape); otherwise
    // (no goal, goal on our side, unset terminus) the radial
    // AirFlee ray stands - relocation flight stays radial.
    if (fleeLatched(unit.id, nearestThreatTiles, triggerTiles) && focus.exists(f => unit.pixel.pixelDistance(f) > 0)) {
      // Remember the prey fled from (re-hunt spacing): the next
      // overlord pick prefers ground at least rehuntMinTiles away.
      // Overlord targets only (review fix): a mutalisk flee must
      // not contaminate the overlord pool's spacing memory.
      orderedTarget(unit).filter(t => t.alive && Zerg.Overlord(t)).foreach(t => lastFledPixelByUnit(unit.id) = t.pixel)
      val ringPx = unit.pixel.pixelDistance(focus.get) + fleeOrbitMarginPx
      val goal = orderedTarget(unit).filter(_.alive).map(_.pixel)
        .orElse(unit.agent.destinationFinal.pixel)
        .filter(g => focus.get.pixelDistance(g) > ringPx)
      val orbit = goal.map(g => CornerAntiStuckGuard.guard(
        orbitDest(unit.pixel, focus.get, g), With.mapPixelWidth, With.mapPixelHeight))
      val fleeDest = orbit.orElse(AirFlee.fleeScored(
        unit.pixel,
        Seq((focus.get, 0.0)),
        _ => true,
        // Margin alone (review fix): blendDest lands own + away*margin;
        // adding dist-to-focus overshot the old ray by that distance.
        fleeOrbitMarginPx,
        With.mapPixelWidth,
        With.mapPixelHeight))
      fleeDest.foreach(dest => {
        unit.agent.act(?(goal.isDefined, "CorsairFleeOrbit", "CorsairFlee"))
        unit.agent.decision.set(dest)
        Commander.move(unit)
      })

      return true
    }

    // Overlord dance: cooling corsair holds standoff instead of
    // closing into the static AA covering its duel overlord.
    // The latch polls EVERY frame (review fix M18/A5): with no duel
    // overlord it releases, so a stale dance can never hold into
    // the next duel - evaluating only inside the duel branch froze
    // it across overlord deaths and target switches.
    val duel = duelOverlord(unit)
    val duelDistTiles = duel.map(o => unit.pixelDistanceCenter(o.pixel) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val sporeCover = duel.exists(overlord => unit.matchups.enemies.exists(e =>
      e.alive && e.unitClass.isStaticDefense && e.canAttackAir
        && e.pixelDistanceCenter(overlord.pixel) <= sporeCoverTiles * 32.0))
    val duelingNow = dueling(unit.cooldownLeft, With.framesSince(unit.lastFrameStartingAttack))
    val dance = dancing(
      unit.id,
      fires = duel.isDefined && duelingNow && shouldDance(unit.cooldownLeft, duelDistTiles, unit.woundPercent(), sporeCover),
      releases = duel.isEmpty || unit.cooldownLeft == 0 || ! duelingNow)
    if (dance) {
      duel.foreach(overlord => {
        unit.agent.act("CorsairDance")
        val minTiles = 3.0 + unit.woundPercent() * 2.0
        if (duelDistTiles < minTiles) {
          val dest = overlord.pixel.project(unit.pixel,
            overlord.pixel.pixelDistance(unit.pixel) + (minTiles - duelDistTiles) * 32.0).clamp(32)
          unit.agent.decision.set(dest)
          Commander.move(unit)
        } else {
          Commander.hold(unit)
        }
      })

      return true
    }

    // Spread: the newer wing slides off the older neighbor's ray;
    // a wing already dueling holds its firing line instead. The
    // duel read is orderedTarget, not agent.toAttack: at this
    // pre-gate vintage agent.toAttack is only the intent copy,
    // while hunt intent targets live in intent.targets (and last
    // frame's Combat pick survives in toAttackLast).
    val spreadDest =
      if (Separation.holdForAttack(orderedTarget(unit).isDefined, unit.cooldownLeft > 0)) None
      else {
        val partners = With.units.ours.view
          .filter(u => u.alive && Protoss.Corsair(u) && u.id != unit.id)
          .map(u => Separation.Neighbor(u.id, u.pixel, unit.pixelDistanceCenter(u.pixel) * Maff.inv32)).toSeq
        Separation.partner(unit.id, partners)
          .filter(older => Separation.shouldSpread(unit.id, older.id, older.distTiles, spreadMinTiles))
          .map(older => Separation.awayFrom(unit.pixel, older.pixel, spreadMinTiles).clamp(32))
          .filter(_ != unit.pixel) // stacked hulls: never move-to-self
      }
    if (spreadDest.isDefined) {
      unit.agent.act("CorsairSpread")
      unit.agent.decision.set(spreadDest.get)
      Commander.move(unit)

      return true
    }

    // Forced relocate (owner order 2026-12-30, GAME_907637C9
    // unit 202 parked in Follow/Spread at the natural for
    // ~10000 frames): a corsair standing still for two frames
    // flies at its picked prey, or its picked enemy base when
    // the sky is empty - NO hunt/chill/metro/range gates (those
    // four parked the fleet). Practically top priority after
    // flee/dance because it only executes while stationary:
    // any real work that moves the hull - a chase toward an
    // attacker included - resets stillness and cancels it by
    // construction. Dance claims above return first:
    // deliberate standoff is work, not idle. Firing once also
    // breaks the stall: the hull moves, stillness resets,
    // generic hunt micro owns the chase.
    if (forcedRelocateApplies(stillFrames = stillFrames, dancingNow = dance,
      chilled = aceChilled(unit), hasOrderedTarget = hasHuntTarget(unit),
      targetsInRangeEmpty = unit.matchups.targetsInRange.isEmpty)) {
      val prey = huntPreyFor(unit)
      stallDestination(prey.map(_.pixel), relocateDest(unit.id, enemyBasePixels))
        .filter(dest => stallDestinationFarEnough(unit.pixelDistanceCenter(dest) * Maff.inv32))
        .foreach(dest => {
          unit.agent.act("CorsairForcedRelocate")
          unit.agent.decision.set(dest)
          prey match {
            // Squad-owned: fly the destination this frame; the squad
            // hunt leg owns the intent write next tick (micro never
            // writes terminus - conventions rule 38, review fix).
            case Some(_) if unit.squad.isDefined =>
              Commander.move(unit)
            case Some(target) =>
              unit.agent.toAttack = Some(target)
              Commander.attack(unit)
            case None =>
              Commander.move(unit)
          }

          return true
        })
    }

    // Anti-idle relocation: a corsair with no hunt target that fired
    // nothing for a while flies to its picked enemy base and harasses
    // there instead of holding its pose or milling around a random
    // offset (owner order). Never abandons an uncovered overlord
    // within eighteen tiles (the hunt owns it).
    if (relocateApplies(unit)) {
      relocateDest(unit.id, enemyBasePixels).foreach(dest => {
        unit.agent.act("CorsairRelocate")
        unit.agent.decision.set(dest)
        Commander.move(unit)

        return true
      })
    }

    false
  }

  /** Ordered target (seam): the presumptiveTarget chain WITHOUT
    * its matchups.targetNearest fallthrough (review fix). Hunt
    * intent legs write intent.targets, never intent.toAttack, so
    * the pre-gate reads go through the assigned head - but the
    * fallthrough also surfaced prey SquadAcePilots deliberately
    * refused (spore-covered overlord, cold hull, hp<=42 vs mutas):
    * such a hull counted as "hunting" here, suppressing spread
    * and relocation and engaging the overlord dance over a target
    * the squad had vetoed. Only actual orders and assignments
    * count now. */
  private def orderedTarget(unit: FriendlyUnitInfo): Option[UnitInfo] =
    unit.agent.toAttack
      .orElse(unit.agent.toAttackLast)
      .orElse(unit.intent.toAttack)
      .orElse(unit.target)
      .orElse(unit.orderTarget)
      .orElse(unit.targetsAssigned.flatMap(_.headOption))

  /** Hunting read (seam): ANY ordered living enemy target counts
    * as hunted (review fix M17) - the old Muta/Scourge/Overlord-only
    * read let relocation abandon a live AceAir2Air chase onto a
    * Carrier. One ordered-target definition serves stall,
    * relocate and dance alike. */
  private def hasHuntTarget(unit: FriendlyUnitInfo): Boolean =
    orderedTarget(unit).exists(t => t.alive && t.isEnemyOf(unit))

  /** Enemy base pixels for relocation (seam): scouted enemy bases
    * first, else enemy start mains - a fresh Corsair with nothing
    * scouted still has somewhere to go. */
  private def enemyBasePixels: Seq[Pixel] = {
    val scouted = With.geography.enemyBases.map(_.heart.center)
    if (scouted.nonEmpty) scouted
    else With.geography.mains.filter(_.isEnemy).map(_.heart.center)
  }

  /** AceChill read (seam): the owning pilots squad has shelled
    * this hull with the ground army while the enemy fleet
    * outmatches ours - hunt legs stand down, and relocation must
    * stand down with them (review fix): this leg flies cross-map
    * to a picked enemy base, exactly the solo abandonment AceChill
    * exists to prevent. Flee, spread and dance stay live. */
  private def aceChilled(unit: FriendlyUnitInfo): Boolean =
    unit.squad.exists(squad =>
      squad.isInstanceOf[SquadAcePilots]
        && ! SquadAcePilots.huntAllowed(squad.asInstanceOf[SquadAcePilots].activity))

  private def relocateApplies(unit: FriendlyUnitInfo): Boolean = {
    if (aceChilled(unit)) return false
    if (hasHuntTarget(unit)) return false
    if (With.framesSince(unit.lastFrameStartingAttack) <= 7 * 24) return false

    val near = With.units.enemy.view.filter(e => e.alive && e.likelyStillThere)
    val airNear = near.exists(e => e.flying && unit.pixelDistanceCenter(e.pixel) <= 14 * 32.0)
    val overlordNear = near.exists(e => Zerg.Overlord(e) && unit.pixelDistanceCenter(e.pixel) <= 18 * 32.0)
    ! airNear && ! overlordNear
  }

  /** Duel overlord (seam): the ordered overlord (hunt intent
    * prey), else - only with NO ordered target at all - the
    * nearest valid overlord in matchups. (Review fix M18: the
    * nearest-overlord fallback used to hijack the dance over an
    * overlord the squad had ordered away from or refused.) */
  private def duelOverlord(unit: FriendlyUnitInfo): Option[UnitInfo] = {
    val ordered = orderedTarget(unit)
    ordered.filter(t => t.alive && Zerg.Overlord(t)).orElse(
      if (ordered.isEmpty)
        Maff.minBy(unit.matchups.enemies.view.filter(e =>
          e.alive && AliveEnemyTargets.isValidTargetFor(unit, e) && Zerg.Overlord(e)))(e => unit.pixelDistanceEdge(e))
      else None)
  }
}
