package Gameplans.Protoss.PvP

import Information.Battles.ArmyStrength
import Information.Geography.Chokes
import Information.Scouting.EnemyDTLog
import Information.Geography.Types.Base
import Lifecycle.With
import Macro.Actions.{ExpandForbidden, MacroActions}
import Macro.Requests.RequestUnit
import Mathematics.Maff
import Mathematics.Points.Tile
import Placement.Access.PlaceLabels._
import Placement.Access.PlacementQuery
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitClasses.UnitClass
import Strategery.Strategies.Protoss._
import Utilities.?
import Utilities.Latch
import Utilities.Time.{Frames, GameTime, Minutes, Seconds}

object PvPIdeas extends MacroActions {

  // Suspicion latch (owner order vs BetaStar): the dtLikely
  // clauses flicker on the skim threshold as armies trade -
  // once suspected, the cannon order stands until a complete
  // cannon stands at the main instead of re-deciding per frame.
  private val dtSuspicionLatch = new Latch

  private def haveMainCannonNow: Boolean = With.units.ours.exists(u =>
    Protoss.PhotonCannon(u) && u.complete && u.tile.base.contains(With.geography.ourMain))

  private def suspectedDtLatched: Boolean =
    dtSuspicionLatch(0, fires = enemyDarkTemplarLikely, releases = haveMainCannonNow)

  def attackFirstZealot: Boolean = trackRecordLacks(With.fingerprints.twoGate, With.fingerprints.proxyGateway)

  def enemyContained: Boolean = With.geography.enemyBases.nonEmpty && With.geography.enemyBases.forall(b => (Seq(b) ++ b.natural).exists(With.scouting.weControl))

  def riskingFirstExpansion: Boolean = (
    With.scouting.weExpandedFirst
    && ! enemyStrategy(With.fingerprints.nexusFirst, With.fingerprints.forgeFe, With.fingerprints.gatewayFe)
    && ! (employing(PvP3GateGoon, PvP4GateGoon) && With.fingerprints.robo())
    && ! (PvPRobo() && With.fingerprints.dtRush())
    && With.framesSince(With.scouting.firstExpansionFrameUs) < Minutes(3)())

  def monitorSafely(): Unit = {
    With.blackboard.monitorBases.set(
      ! enemyRobo
      && ! enemyDarkTemplarLikely
      && (enemyStrategy(With.fingerprints.fourGateGoon, With.fingerprints.threeGateGoon) || ! enemyRecentStrategy(With.fingerprints.dtRush)))
  }

  def dtBraveryAbroad : Boolean = unitsComplete(Protoss.DarkTemplar) > 0 && With.frame < With.scouting.earliestCompletion(Protoss.Observer)
  def dtBraveryHome   : Boolean = unitsComplete(Protoss.DarkTemplar) > 0 && With.frame < With.scouting.earliestArrival(Protoss.Observer)
  def pvpSafeToMoveOut: Boolean = {
    var output    = safePushing
    output      ||= dtBraveryAbroad
    output      &&= ! enemiesHave(Protoss.DarkTemplar) || haveComplete(Protoss.Observer)
    output
  }
  def pvpSafeAtHome: Boolean = {
    var output    = safeDefending
    output      ||= dtBraveryHome
    output      &&= ! enemiesHave(Protoss.DarkTemplar) || haveComplete(Protoss.Observer, Protoss.PhotonCannon)
    output
  }

  val lateOneBaseDTFrame  : Int = GameTime(7, 30)()
  val twoBaseDTFrame      : Int = GameTime(15, 30)()
  val cannonSafetyFrames  : Int = Seconds(10)()

