package ProxyBwapi.UnitTracking

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.{Pixel, Tile}
import Mathematics.Shapes.Ring
import Performance.Cache
import ProxyBwapi.Orders
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.ForeignUnitInfo
import Utilities.?
import Utilities.Time.{Forever, Minutes, Seconds}
import Utilities.UnitFilters.{IsTank, IsWarrior}

object Imagination {

  /**
   * Busted ghost (pure flags for the suite): we stare at the memory
   * tile with live vision right now and the unit is not there - the
   * track is stale this frame, not in 480. Buildings and burrowed
   * hulls own their branches above; this answers only movers.
   */
  def ghostBusted(tileVisibleNow: Boolean, isBuilding: Boolean, likelyBurrowed: Boolean): Boolean =
    tileVisibleNow && ! isBuilding && ! likelyBurrowed

  /**
   * Busted track (pure flags for the suite): a bust newer than the
   * last sighting is newer information - the track stays missing,
   * never re-predicts. A re-sighting past the bust resumes it.
   */
  def bustSuppressesPrediction(frameBusted: Int, lastSeen: Int): Boolean =
    frameBusted > lastSeen

  /**
   * Stale track cutoff, in frames (owner order, Drag_v_LingsUpg):
   * a mobile nobody has seen for three minutes is forgotten, not
   * re-imagined - re-arming it resurrects ghosts that inflate combat
   * eval and redraw walk-downs to checked-empty ground. Matches the
   * contact-memory horizon everywhere else (remembersMobile, the
   * fogged-contact pick, the recheck grid), so one rule retires
   * tracks instead of three disagreeing. Buildings, burrowed hulls
   * and home bodies with company keep today's recollections.
   */
  val staleTrackFrames: Int = Minutes(3)()

  /**
   * Stale mobile track (pure flags for the suite): old, homeless and
   * companiless means forgotten - the prediction below must not
   * re-arm it.
   */
  def dropsStaleTrack(isBuilding: Boolean, likelyBurrowed: Boolean, atHome: Boolean, hasCompany: Boolean, framesSinceSeen: Int): Boolean =
    ! isBuilding && ! likelyBurrowed && ! atHome && ! hasCompany && framesSinceSeen >= staleTrackFrames

  /**
   * Timeout outcome (pure flags for the suite, owner order): a clockwork
   * death (expired timed unit, lethal irradiation) retires the track -
   * the game rules killed it, not our imagination. A warrior past its
   * expectancy is missing, not dead: absence is not destruction, and
   * the contact horizon owns the math, never the tracker. Verified
   * destroys keep their own verdict.
   */
  def timeoutOutcome(isTimedUnit: Boolean, painfullyIrradiated: Boolean): Visibility.Value =
    ?(isTimedUnit || painfullyIrradiated, Visibility.Dead, Visibility.InvisibleMissing)

