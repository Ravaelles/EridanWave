package ProxyBwapi.UnitInfo

import Information.Battles.Types.{FriendlyTeam, Hysteresis}
import Information.Grids.Floody.AbstractGridFloody
import Lifecycle.With
import Mathematics.Points.Pixel
import Micro.Agency.{Agent, SquadIntention}
import Micro.Formation.Formation
import Performance.Cache
import ProxyBwapi.Orders
import ProxyBwapi.Races.Protoss
import ProxyBwapi.Techs.{Tech, Techs}
import ProxyBwapi.UnitTracking.IndexedSet
import ProxyBwapi.Upgrades.{Upgrade, Upgrades}
import Tactic.Squads.Decisions.{RetreatHome, SuicideMission}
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
    // A parked unit is not a stuck unit: only count frames with an active
    // movement order behind them. Counting mere attack squadIntent (a far
    // assigned target while holding still) let Unstick own the unit
    // forever: it stopped the line, which kept the line still, which kept
    // it "stuck" - while the pinned target never released. Movers still
    // count through tryingToMove, so genuine pathing stalls keep working.
    if (flying || unitClass.floats || pixel != previousPixel(1) || ! canMove || ! agent.tryingToMove)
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
  def resetSticking(): Unit = {
    _framesFailingToMove    = 0
    _framesFailingToAttack  = 0
  }

  /**
   * Attack-stuck reset only (owner order, Stardust parity): withholding
   * fire on purpose is doctrine (a loaded plant is not a failure), but
   * a commanded withdrawal that never moves is - the move counter
   * belongs to movement (natural reset) and to Unstick, never to a
   * blanket reset every kite frame (the ~150f KiteAway hang: the hull
   * jammed and the leg kept zeroing the evidence). Plants hold
   * (tryingToMove stays false), so they never trip the move counter.
   */
  def resetAttackSticking(): Unit = {
    _framesFailingToAttack  = 0
  }

  def remainingCompletionFrames : Int = bwapiUnit.getRemainingBuildTime
  def lastFrameOccupied         : Int = _lastFrameOccupied
  def framesIdle                : Int = _framesIdle
  def framesIdleConsecutive     : Int = _framesIdleConsecutive

  lazy val agent     : Agent      = new Agent(this)
  lazy val hysteresis: Hysteresis = new Hysteresis(this)
  private var _client : Any        = None

  /**
   * One-line manager/seam usage log: lands the label in the unit's
   * CherryVis chain (units_logs) and the probe log, so manager use is
   * visible per unit instead of vanishing between decisions.
   */
  def cherryVisUnitLog(label: String): Unit = {
    agent.act(label)
    Debugging.CherryVis.CherryVis.decision(id, label)
  }
  private var _intent : SquadIntention  = new SquadIntention
  def client: Any       = _client
  def squadIntent: SquadIntention = _intent
  /**
   * Authoring phases: tactics (squads, missions) author intentions; micro
   * narrows them through destinations and forces but never re-authors them.
   * Last writer in a frame owns the whole set, so a second author the same
   * frame overwrites silently - the contest rides the Owner probe instead
   * of failing loudly.
   */
  def squadIntend(intendingClient: Any): SquadIntention = {
    val newIntent = ?(squadIntent.frameCreated >= With.frame, squadIntent, new SquadIntention)
    if (newIntent == squadIntent && _client != intendingClient) {
      Debugging.Probe.note("Owner", id, f"contested ${_client} vs $intendingClient")
    }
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
  def targetsAssigned     : Option[IndexedSet[UnitInfo]]  = squadIntent.targets.orElse(squad.flatMap(_.targets))
  def formations          : Iterable[Formation]           = squad.map(_.formations).getOrElse(Seq.empty)  .filter(_(this).isDefined)
  def formationEngage     : Option[Formation]             = squad.flatMap(_.formationEngage)              .filter(_(this).isDefined)
  def formationDisengage  : Option[Formation]             = squad.flatMap(_.formationDisengage)           .filter(_(this).isDefined)
  def stationEngage       : Option[Pixel]                 = formationEngage.flatMap(_(this))
  def stationDisengage    : Option[Pixel]                 = formationDisengage.flatMap(_(this))
  def formation           : Option[Formation]             = ?(agent.shouldFight, formationEngage.orElse(formationDisengage), formationDisengage)
  def alliesSquad         : Iterable[FriendlyUnitInfo]    = squad.map(_.units.view).map(_.filter(_ != this)).getOrElse(Iterable.empty)
  def alliesBattle        : Iterable[FriendlyUnitInfo]    = team.map(_.units.view.map(_.friendly).filter(_.nonEmpty).map(_.get)).getOrElse(Iterable.empty).filter(_ != this)
  def enemiesSquad        : Iterable[UnitInfo]            = squad.map(s => s.targets.getOrElse(s.enemies)).getOrElse(Iterable.empty)
  def enemiesBattle       : Iterable[UnitInfo]            = battle.map(_.enemy.units.view).getOrElse(Iterable.empty)

  /** Suicide-mission read: the latched verdict every gate reads
    * (owner order) - never the live edge, which flickers on the
    * assault line and hands targeting frames back to the ladder
    * (and its buildings) mid-base. */
  def isSuicideMission: Boolean = SuicideMission.held(this)

  /**
   * Relative local strength (owner order): 1.0 = parity, 1.5 = +50%.
   * Reads this hull plus its nearby army against nearby enemies in the
   * shared twelve-tile window; one memoized number per hull per frame.
   */
  def combatEval(): Double = RetreatHome.combatEval(this)

  def buildUnit     : Option[UnitInfo]  = With.units.get(base.getBuildUnit)
  def techingType   : Tech              = Techs.get(base.getTech)
  def upgradingType : Upgrade           = Upgrades.get(base.getUpgrade)

  var sleepUntil: Int = _
  def ready   : Boolean = sleepUntil <= With.frame
  def unready : Boolean = ! ready

  /**
   * Last BWAPI issuance this frame (Stardust fuse, phase 0): the frame plus
   * its first issuer. Frame-bound by construction - a record from an older
   * frame never blocks - so no reset call exists and none can wedge it.
   * Written only through CommanderCore.claimOrder, beside every issuance.
   */
  var orderClaim: Option[Micro.Agency.IssuedOrderFuse.Claim] = None

  def trainee: Option[FriendlyUnitInfo] = _traineeCache()
  private val _traineeCache = new Cache(() => ?(training, With.units.ours.find(u => ! u.complete && u.pixel == pixel && is(u.unitClass.whatBuilds._1)), None))

  override def loadedUnitCount: Int = loadedUnits.size
  def loadedUnits: Vector[FriendlyUnitInfo] = _loadedUnitsCache()
  private val _loadedUnitsCache = new Cache(() =>
         if (is(Protoss.Carrier))     interceptors.flatMap(_.friendly).toVector
    // Snapshot the engine list with toArray: iterating the live view throws
    // ConcurrentModificationException while BWAPI mutates passenger lists.
    else if (unitClass.canLoadUnits)  base.getLoadedUnits.toArray(new Array[bwapi.Unit](0)).iterator.flatMap(With.units.get).flatMap(_.friendly).toVector
    else Vector.empty)
  def canTransport(passenger: FriendlyUnitInfo): Boolean = (
    isTransport
    && passenger.unitClass.canBeTransported
    && passenger.canMove
    && passenger.transport.forall(==)
    && (passenger.transport.exists(==) || passenger.unitClass.spaceRequired <= bwapiUnit.getSpaceRemaining))

  def enemyRangeGrid: AbstractGridFloody = ?(flying || transport.exists(_.flying), With.grids.enemyRangeAir, With.grids.enemyRangeGround)
}