  /**
   * Absolute-first Forge vs suspected DT (owner order 2026-11-25): the
   * moment DT is likely, Forge jumps the whole scheduler queue - 150
   * minerals, and every frame behind army pumps risks the game (BetaStar
   * 2026-11-25: suspicion ~3:12, Forge f6030). Called first in every PvP
   * executeBuild, so MacroSim inserts it before anything that could
   * steal the minerals. On our own DT plan the Citadel and Archives
   * follow in the same order - race kept, defense first.
   */
  def urgentForgeVsDT(): Unit = {
    // ENEMY_DT timeline (owner order vs BetaStar): the per-frame
    // macro cadence stamps the chain links at their true frames.
    EnemyDTLog.tick()
    // Emergency cannon jumps our own race (owner order 2026-12-09 vs
    // MegaBot): a seen blade with no cannon extant wants Forge and
    // cannons now, never the Citadel/Archives behind it - the detection
    // below owns this frame's cannon order, this only keeps the race
    // from stealing the wallet ahead of it.
    // Sighting is hard evidence this frame (owner order): the
    // shown-tracker latches on its own cadence and can miss a
    // one-glimpse blade - a Dark Templar visible right now reads
    // true whatever the suspicion variables say.
    if (AntiDTCannon.emergencyCannonNow(
      enemyHasShown(Protoss.DarkTemplar) || With.units.enemy.exists(e => e.visible && Protoss.DarkTemplar(e)),
      have(Protoss.PhotonCannon))) {
      status("DTEmergencyForge")

      if ( ! have(Protoss.Forge)) getUrgent(Protoss.Forge)

      return
    }

    if (AntiDTCannon.urgentForgeNow(suspectedDtLatched, have(Protoss.Forge))) getUrgent(Protoss.Forge)
    else if (AntiDTCannon.urgentCitadelNow(enemyDarkTemplarLikely, PvPDT(), have(Protoss.Forge), have(Protoss.CitadelOfAdun))) get(Protoss.CitadelOfAdun)
    else if (AntiDTCannon.urgentArchivesNow(enemyDarkTemplarLikely, PvPDT(), have(Protoss.Forge), have(Protoss.CitadelOfAdun), have(Protoss.TemplarArchives))) get(Protoss.TemplarArchives)
  }

  /**
   * Choke cannon anchor (owner order 2026-11-25): the anti-DT cannon sits
   * five tiles off the main choke center toward the main base - close
   * enough to cover the choke, inside to cover the mineral line.
   */
  val chokeCannonTiles: Double = AntiDTCannon.chokeCannonTiles

  private def chokeCannonTile: Option[Tile] =
    Chokes.mainChoke.map(choke =>
      choke.pixelCenter.project(With.geography.ourMain.heart.center, chokeCannonTiles * 32.0).walkableTile)

  /**
   * Choke cannon order (owner order): the cannon goes as close to the
   * main choke anchor as possible, inside a tight disc around it -
   * powered slots deep in the base no longer win over the mouth the
   * gun covers. The six-tile main-choke ban is lifted for this query
   * only. A map with no slot in the disc falls back to the widest
   * query instead of stalling silently. The query is frame-stable
   * (fixed anchor), so the production matcher never sees it as a new
   * request.
   */
  private def requestChokeCannon(quantity: Int, startFrame: Int = 0, urgent: Boolean = false): Unit = {
    // No base requirement (owner order vs BetaStar DT, SE spawns):
    // on SE mains every Defensive slot near the choke anchor
    // belongs to the neighbouring zone, so requireBase(main)
    // filtered the candidate pool to empty - no-site for entire
    // games while DTs carved the line (CannonWarpStallScenario).
    // The anchor preference does the aiming instead.
    def aimedQuery(): PlacementQuery = new PlacementQuery(Protoss.PhotonCannon)
      .requireLabelYes(Defensive)
      .allowMainChoke()
      .clearBasePreference()
      .preferLabelYes(Defensive)

    // Anchor disc (owner order, BetaStar): candidates stay inside
    // a tight Chebyshev disc around the seven-tile anchor, so a
    // powered slot deep inside the base can no longer win over
    // the choke mouth the gun exists to cover - a blade walked
    // past base cannons straight to the other buildings. An
    // empty disc (map offers no slot near the anchor) falls back
    // to the unconstrained query: closest slot wins, never
    // nothing (the no-site stall this fallback replaced).
    val anchor = chokeCannonTile
    val discQuery = aimedQuery()
    anchor.foreach(a => discQuery.requireNear(a, AntiDTCannon.chokeCannonNearTiles).preferTile(a))
    val query =
      if (anchor.isDefined && discQuery.foundations.nonEmpty) discQuery
      else {
        val wide = aimedQuery()
        anchor.foreach(wide.preferTile(_))
        wide
      }
    // Placement tripwire: no Defensive slot at all means this map has
    // nothing to place - lands on the board instead of stalling silently
    // while the Hall cannon covers alone. Power gaps do NOT trip here;
    // the choke pylon below owns them (an unpowered ring slot reads as
    // empty to the builder, which retries instead of building elsewhere).
    if (query.foundations.isEmpty) status("ChokeCannonNoSlot")
    if (urgent) EnemyDTLog.noteCannonRequested()
    get(RequestUnit(Protoss.PhotonCannon, quantity, minStartFrameArg = startFrame, placementQueryArg = Some(query), urgentArg = urgent))
  }

