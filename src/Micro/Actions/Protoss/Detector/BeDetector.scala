package Micro.Actions.Protoss.Detector

import Micro.Actions.UnitControl
import Lifecycle.{PerGame, With}
import Macro.Facts.MacroFacts
import Mathematics.{Maff, Separation}
import Mathematics.Points.{Pixel, Tile}
import Micro.Actions.Action
import Micro.Actions.Protoss.Air.BeFlier
import Micro.Actions.Combat.Maneuvering.{AirFlee, AirStaticStandoff}
import Micro.Actions.Combat.Maneuvering.CornerAntiStuckGuard
import Micro.Actions.Combat.Tactics.{Recharge, Spot}
import Micro.Agency.Commander
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Tactics.Scouting.Monitor.MonitorEscort

import scala.collection.mutable

/**
 * Detector driver: eyes never belonged in Fight - they cannot shoot, so a
 * combat chain dispatching on them is a category error. This runs instead:
 * Scourge-dodge first, then the Spot and Recharge duties Fight used to
 * cover, then the nine-tile spread, then squadIntent execution. Same duties as
 * before, honest dispatch. Monitor eyes (isScout) ride along: they never
 * entered Fight either, and stacked watches die together.
 */
object BeDetector extends Action with PerGame {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isDetector && unit.canMove
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isDetector && unit.canMove
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  override def allowed(unit: FriendlyUnitInfo): Boolean =
    unit.unitClass.isDetector && unit.canMove

  /** Overmind destinations by unit (reset per game): the latched roam
    * holds until arrival - re-picking every frame jitters the eye
    * between the trail and a new random tile and neither gets scouted. */
  private val overmindSpots = mutable.HashMap[Int, Pixel]()

  def reset(): Unit = overmindSpots.clear()

  override protected def perform(unit: FriendlyUnitInfo): UnitControl = {
    // Static guns supreme (owner order, Beta Star observer): no eye
    // ever closes inside eight tiles of a gun building it is not
    // engaging - the flee legs below score single threats and steer
    // into the second gun, so the keep-off owns the frame first and
    // the latch (eight in, twelve out) owns the edge instead of
    // flapping on it. Deliberate engagements stay free inside the leg.
    if (AirStaticStandoff.act(unit)) return UnitControl.claimedIf(! unit.ready)
    // Genuine threats first: a flee order sticks in the engine while a
    // later one is suppressed, so the widest flee must claim before the
    // narrower steering below overwrites its destination.
    if (fleeAttackers(unit)) return UnitControl.claimedIf(! unit.ready)
    // Compromised eyes run from fast hunters early: with a detector
    // inside eleven tiles the eye is seen, and Scourge, Corsairs,
    // Wraiths and Mutalisks close too fast to outrun once committed.
    if (fleeFastHunters(unit)) return UnitControl.claimedIf(! unit.ready)
    // A detected eye never sits inside the guns: with the watch already
    // blown it holds four tiles off their centroid instead of donating
    // the hull for nothing.
    if (fleeDetected(unit)) return UnitControl.claimedIf(! unit.ready)
    // Templar watch (owner order, BetaStar natural farm): the senior
    // eye sticks to the enemy blade nearest ANY of our bases while one
    // works inside twenty ground tiles of it - above escort and scout,
    // so a blade on the natural line outranks sightseeing entirely.
    // Survival above already claimed guns, so this step only steers a
    // safe eye.
    if (followTemplar(unit)) return UnitControl.claimedIf(! unit.ready)
    // Army escort (owner order): with lurkers known and the attack squad
    // out, the monitor's pick glues to the centroid instead of spreading
    // or scouting - one eye overhead beats two eyes elsewhere while
    // burrowed guns walk under the pack. Flee legs above keep genuine
    // threats; everything below (spread, standoff, scout, Spot) stands
    // down for the escort instead of pulling it off the pack.
    if (escortCentroid(unit)) return UnitControl.claimedIf(! unit.ready)
    // Overmind (owner order): the top mission on UMS endgames - with no
    // live enemies tracked, or maxed out with no building position, the
    // eye stops babysitting and goes looking: last-seen ground first,
    // then roam tiles until something shows. Survival above owns
    // threatened frames (a dead eye finds nothing); this owns the calm
    // ones, like the scout below owns its own. If the mission must also
    // preempt fleeing, move this above the flee legs - one line.
    if (overmind(unit)) return UnitControl.claimedIf(! unit.ready)
    // Science Vessels see eleven out: the generic six-tile ring would
    // skim inside the sight ring while the escort still pulls the eye
    // in, so the wider Vessel ring claims before the spread below.
    if (keepOffVessels(unit)) return UnitControl.claimedIf(! unit.ready)

    BeFlier(unit)
    // Survival owns the frame: once anything above moved, later claims
    // must not overwrite its destination with a suppressed order.
    if (unit.unready) return UnitControl.claimedIf(! unit.ready)

    // Spread outranks everything but survival: stacked eyes die together,
    // and every Spot/combat step after this one walks them back into the
    // same pile. While spreading the eye moves and reports, nothing else.
    if (spread(unit)) return UnitControl.claimedIf(! unit.ready)

    if (keepOffDetectors(unit)) return UnitControl.claimedIf(! unit.ready)

    if (scoutForward(unit)) return UnitControl.claimedIf(! unit.ready)

    Spot(unit)
    Recharge(unit)
    unit.agent.combat.perform(unit)
  }

