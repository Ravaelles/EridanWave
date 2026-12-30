package ProxyBwapi.UnitInfo

import Information.Battles.Types.{FriendlyTeam, Hysteresis}
import Information.Grids.Floody.AbstractGridFloody
import Lifecycle.With
import Mathematics.Points.Pixel
import Micro.Agency.{Agent, Intention}
import Micro.Formation.Formation
import Performance.Cache
import ProxyBwapi.Orders
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.Techs.{Tech, Techs}
import ProxyBwapi.UnitTracking.IndexedSet
import ProxyBwapi.Upgrades.{Upgrade, Upgrades}
import Tactic.Squads.Squad
import Utilities.?
import Utilities.Time.Forever

import scala.collection.JavaConverters._
import scala.util.Try

final class FriendlyUnitInfo(base: bwapi.Unit, id: Int) extends BWAPICachedUnitProxy(base, id) with Targeter {
  
  override val friendly: Option[FriendlyUnitInfo] = Some(this)

  var lastSetRally                    : Int = 0
  var lastFrameUnloaded               : Int = - Forever()
  private var _lastFrameOccupied      : Int = - Forever()
  private var _framesFailingToMove    : Int = 0
  private var _framesFailingToAttack  : Int = 0
  private var _framesIdle             : Int = 0
  private var _framesIdleConsecutive  : Int = 0
  override def update(): Unit = {
    val wasLoaded = loaded
    if (frameDiscovered <  With.frame) readProxy()
    if (wasLoaded && !loaded) lastFrameUnloaded = With.frame
    if (frameDiscovered == With.frame && ! unitClass.isTwoUnitsInOneEgg) {
      With.tactics.produce.queue.find(_.expectTrainee(this)).foreach(setProducer)
    }
    super.update()
    lazy val tryingToAttackHere = canAttack && target.exists(t => t.player.isEnemy &&   inRangeToAttack(t))
    lazy val tryingToAttackAway = canAttack && target.exists(t => t.player.isEnemy && ! inRangeToAttack(t))
    if (flying || unitClass.floats || pixel != previousPixel(1) || ! canMove || ( ! agent.tryingToMove && ! tryingToAttackAway))
      _framesFailingToMove = 0 else _framesFailingToMove += 1
    if (cooldownLeft > 0 || ! tryingToAttackHere) _framesFailingToAttack = 0 else _framesFailingToAttack += 1
    if (remainingOccupationFrames > 0) _lastFrameOccupied = With.frame
    if (order == Orders.HarvestGas || order == Orders.MiningMinerals) orderTarget.foreach(_.lastFrameHarvested = With.frame)
    hysteresis.update()
    if (complete && unitClass.unitsTrained.nonEmpty && ! training && ! constructing && ! flying && ! morphing && With.self.supplyTotal400 <= 388) {
      _framesIdle += 1
      _framesIdleConsecutive += 1
    } else {
      _framesIdleConsecutive = 0
    }
  }

  def seeminglyStuck: Boolean = _framesFailingToMove > 24 || _framesFailingToAttack > Math.max(24, cooldownMaxAirGround + 2)
  // Diagnostic readouts for TempUnitLog: which stuck counter is
  // actually accumulating (move vs attack) when Unstick fires.
  def framesFailingToMove: Int = _framesFailingToMove
  def framesFailingToAttack: Int = _framesFailingToAttack
  def resetSticking(): Unit = {
    _framesFailingToMove    = 0
    _framesFailingToAttack  = 0
  }

  def remainingCompletionFrames : Int = bwapiUnit.getRemainingBuildTime
  def lastFrameOccupied         : Int = _lastFrameOccupied
  def framesIdle                : Int = _framesIdle
  def framesIdleConsecutive     : Int = _framesIdleConsecutive

  lazy val agent     : Agent      = new Agent(this)
  lazy val hysteresis: Hysteresis = new Hysteresis(this)
  private var _client : Any        = None
  private var _intent : Intention  = new Intention
  def client: Any       = _client
  def intent: Intention = _intent
  def intend(intendingClient: Any): Intention = {
    val newIntent = ?(intent.frameCreated >= With.frame, intent, new Intention)
    _client = intendingClient
    _intent = newIntent
    Debugging.CherryVis.CherryVis.noteOwner(id, intendingClient)
    _intent
  }