  def checkVisibility(unit: ForeignUnitInfo): Unit = {

    // Yay, we see the unit!
    //
    // Check BOTH exists and visible because I have seen cases where one value or the other is nonsensical
    // though this may just be a symptom of ghost unit data.
    if (unit.bwapiUnit.exists && unit.bwapiUnit.isVisible) {
      unit.changeVisibility(Visibility.Visible)

      return
    }

    // Speculative sanity check based on a case where an observer died while our detection was leaving the area but was flagged alive
    if ( ! unit.visible && unit.visibility == Visibility.Dead) return

    lazy val shouldBeVisible = ?(
      unit.unitClass.isBuilding,
      unit.tiles.exists(_.visible),
      unit.tile.visible)
    lazy val shouldBeDetected = unit.tile.friendlyDetected
    lazy val likelyBurrowed = (
      unit.visibility == Visibility.InvisibleBurrowed
      || unit.burrowed
      || unit.order == Orders.Burrowing
      || unit.order == Orders.VultureMine
      || (Terran.SpiderMine(unit) && With.framesSince(unit.frameDiscovered) < 48))
    lazy val shouldUnburrow = (
      likelyBurrowed
      && Terran.SpiderMine(unit)
      && unit.inTileRadius(3).exists(tripper =>
        tripper.unitClass.triggersSpiderMines
        && tripper.isEnemyOf(unit)
        && tripper.pixelDistanceEdge(unit) < 96
        && (unit.altitude >= tripper.altitude || tripper.visibleToOpponents)))

    // Assume units we haven't seen in a very long time are dead
    // - Timed units can just expire
    //   https://bwapi.github.io/class_b_w_a_p_i_1_1_unit_interface.html#aab43c4ebf2bcb43986f3b4b101b79201
    // - Irradiated biological units die eventually
    // - In free-for-all settings, it's probable someone else killed them
    val expectedSurvivalFrames =
      if (unit.isAny(Zerg.Broodling, Zerg.SpelLDarkSwarm, Protoss.SpellDisruptionWeb, Terran.SpellScannerSweep))
        unit.removalFrames
      else if (unit.painfullyIrradiated)  unit.totalHealth * Seconds(37)() / 250 // https://liquipedia.net/starcraft/Irradiate
      else if (IsWarrior(unit))           ?(With.strategy.isFfa, Minutes(4), Minutes(8))()
      else                                Forever()

    if (With.framesSince(unit.lastSeen) > expectedSurvivalFrames) {
      unit.changeVisibility(timeoutOutcome(
        unit.isAny(Zerg.Broodling, Zerg.SpelLDarkSwarm, Protoss.SpellDisruptionWeb, Terran.SpellScannerSweep),
        unit.painfullyIrradiated))

      return
    }

    // If a Spider Mine should've been tripped, but hasn't, it's dead
    if (shouldBeVisible && likelyBurrowed && shouldUnburrow) {
      unit.changeVisibility(Visibility.Dead)

      return
    }

    // TODO: If a Lurker should have attacked, but hasn't, it's likely missing
    // Assume other burrowing units burrowed
    if (likelyBurrowed) {
      unit.changeVisibility(Visibility.InvisibleBurrowed)
      if (shouldBeVisible && shouldBeDetected) {
        // This logic can fail if the detection grid is out of date.
        // This should be uncommon, though,
        // as it requires the unit to burrow in a tile that was recently detected but is no longer.
        unit.changeVisibility(Visibility.Dead)
      }
      return
    }

    // Buildings that can't move are either in the same place or dead
    if (unit.unitClass.isBuilding && ! unit.unitClass.isFlyingBuilding) {
      unit.changeVisibility(?(shouldBeVisible, Visibility.Dead, Visibility.InvisibleNearby))

      return
    }

    // Seen-empty tile (owner order, UMS ghost): we stare at the memory
    // tile with live vision and the unit is not there - a life sign
    // would show on a watched tile, so absence is death until a
    // re-sighting says otherwise (units re-birth on sight, so a wrong
    // call self-heals). Cloaked and burrowed hulls never die this
    // way: an invisible blade standing on watched ground is hidden,
    // not gone - forgetting it would blind detection. Movers only:
    // masonry keeps today's missing read. The bust is stamped the
    // same way, so a checked-empty track cannot resurrect every 128f
    // and re-draw the walk-down to ground we already cleared.
    // Busted track outcome (owner order): a checked-empty memory keeps
    // the track as Missing, never Dead - the unit stepped out of sight,
    // it was not destroyed (10/10 busts rebirthed alive on
    // 16Drag_v_16Drag). The bust stamp still suppresses prediction, the
    // duel still excludes Missing tracks, the horizon still owns the
    // math - only the false death is gone.
    if (ghostBusted(shouldBeVisible, unit.unitClass.isBuilding, likelyBurrowed)) {
      unit.changeVisibility(Visibility.InvisibleMissing)
      if ( ! unit.cloaked && ! unit.burrowed) unit.frameBusted = With.frame

      return
    }

    // Verified-empty memory (owner order 2026-12-10, Upg ghost loop):
    // a bust newer than the last sighting means we already checked
    // where the track points and found nothing - keep it missing
    // instead of re-imagining it every 128 frames and re-drawing the
    // walk-down to checked-empty ground forever.
    if (bustSuppressesPrediction(unit.frameBusted, unit.lastSeen)) {
      unit.changeVisibility(Visibility.InvisibleMissing)

      return
    }

    // Let the trail go cold, as appropriate
    lazy val atHome     = unit.metro.exists(_.bases.exists(_.owner == unit.player))
    lazy val hasCompany = unit.matchups.allies.exists(ally => With.framesSince(ally.lastSeen) < 24 * 10 && ally.pixelDistanceEdge(unit) < 32 * 15)
    if (With.framesSince(unit.lastSeen) > 24 * 20 && ! atHome && ! hasCompany) {
      unit.changeVisibility(Visibility.InvisibleMissing)

      return
    }

    // Long-unseen movers stay missing (owner order, Drag_v_LingsUpg):
    // re-arming a track nobody has seen for minutes resurrects ghosts
    // that inflate combat eval and redraw walk-downs to checked-empty
    // ground. The cold trail above already says missing; this keeps it
    // missing instead of letting the re-try below re-arm it. Buildings,
    // burrowed hulls and home bodies with company keep today's
    // recollections; a re-sighting re-arms everything on its own.
    if (dropsStaleTrack(unit.unitClass.isBuilding, likelyBurrowed, atHome, hasCompany, With.framesSince(unit.lastSeen))) {
      unit.changeVisibility(Visibility.InvisibleMissing)

      return
    }

    // Imagination is expensive; limit re-tries
    if (With.framesSince(Math.max(unit.lastSeen, unit.lastImagination)) < 128) {
      if (unit.visibility == Visibility.InvisibleMissing) {
        return
      }

      if ( ! shouldBeVisible) {
        unit.changeVisibility(Visibility.InvisibleNearby)

        return
      }
    }

    // Predict the unit's location
    // If we fail to come up with a reasonable prediction, treat the unit as missing
    val predictedPixel: Option[Pixel] = predictPixel(unit)
    if (predictedPixel.isDefined) {
      unit.changeVisibility(Visibility.InvisibleNearby)
      unit.changePixel(predictedPixel.get)
    } else {
      unit.changeVisibility(Visibility.InvisibleMissing)
    }
  }