  /**
   * Overmind (owner order): on UMS endgames with no live enemies - or
   * maxed out with no building position - the eye stops babysitting
   * and goes looking. Last-seen ground first (the freshest trail is
   * where it was); on arrival the spot counts as checked and the next
   * frame walks a roam tile instead of re-walking the ghost. Fliers
   * take the raw center: no path check can strand them.
   */
  private def overmind(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Observer(unit)) return false

    val hasKnownEnemies = With.units.enemy.exists(e => e.unitClass.isWarrior && e.likelyStillThere)
    val hasBuildingPosition = With.units.enemy.exists(e => e.alive && e.unitClass.isBuilding)
    if ( ! ObserverOvermind.oversees(isObserver = true, hasKnownEnemies, With.self.supplyUsed200, hasBuildingPosition)) return false

    overmindSpots.get(unit.id).foreach(spot =>
      if (ObserverOvermind.arrived(unit.pixelDistanceCenter(spot) * Maff.inv32)) overmindSpots.remove(unit.id))
    val dest = overmindSpots.getOrElse(unit.id, {
      val trails = With.units.everEnemy.view.filter(_.lastSeen > 0).map(e => (e.tile.x, e.tile.y, e.lastSeen)).toSeq
      val pick = ObserverOvermind.lastSeen(trails)
        .map { case (tx, ty) => Tile(tx, ty).center }
        .getOrElse(ObserverOvermind.roamTile(
          scala.util.Random.nextDouble(),
          scala.util.Random.nextDouble(),
          With.mapTileWidth,
          With.mapTileHeight).center)
      overmindSpots(unit.id) = pick

      pick
    })
    unit.agent.act("ObserverOvermind")
    unit.agent.forceTo(dest)
    Commander.move(unit)