  private var _squad: Option[Squad] = None
  private var _lastSquadChange: Int = 0
  def friendlyTeam  : Option[FriendlyTeam]  = team.flatMap(t => Try(t.asInstanceOf[FriendlyTeam]).toOption)
  def squad         : Option[Squad]         = _squad
  def squadAge      : Int                   = With.framesSince(_lastSquadChange)
  def setSquad(newSquad: Option[Squad]): Unit = {
    if (newSquad != _squad) {
      _squad = newSquad
      _lastSquadChange = With.frame
    }
  }
  def targetsAssigned     : Option[IndexedSet[UnitInfo]]  = intent.targets.orElse(squad.flatMap(_.targets))
  def formations          : Iterable[Formation]           = squad.map(_.formations).getOrElse(Seq.empty)  .filter(_(this).isDefined)
  // formationEngage is NOT placement-filtered (owner order
  // 2026-12-22): a hull that joined the squad after the last
  // rebuild (or lost the assignment lottery) previously read as
  // formationless - no station line on the HUD, no settle hold,
  // straight to charge(). The station fallback below guarantees
  // an anchor anyway: the nearest produced placement, shared
  // with its owner if need be. There is no situation where a
  // squad hull has no slot to travel to.
  // Dark Templars are exempt from formations/slots (owner order
  // 2026-12-24): they raid on intent termini (SquadDarkTemplar
  // per-hull termini, BeDarkTemplar legs) and must never dress on
  // arc slots or glue to a mate - two DTs stationing on each other
  // walk into each other for thousands of frames (DaQin rematch
  // trace f8183-9011). The squad-level formation still exists and
  // still counts the hull for arc sizing; this hull just never
  // reads a placement from it.
  private def exemptFromFormations: Boolean = Protoss.DarkTemplar(this) || onlyVulturesNearby

  /** Vulture-only formation ban seam (owner order 2026-12-30):
    * a ground warrior whose land combat enemies inside thirteen
    * edge tiles are only Vultures (Spider Mines excluded from
    * the count entirely) at local eval 0.4+ never reads a
    * formation placement - it fights the pack directly instead
    * of dressing to slots against it. Kernel in CombatUnit. */
  private def onlyVulturesNearby: Boolean = {
    if ( ! unitClass.isWarrior || flying) false
    else if (combatEval() < CombatUnit.vultureFormationBanMinCombatEval) false
    else {
      val radiusPx = CombatUnit.vultureFormationBanRadiusTiles * 32.0
      var vultures = 0
      var others   = 0
      val enemies  = matchups.enemies.iterator
      while (others == 0 && enemies.hasNext) {
        val enemy = enemies.next()
        if (enemy.alive && ! enemy.flying && enemy.unitClass.isWarrior
          && ! Terran.SpiderMine(enemy) && pixelDistanceEdge(enemy) <= radiusPx) {
          if (Terran.Vulture(enemy)) vultures += 1
          else others += 1
        }
      }
      CombatUnit.onlyVulturesNearbyApplies(combatEval(), vultures, others)
    }
  }

  def formationEngage     : Option[Formation]             =
    if (exemptFromFormations) None else squad.flatMap(_.formationEngage)
  def formationDisengage  : Option[Formation]             =
    if (exemptFromFormations) None else squad.flatMap(_.formationDisengage).filter(_(this).isDefined)
  /** Slot error flag (owner order 2026-12-22 evening): an engage
    * formation exists for my squad but the current build has no
    * placement for me (arc found no walkable slot, my class
    * produced none, or I joined after the last rebuild). Derived,
    * stateless; diagnostic only (DetachedUnitAudit reads it).
    * Slotless hulls station on None and travel falls to the intent
    * destination (EriWave2 semantics, restored 2026-12-24): the old
    * nearest-mate glue made two slotless hulls chase each other's
    * pixels into a mutual wedge (Stardust dragoons f8715+, 28-frame
    * Unstick metronome in main base). */
  def slotError           : Boolean                       = squad.flatMap(_.formationEngage).exists(_.apply(this).isEmpty)