  /**
   * Choke pylon (owner order): power has to exist where the choke cannon
   * needs it, or the placement filter drops every near-choke slot and the
   * cannon never starts. Requested before the cannon in the same branch,
   * so the future-power window covers the cannon's placement. Same
   * anchor, same ban lift; the four-tile choke ring for pylons stays.
   */
  private def requestChokePylon(startFrame: Int = 0, urgent: Boolean = false): Unit = {
    // No base requirement (owner order vs BetaStar DT, SE spawns):
    // the anchor tile itself sits outside the main zone on SE
    // mains, so the base filter placed the choke pylon inside
    // the base - its power never reached the cannon slots and
    // the emergency pair stalled on no-site all game
    // (CannonWarpStallScenario). Anchor preference aims it.
    val query = new PlacementQuery(Protoss.Pylon)
      .allowMainChoke()
      .allowMainChokePylon()
      .clearPylonCaseFilters()
    chokeCannonTile.foreach(query.preferTile(_))
    get(RequestUnit(Protoss.Pylon, 1, minStartFrameArg = startFrame, placementQueryArg = Some(query), urgentArg = urgent))
  }

  private def makeObservers(): Unit = {
    pump(Protoss.Observer, ?(enemyHasShown(Protoss.DarkTemplar), 2, 1))
    // If we got caught with our pants down -- DT at our base and no Observer at home -- make another one
    if (With.units.enemy.filter(Protoss.DarkTemplar).filter(_.visible).exists(dt =>
        With.units.ours.filter(Protoss.RoboticsFacility).exists(robo =>
          With.units.ours.filter(Protoss.Observer).forall(obs =>
            obs.framesToTravelTo(robo.pixel) > dt.framesToGetInRange(robo) + Protoss.Observer.buildFrames)))) {
      status("DTPantsDown")
      pump(Protoss.Observer, maximumConcurrently = 1)
      cancel(Protoss.Shuttle, Protoss.Reaver)
    }
  }

  def preferObserverForDetection  : Boolean = detectWithObserverOrCannon(auditing = true)
  def requireTimelyDetection()    : Boolean = detectWithObserverOrCannon(auditing = false)

  /**
   * Second-base veto (one home for "would we cancel it right after
   * ordering"): the ordering sites and the cancel below read the same
   * predicate with the same live inputs, so a forbidden base never
   * gets ordered and an allowed one never gets cancelled for economy.
   * Weak lines and unanswered blades both route home: at or below 115
   * skim the line builds warriors, not bases, and an unanswered blade
   * with no Forge money kills the morphing base for free.
   */
  def forbidSecondBase(): Boolean = {
    val veto = ExpandForbidden.check(
      minutes             = With.frame / 24.0 / 60.0,
      advantageScore      = ArmyStrength.score(
        With.battles.globalAttack.us.skimStrengthUnits,
        With.battles.globalAttack.enemy.skimStrengthUnits),
      enemyStronger       = ArmyStrength.score(
        With.battles.globalAttack.us.skimStrengthTotal,
        With.battles.globalAttack.enemy.skimStrengthTotal) < 100.0,
      darkTemplarShown    = enemyHasShown(Protoss.DarkTemplar),
      detectionReady      = With.units.existsOurs(Protoss.Observer) ||
        With.units.ours.exists(u => Protoss.PhotonCannon(u) && u.complete),
      forgeAffordable     = With.self.minerals >= Protoss.Forge.mineralPrice)
    if (veto) status("ForbidSecondBase")
    veto
  }

