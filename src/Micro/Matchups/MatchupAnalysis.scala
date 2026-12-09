package Micro.Matchups

import Information.Battles.BattleFilters
import Lifecycle.With
import Mathematics.Maff
import Performance.{Cache, KeyedCache}
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.UnitInfo
import Tactic.Squads.Group.GenericUnitGroup
import Tactic.Squads.Group.UnitGroup
import Utilities.?
import Utilities.Time.Seconds
import Utilities.UnitFilters.IsWorker

case class MatchupAnalysis(me: UnitInfo) {
  // Default units allow identification of targets when destroying an empty base, because no Battle is happening
  // The necessity of this is a good argument for defining battles even if they would have trivial simulation results
  // Strict snapshots, never views: the memo caches below hand the same
  // list out all frame, and a lazy view over a mid-frame mutation
  // (squad/battle churn on deaths) throws IndexOutOfBounds mid-iteration
  // (NoRetreat.reaverBrave, two live sightings). One strict copy per
  // frame beats a crash; the cache still computes it once.
  private def defaultUnits: Seq[UnitInfo] = if (me.canAttack) me.zone.units.filter(u => u.isEnemyOf(me) && BattleFilters.local(u)) else Seq.empty

  def groupOf: UnitGroup = me.team.getOrElse(_groupOf())
  def groupVs: UnitGroup = me.team.map(_.opponent).getOrElse(_groupVs())
  private val _groupOf = new Cache(() => me.friendly.flatMap(_.squad).getOrElse(GenericUnitGroup(Seq(me))))
  private val _groupVs = new KeyedCache(
    () => me.friendly.flatMap(_.targetsAssigned).map(GenericUnitGroup)
      .getOrElse(GenericUnitGroup(defaultUnits)),
    () => (
      me.zone.units.size, // Modifying the zone units invalidates views based on the mutable underlying container (zone.units) and can cause IndexOutOfBoundsException
      me.friendly.flatMap(_.targetsAssigned))) // Modifying targetsAssigned invalidates any unit group constructed from it

  private def battleAll     : Option[Seq[UnitInfo]] = me.battle.map(_.teams.flatMap(_.units))
  private def battleUs      : Option[Seq[UnitInfo]] = me.team.map(_.units)
  private def battleEnemies : Option[Seq[UnitInfo]] = me.team.map(_.opponent.units)
  private def entrants      : Seq[UnitInfo]         = me.battle.flatMap(With.matchups.entrants.get).getOrElse(Seq.empty)

  private def withEntrants(source: Seq[UnitInfo], filter: (UnitInfo) => Boolean = (unit) => true): Seq[UnitInfo] = source ++ entrants.filter(filter).filterNot(source.contains)

  def alliesInclSelf              : Seq[UnitInfo]     = _alliesInclSelf()
  def allies                      : Seq[UnitInfo]     = _allies()
  def enemies                     : Seq[UnitInfo]     = _enemies()
  def others                      : Seq[UnitInfo]     = _others()
  def allUnits                    : Seq[UnitInfo]     = _allUnits()
  def threats                     : Seq[UnitInfo]     = _threats()
  def targets                     : Seq[UnitInfo]     = _targets()
  def threatsInRange              : Seq[UnitInfo]     = _threatsInRange()
  def threatsInPixels(p: Double)  : Seq[UnitInfo]     = threats.filter(_.pixelsToGetInRange(me) <= p)

  /**
   * Per-frame memoized matchup lists (owner order, ZDLH slowdown):
   * every gate in the Idle/Fight chains reads these dozens of times
   * per unit per frame, and each read re-filtered all enemies with a
   * fresh canAttack walk plus fresh collections - milliseconds per
   * deciding unit and the GC churn behind the 200ms spikes. The Cache
   * recomputes at most once per frame (same contract the minBy
   * aggregates below already rely on), so gates share one snapshot
   * instead of rebuilding it.
   */
  private val _alliesInclSelf = new Cache(() => battleUs.map(withEntrants(_, _.isAllyOf(me))).getOrElse(groupOf.groupUnits).toSeq)
  private val _allies         = new Cache(() => _alliesInclSelf().filterNot(_.id == me.id))
  private val _enemies        = new Cache(() => battleEnemies.map(withEntrants(_, _.isEnemyOf(me))).getOrElse(groupVs.groupUnits).toSeq)
  private val _others         = new Cache(() => _enemies() ++ _allies())
  private val _allUnits       = new Cache(() => _others() :+ me)
  private val _threats        = new Cache(() => _enemies().filter(threatens(_, me, ownSide = false)).filterNot(Protoss.Interceptor))
  private val _targets        = new Cache(() => ?(me.unitClass.canAttack || me.unitClass.isTransport, _enemies().filter(threatens(me, _, ownSide = true)).filterNot(_.busted), Seq.empty))
  private val _threatsInRange  = new Cache(() => _threats().filter(threat => threat.pixelRangeAgainst(me) >= threat.pixelDistanceEdge(me)))
  private val _targetsInRange  = new Cache(() => _targets().filter(target => target.visible && me.pixelRangeAgainst(target) >= target.pixelDistanceEdge(me) && (me.unitClass.groundMinRangeRaw <= 0 || me.pixelDistanceEdge(target) > 32.0 * 3.0)))
  /**
   * Enemies able to attack us within their range plus a tile bonus
   * (Atlantis enemiesCanAttackUs parity: bonus 2.5 on a range-4 enemy
   * takes everybody within 6.5). Widen the bonus as we get wounded.
   */
  def enemiesCanAttackUs(marginTiles: Double): Seq[UnitInfo] = threatsInPixels(marginTiles * 32)
  def threatsInFrames(f: Int)     : Seq[UnitInfo]     = threats.filter(_.framesToGetInRange(me) <= f)
  def threatDeepest               : Option[UnitInfo]  = _threatDeepest()
  def threatDeepestInRange        : Option[UnitInfo]  = _threatDeepestInRange()
  def threatSoonest               : Option[UnitInfo]  = _threatSoonest()
  def threatNearest               : Option[UnitInfo]  = _threatNearest()
  def targetsInRange              : Seq[UnitInfo]     = _targetsInRange()
  def targetsInPixels(p: Double)  : Seq[UnitInfo]     = targets.filter(me.pixelsToGetInRange(_) <= p)
  def targetNearest               : Option[UnitInfo]  = _targetNearest()
  def targetNearestInRange        : Option[UnitInfo]  = _targetNearestInRange()
  def enemyDetectorDeepest        : Option[UnitInfo]  = _enemyDetectorDeepest()
  def wantsToVolley               : Option[Boolean]   = _wantsToVolley() // None means no opinion
  def dpfReceiving                : Double            = _dpfReceiving()
  val safetyMargin                : Double            = 160
  def isCloakedAttacker           : Boolean           = me.cloaked && targetNearest.isDefined
  def inTankRange                 : Boolean           = _inTankRange()
  def inRangeOfTank               : Boolean           = _inRangeOfTank()
  def targetedByScarab            : Boolean           = _targetedByScarab()
  def withinSafetyMargin          : Boolean           = _withinSafetyMargin()
  def threateningMiners           : Boolean           = _threateningMiners()
  def ignorant                    : Boolean           = me.battle.isEmpty || withinSafetyMargin
  @inline def engaged             : Boolean           = engagedUpon || engagingOn
  def engagingOn                  : Boolean           = targetNearest.exists(t => t.visible && me.inRangeToAttack(t))
  def engagedUpon                 : Boolean           = me.visibleToOpponents && threatDeepest.exists(_.inRangeToAttack(me))
  def framesToLive                : Double            = _framesToLive()
  def framesOfSafety              : Double            = - With.latency.latencyFrames - With.reaction.agencyAverage - Maff.nanToZero(pixelsEntangled / me.topSpeed)
  def pixelsEntangled             : Double            = _pixelsEntangled()
  def pixelsToTargetRange         : Option[Double]    = targetNearest.map(me.pixelsToGetInRange)
  // Threats include soon-complete buildings; their canAttack-gated distance is infinite until completion.
  def pixelsToThreatRange         : Option[Double]    = threatDeepest.map(t => t.pixelDistanceEdge(me) - t.pixelRangeAgainst(me))
  def pixelsToDetectionRange      : Option[Double]    = enemyDetectorDeepest.map(d => me.tile.tileDistanceFast(d.tile) * 32 - d.sightPixels)
  private val _threatDeepest        = new Cache(() => Maff.minBy(threats)(t => t.pixelDistanceEdge(me) - t.pixelRangeAgainst(me)))
  private val _threatDeepestInRange = new Cache(() => _threatDeepest().filter(_.inRangeToAttack(me)))
  private val _threatSoonest        = new Cache(() => Maff.minBy(threats)(_.framesToLaunchAttack(me)))
  private val _threatNearest        = new Cache(() => Maff.minBy(threats)(_.pixelDistanceEdge(me)))
  private val _targetNearest        = new Cache(() => Maff.minBy(targets)(_.pixelDistanceEdge(me)))
  private val _targetNearestInRange = new Cache(() => Maff.minBy(targets.filter(me.inRangeToAttack))(_.pixelDistanceEdge(me)))
  private val _enemyDetectorDeepest = new Cache(() => Maff.minBy(groupVs.detectors.filter(_.remainingCompletionFrames < Seconds(5)()))(e => e.pixelDistanceCenter(me.pixel) - e.sightPixels))
  private val _pixelsEntangled      = new Cache(() => Maff.max(threats.map(me.pixelsOfEntanglement)).getOrElse( - With.mapPixelWidth.toDouble))
  private val _dpfReceiving         = new Cache(() => threatsInRange.view.map(t => t.dpfOnNextHitAgainst(me) / t.matchups.targetsInRange.size).sum)
  private val _inTankRange          = new Cache(() => threatsInRange.exists(Terran.SiegeTankSieged))
  private val _inRangeOfTank        = new Cache(() => targetsInRange.exists(Terran.SiegeTankSieged))
  private val _withinSafetyMargin   = new Cache(() => pixelsEntangled <= ?(me.flying && me.topSpeed > groupVs.maxAttackerSpeedVsAir, -64, -safetyMargin))
  private val _threateningMiners    = new Cache(() => me.metro.exists(m => m.units.exists(t =>
    t.isEnemyOf(me) && IsWorker(t) && {
      val gathered = t.friendly.flatMap(_.squadIntent.toGather).orElse(t.orderTarget)
        .filter(r => r.unitClass.isResource && r.base.exists(t.base.contains))
      MinerThreat.threatened(
        metroOurs         = m.owner == me.player,
        gathering         = gathered.isDefined,
        approachPixels    = gathered.map(r => me.pixelDistanceEdge(r)).getOrElse(Double.PositiveInfinity) + me.pixelDistanceEdge(t),
        rangeGroundPixels = me.pixelRangeGround)
    })))
  private val _targetedByScarab     = new Cache(() => me.battle.exists(_.scarabTargets.exists(_._2 == me)))
  private val _framesToLive         = new Cache(() => me.likelyDoomedInFrames)
  private val _wantsToVolley        = new Cache(() => ?(
    ! me.canMove,
    None, // If we're stationary, we're unopinionated
    targetNearest.flatMap(target =>
      threatDeepest.flatMap(deepest =>
        threatNearest.flatMap(nearest =>
          threatSoonest.map(_ =>
            VolleyDiscipline.wants(
              me.cooldownMaxAgainst(target),
              me.unitClass.framesToPotshot,
              me.pixelRangeAgainst(target),
              deepest.pixelRangeAgainst(me),
              nearest.pixelRangeAgainst(me),
              me.topSpeed,
              deepest.topSpeed)))))))

  // Whose detection the shooter leans on rides in as a flag: our own
  // group when we shoot, the enemy group when they shoot at us. Same
  // meaning at both call sites, spelled out instead of (shooter == me).
  protected def threatens(shooter: UnitInfo, victim: UnitInfo, ownSide: Boolean): Boolean = (
    victim.friendly.exists(_.transport.exists(threatens(shooter, _, ownSide)))
    || shooter.canAttack(victim, assumeDetection = victim.effectivelyCloaked && ?(ownSide, groupOf, groupVs).detectionAvailable)
    || (shooter.unitClass.canAttack(victim) && ( ! shooter.complete && shooter.remainingCompletionFrames < 72)))

  def healers: Seq[UnitInfo] = {
    allies.view.filter(a =>
      Terran.SCV(a)
      && a.friendly
        .map(_.squadIntent.toHeal.contains(me))
        .getOrElse(a.orderTarget.contains(me)))
  }
}
