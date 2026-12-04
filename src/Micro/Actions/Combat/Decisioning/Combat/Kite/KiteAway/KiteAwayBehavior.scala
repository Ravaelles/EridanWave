package Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway

import Debugging.Probe
import Lifecycle.{PerGame, With}
import Mathematics.Points.Pixel
import Mathematics.{Maff, WoundMargin}
import Micro.Actions.Combat.Decisioning.Kiting.{ClusterSafety, DuelScope, HoldGround, HoldShot, HoldVolley, Kite, KiteDecision, KiteEngine, KiteProfile, KiteProfiles, KiteSituation, KiteYield, StandDown}
import Micro.Actions.Combat.Maneuvering.FleeMineralClearance
import Micro.Agency.{Commander, OrderContinue}
import Micro.Coordination.Pushing.TrafficPriorities
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Micro.Actions.Combat.Decisioning.Formation.StaticStandoff
import Micro.Actions.Combat.Decisioning.Combat.Combat

/**
 * Kite behavior (was CombatEngagement.kiteAway): legs only, no verdicts.
 * run() answers nothing itself: it reads the situation, asks KiteDecision
 * for the one verdict, and executes exactly one leg (kite, plant, hold
 * the rim, hold the shot, or stand down). Matchup scoping lives in the
 * verdict beside the kernels that define it; this object only moves.
 * Returns true when it moved or held the unit.
 */