    true
  }

  /**
   * Forward scout (owner order): with no threat able to hit it, the eye
   * holds ten tiles past the foremost cluster hull toward the enemy
   * instead of parking on the pack - vision wins games the babysit
   * cannot see (Goon_v_DT closure, mop-up endgames). Flee legs own
   * threatened frames (they ran above); this owns the calm ones, so a
   * threatened eye never scouts and a safe one never sits. Holds inside
   * two tiles of the post instead of re-issuing every frame. Slotless
   * scout exception (rule 9): no formation slots exist for eyes, so the
   * post is pack-relative (never a free map point); hysteresis is the
   * 2-tile hold/step edge, sharp until a game shows post ping-pong.
   */
  private def scoutForward(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Observer(unit)) return false
    // Pack-first, army-wide fallback: UMS eyes fly squadless, so the
    // cluster is the squad when there is one, every mustered warrior
    // otherwise. Foremost means nearest the foe, never the rearguard.
    val pack = unit.squad
      .map(_.units.view.filter(u => u.alive && u.unitClass.isWarrior).toSeq)
      .getOrElse(With.units.ours.view.filter(u => u.alive && u.unitClass.isWarrior).toSeq)
    if (pack.isEmpty) return false

    // Enemy centroid, never the nearest singleton: fast skirmishers
    // (vultures) flip a nearest pick every few frames and the post
    // ping-pongs instead of settling - the centroid barely moves.
    val foes = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere).map(_.pixel).toSeq
    if (foes.isEmpty) return false

    val foePixel = Maff.centroid(foes)
    val foremost = Maff.minBy(pack)(_.pixelDistanceEdge(foePixel))
      .getOrElse(return false)
    val anchor = ObserverScout.scoutAnchor(foremost.pixel, foePixel)
    // Zerg leash (owner order): the post sits ten past the foremost hull,
    // which strands the eye past Scourge and Mutalisk answers - against
    // Zerg the post never leaves seven tiles of the pack centroid, so the
    // eye watches with the pack instead of donating itself past it.
    val post =
      if (With.enemy.isZerg) {
        val home = Maff.centroid(pack.view.map(_.pixel))
        val distTiles = anchor.pixelDistance(home) * Maff.inv32
        if (ObserverScout.beyondLeash(distTiles)) {
          Debugging.Probe.note("Order", unit.id, f"scoutleash dist=$distTiles%.1f")
          ObserverScout.leashAnchor(anchor, home)
        } else anchor
      } else anchor
    if (ObserverScout.holdsPost(unit.tileDistanceEdge(post))) {
      unit.agent.act("ObserverScout")
      Commander.hold(unit)
    } else {
      unit.agent.act("ObserverScout")
      unit.agent.forceTo(post.walkablePixel)
      Commander.move(unit)
    }

    true
  }

  private def spread(unit: FriendlyUnitInfo): Boolean = {
    // Only older neighbors count: the newer eye moves, the older holds.
    // Engine edge distance is pixels; the threshold is tiles (rule 12).
    val others = With.units.ours.view
      .filter(u => u.unitClass == unit.unitClass && u.id != unit.id)
      .map(u => Separation.Neighbor(u.id, u.pixel, u.tileDistanceEdge(unit)))
      .toSeq
    Separation.partner(unit.id, others).exists(older => {
      if (Separation.shouldSpread(unit.id, older.id, older.distTiles, DetectorSpread.minDistTiles)) {
        unit.cherryVisUnitLog("DetectorSpread")
        unit.agent.forceAway(unit.pixel, older.pixel, DetectorSpread.minDistTiles)
        Commander.move(unit)
        true
      } else false
    })
  }

  /**
   * Eyes keep a wider berth than shooters: unlike a Corsair the eye
   * never shoots back, so even a fresh hull holds clear of gun reach
   * instead of skating inside it. Same shared rule, wider band.
   */
  val marginLowTiles: Double = 6.0
  val marginHighTiles: Double = 12.0

  /**
   * Fast-hunter early warning: a detector this close, in tiles, means the
   * eye is compromised, so Scourge, Corsairs, Wraiths and Mutalisks -
   * too fast to outrun once committed - trigger the flee from twice as
   * far out as ordinary guns. Pure numbers for the suite.
   */
  val hunterFleeDetectorTiles: Double = 11.0
  val hunterFleeThreatTiles: Double = 20.0

  def shouldFleeHunters(detectorTiles: Double, hunterTiles: Double, detectorVisible: Boolean = true): Boolean =
    detectorVisible && detectorTiles <= hunterFleeDetectorTiles && hunterTiles <= hunterFleeThreatTiles

  /** Flee fast hunters on early warning: detector inside eleven tiles means seen. */
  private def fleeFastHunters(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Observer(unit)) return false

    val detector = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.visible && e.unitClass.isDetector))(_.tileDistanceCenter(unit.pixel))
    val detectorTiles = detector.map(e => unit.tileDistanceCenter(e.pixel)).getOrElse(Double.PositiveInfinity)
    val detectorVisible = detector.exists(_.visible)
    val hunterPixel = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.isAny(Zerg.Scourge, Protoss.Corsair, Terran.Wraith, Zerg.Mutalisk)))(
      _.pixelDistanceCenter(unit.pixel))
    (for (hunter <- hunterPixel; if shouldFleeHunters(detectorTiles, unit.tileDistanceCenter(hunter.pixel), detectorVisible)) yield {
      unit.cherryVisUnitLog("ObserverFleeHunters")
      unit.agent.forceTo(CornerAntiStuckGuard.guard(
        AirFlee.fleeFrom(unit.pixel, hunter.pixel, AirFlee.marginTiles(unit.woundPercent(), marginLowTiles, marginHighTiles)),
        With.mapPixelWidth,
        With.mapPixelHeight))
      Commander.move(unit)
      true
    }).getOrElse(false)
  }

  /** Flee guns: a defenseless eye outruns any enemy unit that can hit it. */
  private def fleeAttackers(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Observer(unit)) return false

    // Reach-aware margin (owner order): the wound band never parks the
    // eye inside the longest gun answering it - a fresh eye fleeing a
    // cannon to six tiles sits inside its seven-tile reach and dies
    // standing, so the margin clears the worst reach plus the buffer.
    val foes = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.canAttack(unit)).toSeq
    val marginTiles = AirFlee.reachMarginTiles(
      unit.woundPercent(),
      marginLowTiles,
      marginHighTiles,
      foes.map(_.pixelRangeAgainst(unit) * Maff.inv32).reduceOption(_ max _).getOrElse(0.0))
    AirFlee.fleeScored(
      unit.pixel,
      foes.map(t => (t.pixel, AirFlee.triggerTiles * 32.0 - unit.pixelDistanceCenter(t.pixel))),
      _ > 0.0,
      marginTiles * 32.0,
      With.mapPixelWidth,
      With.mapPixelHeight).exists(dest => {
      unit.cherryVisUnitLog("ObserverFlee")
      unit.agent.forceTo(dest)
      Commander.move(unit)
      true
    })
  }

  /** Observer keep-off: never close inside eleven tiles of a Science Vessel; back straight out instead. */
  private def keepOffVessels(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Observer(unit)) return false

    Maff.minBy(With.units.enemy.view.filter(e => e.alive && e.visible && Terran.ScienceVessel(e)))(unit.pixelDistanceEdge)
      .exists(vessel => {
        val distTiles = unit.tileDistanceEdge(vessel)
        if (DetectorSpread.standOffVesselLatched(unit.id, distTiles, detectorVisible = vessel.visible)) {
          unit.cherryVisUnitLog("ObserverVesselKeepOff")
          unit.agent.forceTo(DetectorSpread.standOffVessel(unit.pixel, vessel.pixel))
          Commander.move(unit)
          true
        } else false
      })
  }

  /** Detected eye: step four tiles off the centroid of everything that can hit it instead of sitting inside. */
  private def fleeDetected(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Observer(unit)) return false
    if ( ! unit.visibleToOpponents) return false

    val attackers = With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.canAttack(unit)).map(_.pixel).toSeq
    if (attackers.isEmpty) return false

    val centroid = Maff.centroid(attackers)
    if (DetectorSpread.shouldYieldToCentroid(unit.pixelDistanceCenter(centroid) * Maff.inv32)) {
      unit.cherryVisUnitLog("ObserverDetectedFlee")
      unit.agent.forceTo(CornerAntiStuckGuard.guard(
        DetectorSpread.stepOutFromCentroid(unit.pixel, centroid),
        With.mapPixelWidth,
        With.mapPixelHeight))
      Commander.move(unit)
      true
    } else false
  }

  /**
   * Army escort (owner order): with lurkers known and the attack squad
   * out, the monitor's pick - nearest eye to the centroid - glues to it
   * instead of spreading or scouting. One eye overhead, always: stacked
   * eyes die together, but a pack with no eye dies to lurkers. Same pick
   * kernel as the monitor over all our observers, so the usual case
   * agrees with it; executed here so the spread below cannot pull the
   * escort off the pack. Flee legs above keep genuine threats; this
   * owns calm frames.
   */
  private def escortCentroid(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Observer(unit)) return false

    if ( ! MonitorEscort.applies(
      With.tactics.attackSquad.units.nonEmpty,
      MacroFacts.enemyHasShown(Zerg.Lurker, Zerg.LurkerEgg))) return false
    val eyes = With.units.ours.view.filter(u =>
      u.alive && Protoss.Observer(u) && u.canMove).toSeq.sortBy(_.id)
    if ( ! MonitorEscort.pick(eyes).exists(_.id == unit.id)) return false

    val anchor = MonitorEscort.anchor()
    unit.agent.forceTo(anchor)
    Commander.move(unit)
    unit.cherryVisUnitLog("ObserverEscortCentroid")

    true
  }

  /**
   * Templar watch (senior eye only, owner order): while an enemy blade
   * - seen or remembered - works inside twenty ground tiles of ANY of
   * our bases, the first observer sticks to the blade nearest a base
   * so the army's hunt walks under coverage. Junior eyes keep their
   * spread; baseless maps anchor on the start tile like the hunt does.
   */
  private def followTemplar(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Observer(unit)) return false
    // Base defense only: without bases there is no mineral line to
    // cover, so baseless (UMS) eyes scout forward instead of gluing to
    // a blade that happens to wander past home.
    if (With.geography.ourBases.isEmpty) return false

    val senior = Maff.minBy(With.units.ours.view.filter(u =>
      u.alive && Protoss.Observer(u) && u.canMove))(_.id)
    if ( ! senior.exists(_.id == unit.id)) return false

    val hearts = With.geography.ourBases.map(_.heart.center)
    def distToNearestBase(t: UnitInfo): Double =
      hearts.view.map(h => t.tile.groundPixels(h) * Maff.inv32)
        .foldLeft(Double.PositiveInfinity)((a, d) => math.min(a, d))
    val nearest = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && Protoss.DarkTemplar(e)))(
      distToNearestBase)
    val distTiles = nearest
      .map(distToNearestBase)
      .getOrElse(Double.PositiveInfinity)
    if ( ! ObserverTemplarFollow.followLatched(unit.id, distTiles)) return false

    nearest.exists(templar => {
      val hunt = templar.pixel
      unit.agent.forceTo(hunt)
      Commander.move(unit)
      unit.agent.act("ObserverTemplarFollow")

      true
    })
  }

  /** Observer keep-off: never close inside an enemy detector's sight plus the margin; back straight out instead. */
  private def keepOffDetectors(unit: FriendlyUnitInfo): Boolean = {    if ( ! Protoss.Observer(unit)) return false

    // Mobile detectors only, sight-relative (owner order): the eye holds
    // outside what can see it - a fixed six-tile ring parks it revealed
    // under Overlord eyes (seven) while the escorts close in. Static
    // detectors keep the gun legs above, never this ring: a cannon
    // cannot chase, so standing seen-but-out-of-range costs nothing.
    // Nearest live mobile detector (owner order): a ghost has no sight
    // to stand off - standing off it hangs the eye while lurkers chew
    // the pack. Foe ids carry no seniority; visibility does. The latch
    // below repeats the visible requirement so the verdict never rests
    // on one gate alone.
    val nearest = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.visible && e.unitClass.isDetector && ! e.unitClass.isBuilding))(unit.pixelDistanceEdge)
    // Latch-input probe: the standoff flips run-length-one in hunter
    // games and the latch itself is pinned, so either the detector set
    // or visibility flickers underneath it. Log the inputs per frame -
    // detector id (or none), distance, visibility, latch verdict - and
    // read the flicker off the log instead of guessing.
    nearest match {
      case Some(foe) =>
        val distTiles = unit.tileDistanceEdge(foe)
        val sightTiles = foe.sightPixels * Maff.inv32
        val latched = DetectorSpread.standOffLatched(unit.id, distTiles, sightTiles, detectorVisible = foe.visible)
        Debugging.Probe.note("StandOff", unit.id, f"det=${foe.id} dist=$distTiles%.1f sight=$sightTiles%.1f vis=${foe.visible} latched=$latched")
        if (latched) {
          unit.cherryVisUnitLog("ObserverStandOff")
          unit.agent.forceTo(DetectorSpread.standOff(
            unit.pixel, foe.pixel, sightTiles + DetectorSpread.detectorSightMarginTiles))
          Commander.move(unit)
          true
        } else false
      case None =>
        Debugging.Probe.note("StandOff", unit.id, "det=none")
        false
    }
  }
}
