package Micro.Actions.Protoss.DarkTemplar

import Micro.Actions.UnitControl
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Agency.Commander
import Micro.Targeting.DarkTemplarTargets
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitClasses.UnitClass
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Time.Minutes
import Utilities.Time.Seconds
import Utilities.?

/**
 * Dark Templar brain: detectors outrank everything (evade, then
 * retreat - the retreat never pre-empts the eye dodge), then snipe
 * lone mines, otherwise hunt visible hittable
 * enemies first and freshly remembered contacts second - never unseen
 * ground. March and
 * formations are bypassed elsewhere (no slots, no waiting, no rally), so
 * the hunt target here is the whole march program; with no contact the
 * Templar holds its decision and travels with the squad instead of
 * scouting alone.
 */
object BeDarkTemplar extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.DarkTemplar(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    Protoss.DarkTemplar(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  override def allowed(unit: FriendlyUnitInfo): Boolean = Protoss.DarkTemplar(unit)

  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    // Detectors outrank everything (owner order): a seen Templar is
    // a dead Templar, so the eye dodge runs first and never hunts,
    // snipes or holds through detection - and the retreat below
    // never pre-empts it: running for home through the eye and the
    // army behind it died at Steamhammer f17746's tile.
    if (evadeDetector(unit)) return UnitControl.claimedIf(! unit.ready)

    // Revealed is revealed: a blown hide runs directly away from
    // the enemy army (never the homeward safety pixel, whose road
    // leads through the guns that found it) and never hunts,
    // snipes or holds through detection.
    if (detectedRetreat(unit)) return UnitControl.claimedIf(! unit.ready)

    // Unfinished cannons first (owner order, BetaStar loss): a
    // Photon Cannon under ninety-seven percent is neither gun
    // nor eye yet - exposed ones (nearest completed cannon over
    // eight tiles away) die first from any range instead of the
    // blade walking past a shell that cannot fire. Top attack
    // priority, below only the eye dodge and detected retreat.
    if (snipeUnfinishedCannon(unit)) return UnitControl.claimedIf(! unit.ready)

    // Completed cannons are absolute keep-out ground (owner order,
    // BetaStar double loss): DTAvoidCannon owns every frame inside
    // its latched ring before the push, the hunt or the march can
    // walk the blade back onto a gun it already knows.
    if (DTAvoidCannon.run(unit)) return UnitControl.claimedIf(! unit.ready)

    // Unseen is unanswered: with no burn on the tile and no shots landed
    // the cloak is absolute, so the hunt pushes straight at the gun and
    // swipes anything in reach - the standoff below only owns live eyes.
    // Detector-gated (owner order, Steamhammer f17746): the stale-fog
    // walk never leads through a live eye into the army behind it.
    if (ghostPush(unit)) return UnitControl.claimedIf(! unit.ready)

    // Static guns outrank the hunt but never detectors: a remembered
    // Cannon owns the ground before its eyes are seen, so the standoff
    // holds the approach - the evade above owns live eyes.
    if (staticStandoff(unit)) return UnitControl.claimedIf(! unit.ready)

    snipeSpiders(unit)

    // Minefield sidestep: known mines (seen or remembered) bend the
    // path sideways around their centroid instead of through it. Radial
    // flee walks into the mine behind; a lateral step slips the field.
    // Sniping owns the frame when it answered a lone mine above.
    if (mineSidestep(unit)) return UnitControl.claimedIf(! unit.ready)

    // Expansion Sunken first (owner order): a fully healthy cloaked PvZ
    // blade with no eye inside fifteen tiles takes the expansion gun
    // instead of chewing the base past it - it never shoots back.
    if (snipeExpansionSunken(unit)) return UnitControl.claimedIf(! unit.ready)

    if (unit.agent.toAttack.isEmpty) hunt(unit)
    UnitControl.claimedIf(! unit.ready)
  }

  /**
   * Detected retreat (thin game seam over the pure kernel): a revealed
   * or shot Templar whose cloak no longer protects it runs directly
   * away from the enemy army - never toward home, whose road leads
   * through the guns that found it. The retreat equivalent, not a
   * four-tile step that re-engages next frame. The lone-detector
   * hold stays: full shields with no attacker near cost nothing
   * yet, so the hunt holds. No army in sight (an unseen eye only):
   * the old safety fallback stands.
   */
  private def detectedRetreat(unit: FriendlyUnitInfo): Boolean = {
    val shieldsDown = unit.unitClass.maxShields - unit.shieldPoints
    val attackerNear = unit.matchups.threats.exists(t =>
      t.canAttack(unit) && unit.tileDistanceEdge(t) < DarkTemplarEvade.holdVsDetectorTiles)
    if ( ! DarkTemplarEvade.shouldRetreatDetected(
      unit.tile.enemyDetected, unit.underAttack, shieldsDown, attackerNear)) return false

    val army = unit.matchups.threats.view.filter(t => t.alive && t.unitClass.isWarrior)
    if (army.nonEmpty) return fleeAway(unit, Maff.centroid(army.map(_.pixel).toSeq), "DarkTemplarRetreat")

    unit.agent.toAttack = None
    unit.agent.act("DarkTemplarRetreat")
    val safety = unit.agent.safety
    unit.agent.forceTo(?(safety.walkable, safety, safety.walkablePixel))
    Commander.move(unit)

    true
  }

  /** Construction progress, in percent (thin game seam): frames
    * remaining against the type's build time. Units without a
    * build time (hatched, warped-in complete) read complete. */
  private def constructionPercent(e: UnitInfo): Double =
    DarkTemplarEvade.constructionPercent(e)

  /**
   * Unfinished cannon snipe (owner order, BetaStar loss): the
   * nearest EXPOSED enemy Photon Cannon under ninety-seven
   * percent dies first - exposed means the nearest COMPLETED
   * cannon stands over eight tiles from it (no live gun covers
   * its warp), at any range from this hull. A morphing shell
   * is neither gun nor eye yet, and letting it complete hands
   * the raid's ground to live detection.
   */
  private def snipeUnfinishedCannon(unit: FriendlyUnitInfo): Boolean = {
    val completedCannons = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && Protoss.PhotonCannon(e) &&
        ! DarkTemplarEvade.isUnfinished(constructionPercent(e)))
    def nearestCompletedEdge(cannon: UnitInfo): Double =
      completedCannons.view.map(g => cannon.tileDistanceEdge(g))
        .foldLeft(Double.PositiveInfinity)((a, d) => math.min(a, d))
    Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && DarkTemplarTargets.isLiving(e.totalHealth) && Protoss.PhotonCannon(e) &&
        DarkTemplarEvade.isUnfinished(constructionPercent(e)) &&
        DarkTemplarEvade.cannonExposed(nearestCompletedEdge(e))))(
      unit.pixelDistanceEdge(_)).exists(cannon => {
      unit.agent.toAttack = Some(cannon)
      unit.agent.act("DarkTemplarCannon")
      if (unit.inRangeToAttack(cannon)) Commander.attack(unit)
      else {
        unit.agent.forceTo(cannon.pixel)
        Commander.move(unit)
      }

      true
    })
  }

  /**
   * Live-eye check for the ghost push (thin game seam over the pure
   * evade band): any likely detector owning this ground - including a
   * remembered Overlord inside fifteen seconds - vetoes the stale-fog
   * walk before it leads into the army behind the memory.
   */
  private def detectorNear(unit: FriendlyUnitInfo): Boolean =
    unit.matchups.groupVs.detectors.exists(d =>
      (d.likelyStillThere || (Zerg.Overlord(d) && ! d.busted && DarkTemplarEvade.remembersOverlord(d.visible, With.framesSince(d.lastSeen)))) && ! Terran.SpiderMine(d) &&
        ! DarkTemplarEvade.isUnfinished(constructionPercent(d)) &&
        DarkTemplarEvade.shouldEvade(unit.pixelDistanceEdge(d), d.sightPixels))

  /**
   * Mobile-ghost push (thin game seam over the pure kernel): while the tile
   * stays dark and no shot has landed, stale fog is re-verified instead
   * of cowered from - a glimpse older than twenty seconds walks, newer
   * contacts belong to the hunt and the evade. Buildings never qualify:
   * a remembered gun is walked into, not around, and masonry never moves
   * to meet us - the raid avoid and the hunt's own tiers own all masonry.
   */
  private def ghostPush(unit: FriendlyUnitInfo): Boolean = {
    if ( ! DarkTemplarEvade.shouldGhostPush(unit.tile.enemyDetected, unit.underAttack, detectorNear(unit))) return false

    Maff.minBy(With.units.enemy.view.filter(e =>
      e.likelyStillThere && DarkTemplarTargets.isLiving(e.totalHealth) && e.unitClass.isWarrior && ! e.unitClass.isBuilding && With.framesSince(e.lastSeen) > Seconds(20)()))(
      unit.pixelDistanceEdge(_)).exists(gun => {
      Maff.minBy(unit.matchups.targets.filter(t =>
        t.visible && DarkTemplarTargets.isLiving(t.totalHealth) && unit.canAttack(t) && ! cannonProtected(unit, t) && DarkTemplarStaticPush.inPushRange(
          unit.pixelDistanceEdge(t), unit.pixelRangeAgainst(t))))(_.totalHealth) match {
        case Some(prey) =>
          unit.agent.toAttack = Some(prey)
          unit.agent.act("DarkTemplarGhostPush")
          Commander.attack(unit)

          true
        case None =>
          unit.agent.toAttack = None
          unit.agent.act("DarkTemplarGhostPush")
          unit.agent.forceTo(gun.pixel)
          Commander.move(unit)

          true
      }
    })
  }

  /**
   * Static-gun standoff (thin game seam over the pure kernel): the nearest
   * remembered gun sets the frame - fog counts exactly like sight
   * (`likelyStillThere` includes buildings behind fog of war, which
   * become `InvisibleNearby` memories, so a scouted Cannon owns its
   * ground until verified empty). Inside the release band the hull
   * HOLDS (owner order, f13749-f13848 oscillation death): it keeps
   * swiping safe prey in reach and otherwise stands its ground -
   * deeper than the inside edge it nudges a tenth of a tile back over
   * the line. No stride out, no raid escape: the walk out and back in
   * donated every swing to marching. Real retreat lives only in the
   * legs above (attacked or punishably detected) and runs far.
   */
  private def staticStandoff(unit: FriendlyUnitInfo): Boolean = {
    // Unfinished guns own no standoff (owner order): a building
    // under ninety-seven percent cannot fire yet - the snipe leg
    // above owns cannons, everything else unfinished is prey
    // ground, not keep-off ground. Completed Photon Cannons are
    // excluded entirely: DTAvoidCannon owns their ground alone.
    Maff.minBy(With.units.enemy.view.filter(e =>
      e.likelyStillThere && (e.unitClass.isCombatBuilding || Terran.Bunker(e)) &&
        ! Protoss.PhotonCannon(e) &&
        ! DarkTemplarEvade.isUnfinished(constructionPercent(e))))(
      unit.pixelDistanceEdge(_)).exists(gun => {
      val dist = unit.pixelDistanceEdge(gun) * Maff.inv32
      // Gun-relative band (owner order): the gun's current reach plus
      // the wound-scaled band - whole hulls shave the edge, wounded
      // hulls stand off up to seven past it. One kernel owns the numbers.
      val wound = unit.woundPercentBonus(0.0, 0.3)
      val range = gun.pixelRangeAgainst(unit) * Maff.inv32
      val approach = DarkTemplarStaticStandoff.approachTiles(range, wound)
      val release = DarkTemplarStaticStandoff.releaseTiles(range, wound)
      // Circle the gun (owner order): a hunt goal past the cannon
      // slides along the approach tangent instead of backing off
      // the diameter it arrived on - around, not into. Only while
      // the straight road actually crosses the circle: a clear
      // segment declines the standoff and the hunt walks it. The
      // circle runs center-to-center, so its radius carries both
      // boxes on top of the edge-based band - the bare edge tiles
      // circled a full tile inside the gun's reach.
      val circleRadius = DarkTemplarStaticStandoff.circleRadiusPx(approach, halfExtentPx(gun), halfExtentPx(unit))
      val goal = unit.agent.toAttack.filter(_.alive)
      val goalBeyond = goal.exists(g =>
        DarkTemplarStaticStandoff.beyondGun(g.pixelDistanceCenter(gun.pixel) * Maff.inv32, approach))
      val blocked = goal.exists(g =>
        DarkTemplarStaticStandoff.segmentBlocked(unit.pixel, gun.pixel, circleRadius, g.pixel))
      DarkTemplarStaticStandoff.standoffLatched(unit.id, dist, release) && (
        if (blocked) circleStep(unit, gun, goal.get, circleRadius)
        else if (goalBeyond) false
        else if (DarkTemplarStaticStandoff.shouldNudge(dist, range, wound)) nudgeStatic(unit, gun)
        else holdStatic(unit))
    })
  }

  /** Mean half-extent of a unit's box, in pixels (thin game seam). */
  private def halfExtentPx(u: UnitInfo): Double =
    (u.unitClass.dimensionLeft + u.unitClass.dimensionRightExclusive +
      u.unitClass.dimensionUp + u.unitClass.dimensionDownExclusive) / 4.0

  private def holdStatic(unit: FriendlyUnitInfo): Boolean = {
    // A hittable prey in reach still dies: the hold owns the ground,
    // not the cooldown - standing inside the band without shooting
    // donates the very volley the stop was bought to keep.
    if (attackPreyInReach(unit)) return true

    unit.agent.toAttack = None
    unit.agent.act("DarkTemplarStaticStop")
    Commander.hold(unit)

    true
  }

  /** Weakest safe prey already in reach dies from the hold (thin split
    * of the hold above): the nudge below asks here first, so a worker
    * or wounded hull at the blade's feet dies on the nudge frame too
    * instead of being stepped off. */
  private def attackPreyInReach(unit: FriendlyUnitInfo): Boolean = {
    // Same priority ladder as the hunt (owner order): a building in
    // reach - detection buildings first, then pylons - dies before
    // the units around it; cannon-covered prey is struck first.
    val candidates = unit.matchups.targetsInRange.filter(t =>
      DarkTemplarTargets.isLiving(t.totalHealth) &&
        DarkTemplarTargets.isPrey(t.unitClass) && ! cannonProtected(unit, t)).toVector
    if (candidates.isEmpty) return false

    val marks = candidates.map(t => DarkTemplarTargets.buildingMark(
      unit.tileDistanceEdge(t),
      t.totalHealth,
      Terran.SiegeTankSieged(t) || Terran.SiegeTankUnsieged(t),
      t.unitClass.isWarrior,
      t.unitClass))
    DarkTemplarTargets.pick(marks).map(candidates).orElse(
      Maff.minBy(candidates)(_.totalHealth)).exists(prey => {
      unit.agent.toAttack = Some(prey)
      unit.agent.act("DarkTemplarStaticStop")
      Commander.attack(unit)

      true
    })
  }

  /** Tangent step (owner order): slide along the approach circle
    * toward the goal side instead of backing off the diameter -
    * the blade walks around the cannon parallel to its range. */
  private def circleStep(unit: FriendlyUnitInfo, gun: UnitInfo, goal: UnitInfo, circleRadiusPx: Double): Boolean = {
    unit.agent.act("DarkTemplarCircle")
    val target = DarkTemplarStaticStandoff.tangentPoint(unit.pixel, gun.pixel, circleRadiusPx, goal.pixel)
    unit.agent.forceTo(?(target.walkable, target, target.walkablePixel))
    Commander.move(unit)

    true
  }

  /** Inside-edge nudge (owner order): deeper than the gun's reach
    * plus a hair, the hull steps a tenth of a tile straight off the
    * gun and holds there - a shuffle back over the edge line, never
    * the old two-tile stride out of the fight. */
  private def nudgeStatic(unit: FriendlyUnitInfo, gun: UnitInfo): Boolean = {
    if (attackPreyInReach(unit)) return true

    unit.agent.toAttack = None
    unit.agent.act("DarkTemplarStaticNudge")
    val away = DarkTemplarStaticStandoff.nudgeAway(unit.pixel, gun.pixel)
    unit.agent.forceTo(?(away.walkable, away, away.walkablePixel))
    Commander.move(unit)

    true
  }

  private def evadeDetector(unit: FriendlyUnitInfo): Boolean = {
    // Lone detector, full shields, nothing that can punish: hold the hunt
    // instead of running - the reveal costs nothing yet.
    if (DarkTemplarEvade.shouldHoldVsDetector(
      unit.unitClass.maxShields - unit.shieldPoints,
      unit.matchups.threats.exists(t => t.canAttack(unit) && unit.tileDistanceEdge(t) < DarkTemplarEvade.holdVsDetectorTiles))) return false

    // Retreat only on ground truth (owner order): proximity to a
    // remembered eye or gun - fogged Photon Cannons included - never
    // runs the hull off. Those own the standoff hold below instead.
    // Only an actually burning tile or shots landed mean the hide is
    // blown; an unseen Templar answers every gun it walks past.
    if ( ! unit.tile.enemyDetected && ! unit.underAttack) return false

    // Attackers outrank detectors: a visible enemy that can actually
    // hit us inside thirteen tiles is the run trigger, not the Overlord
    // watching it happen - flee the guns, then the eyes.
    if (Maff.minBy(unit.matchups.threats.filter(t =>
      t.visible
      && t.canAttack(unit)
      && DarkTemplarEvade.shouldFleeAttacker(unit.pixelDistanceEdge(t) * Maff.inv32)))(
      unit.pixelDistanceEdge(_)).exists(attacker => fleeAway(unit, attacker.pixel, "DarkTemplarEvade"))) return true

    // Latched, nearest detector only: the latch is per-unit state, so one
    // call per frame keeps it consistent - a second call for a farther
    // detector would overwrite the hold. Fleeing the nearest is the
    // right move in the common single-Overlord case anyway.
    // Mines are not eyes: their trigger radius, not their sight, sets
    // the rule - they get their own sidestep below instead of the
    // nine-tile detector evade that pinned hulls off the hunt.
    // Overlord memories count fifteen seconds back (owner order, Crona):
    // a slow eye owns its ground past eyesight - faster detectors do
    // not, their ghosts lie.
    Maff.minBy(unit.matchups.groupVs.detectors.filter(d =>
      (d.likelyStillThere || (Zerg.Overlord(d) && ! d.busted && DarkTemplarEvade.remembersOverlord(d.visible, With.framesSince(d.lastSeen)))) && ! Terran.SpiderMine(d) &&
        ! DarkTemplarEvade.isUnfinished(constructionPercent(d))))(
      unit.pixelDistanceEdge(_)).exists(detector =>
      DarkTemplarEvade.evadeLatched(unit.id, unit.pixelDistanceEdge(detector), detector.sightPixels)
        && fleeAway(unit, detector.pixel, "DarkTemplarEvade"))
  }

  /**
   * Run straight off a threat, dropping the target first: a stale target
   * would drag the hunt (and Combat) straight back under the guns next
   * frame. Evade and retreat are the same move with different labels.
   * Five tiles minimum (owner order): a real retreat - attacked or
   * punishably detected, the only kind left - runs properly clear
   * instead of stepping to the next frame's re-engagement.
   */
  private def fleeAway(unit: FriendlyUnitInfo, threatPixel: Mathematics.Points.Pixel, label: String): Boolean = {
    unit.agent.toAttack = None
    unit.agent.act(label)
    // Wound-scaled margin (owner order vs Sunken Colonies): the
    // more wounded the blade, the farther the flee destination -
    // same 5-tile base run, unreachable hulls get the full cap.
    val woundMarginPx = DarkTemplarEvade.woundEscapeMarginTiles(unit.totalHealth, unit.unitClass.maxTotalHealth) * 32.0
    var away = unit.pixel.project(threatPixel, -(5.0 * 32.0 + woundMarginPx))
    // Never flee onto another gun (review fix, BetaStar cluster):
    // if the destination lands inside any completed cannon's
    // keep-out ring, recompute it from the CLUSTER centroid -
    // one stable direction out of the whole nest, never a
    // per-cannon bend that flips sign frame to frame as the
    // nearest gun alternates.
    val cannons = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && DTAvoidCannon.isCompletedCannon(e) &&
        unit.pixelDistanceEdge(e) <= 15.0 * 32.0).toSeq
    if (cannons.nonEmpty) {
      val centroid = Mathematics.Points.Pixel(
        cannons.map(_.pixel.x).sum / cannons.size,
        cannons.map(_.pixel.y).sum / cannons.size)
      val clusterRadiusPx = cannons.map(_.pixel.pixelDistance(centroid)).reduceOption(_ max _).getOrElse(0.0)
      val ringPx = DTAvoidCannon.keepOutTiles * 32.0 + clusterRadiusPx +
        cannons.map(halfExtentPx).max + halfExtentPx(unit) + woundMarginPx
      if (away.pixelDistance(centroid) < ringPx) {
        val dx = unit.pixel.x - centroid.x
        val dy = unit.pixel.y - centroid.y
        val len = math.max(1.0, math.hypot(dx, dy))
        val (dirX, dirY) =
          if (len > 1.0) (dx / len, dy / len)
          else {
            val ax = away.x - centroid.x
            val ay = away.y - centroid.y
            val alen = math.max(1.0, math.hypot(ax, ay))
            (ax / alen, ay / alen)
          }
        away = Mathematics.Points.Pixel(
          (centroid.x + dirX * ringPx).toInt,
          (centroid.y + dirY * ringPx).toInt)
      }
    }
    unit.agent.forceTo(?(away.walkable, away, away.walkablePixel))
    Commander.move(unit)
    true
  }

  private def mineSidestep(unit: FriendlyUnitInfo): Boolean = {
    if (unit.agent.toAttack.isDefined) return false

    val mines = With.units.enemy.view.filter(e =>
      Terran.SpiderMine(e)
        && e.likelyStillThere
        && unit.pixelDistanceEdge(e) <= SpiderMineSniping.sidestepTiles * 32.0).toSeq
    if (mines.isEmpty) return false

    // A mine inside the pack is pack, not trap: two or more enemies
    // within a tile of any sidestep mine vetoes the dodge, or the hunt
    // walks away from the fight it came for. Mines never count as
    // their own crowd - a lone minefield still gets stepped around.
    val crowded = mines.exists(mine =>
      With.units.enemy.count(e =>
        e.alive && ! Terran.SpiderMine(e) && ! e.unitClass.isBuilding &&
          e.pixelDistanceEdge(mine) <= SpiderMineSniping.crowdRadiusTiles * 32.0) >= SpiderMineSniping.crowdFoes)
    if (crowded) return false

    val step = SpiderMineSniping.sidestepPixel(
      unit.pixel,
      Maff.centroid(mines.map(_.pixel)),
      SpiderMineSniping.sidestepStepTiles,
      goLeft = unit.id % 2 == 0)
    unit.agent.act("MineSidestep")
    unit.agent.forceTo(?(step.walkable, step, step.walkablePixel))
    Commander.move(unit)

    true
  }

  /**
   * Expansion Sunken snipe (thin game seam over the pure gate, owner
   * order): a fully healthy cloaked PvZ blade takes the expansion gun
   * instead of chewing the base past it - the gun never shoots back
   * while the eye stays away. Only with no Overlord inside fifteen
   * tiles of the hull and none inside fifteen of the gun, and never
   * through live eyes (the hunt's coverage check owns that).
   */
  private def snipeExpansionSunken(unit: FriendlyUnitInfo): Boolean = {
    val overlordNearUnit = With.units.enemy.exists(e =>
      e.alive && Zerg.Overlord(e) && unit.tileDistanceEdge(e) <= DarkTemplarEvade.overlordClearTiles)
    if ( ! DarkTemplarEvade.shouldSnipeExpansionSunken(
      With.enemies.exists(_.isZerg),
      unit.totalHealth >= unit.unitClass.maxTotalHealth,
      unit.tile.enemyDetected,
      unit.underAttack,
      overlordNearUnit)) return false

    if ( ! unit.effectivelyCloaked) return false

    val bases = With.geography.enemyBases
    if (bases.isEmpty) return false

    val expansions = With.scouting.enemyMain match {
      case Some(main) => bases.filterNot(_ == main)
      case None       => bases
    }
    val targets = ?(expansions.nonEmpty, expansions, bases)
    Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && DarkTemplarTargets.isLiving(e.totalHealth) && e.likelyStillThere && Zerg.SunkenColony(e) && unit.canAttack(e) &&
        targets.exists(b => e.tile.groundPixels(b.heart) <= DarkTemplarEvade.overlordClearTiles) &&
        ! coveredByDetector(unit, e) &&
        ! cannonProtected(unit, e) &&
        ! With.units.enemy.exists(o =>
          o.alive && Zerg.Overlord(o) && o.tileDistanceEdge(e) <= DarkTemplarEvade.overlordClearTiles)))(
      unit.pixelDistanceEdge(_)).exists(sunken => {
      unit.agent.toAttack = Some(sunken)
      unit.agent.act("DarkTemplarSunken")
      if (unit.inRangeToAttack(sunken)) Commander.attack(unit)
      else {
        unit.agent.forceTo(sunken.pixel)
        Commander.move(unit)
      }

      true
    })
  }

  private def snipeSpiders(unit: FriendlyUnitInfo): Unit = {
    if (unit.readyForAttackOrder && With.enemies.exists(_.isTerran)) {
      val mines = unit.matchups.threats.filter(m =>
        Terran.SpiderMine(m) && DarkTemplarTargets.isLiving(m.totalHealth))
      if (mines.nonEmpty) {
        val mine = mines.minBy(_.pixelDistanceEdge(unit))
        val sighting = SpiderMineSniping.MineSighting(
          targetedUs        = mine.orderTarget.contains(unit),
          distPixels        = mine.pixelDistanceEdge(unit),
          neighborsInRadius = mines.count(_.pixelDistanceEdge(mine) < SpiderMineSniping.radiusPixels),
          visible           = mine.visible,
          cloaked           = mine.effectivelyCloaked)
        if (SpiderMineSniping.shouldSnipe(sighting)) {
          unit.agent.toAttack = Some(mine)
          unit.agent.act("DarkTemplarMineSnipe")
          Commander.attack(unit)
        }
      }
    }
  }

  private def hunt(unit: FriendlyUnitInfo): Unit = {
    val target = visibleHittable(unit).orElse(rememberedContact(unit))
    unit.agent.toAttack = target
    target match {
      case Some(t) =>
        unit.agent.act("DarkTemplarHunt")
        // Walk-stop guard (owner order): already moving inside three tiles
        // of a memory that cannot be engaged - the fix is stale, so drop
        // it and re-pick instead of standing the arrival out. Visible
        // victims never yield: closing the last tile is the kill.
        if (DarkTemplarPursuit.shouldYieldStale(
          unit.tileDistanceEdge(t), t.visible, unit.moving, unit.inRangeToAttack(t))) {
          unit.agent.toAttack = rememberedContact(unit, Some(t))
        }
        unit.agent.toAttack match {
          case Some(fresh) if unit.inRangeToAttack(fresh) => Commander.attack(unit)
          case Some(fresh) =>
            unit.agent.forceTo(fresh.pixel)
            Commander.move(unit)
          case None =>
            huntHold(unit)
        }
      case None =>
        huntHold(unit)
    }
  }

  /**
   * No fix to walk (thin split of the hunt above): lone raiders march
   * on the enemy base instead of holding empty ground - standing still
   * donates time while the hunt has nothing, and the squad's rejoin leg
   * does not apply to hunters operating alone. Only when the base is
   * known; an unscouted map sweeps the freshest live memory instead of
   * holding for a base that may not exist - standing on an empty pixel
   * while enemies live elsewhere is how raids rot. Truly nothing known
   * keeps the old hold-and-rejoin.
   */
  private def huntHold(unit: FriendlyUnitInfo): Unit = {
    With.scouting.enemyMain match {
      case Some(base) =>
        unit.agent.act("DarkTemplarMarch")
        unit.agent.forceTo(base.heart.center)
        Commander.move(unit)
      case None =>
        unit.agent.act("DarkTemplarHold")
        if ( ! rejoinSquad(unit)) {
          Maff.minBy(With.units.enemy.view.filter(_.alive))(unit.pixelDistanceCenter(_)).foreach(foe => {
            unit.agent.act("DarkTemplarMarch")
            unit.agent.forceTo(foe.pixel)
            Commander.move(unit)
          })
        }
    }
  }

  /**
   * Back to a fighting squad: the hunt holds nothing, the hull stands
   * contactless past the drift band while the squad fights without it.
   * The cluster cohesion leg owns this on macro maps; the hunt owns it
   * here (UMS, lone squads) - same band, same label.
   */
  private def rejoinSquad(unit: FriendlyUnitInfo): Boolean = {
    val squad = unit.squad.getOrElse(return false)
    val centroid = ?(unit.flying, squad.centroidAir, squad.centroidGround)
    val contactTiles = 2.0
    if ( ! DarkTemplarPursuit.shouldRejoinSquad(
      distTilesToSquad  = unit.pixelDistanceCenter(centroid) * Maff.inv32,
      squadFighting     = squad.units.exists(u => u != unit && u.unitClass.isWarrior && u.battle.isDefined),
      hasLocalContact   = unit.matchups.enemies.exists(e => unit.pixelDistanceEdge(e) < unit.pixelRangeMax + contactTiles * 32.0))) return false

    unit.agent.act("ClusterRejoin")
    unit.agent.forceTo(centroid)
    Commander.move(unit)
    true
  }

  private def visibleHittable(unit: FriendlyUnitInfo): Option[UnitInfo] = {
    // No cooldown, real contact close by: kill weakest first (a wounded
    // Marauder dies to one swipe), then tanks, warriors, workers - nearest
    // inside each tier. Otherwise the old nearest-hittable hunt holds.
    // Covered contacts are skipped: a target standing under a likely
    // detector re-arms the evade on arrival, so the hunt holds instead
    // of feeding the approach/evade loop the latch just broke.
    // No duel without a local edge: a lone hull walking into a pack that
    // outguns it dies unconnected, so each pick's local pack must lose
    // the power comparison first. An unseen Templar answers everything.
    val open = unit.matchups.targets.filter(t =>
      t.visible && DarkTemplarTargets.isLiving(t.totalHealth) && unit.canAttack(t) && DarkTemplarTargets.isPrey(t.unitClass) && ! coveredByDetector(unit, t) && ! cannonProtected(unit, t) && ! raidLeashed(unit, t))
    val brave = open.filter(t => packDuelWorthIt(unit, t, open))
    // Unfinished static defense first: a morphing cannon or raising
    // turret never shoots back, so the blade walks it down from anywhere
    // instead of chewing the base past it (and letting it finish into
    // detection). Coverage and raid range already gated above.
    val unfinished = brave.view.map(t => (t,
      DarkTemplarTargets.Mark(
        unit.tileDistanceEdge(t),
        t.totalHealth,
        isTank = false,
        isWarrior = false,
        isUnfinishedStatic = DarkTemplarTargets.isUnfinishedStatic(t.unitClass.isStaticDefense, t.complete)))).toSeq
    DarkTemplarTargets.pickUnfinished(unfinished.map(_._2)) match {
      case Some(i) => return Some(unfinished(i)._1)
      case None =>
    }
    val close = brave.filter(t =>
      unit.tileDistanceEdge(t) <= DarkTemplarTargets.closeTiles).toVector
    if (unit.cooldownLeft <= 0 && close.nonEmpty) {
      val marks = close.map(t => DarkTemplarTargets.buildingMark(
        unit.tileDistanceEdge(t),
        t.totalHealth,
        Terran.SiegeTankSieged(t) || Terran.SiegeTankUnsieged(t),
        t.unitClass.isWarrior,
        t.unitClass))
      DarkTemplarTargets.pick(marks).map(close)
    } else {
      Maff.minBy(brave)(_.pixelDistanceEdge(unit))
    }
  }

  /**
   * Duel the pack around this pick (thin game seam over the bravery
   * kernel): my hull plus nearby warrior friends vs the local guns.
   * Armor reads at class level - wounds and numbers move the sums, not
   * the per-shot price. Cloaked means unanswerable, so the incoming
   * side reads zero and the duel is free.
   */
  private def packDuelWorthIt(unit: FriendlyUnitInfo, pick: UnitInfo, candidates: Seq[UnitInfo]): Boolean = {
    val pack = candidates.filter(c => pick.pixelDistanceEdge(c) * Maff.inv32 <= DarkTemplarBravery.packTiles)
    val ourDps = groundDps(unit.unitClass) + unit.squad.toSeq.flatMap(_.units)
      .filter(u => u != unit && u.alive && u.unitClass.isWarrior && pick.pixelDistanceEdge(u) * Maff.inv32 <= DarkTemplarBravery.packTiles)
      .map(u => groundDps(u.unitClass)).sum
    // Unfinished statics deal nothing: a morphing cannon prices like a
    // live gun by class, so the duel would veto the free kill. Zero it
    // and the pack math approves walking it down; live guns guarding it
    // still veto through the rest of the pack.
    val foeDps = ?(unit.effectivelyCloaked, 0.0, pack.map(f =>
      ?(f.unitClass.isStaticDefense && ! f.complete, 0.0, groundDps(f.unitClass))).sum)
    DarkTemplarBravery.shouldDuel(
      unit.totalHealth, ourDps,
      pack.map(_.totalHealth).sum, foeDps)
  }

  private def groundDps(unitClass: UnitClass): Double =
    unitClass.effectiveGroundDamage.toDouble / unitClass.groundDamageCooldown.max(1)

  /**
   * Raid leash (thin game seam over the pure hold): workers and lone
   * warriors deep over the enemy main are not approached past dueling
   * distance. Without a scouted enemy main there is nothing to
   * measure against, so the hunt runs unclipped.
   */
  private def raidLeashed(unit: FriendlyUnitInfo, target: UnitInfo): Boolean = {
    val mainPx = With.scouting.enemyMain.map(_.heart.center).getOrElse(return false)
    val othersNear = With.units.enemy.count(e =>
      e.alive && e.id != target.id && e.unitClass.isWarrior &&
        e.tileDistanceEdge(target) <= DarkTemplarBravery.packTiles * 32.0)
    DarkTemplarRaidLeash.holdRaid(
      target.unitClass.isWorker,
      target.unitClass.isWarrior && othersNear == 0,
      target.tile.groundPixels(mainPx) * Maff.inv32,
      unit.tileDistanceEdge(target))
  }

  /**
   * Cannon-protected target (thin game seam over the kernel): some
   * completed enemy Photon Cannon - remembered behind fog of war
   * counts exactly like a seen one - already covers this ground, so
   * walking to the target here ends inside that cannon's reach and
   * the standoff/hunt loop re-arms on arrival. Struck from every
   * pick list instead (owner order): the blade chooses a target it
   * can actually swing at from safe ground.
   */
  private def cannonProtected(unit: FriendlyUnitInfo, target: UnitInfo): Boolean =
    With.units.enemy.exists(gun =>
      gun.alive && gun.likelyStillThere && Protoss.PhotonCannon(gun) &&
        ! DarkTemplarEvade.isUnfinished(constructionPercent(gun)) &&
        DarkTemplarTargets.isProtected(
          unit.tileDistanceEdge(target),
          target.tileDistanceEdge(gun),
          gun.pixelRangeAgainst(unit) * Maff.inv32))

  private def coveredByDetector(unit: FriendlyUnitInfo, target: UnitInfo): Boolean =
    DarkTemplarEvade.underDetection(
      target.pixel,
      unit.matchups.groupVs.detectors.view
        .filter(d => (d.likelyStillThere || (Zerg.Overlord(d) && ! d.busted && DarkTemplarEvade.remembersOverlord(d.visible, With.framesSince(d.lastSeen)))) && ! Terran.SpiderMine(d))
        .map(d => (d.pixel, d.sightPixels.toDouble)).toSeq)

  private def rememberedContact(unit: FriendlyUnitInfo, skip: Option[UnitInfo] = None): Option[UnitInfo] =
    Maff.maxBy(With.units.enemy.filter(e =>
      ! e.visible
      && DarkTemplarTargets.isLiving(e.totalHealth)
      && unit.canAttack(e)
      && DarkTemplarTargets.isPrey(e.unitClass)
      && ! coveredByDetector(unit, e)
      && ! cannonProtected(unit, e)
      && ! raidLeashed(unit, e)
      && skip.forall(s => s.id != e.id)
      && ! DarkTemplarPursuit.ghostDropped(
        unit.id, e.id,
        arrivedUnseen = DarkTemplarPursuit.shouldDropGhost(unit.tileDistanceEdge(e), e.visible),
        recentlySeen  = With.framesSince(e.lastSeen) <= DarkTemplarPursuit.recentSeenFrames)
      && With.framesSince(e.lastSeen) < Minutes(3)()))(_.lastSeen)
}