  // Slotless cohesion (owner order 2026-12-24): follow the nearest
  // squadmate's whisker point (0.7 edge tiles short of his hull) -
  // the hull keeps station with the pack without pushing into the
  // mate's body. No mate at all: no station, travel falls to intent.
  private def nearestMateStation: Option[Pixel] = {
    // Alive, grounded mates only (review fix): a dead roster entry
    // or a flying mate's pixel must never become this hull's
    // ground station.
    val mates = alliesSquad.filter(m => m.alive && ! m.flying)
    if (mates.isEmpty) None
    else {
      val mate = mates.minBy(_.pixelDistanceSquared(this.pixel))
      Some(Micro.Formation.UnassignedFormation.whiskerStation(
        this.pixel, mate.pixel, this.unitClass.dimensionMax, mate.unitClass.dimensionMax))
    }
  }

  def stationEngage       : Option[Pixel]                 = Micro.Formation.UnassignedFormation.stationFor(
    formationExempt = exemptFromFormations,
    intentTerminus = intent.terminus,
    fallback = formationEngage.flatMap(_(this)).orElse(nearestMateStation))
  def stationDisengage    : Option[Pixel]                 =
    if (exemptFromFormations) None
    else formationDisengage.flatMap(_(this))
      .orElse(Micro.Formation.UnassignedFormation.nearestPlacement(this.pixel, squad.flatMap(_.formationDisengage).map(_.placements.values).getOrElse(Seq.empty)))
      // Same slotless fallback as engage (review fix): whisker
      // station when no placement exists at all.
      .orElse(nearestMateStation)
  def formation           : Option[Formation]             = ?(agent.shouldFight, formationEngage.orElse(formationDisengage), formationDisengage)
  def alliesSquad         : Iterable[FriendlyUnitInfo]    = squad.map(_.units.view).map(_.filter(_ != this)).getOrElse(Iterable.empty)
  def alliesBattle        : Iterable[FriendlyUnitInfo]    = team.map(_.units.view.map(_.friendly).filter(_.nonEmpty).map(_.get)).getOrElse(Iterable.empty).filter(_ != this)
  def enemiesSquad        : Iterable[UnitInfo]            = squad.map(s => s.targets.getOrElse(s.enemies)).getOrElse(Iterable.empty)
  def enemiesBattle       : Iterable[UnitInfo]            = battle.map(_.enemy.units.view).getOrElse(Iterable.empty)

  def buildUnit     : Option[UnitInfo]  = With.units.get(base.getBuildUnit)
  def techingType   : Tech              = Techs.get(base.getTech)
  def upgradingType : Upgrade           = Upgrades.get(base.getUpgrade)

  var sleepUntil: Int = _
  def ready   : Boolean = sleepUntil <= With.frame
  def unready : Boolean = ! ready

  def trainee: Option[FriendlyUnitInfo] = _traineeCache()
  private val _traineeCache = new Cache(() => ?(training, With.units.ours.find(u => ! u.complete && u.pixel == pixel && is(u.unitClass.whatBuilds._1)), None))

  override def loadedUnitCount: Int = loadedUnits.size
  def loadedUnits: Vector[FriendlyUnitInfo] = _loadedUnitsCache()
  private val _loadedUnitsCache = new Cache(() =>
         if (is(Protoss.Carrier))     interceptors.flatMap(_.friendly).toVector
    else if (unitClass.canLoadUnits)  base.getLoadedUnits.asScala.flatMap(With.units.get).flatMap(_.friendly).toVector
    else Vector.empty)
  def canTransport(passenger: FriendlyUnitInfo): Boolean = (
    isTransport
    && passenger.unitClass.canBeTransported
    && passenger.canMove
    && passenger.transport.forall(==)
    && (passenger.transport.exists(==) || passenger.unitClass.spaceRequired <= bwapiUnit.getSpaceRemaining))

  def enemyRangeGrid: AbstractGridFloody = ?(flying || transport.exists(_.flying), With.grids.enemyRangeAir, With.grids.enemyRangeGround)
}