  /**
   * Shown DT plus a morphing base that the veto still forbids: cancel
   * the Nexus so the refund funds detection instead of donating 400
   * minerals to the first swipe - or a weak line's morphing base, so
   * the refund builds the army instead. The veto already checked the
   * clock, the backbone and the answers, so this fires only on a
   * genuine fresh threat or a genuinely weak line - and every firing
   * lands in the log with its reason.
   */
  def cancelBaseVsDarkTemplar(): Unit = {
    val morphing = With.units.ours.exists(u => Protoss.Nexus(u) && ! u.complete)
    if (morphing && ExpandForbidden.shouldCancelBase(
      minutes         = With.frame / 24.0 / 60.0,
      morphing        = morphing,
      darkTemplarShown = enemyHasShown(Protoss.DarkTemplar),
      detectionReady  = With.units.existsOurs(Protoss.Observer) ||
        With.units.ours.exists(u => Protoss.PhotonCannon(u) && u.complete),
      forgeAffordable = With.self.minerals >= Protoss.Forge.mineralPrice,
      advantageScore = ArmyStrength.score(
        With.battles.globalAttack.us.skimStrengthUnits,
        With.battles.globalAttack.enemy.skimStrengthUnits))) {
      status("DTCancelBase")
      With.logger.debug(f"CancelNexus dtShown=true detection=false forgeAffordable=${With.self.minerals >= Protoss.Forge.mineralPrice} frame=${With.frame}")
      cancel(Protoss.Nexus)
    }
  }

  def enemyDarkTemplarPossible: Boolean = enemyDarkTemplarLikely || ( ! enemyRobo && ! With.fingerprints.fourGateGoon())

  /**
   * Cannon-backed expo (owner order): a complete enemy cannon on enemy
   * ground means static detection is up - any DT plan behind it is dead.
   * Location disambiguates from cannon rushes (which sit on our ground)
   * and from contain cannons (which sit on nobody's).
   */
  def foeCannonedExpo: Boolean =
    With.units.enemy.exists(e => e.alive && Protoss.PhotonCannon(e) && e.complete &&
      e.base.exists(b => With.geography.enemyBases.contains(b)))