object KiteAwayBehavior extends PerGame with Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.canMove && (! unit.unitClass.melee || unit.isAny(Protoss.Zealot, Protoss.Archon))
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.canMove && (! unit.unitClass.melee || unit.isAny(Protoss.Zealot, Protoss.Archon))
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Kill-switch for the whole kite behavior (kept for experiments;
    * normal play leaves it on). Pre-gates below (banked stock, yolo,
    * no-move, static standoff, kitable hull) stand ahead of the verdict:
    * they answer whether this hull can kite at all, never whether it
    * should this frame. */
  var kiteEnabled: Boolean = true

  /** Held kite headings by unit: re-deriving every frame turns forever. */
  private val steadyHeadings = new scala.collection.mutable.HashMap[Int, (Double, Int)]()

  /** Shared mineral net, in tiles: stride plus the widest ring - one
    * net per frame for the cruise, the slide and the held course alike,
    * so no candidate reads a different field than the others. */
  private val resourceNetTiles: Int = 17

  override def reset(): Unit = { steadyHeadings.clear() }

  def run(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    if ( ! kiteEnabled) return false

    val profile = KiteProfiles.forUnit(unit)
    val dragoon = KiteProfiles.asDragoon(profile)
    val zealot = KiteProfiles.asZealot(profile)
    if (With.yolo.active) return false
    // A banked stock buys the trade: expendable units hold their DPS
    // instead of yielding ground while cooling down.
    if (profile.skipKiting( With.self.minerals)) return false
    if ( ! unit.canMove) return false
    if (staticStandoff(unit, combat, profile)) return true
    if ( ! kitable(unit, profile)) return false
    // One verdict, many legs (owner order, rule 11): KiteDecision answers
    // whether THIS hull kites THIS frame, and as what. This behavior
    // only executes the verdict - no gates live here anymore.
    val snap = KiteSituation.read(unit, combat, dragoon)
    KiteDecision.decide(dragoon, zealot, snap) match {
      case Kite(packMeleeNearby) => kiteAway(unit, combat, packMeleeNearby, profile)
      case HoldVolley => plantVolley(unit); true
      case HoldGround => holdGround(unit); true
      case HoldShot => holdShot(unit); true
      case StandDown =>
        Debugging.Probe.note("KiteGate", unit.id, kiteWhy(unit, profile, snap))
        false
    }
  }

  private def kitable(unit: FriendlyUnitInfo, profile: KiteProfile): Boolean = {
    val zealot = KiteProfiles.asZealot(profile)
    if (unit.unitClass.melee && ! unit.isAny(Protoss.Zealot, Protoss.Archon)) return false
    // Healthy blades never kite like ranged (owner order, 4+3 grind):
    // a blade with hit points to trade stands and brawls; only
    // bleeding blades yield. A swing nearly over also holds - kiting
    // away from a loaded swing donates it for nothing.
    if (unit.unitClass.melee && zealot.holdsMeleeGround( unit.totalHealth, unit.cooldownLeft)) return false
    // Blades need no formation to yield (KiteEngine.requiresFormation):
    // melee never holds dress slots, so the gate would only strand blades
    // on formation-less maps. Ranged hulls keep it - their kite is a
    // dress-line maneuver.
    if (KiteEngine.requiresFormation(unit.unitClass.melee) && unit.formationEngage.isEmpty) return false

    true
  }

  // Hold-to-shoot act (no verdict here): the verdict already checked
  // the committed chaser against the nearly-ready gun. Standing takes
  // the free shot; the kite owns every other cooling frame.
  private def holdShot(unit: FriendlyUnitInfo): Unit = {
    unit.agent.act("HoldToShoot")
    unit.agent.decision.set(unit.pixel)
    Commander.hold(unit)
  }

  // Rim hold act (no verdict here): the verdict already checked the
  // firing position against the rim. Holding keeps the volley instead
  // of walking back into the same shot.
  private def holdGround(unit: FriendlyUnitInfo): Unit = {
    unit.agent.act("RimHold")
    unit.agent.decision.set(unit.pixel)
    Commander.hold(unit)
  }

  // KiteGate note for verdict declines (diagnostic mirror of the old
  // gate tripwire): names which press the hull stood down on, so the
  // trace shows doctrine instead of silence. Never decides anything.
  private def kiteWhy(unit: FriendlyUnitInfo, profile: KiteProfile, f: KiteSituation): String = {
    val scope = DuelScope.read(f.raceZerg, f.raceTerran, f.foeZergUnits, f.foeProtossDuelists)
    val cooling = ! KiteProfiles.asDragoon(profile).holdsForVolley(f.cooldownLeft)
    val foes = With.units.enemy.count(u => u.alive && u.unitClass.isWarrior)
    s"verdict=StandDown zerg=${scope.zergRules} cool=$cooling chase=${f.meleeChase} wound=${f.shieldWound} melee2=${f.meleeWithin2Tiles} hydra=${f.hydraClosing} hp=${f.shieldPoints} cd=${f.cooldownLeft} raceZ=${f.raceZerg} unitZ=${f.foeZergUnits} nFoe=$foes raceP=${With.enemies.exists(_.isProtoss)} unitP=${f.foeProtossDuelists}"
  }

  private def plantVolley(unit: FriendlyUnitInfo): Unit = {
    unit.agent.act("KiteHold")
    unit.agent.decision.set(unit.pixel)
    Commander.hold(unit)
  }

  /**
   * Contact floor (owner order, 1Drag_v_1Zeal post-mortem): under blades
   * the yield never drops below the paced step. A fresh wound want is
   * ~zero, and a zero step is standing - the paced step keeps the hull
   * ahead of the chase while still landing every cooldown cycle.
   */
  private def contactYield(unit: FriendlyUnitInfo, woundWant: Double, profile: KiteProfile): Double = {
    val dragoon = KiteProfiles.asDragoon(profile)
    val meleeContact = unit.matchups.threatsInPixels(dragoon.holdContactTiles * 32.0).exists(t =>
      t.likelyStillThere && t.unitClass.melee)
    // Walk-back inside the cooldown, wound-independent: the paced cap
    // takes min() with the wound want, so a fresh hull paces zero and
    // the floor below it lifts nothing. Contact needs the raw walk-back
    // (shoot every cycle, spend cooling frames on distance), floored by
    // the wound want above it, never capped by it.
    val walkback = KiteEngine.walkbackPixels(unit.cooldownLeft, unit.topSpeed, With.latency.latencyFrames)
    if (meleeContact) KiteEngine.contactYield(woundWant, walkback) else woundWant
  }

  /**
   * Edge-capped contact step (owner order: never walk out of range):
   * the contact floor can overshoot the gun's own reach, so the step
   * stops at max range minus the edge margin instead. A hull already
   * there holds (the gate above), so this only trims the stride.
   */
  private def edgedYield(unit: FriendlyUnitInfo, woundWant: Double, profile: KiteProfile): Double = {
    val foe = unit.matchups.targetNearest.get
    KiteEngine.edgeCappedYield(
      contactYield(unit, woundWant, profile),
      unit.pixelDistanceEdge(foe) * Maff.inv32,
      unit.pixelRangeMax * Maff.inv32,
      profile.kiteEdgeTiles)
  }

  private def kiteAway(unit: FriendlyUnitInfo, combat: Combat, hasMeleeNearby: Boolean, profile: KiteProfile): Boolean = {
    val dragoon = KiteProfiles.asDragoon(profile)
    unit.agent.act("KiteAway")
    // A commanded withdrawal is not stuckness (Stardust parity): a
    // loaded, in-range, non-firing gun withholds fire on purpose, never
    // a failure - but a withdrawal that never moves is. The move counter
    // belongs to movement (natural reset) and to Unstick, so the leg
    // resets only the attack counter: zeroing both every frame blinded
    // the detector through hour-long jams (~150f KiteAway hang with the
    // gap frozen). Plants hold (tryingToMove stays false), so they never
    // trip the move counter.
    unit.resetAttackSticking()
    // Yield from the feet, never from the pin: a static formation slot
    // brakes the fallback every stride (arrive, guard, re-issue), and
    // the stutter lets chasers close for free - the loss pattern on
    // lone duels. A receding anchor never arrives, so the hull cruises
    // instead of stopping; the dress leg reclaims it when the gate
    // closes, so the line still gets its hull back.
    val anchor = unit.pixel
    // Only yield what the cooldown forces against guns alone: the step
    // never exceeds the walk-back inside the remaining cooldown, so the
    // return trip stops eating the next volley. Any blade pressure on
    // the pack keeps the full wound want instead - in a mixed furball
    // the short step optimizes the ranged sub-duel but donates blade
    // contact, and distance is life against contact. Melee on top of a
    // near-dead hull goes far instead - blades carve what stands, and
    // the wound want understates the exit a dying hull needs.
    // PvZ long kites (owner order, 2DragUpg_v_3HydraUpg): a cooling
    // PvZ dragoon yields the full walk-back, edge-capped to its reach -
    // the wound-capped shuffle donates the trade for nothing, and the
    // edge cap keeps the volley (never walk out of range).
    val woundWant = WoundMargin(0.0, dragoon.maxOffsetTiles).pixels(unit.woundPercent())
    val meleeNear = unit.matchups.threatsInPixels(dragoon.enemyMarginTiles * 32.0).exists(t => t.likelyStillThere && t.unitClass.melee)
    val nearDeadFar = dragoon.isNearDead( unit.shieldPoints, unit.unitClass.maxShields) && meleeNear
    // Flee-first (owner order, 1DragWounded): a bleeding hull with melee
    // inside the chase runs far instead of edging to zero - the edge cap
    // assumes a hull that can afford the trade, and a dying hull cannot.
    val nearestMeleeTiles = Maff.minBy(unit.matchups.threats.view.filter(t => t.likelyStillThere && t.unitClass.melee))(
      unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    // Fleeing hulls cruise instead of re-aiming every frame: without a
    // held heading the duel band (outside contact, inside the chase)
    // re-derives the course off the jittering chaser and never reaches
    // top speed - exactly where a dying hull needs it most. Same
    // exclusion as the mirror: guns keep their twitch, near-dead keeps
    // its far flight.
    val fleeFirst = dragoon.fleesFirst( unit.totalHealth, nearestMeleeTiles)
    val runFar = nearDeadFar || fleeFirst
    // Escape clearance (owner order): a dying dragoon wedged in its own
    // pack cannot slip out - mates stacked inside half a tile make room
    // through the traffic system instead of standing on the escape.
    // Bump priority: the hull is already leaving, so the pack yields the
    // corridor (boarding preempts the same way). Dragoons only for now;
    // blades want the ball, not the gap.
    if (Protoss.Dragoon(unit) && runFar) {
      val boxedMates = unit.matchups.allies.count(a => a.friendly.exists(f =>
        f.alive && f.id != unit.id && ! f.flying && f.unitClass.isWarrior && f.pixelDistanceEdge(unit) <= 0.5 * 32.0))
      if (KiteEngine.clearsEscape(unit.shieldPoints, boxedMates)) {
        Commander.pushAway(unit, unit.pixel, TrafficPriorities.Bump)
      }
    }
    // No guns nearby, blades on top: a loaded hull still steps out
    // instead of planting into the swing - the gap reopens and the next
    // volley fires from range for free. Guns nearby keep the mirror
    // discipline: every tile yielded is paid for in volleys.
    val gunsNear = unit.matchups.threats.exists(t =>
      t.likelyStillThere && t.canAttack(unit) && ! t.unitClass.melee &&
      unit.pixelDistanceEdge(t) * Maff.inv32 <= dragoon.chaseTiles)
    val meleeContact = unit.matchups.threatsInPixels(dragoon.holdContactTiles * 32.0).exists(t => t.likelyStillThere && t.unitClass.melee)
    val offsetPixels = if (runFar) dragoon.nearDeadTiles * 32.0
      else if (hasMeleeNearby) {
        val edged = edgedYield(unit, woundWant, profile)
        if (! gunsNear && meleeContact) KiteEngine.escapeYield(edged, dragoon.meleeEscapeTiles) else edged
      }
      // PvZ long kite (owner order): run the full walk-back in a straight
      // line, no edge cap - the capped shuffle stood the hull in place
      // while hydras closed for free, and going out of range does not
      // matter (the walk-back returns the hull on time for the volley).
      // Every other duel keeps the edge-capped min: the mirror paces its
      // volleys inside its own reach, never out of it.
      else if (profile == KiteProfiles.DragoonVsZerg) KiteEngine.contactYield(
        woundWant,
        KiteEngine.walkbackPixels(unit.cooldownLeft, unit.topSpeed, With.latency.latencyFrames))
      else KiteYield.offsetPixels(woundWant, unit.cooldownLeft, unit.topSpeed, With.latency.latencyFrames + 2)
    val away = anchor.project(unit.matchups.targetNearest.get.pixel, -offsetPixels).walkablePixel
    // The leash stays in the gun-free duel too: dragging the pack into a
    // gunfight breaks the focus the leash exists to keep. Committed
    // strides cruise instead of braking into every hop: short steps reset
    // acceleration faster than the gap opens, so the yield strides past
    // its point along the same ray and the direction still comes from
    // the duel.
    val leashedAway = if (gunsNear) away else leashed(unit, unit.matchups.targetNearest.get, away, profile)
    // Committed strides cruise instead of braking into every hop, but
    // only where no guns watch: the mirror paces its volleys inside its
    // own reach, and dying hulls keep their far flight.
    val escapeStridePx = KiteEngine.escapeStrideTiles * 32.0
    // Reachability read (g3 silent death f159-195: no orders for 36f on a
    // walkable-but-unreachable point - walkablePixel clamps across wall
    // corners, the order hangs and the hull never goes ready again).
    // Ground path from the hull, not just the tile flag; the scan and
    // slide below ride the same read through their walkable closures.
    def reachable(p: Mathematics.Points.Pixel): Boolean =
      p.walkable && With.paths.groundPathExists(unit.tile, p.tile)
    // Resource corridor (owner order, 1Drag_v_4Zeal): a clear spot past
    // a mineral line still walks the hull through the field - the ban
    // covers the whole ray, not just the endpoint, on the cruise, the
    // slide and the held course alike. One net per frame (stride plus
    // the widest ring), shared by every candidate below.
    val (mineralsNear, geysersNear) = resourceNet(unit, tiles = resourceNetTiles)
    def corridorClear(to: Mathematics.Points.Pixel): Boolean =
      KiteEngine.corridorClear(unit.pixel, to, mineralsNear, geysersNear)
    def edgeClear(p: Mathematics.Points.Pixel): Boolean =
      KiteEngine.clearOfEdge(p.tile.x, p.tile.y, With.mapTileWidth, With.mapTileHeight)
    val committed =
      if ( ! gunsNear && (hasMeleeNearby || fleeFirst) && ! nearDeadFar) {
        val foePx = unit.matchups.targetNearest.get.pixel
        val base = unit.pixel.radiansTo(leashedAway)
        // Escape cruise (owner order): run 12 tiles straight or subtly
        // near it - square spins lose the loop. The straight cruise
        // first, then subtle turns alternating to the foe-far side;
        // only a fully blocked fan falls through to the square slide
        // and the ring scan below. Blocked means no road for 4 tiles
        // fleeing exactly away (owner rule) - the stride stays 12, the
        // clearance bar stays 4. Subtle turns stay inside the
        // continuation cone, so the old order keeps cruising instead
        // of resetting acceleration every frame.
        val square = unit.pixel.radiateRadians(base + KiteEngine.wallSlideRadians, dragoon.packBandTiles * 32.0)
        val squareOther = unit.pixel.radiateRadians(base - KiteEngine.wallSlideRadians, dragoon.packBandTiles * 32.0)
        val preferLeft = square.pixelDistance(foePx) >= squareOther.pixelDistance(foePx)
        KiteEngine.pickEscapeTurn(unit.pixel, base, escapeStridePx, preferLeft, p =>
          reachable(p) && clearOfMinerals(p) && corridorClear(p) && edgeClear(p) && KiteEngine.rayClear(unit.pixel, p, _.walkable, 4.0))
          .map(t => unit.pixel.radiateRadians(base + t, escapeStridePx).walkablePixel)
          .filter(p => reachable(p) && clearOfMinerals(p) && corridorClear(p) && edgeClear(p) && KiteEngine.fleesAway(unit.pixel, p, foePx))
          .getOrElse({
            val slide = wallSlide(unit, unit.matchups.targetNearest.get, leashedAway, escapeStridePx)
            if (reachable(slide) && clearOfMinerals(slide) && corridorClear(slide) && edgeClear(slide) && KiteEngine.fleesAway(unit.pixel, slide, foePx)) slide
            else scanEscape(unit, foePx, escapeStridePx).filter(p => reachable(p) && corridorClear(p)).getOrElse(fallbackSpot(unit, slide))
          })
      } else leashedAway
    // Steady the course: re-deriving the heading every frame from a
    // jittering chaser turns forever instead of cruising, so a held
    // heading stands until it lapses or the duel turns past the cone.
    // Lone blades only: the mirror stays twitchy on purpose. New games
    // restart the frame counter, which releases every hold.
    val freshHeading = unit.pixel.radiansTo(committed)
    val foePxOpt = unit.matchups.targetNearest.map(_.pixel)
    val steadied = steadyHeadings.get(unit.id) match {
      case Some((held, heldFrame)) if ! gunsNear && (hasMeleeNearby || fleeFirst) && ! nearDeadFar &&
        ! dragoon.shouldRefreshHeading(heldFrame, With.frame) &&
        KiteEngine.holdsHeading(freshHeading, held, OrderContinue.headingConeRadians) &&
        reachable(unit.pixel.radiateRadians(held, escapeStridePx).walkablePixel) &&
        clearOfMinerals(unit.pixel.radiateRadians(held, escapeStridePx).walkablePixel) &&
        corridorClear(unit.pixel.radiateRadians(held, escapeStridePx).walkablePixel) &&
        edgeClear(unit.pixel.radiateRadians(held, escapeStridePx).walkablePixel) &&
        foePxOpt.forall(foePx => KiteEngine.fleesAway(unit.pixel, unit.pixel.radiateRadians(held, escapeStridePx).walkablePixel, foePx)) =>
        unit.pixel.radiateRadians(held, escapeStridePx).walkablePixel
      case _ =>
        if ( ! gunsNear && (hasMeleeNearby || fleeFirst) && ! nearDeadFar) steadyHeadings(unit.id) = (freshHeading, With.frame)
        committed
    }
    // Nearer-step veto (owner order): a kite step landing closer to the
    // designated victim than it starts is a mis-set - the leg stands down
    // instead of walking into contact, and the next stage owns the frame.
    val spot = clearFleeSpot(unit, steadied)
    val foe = unit.matchups.targetNearest.get
    val distNowPx = unit.pixelDistanceEdge(foe)
    val distDestPx = foe.pixelDistanceEdge(unit, spot)
    if (KiteEngine.abortsNearerStep(distDestPx, distNowPx)) {
      Debugging.Probe.note("KiteGate", unit.id, f"nearer-step abort dest=${distDestPx.toInt} now=${distNowPx.toInt}")

      return false
    }

    unit.agent.decision.set(spot)
    // Kite moves interrupt the firing solution (owner order: always run
    // on kite): the verdict already weighed spend-vs-flee, and the veto
    // stands the hull it just ordered out - a standing attack order on a
    // live in-range target vetoes every move. Contact kites always did;
    // the PvZ long kite joins them (the mirror keeps its twitchy volley
    // pacing). Tight deadband (owner order, 1DragWounded): the
    // continuing-order dedup would otherwise cruise on a stale point
    // while the presser closes the gap for free - kiting re-aims every
    // step.
    if (meleeContact || profile == KiteProfiles.DragoonVsZerg) Commander.moveOverriding(unit)
    else combat.maneuvers.move(32.0)

    true
  }

  /**
   * Resource-clear flee spot (owner order): large hulls wedge between
   * fields and die there, so a flee point inside the knob rings slides
   * onto the ring along the away-ray - the duel's direction survives,
   * only the distance grows. The wide geyser ring strides past it to
   * the far side instead of hugging it. The net covers the widest ring
   * (tilesInRadius, never adjacent9 - a narrow net starves the veto).
   * Deterministic per frame (a settled spot projects onto itself), so
   * the dedup holds the order instead of flapping.
   */
  /**
   * Resource net (thin game read): minerals and geysers inside radius
   * tiles of the hull - one shared lookup for the corridor and the
   * backstop instead of a net per candidate.
   */
  private def resourceNet(unit: FriendlyUnitInfo, tiles: Int): (Seq[Pixel], Seq[Pixel]) = {
    val nearby = unit.tile.tilesInRadius(tiles).view.flatMap(_.units).toSeq
    (nearby.filter(_.unitClass.isMinerals).map(_.pixel),
      nearby.filter(_.unitClass.isGas).map(_.pixel))
  }

  /**
   * Mineral ban (thin game reads over the pure rings, owner order,
   * 1Drag_v_4Zeal): escape candidates keep off minerals and geysers -
   * the cruise, the slide and the scan read the same net, so no leg
   * walks the duel into a mineral pocket only the post-fix can push
   * out of. Stricter than the asked 1.9 tiles (the rings hold 2.1 and
   * 3.6), so the ban below always satisfies the bar above it.
   */
  private def clearOfMinerals(p: Mathematics.Points.Pixel): Boolean = {
    val nearby = p.tile.tilesInRadius(FleeMineralClearance.lookupRadiusTiles).view.flatMap(_.units).toSeq
    FleeMineralClearance.clearOfResources(
      p,
      nearby.filter(_.unitClass.isMinerals).map(_.pixel),
      nearby.filter(_.unitClass.isGas).map(_.pixel))
  }

  private def clearFleeSpot(unit: FriendlyUnitInfo, spot: Pixel): Pixel = {
    if ( ! FleeMineralClearance.applies(unit.unitClass.size == ProxyBwapi.Size.Large, unit.flying)) return spot

    val nearby = spot.tile.tilesInRadius(FleeMineralClearance.lookupRadiusTiles).view.flatMap(_.units).toSeq
    val minerals = nearby.filter(_.unitClass.isMinerals).map(_.pixel)
    val geysers = nearby.filter(_.unitClass.isGas).map(_.pixel)
    if (FleeMineralClearance.clearOfResources(spot, minerals, geysers)) return spot

    FleeMineralClearance.pushClear(spot, minerals, geysers).walkablePixel
  }

  /**
   * Pack leash (owner order): a kiter that ran more than six tiles from
   * its nearest friendly warrior steers back toward the pack instead of
   * across the map - but never closer to the chaser than it stands, and
   * never on a heading that turns it back into the chase. No warriors
   * out, no leash: a lone hull kites free. Near-dead hulls keep their
   * far flight instead of dying among friends. The return lands on the
   * six-tile ring, never at the friend's feet: the yield keeps its
   * distance while the pack stays in sharing range.
   */
  private def leashed(unit: FriendlyUnitInfo, foe: UnitInfo, away: Mathematics.Points.Pixel, profile: KiteProfile): Mathematics.Points.Pixel = {
    val dragoon = KiteProfiles.asDragoon(profile)
    if (dragoon.isNearDead( unit.shieldPoints, unit.unitClass.maxShields)) return away

    Maff.minBy(unit.matchups.allies.view.filter(a =>
      a.alive && a.id != unit.id && a.unitClass.isWarrior))(unit.pixelDistanceEdge(_))
      .filter(f => KiteEngine.shouldLeash(
        unit.pixelDistanceEdge(f) * Maff.inv32,
        dragoon.packBandTiles,
        f.pixelDistanceEdge(foe),
        unit.pixelDistanceEdge(foe),
        KiteEngine.alignedAway(unit.pixel, f.pixel, foe.pixel)))
      .map(f => {
        val over = f.pixel.pixelDistance(away) - dragoon.packBandTiles * 32.0
        if (over <= 0) away else away.project(f.pixel, over).walkablePixel
      })
      .getOrElse(away)
  }

  /**
   * Wall slide seam (thin game reads over the pure pick kernel): the
   * cruise ray hit something unwalkable inside the stride, so slide
   * square along it instead. Both slide rays are probed walkable,
   * runway-clear and reachable, and the foe-far side wins; boxed-in
   * falls back to the clamped point - pressing a wall we cannot leave
   * still beats standing in the open. Slide rays need runway too:
   * turning along a wall that pockets two tiles on just trades one
   * trap for another. Reachability matters: walkablePixel clamps
   * across wall corners, and an unreachable goal hangs the order.
   */
  private def wallSlide(unit: FriendlyUnitInfo, foe: UnitInfo, away: Mathematics.Points.Pixel, stridePx: Double): Mathematics.Points.Pixel = {
    val base = unit.pixel.radiansTo(away)
    val leftPt = unit.pixel.radiateRadians(base + KiteEngine.wallSlideRadians, stridePx)
    val rightPt = unit.pixel.radiateRadians(base - KiteEngine.wallSlideRadians, stridePx)
    val (minerals, geysers) = resourceNet(unit, tiles = resourceNetTiles)
    def rayOk(pt: Mathematics.Points.Pixel): Boolean =
      pt.walkable && hasRunway(unit.pixel, pt) && With.paths.groundPathExists(unit.tile, pt.tile) && clearOfMinerals(pt) &&
        KiteEngine.corridorClear(unit.pixel, pt, minerals, geysers) &&
        KiteEngine.clearOfEdge(pt.tile.x, pt.tile.y, With.mapTileWidth, With.mapTileHeight)
    KiteEngine.pickWallSlide(
      leftBlocked = ! rayOk(leftPt),
      rightBlocked = ! rayOk(rightPt),
      leftFarther = leftPt.pixelDistance(foe.pixel) >= rightPt.pixelDistance(foe.pixel))
      .map(turn => unit.pixel.radiateRadians(base + turn, stridePx).walkablePixel)
      .getOrElse(fallbackSpot(unit, away))
  }

  /**
   * Fallback spot (thin game reads): the clamped point when every ray
   * fails - but never an unreachable one. A walkable-but-unreachable
   * goal hangs the order (g3 silence f159-195); standing beats a hung
   * order, the next frame re-votes anyway.
   */
  private def fallbackSpot(unit: FriendlyUnitInfo, spot: Mathematics.Points.Pixel): Mathematics.Points.Pixel = {
    val w = spot.walkablePixel
    if (w.walkable && With.paths.groundPathExists(unit.tile, w.tile) && clearOfMinerals(w)) w else unit.pixel
  }

  /**
   * Runway seam (thin game read over the pure kernel): slide and scan
   * rays count only with the far horizon clear - the kernel checks ten
   * tiles past the point, so a perpendicular wall or a tree line
   * anywhere on a candidate ray fails it instead of pocketing it.
   */
  private def hasRunway(from: Mathematics.Points.Pixel, to: Mathematics.Points.Pixel): Boolean =
    KiteEngine.hasRunway(from, to, _.walkable)

  /**
   * Escape scan seam (thin game reads over the pure kernel): the
   * straight cruise walks into the mouth and both square turns fail it
   * too, so sample the ring and take the walkable, runway-clear pixel
   * farthest from the chaser. Resource-adjacent rays never win (owner
   * order, 1Drag_v_4Zeal): the same tilesInRadius net the final
   * clearance reads, so the ring chooses around the fields instead of
   * relying on the post-fix alone. Deterministic, so no in-place
   * hopping. Candidates need a ground path from the hull - walkable is
   * not reachable across wall corners. Boxed-in finds nothing and the
   * press holds the slide point.
   */
  private def scanEscape(unit: FriendlyUnitInfo, foePx: Mathematics.Points.Pixel, stridePx: Double): Option[Mathematics.Points.Pixel] = {
    // The net covers the stride plus the widest ring: corridor samples
    // and dead-end rays read past the candidate, so a 5-tile net
    // around the hull would blind them to the far half of the ray.
    val nearby = unit.tile.tilesInRadius(Micro.Actions.Combat.Maneuvering.FleeMineralClearance.lookupRadiusTiles + (stridePx / 32).toInt).view.flatMap(_.units).toSeq
    KiteEngine.scanEscape(unit.pixel, foePx, stridePx,
      t => t.walkable &&
        KiteEngine.clearOfEdge(t.x, t.y, With.mapTileWidth, With.mapTileHeight) &&
        With.paths.groundPathExists(unit.tile, t),
      nearby.filter(_.unitClass.isMinerals).map(_.pixel),
      nearby.filter(_.unitClass.isGas).map(_.pixel))
  }

  // Static standoff: an idle unit standing inside a defensive building's
  // reach while the cluster takes fire steps out to range + margin + bonus
  // instead of absorbing hits. Fighting units (targets in range) and
  // committed pushes (shouldFight) are untouched; the attack window lapses
  // once fire stops, so the squad resumes on its own (hysteresis).
  private def staticStandoff(unit: FriendlyUnitInfo, combat: Combat, profile: KiteProfile): Boolean = {
    if ( ! standoffHot(unit)) return false

    val threat = Maff.minBy(unit.matchups.threats.filter(_.unitClass.isStaticDefense))(_.pixelDistanceEdge(unit))
    if (threat.isEmpty) return false

    val gap = standoffGap(unit, threat.get, profile)
    if (gap <= 0) return false

    stepOut(unit, combat, threat.get, gap)

    true
  }

  private def standoffHot(unit: FriendlyUnitInfo): Boolean = {
    if (unit.agent.shouldFight) return false

    if (unit.matchups.targetsInRange.nonEmpty) return false

    val squadUnits = unit.squad.map(_.units).getOrElse(Seq(unit))
    val clusterHot = squadUnits.exists(u => ClusterSafety.recentlyAttacked(With.framesSince(u.lastFrameTakingDamage)))
    if ( ! clusterHot) return false

    true
  }

  private def standoffGap(unit: FriendlyUnitInfo, threat: UnitInfo, profile: KiteProfile): Double =
    ClusterSafety.standoffGapPixels(
      unit.pixelDistanceEdge(threat),
      threat.pixelRangeAgainst(unit),
      profile.enemyMarginTiles,
      clusterAttacked = true)

  private def stepOut(unit: FriendlyUnitInfo, combat: Combat, threat: UnitInfo, gap: Double): Unit = {
    unit.agent.act("StaticStandoff")
    unit.agent.decision.set(unit.pixel.project(threat.pixel, -gap).walkablePixel)
    combat.maneuvers.move()
  }
}