  // We want to imagine units heading towards the center of their army, adjusted for their effective range
  // eg. don't assume melee units will back all the way up to ranged units
  private val rangeMax = new Cache(() => Maff.max(With.units.enemy.map(_.effectiveRangePixels)).getOrElse(0.0))
  private val destination = new Cache(() =>
    Maff.maxBy(
      With.battles.divisions
        .filter(_.count(IsWarrior) > 0))(_.count(IsWarrior))
        .map(_.attackCentroidKey)
    .getOrElse(With.scouting.enemyMuscleOrigin.center))

  private def predictPixel(unit: ForeignUnitInfo): Option[Pixel] = {
    unit.lastImagination  = With.frame
    val topSpeed          = ?(IsTank(unit), Terran.SiegeTankUnsieged.topSpeed, unit.topSpeedPossible)
    val framesUnseen      = With.framesSince(unit.lastSeen)
    val maxPixelsAway     = 64 + framesUnseen * topSpeed
    val maxTilesAway      = Math.min(Maff.div32((Maff.sqrt2 * maxPixelsAway).toInt),  With.mapTileHeight + With.mapTileWidth)// The sqrt2 multiplier accounts for ground distance metrics being rectilinear
    val maxTilesAwaySq    = maxTilesAway * maxTilesAway
    val observedPixel     = unit.pixelObserved
    val observedTile      = observedPixel.tile
    val goalPixel         = ?(With.framesSince(unit.lastSeen) < Seconds(5)() || ! IsWarrior(unit), unit.presumptiveDestinationFinal, destination())
    val goalTile          = goalPixel.tile
    val expectedPixel     = observedPixel.projectUpTo(goalPixel, maxPixelsAway).clamp()
    val expectedTile      = expectedPixel.tile
    val canFly            = unit.unitClass.canFly

    @inline def isLegalPrediction(tile: Tile): Boolean = (
      tile.valid
      && ! tile.visible
      && tile.lastSeen <= unit.lastSeen
      && (tile == observedTile || (
        tile.tileDistanceSquared(observedTile) <= maxTilesAwaySq
        && (canFly || (
          tile.walkableUnchecked
          && tile.groundTiles(observedTile) <= maxTilesAway
          && tile.units.forall(u => u.flying || u == unit))))))

    val possiblePixels =
      (Seq(expectedPixel).view.filter(p => isLegalPrediction(p.tile))
      ++  ((0 to maxTilesAway).view.flatMap(Ring(_).map(expectedTile.add))
        ++ (0 to maxTilesAway).view.flatMap(Ring(_).map(observedTile.add)))
            .filter(isLegalPrediction)
            .map(_.center))

    val output = possiblePixels.headOption
    output
  }
}