  private def detectWithObserverOrCannon(auditing: Boolean): Boolean = {
    // Emergency cannon jumps the shortcut below too (owner order, vs
    // BetaStar): a seen blade - or hard build signs of one (DT-rush
    // print, a seen Citadel or Archives) - with no cannon wants the
    // whole set now even with an Observer or Observatory out - one eye
    // cannot cover the mineral line, and the shortcut would otherwise
    // bury the emergency for the rest of the game (Forge since 2:54,
    // DT shown 5:00, zero cannons ever). Unseen mineral-line contact
    // counts as hard evidence too (owner order, BetaStar k0 shutout):
    // miners bleeding with no visible enemy near is a cloaked killer -
    // in a mirror, Dark Templar never sighted because nothing reveals
    // it. Auditing only reads the preference, never orders, so the
    // emergency stays out of its way.
    // Unseen contact, computed once for the branch below: a bleeding
    // miner with no visible threat IN RANGE is the heat the worker
    // flee leg reads - visible fire vetoes it (the damage is
    // explained), visible presence at a distance does not (owner
    // order vs BetaStar: a seen zealot standing by while an unseen
    // blade did the killing muted the tripwire for a whole game -
    // attribution follows firing range, not eyesight radius);
    // other matchups keep their own answers (lurkers want eyes).
    val dtContactSigns = With.enemies.exists(_.isProtoss) && With.units.ours.exists(u =>
      u.alive && u.unitClass.isWorker &&
        With.framesSince(u.lastFrameTakingDamage) <= Micro.Actions.Combat.Maneuvering.MineralLineHeat.damageWindowFrames &&
        ! u.matchups.threatsInRange.exists(_.visible))
    // Confirmed evidence for Robo spend (owner order vs
    // BetaStar): a seen blade, a seen Archives, or miners
    // bleeding unseen - suspicion alone funds the cannon first.
    val dtShownNow = enemyHasShown(Protoss.DarkTemplar) || With.units.enemy.exists(e => e.visible && Protoss.DarkTemplar(e))
    val hardDtEvidence = AntiDTCannon.roboOkForDt(dtShownNow, enemiesHave(Protoss.TemplarArchives)) || dtContactSigns
    if ( ! auditing && AntiDTCannon.emergencyCannonNow(
      dtShownNow,
      have(Protoss.PhotonCannon),
      dtBuildSigns = With.fingerprints.dtRush() || enemiesHave(Protoss.CitadelOfAdun, Protoss.TemplarArchives),
      dtContactSigns = dtContactSigns)) {
      status("DTEmergencyCannon")
      getUrgent(Protoss.Forge)

      // Funding cancels FIRST (owner order, BetaStar f4674
      // churn): the narrow emergency only - a physically seen
      // blade, no cannon of ours, none in production - and
      // evaluated before the cannon queues, so the window closes
      // the same tick the gun enters production. Eyes stay (the
      // kernel owns the set; Observatory/Observers never pay).
      val cannonQueued = With.tactics.produce.queue.exists(p =>
        p.request.unit.contains(Protoss.PhotonCannon))
      if (AntiDTCannon.fundingCancelAllowed(
        dtPhysicallySeen = dtShownNow,
        haveAnyCannon = have(Protoss.PhotonCannon),
        cannonInProduction = cannonQueued)) {
        status("DTEmergencyCancel")
        cancel(AntiDTCannon.emergencyCancelSet: _*)
      }

      if (bases > 1) {
        requestTower(Protoss.PhotonCannon, 1, With.geography.ourFoyer, DefendEntrance, urgent = true)
      } else {
        // One choke cannon (owner order, BetaStar f4674): the
        // emergency pair built two guns in one tick and funded
        // them by cancelling the line behind them - one gun at
        // the anchor covers the choke mouth, the second waits
        // for the timed program below if blades keep coming.
        requestChokePylon(urgent = true)
        requestChokeCannon(1, urgent = true)
      }

      // No-detection backstop (owner order, BetaStar grind): a shown or
      // hard-signed blade with no eye on the way gets the Robo chain
      // now, not after the opening completes - cannons detect, but only
      // where they stand; the first eye ends the massacre everywhere.
      // No base gate: this runs from the opening every frame.
      // Gated on confirmation (owner order): a fingerprint-only
      // emergency funds cannons first, never the two-building chain.
      if (hardDtEvidence && ! With.units.existsOurs(Protoss.Observer, Protoss.Observatory, Protoss.RoboticsFacility)) {
        status("DTEmergencyEye")
        get(Protoss.RoboticsFacility)
        get(Protoss.Observatory)
        makeObservers()
      }

      return false
    }

    // Suspicion cannon (owner order vs BetaStar): suspected DT
    // with no complete cannon at the main orders the emergency
    // set ahead of the observer shortcut below - the shortcut
    // buried Forge/cannon orders for ~3000 frames in verification
    // games while suspicion stood (2056 minerals to Robo+Obs
    // before the first gun). One choke cannon first; Robo money
    // waits for confirmation further down.
    val haveMainCannon = haveMainCannonNow
    if ( ! auditing && AntiDTCannon.suspicionCannonNow(suspectedDtLatched, haveMainCannon)) {
      status("DTSuspicionCannon")
      // Late ladder (owner order, BetaStar f4809): suspicion alone
      // never spams - the ONE Forge enters paced at its order
      // frame and the ONE cannon at cannon start (ready by
      // four-thirty). Before the frame the branch simply holds
      // the observer shortcut down; Robo money still waits for
      // confirmation below.
      val forgeOrder = AntiDTCannon.forgeOrderFrame(
        AntiDTCannon.dtCannonReadyByFrames,
        Protoss.Forge.buildFrames,
        Protoss.PhotonCannon.buildFrames,
        AntiDTCannon.dtTravelBufferFrames)
      if (AntiDTCannon.ladderActive(
        hardEvidence = false, suspected = true, frame = With.frame, orderFrame = forgeOrder)) {
        get(Protoss.Forge)
        requestChokePylon(forgeOrder)
        requestChokeCannon(1, AntiDTCannon.cannonStartFrame(forgeOrder, Protoss.Forge.buildFrames))
      }

      return false
    }

    // Performance shortcut
    if (With.units.existsOurs(Protoss.Observer, Protoss.Observatory)) {
      if ( ! auditing) { makeObservers() }
      return true
    }

    var expectEarliestArrival = enemyDarkTemplarLikely || With.fingerprints.rampBlock()
    if (have(Protoss.Forge)) {
      expectEarliestArrival ||= enemyRecentStrategy(With.fingerprints.dtRush)
      expectEarliestArrival ||= ! With.fingerprints.dragoonRange()
    }
    lazy val dtArePossibility    = enemyDarkTemplarPossible
    lazy val earliestArrival     = With.scouting.earliestArrival(Protoss.DarkTemplar)
    lazy val expectedArrival     = if (expectEarliestArrival) earliestArrival else if (enemyContained || With.fingerprints.proxyGateway()) lateOneBaseDTFrame else twoBaseDTFrame
    lazy val framesUntilArrival  = expectedArrival - With.frame
    lazy val framesUntilObserver = framesUntilUnit(Protoss.Observer)
    lazy val dtTimingConfirmed   = enemiesHave(Protoss.CitadelOfAdun, Protoss.TemplarArchives, Protoss.DarkTemplar)
    lazy val dtPrecedesCannon    = framesUntilArrival - cannonSafetyFrames  < framesUntilUnit(Protoss.PhotonCannon) && dtTimingConfirmed
    lazy val dtPrecedesObserver  = framesUntilArrival                       < framesUntilObserver                   && dtTimingConfirmed
    lazy val cannonsAreReady = (
      haveComplete(Protoss.PhotonCannon)
      && With.units.ours.filter(Protoss.PhotonCannon).forall(_.complete)
      && Some(With.geography.ourFoyer)
        .filter(_.isOurs)
        .getOrElse(With.geography.ourMain)
        .ourUnits
        .exists(u => Protoss.PhotonCannon(u)
          && u.complete
          && ! With.units.enemy.filter(Protoss.DarkTemplar).exists(_.pixelDistanceTravelling(With.geography.ourMain.heart) < u.pixel.groundPixels(With.geography.ourMain.heart))))
    lazy val goObserver = (
      With.units.existsOurs(Protoss.RoboticsFacility) // It's part of our plan already
        || ( ! dtPrecedesObserver && ! PvPDT()) // Observers are just better if we can swing them
        // Imminent DT with no Forge wants the emergency cannon spam below,
        // not a Robo chain from scratch: the chain (Robo+Tory+Obs, gas-hungry
        // beside our own DT tech) never materializes before the swipe, while
        // the spam branch orders Forge and cannons immediately. Observed
        // 2026-11-25 vs BetaStar: Citadel seen f5018, zero Robo/Obs ever built,
        // first cannon f7890 after the DT was already inside.
        || (dtPrecedesCannon && ! With.units.existsOurs(Protoss.Forge) && With.units.existsOurs(Protoss.RoboticsFacility)) // Cannons are awful once DTs are already inside your base; Obs is better
        || (cannonsAreReady && enemyHasShown(Protoss.DarkTemplar) && ! With.geography.ourFoyer.ourUnits.exists(Protoss.PhotonCannon)) // We need to leave our base sooner rather than later
        || (enemyHasShown(Protoss.DarkTemplar) && ! With.units.existsOurs(Protoss.Observer, Protoss.Observatory, Protoss.RoboticsFacility))) // No eye on the way at all: a shown blade with zero detection path gets the Robo chain now, never after the opening completes

    if (auditing) return goObserver

    status(enemyContained,          "Containing")
    status(enemyDarkTemplarLikely, f"ExpectDT@${Frames(expectedArrival)}")

    if (goObserver) {
      // Robo spend waits for confirmation (owner order): no
      // Robotics/Observatory orders on suspicion alone - the
      // cannon set above owns suspicion frames; the chain is
      // ordered only once a blade or the Archives is confirmed.
      if (enemyDarkTemplarLikely && hardDtEvidence) {
        val observerMinStartFrame     = expectedArrival          - Protoss.Observer.buildFrames         - Seconds(10)() // Some margin for error/travel time
        val observatoryMinStartFrame  = observerMinStartFrame    - Protoss.Observatory.buildFramesFull
        val roboMinStartFrame         = observatoryMinStartFrame - Protoss.RoboticsFacility.buildFramesFull
        status(f"Obs4DT@${Frames(roboMinStartFrame)}-${Frames(observatoryMinStartFrame)}-${Frames(observerMinStartFrame)}")
        get(RequestUnit(Protoss.RoboticsFacility, 1, minStartFrameArg = roboMinStartFrame))
        get(RequestUnit(Protoss.Observatory,      1, minStartFrameArg = observatoryMinStartFrame))
        makeObservers()

        if (units(Protoss.RoboticsFacility) == 0 && enemyHasShown(Protoss.DarkTemplar, Protoss.TemplarArchives, Protoss.Arbiter, Protoss.ArbiterTribunal)) {
          val framesUntilGas = With.accounting.framesToMineGas(Protoss.RoboticsFacility.gasPrice - With.self.gas)
          if (framesUntilGas + framesUntilObserver > expectedArrival) {
            cancel(Protoss.Dragoon)
          }
        }
        if ( ! have(Protoss.Observer) && With.units.ours.filter(_.isAny(Protoss.Shuttle, Protoss.Reaver)).forall(_.remainingCompletionFrames > framesUntilUnit(Protoss.Observatory))) {
          cancel(Protoss.Shuttle, Protoss.Reaver)
        }
      }
    } else if (dtArePossibility && (PvPDT() || PvPCoreExpand() || PvP3GateGoon() || PvP4GateGoon())) {
      // If DTs are already here, spam cannons and pray one sticks
      if (enemyDarkTemplarLikely && (framesUntilArrival < 120 || (With.geography.ourBases :+ With.geography.ourNatural).exists(_.enemies.exists(Protoss.DarkTemplar)))) {
        // Urgent (owner order vs BetaStar): DTs here - the Forge
        // jumps the bank queue like the emergency branch, never
        // paced behind army pumps.
        getUrgent(Protoss.Forge)
        val bestBase    = Some(With.geography.ourFoyer).filter(_.ourUnits.exists(u => Protoss.PhotonCannon(u) && u.complete)).getOrElse(With.geography.ourMain)
        val holdNatural = bestBase.naturalOf.isDefined && ! With.strategy.isMoneyMap
        // Scrambling at the main holds the front, never the back
        // (owner order 2026-12-08 vs BetaStar): heart is the middle of
        // the base, the DT walks around it to the minerals - the hall
        // cannon belongs between the minerals and the choke.
        val bestTile    = ?(holdNatural, bestBase.zone.exitNowOrHeart, ?(cannonsAreReady, bestBase.zone.exitNowOrHeart, ?(bestBase.isOurMain, hallFrontTile.getOrElse(bestBase.heart), bestBase.heart)))
        val label       = ?(holdNatural || cannonsAreReady, DefendEntrance, DefendHall)
        status(f"DTHere-Hold${?(holdNatural, "Nat", "Main")}-${?(cannonsAreReady, "Prepared", "Scrambling")}")
        get(RequestUnit(Protoss.PhotonCannon, 1,
          placementQueryArg = Some(new PlacementQuery(Protoss.PhotonCannon)
            .allowMainChoke()
            .preferBase(bestBase)
            .preferTile(bestTile)
            .preferLabelYes(Defensive, DefendGround, label)),
          urgentArg = true))

      // If DTs will arrive before cannons, spam to maximize survival
      } else if (enemyDarkTemplarLikely && dtPrecedesCannon) {
        status("DTPrecedesCannon")
        getUrgent(Protoss.Forge)

        if (bases > 1) {
          requestTower(Protoss.PhotonCannon, 4, With.geography.ourFoyer,  DefendEntrance, urgent = true)
        } else {
          // One base scrambles at home, never at the unheld natural: power
          // at the choke first, then three cannons toward it (as close as
          // the available slots allow) and one over the minerals from the
          // front - a DT that walks around a forward cluster kills the
          // line free.
          requestChokePylon(urgent = true)
          requestChokeCannon(3, urgent = true)
          requestTower(Protoss.PhotonCannon, 1, With.geography.ourMain,   DefendHall, 0, hallFrontTile, urgent = true)
        }

      // Take reasonable precautions
      } else {
        val cannonMinStartFrame = expectedArrival - Protoss.PhotonCannon.buildFramesFull - cannonSafetyFrames
        val forgeMinStartFrame  = cannonMinStartFrame - Protoss.Forge.buildFramesFull
        val pylonMinStartFrame  = cannonMinStartFrame - Protoss.Pylon.buildFramesFull
        val naturalPylonNow     = With.units.ours.filter(Protoss.Pylon).forall(_.complete) && With.scouting.weControlOurFoyer && With.units.ours.count(Protoss.Pylon) > 3
        val injectPylon         = ! With.strategy.isMoneyMap
        // Suspicion opens the queue, not the confirmation: a likely DT
        // (dtRush prints, speedlots with no robo answer) starts Forge
        // and cannon on the arrival timing instead of waiting for a
        // shown Citadel - waiting donated the whole game to the first
        // swipe. Once the Forge is ordered or standing, everything runs
        // now instead: a far expectedArrival kept a funded cannon out
        // for twenty-five seconds (owner order 2026-12-10 vs MegaBot),
        // so suspicion with a Forge commitment never paces.
        val doForgeCannon       = dtArePossibility && (PvPDT() || enemyDarkTemplarLikely || enemyHasShown(Protoss.CitadelOfAdun) || enemies(Protoss.DarkTemplar) > 0)
        val immediate           = AntiDTCannon.orderCannonsNow(doForgeCannon, have(Protoss.Forge), enemyDarkTemplarLikely)

        status(f"DTAfterCannon@${Frames(forgeMinStartFrame)}-${Frames(pylonMinStartFrame)}-${Frames(cannonMinStartFrame)}")
        if (naturalPylonNow) status("NaturalPylon")

        if (doForgeCannon) {
          status("DoForgeCannon")
          // Immediate Forge is urgent too (owner order vs
          // BetaStar): a non-urgent lock lost the bank recount to
          // army pumps for a hundred seconds while its builder
          // stood at the site issuing into an empty wallet.
          get(RequestUnit(Protoss.Forge,                                 minStartFrameArg = ?(immediate, 0, forgeMinStartFrame), urgentArg = immediate))
          if (injectPylon) {
            // Power where the cannons need it: the choke pylon on one
            // base (it unlocks the choke slots above), the foyer split
            // where we actually hold a natural. Timed with the cannon -
            // a paced pylon behind an immediate cannon stalls the cannon
            // on power instead of starting it.
            if (bases > 1) {
              requestTower(Protoss.Pylon, 1, With.geography.ourFoyer, DefendHall, ?(immediate, 0, pylonMinStartFrame), urgent = immediate)
            } else {
              requestChokePylon(?(immediate || dtTimingConfirmed, 0, pylonMinStartFrame), urgent = immediate || dtTimingConfirmed)
            }
          }
          // Funding cancels FIRST (owner order, BetaStar f4730
          // churn): the narrow emergency only - physically seen
          // blade, no cannon of ours, none in production -
          // evaluated before the cannon requests below queue, so
          // the Citadel line and the trainees stop dying to a
          // wallet recount the moment the gun is pending.
          val cannonQueued = With.tactics.produce.queue.exists(p =>
            p.request.unit.contains(Protoss.PhotonCannon))
          val dtSeenNow = enemyHasShown(Protoss.DarkTemplar) ||
            With.units.enemy.exists(e => e.visible && Protoss.DarkTemplar(e))
          if (immediate && AntiDTCannon.fundingCancelAllowed(
            dtPhysicallySeen = dtSeenNow,
            haveAnyCannon = have(Protoss.PhotonCannon),
            cannonInProduction = cannonQueued)) {
            status("DTCannonCancel")
            cancel(
              Protoss.Probe,
              Protoss.Gateway,
              Protoss.Zealot,
              Protoss.Dragoon,
              Protoss.CitadelOfAdun,
              Protoss.TemplarArchives,
              Protoss.DarkTemplar)
          }
          // One late cannon (owner order, BetaStar f4809): the
          // timed program builds exactly ONE Photon Cannon for
          // the DT answer - choke (one base) or foyer (multi-base)
          // - paced on the arrival unless timing is confirmed.
          // No hall gun, no count scaling: the aggression was the
          // queue flooding that starved Robo and expansions.
          if (bases > 1) {
            requestTower(Protoss.PhotonCannon, 1, With.geography.ourFoyer, DefendEntrance, ?(immediate, 0, cannonMinStartFrame), urgent = immediate)
          } else {
            requestChokeCannon(1, ?(immediate || dtTimingConfirmed, 0, cannonMinStartFrame), urgent = immediate || dtTimingConfirmed)
          }
        } else if (injectPylon) {
          requestTower(Protoss.Pylon,         1, With.geography.ourFoyer,   DefendHall,     ?(immediate || naturalPylonNow, 0, pylonMinStartFrame))
        }
      }
    }

    goObserver
  }
  private def requestTower(unitClass: UnitClass, quantity: Int, base: Base, label: PlaceLabel, startFrame: Int = 0, anchorTile: Option[Tile] = None, urgent: Boolean = false): Unit = {
    if (urgent && unitClass == Protoss.PhotonCannon) EnemyDTLog.noteCannonRequested()
    val query = new PlacementQuery(unitClass)
      .requireBase(base)
      .requireLabelYes(Defensive)
      .preferLabelYes(Wall, DefendGround, label)
    anchorTile.foreach(query.preferTile(_))
    get(RequestUnit(
      unitClass,
      quantity,
      minStartFrameArg = startFrame,
      placementQueryArg = Some(query),
      urgentArg = urgent))
  }

  /**
   * Hall-front tile: the main hall pushed toward the choke, so the
   * mineral-line cannon sits at the front of the base, never at its back.
   */
  private def hallFrontTile: Option[Tile] =
    Chokes.mainChoke.map(choke =>
      AntiDTCannon.frontAnchor(With.geography.ourMain.heart.center, choke.pixelCenter, AntiDTCannon.hallFrontTiles).walkableTile)
}


