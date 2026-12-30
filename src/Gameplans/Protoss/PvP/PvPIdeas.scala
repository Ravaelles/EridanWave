package Gameplans.Protoss.PvP

import Information.Geography.Types.Base
import Lifecycle.With
import Macro.Actions.MacroActions
import Macro.Requests.RequestUnit
import Mathematics.Maff
import Placement.Access.PlaceLabels._
import Placement.Access.PlacementQuery
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitClasses.UnitClass
import Strategery.Strategies.Protoss._
import Utilities.?
import Utilities.Time.{Frames, GameTime, Minutes, Seconds}

object PvPIdeas extends MacroActions {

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

  /** DT-before-observer read (pure frames for the suite): the eye
    * only counts as in time once it is ON STATION - build
    * projection plus travel from the robo (or the eye itself) to
    * the main heart. Build completion alone let a distant or
    * proxy robo skip the defensive forge while the blade arrived
    * before the eye did (review fix). */
  def dtPrecedesObserver(framesUntilArrival: Int, framesUntilObserverBuilt: Int, observerTravelFrames: Int, dtConfirmed: Boolean): Boolean =
    dtConfirmed && framesUntilArrival < framesUntilObserverBuilt + observerTravelFrames

  /** Expected DT arrival frame (pure kernel for the suite):
    * confirmed timing (Citadel/Archives/DT actually shown) or an
    * early-expectation read uses the scouting estimate; only a
    * fully blind read falls back to the late defaults. Without
    * the confirmed branch, expectedArrival reverted to the
    * 15:30 two-base default whenever the momentary likely-flag
    * flickered off, scheduling Robotics at ~14:00 in the
    * BetaStar game while DTs were already in our base. */
  def expectedArrivalFrame(expectEarliest: Boolean, dtConfirmed: Boolean, containedOrProxy: Boolean,
                           earliest: Int, lateOneBase: Int, twoBase: Int): Int =
    if (expectEarliest || dtConfirmed) earliest
    else if (containedOrProxy) lateOneBase
    else twoBase

  /** Robotics start clamp (pure kernel for the suite): a Dark
    * Templar shown right now means the observer chain starts
    * this frame, whatever the schedule computed. */
  def roboStartFrame(dtShownNow: Boolean, scheduled: Int, frame: Int): Int =
    if (dtShownNow) frame else scheduled

  /** Forge-cannon precaution decider (pure flags for the suite):
    * the scheduled forge+cannon pair fires when DTs are possible
    * and any trigger holds - our own DT plan, a shown Citadel, or
    * the silence suspicion (owner order 2026-12-23). */
  def forgeCannonPrecaution(dtPossible: Boolean, ownDtPlan: Boolean, shownCitadel: Boolean, suspected: Boolean): Boolean =
    dtPossible && (ownDtPlan || shownCitadel || suspected)

  /** Defensive-forge skip (pure flags for the suite, owner order
    * 2026-12-23; robotics clause owner order 2026-12-24):
    * confirmed-early DT with the observer landing in time skips the
    * forge entirely, and so does suspicion-only coverage once the
    * robotics path has started - a forge beside an underway
    * robotics facility buys nothing detection-wise and taxes the
    * army (Andrew Smith trace). The critical exception stays: a
    * confirmed DT that lands before the observer still gets its
    * forge (and cannon) even with robotics underway. */
  def skipDefensiveForge(dtConfirmed: Boolean, observerInTime: Boolean,
                         roboticsStarted: Boolean, dtPrecedesObserver: Boolean): Boolean =
    (dtConfirmed && observerInTime) || (roboticsStarted && ! dtPrecedesObserver)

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

  def enemyDarkTemplarPossible: Boolean = enemyDarkTemplarLikely || ( ! enemyRobo && ! With.fingerprints.fourGateGoon())

  private def detectWithObserverOrCannon(auditing: Boolean): Boolean = {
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
    lazy val dtTimingConfirmed   = enemiesHave(Protoss.CitadelOfAdun, Protoss.TemplarArchives, Protoss.DarkTemplar)
    lazy val expectedArrival     = expectedArrivalFrame(
      expectEarliestArrival, dtTimingConfirmed,
      enemyContained || With.fingerprints.proxyGateway(),
      earliestArrival, lateOneBaseDTFrame, twoBaseDTFrame)
    lazy val framesUntilArrival  = expectedArrival - With.frame
    lazy val framesUntilObserver = framesUntilUnit(Protoss.Observer)
    // Travel from the robo that will hatch the eye to the main heart:
    // the on-station read the forge skip keys on. Nearest robo, not
    // an arbitrary tracked one (review fix), and no Observer-first
    // alternative: an existing Observer already returned above.
    // No robo yet reads 0 - placement puts it at our bases and the
    // schedule margin below reserves the travel instead.
    lazy val observerTravelFrames = {
      val heart = With.geography.ourMain.heart.center
      Maff.minBy(With.units.ours.filter(Protoss.RoboticsFacility))(_.framesToTravelTo(heart))
        .map(_.framesToTravelTo(heart)).getOrElse(0)
    }
    // The just-in-time schedule below (shared lazy vals): travel rides
    // the margin, so scheduled completion + travel lands by arrival.
    lazy val observerMinStartFrame    = expectedArrival - Protoss.Observer.buildFrames - Seconds(10)() - observerTravelFrames
    lazy val observatoryMinStartFrame = observerMinStartFrame - Protoss.Observatory.buildFramesFull
    lazy val roboMinStartFrame        = roboStartFrame(
      dtShownNow = enemiesHave(Protoss.DarkTemplar),
      scheduled = observatoryMinStartFrame - Protoss.RoboticsFacility.buildFramesFull,
      frame = With.frame)
    // Scheduled chain remaining (review fix): the ASAP projection
    // ignores the min-start schedule, so it could declare the eye in
    // time while the scheduled chain lands after the blade. Stage
    // remainings read live; a stage not started waits for its slot.
    lazy val scheduledObserverRemainingFrames =
      math.max(0, observerMinStartFrame + Protoss.Observer.buildFrames - With.frame)
    lazy val dtPrecedesCannon    = framesUntilArrival - cannonSafetyFrames  < framesUntilUnit(Protoss.PhotonCannon) && dtTimingConfirmed
    // Suspicion counts as timing evidence here (review fix M9):
    // expectedArrival already resolves to the EARLIEST estimate
    // under suspicion, so the precedes read must measure the
    // observer chain against it - gating on dtConfirmed alone let
    // the robotics-started forge-skip fire on suspicion-only cases
    // whose observer landed after the earliest possible blade.
    lazy val dtPrecedesObserver  = PvPIdeas.dtPrecedesObserver(
      framesUntilArrival = framesUntilArrival,
      framesUntilObserverBuilt = math.max(framesUntilObserver, scheduledObserverRemainingFrames),
      observerTravelFrames = observerTravelFrames,
      dtConfirmed = dtTimingConfirmed || enemyDarkTemplarSuspected)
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
        || (dtPrecedesCannon && ! With.units.existsOurs(Protoss.Forge)) // Cannons are awful once DTs are already inside your base; Obs is better
        || (cannonsAreReady && enemyHasShown(Protoss.DarkTemplar) && ! With.geography.ourFoyer.ourUnits.exists(Protoss.PhotonCannon))) // We need to leave our base sooner rather than later

    if (auditing) return goObserver
    status(enemyContained,          "Containing")
    status(enemyDarkTemplarLikely, f"ExpectDT@${Frames(expectedArrival)}")

    // Silence-suspicion precaution (owner order 2026-12-23): the
    // seam latch holds the 4:20-4:30 silent-army read until a cannon
    // completes (or 8:00), so the forge started inside the window
    // still gets its cannon after the window closes. The observer
    // path above covers detection timing; on that path the cannon
    // is the static backstop, requested once the forge stands.
    val suspectedSilence = enemyDarkTemplarSuspected
    if (suspectedSilence) {
      status("DTSuspectedSilence")
      // Confirmed-early DT with the observer landing in time, or a
      // robotics path already underway (owner order 2026-12-24):
      // skip the defensive forge (and its backstop cannon) entirely.
      if ( ! skipDefensiveForge(
        dtConfirmed = dtTimingConfirmed,
        observerInTime = goObserver && ! dtPrecedesObserver,
        roboticsStarted = With.units.existsOurs(Protoss.RoboticsFacility),
        dtPrecedesObserver = dtPrecedesObserver)) {
        get(Protoss.Forge)
        if (goObserver && haveComplete(Protoss.Forge)) {
          requestTower(Protoss.PhotonCannon, 1, With.geography.ourFoyer, DefendEntrance)
        }
      }
    }

    if (goObserver) {
      if (enemyDarkTemplarLikely) {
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
        get(Protoss.Forge)
        val bestBase    = Some(With.geography.ourFoyer).filter(_.ourUnits.exists(u => Protoss.PhotonCannon(u) && u.complete)).getOrElse(With.geography.ourMain)
        val holdNatural = bestBase.naturalOf.isDefined && ! With.strategy.isMoneyMap
        val bestTile    = ?(holdNatural, bestBase.zone.exitNowOrHeart, ?(cannonsAreReady, bestBase.zone.exitNowOrHeart, bestBase.heart))
        val label       = ?(holdNatural || cannonsAreReady, DefendEntrance, DefendHall)
        status(f"DTHere-Hold${?(holdNatural, "Nat", "Main")}-${?(cannonsAreReady, "Prepared", "Scrambling")}")
        // Same desired-total cap here (review fix): this direct
        // request bypassed requestTower's clamp seam entirely.
        // Clamp counts the QUERY's accepted existing (not physical
        // base units) so the clamp set matches MacroSim's diff set
        // (review fix Major 1, 2026-12-27).
        val cannonQuery = cannonSpacingAnchors(new PlacementQuery(Protoss.PhotonCannon)
          .preferBase(bestBase)
          .preferTile(bestTile)
          .preferLabelYes(Defensive, DefendGround, label), bestBase)
        val requestedCannons =
          ?(enemiesHaveComplete(Protoss.DarkTemplar, Protoss.TemplarArchives), ?(cannonsAreReady, 3, 4), 1)
        val desiredCannons =
          if (bestBase.isOurNatural) naturalCannonTargetCap(isNaturalBase = true, supplyUsed200 = With.self.supplyUsed200, requestedTarget = requestedCannons)
          else requestedCannons
        val cannonQty = cannonQuantityForQuery(desiredCannons, Protoss.PhotonCannon, cannonQuery)
        if (cannonQty > 0) get(RequestUnit(Protoss.PhotonCannon, cannonQty, placementQueryArg = Some(cannonQuery)))

      // If DTs will arrive before cannons, spam to maximize survival
      } else if (enemyDarkTemplarLikely && dtPrecedesCannon) {
        status("DTPrecedesCannon")
        get(Protoss.Forge)

        if (bases > 1) {
          requestTower(Protoss.PhotonCannon, 4, With.geography.ourFoyer,  DefendEntrance)
        } else {
          requestTower(Protoss.PhotonCannon, 2, With.geography.ourFoyer,  DefendEntrance)
          requestTower(Protoss.PhotonCannon, 1, With.geography.ourMain,   DefendEntrance)
          requestTower(Protoss.PhotonCannon, 1, With.geography.ourMain,   DefendHall)
        }

      // Take reasonable precautions
      } else {
        val cannonMinStartFrame = expectedArrival - Protoss.PhotonCannon.buildFramesFull - cannonSafetyFrames
        val forgeMinStartFrame  = cannonMinStartFrame - Protoss.Forge.buildFramesFull
        val pylonMinStartFrame  = cannonMinStartFrame - Protoss.Pylon.buildFramesFull
        val naturalPylonNow     = With.units.ours.filter(Protoss.Pylon).forall(_.complete) && With.scouting.weControlOurFoyer && With.units.ours.count(Protoss.Pylon) > 3
        val injectPylon         = ! With.strategy.isMoneyMap
        val doForgeCannon       = forgeCannonPrecaution(
          dtPossible = dtArePossibility, ownDtPlan = PvPDT(),
          shownCitadel = enemyHasShown(Protoss.CitadelOfAdun), suspected = suspectedSilence)

        status(f"DTAfterCannon@${Frames(forgeMinStartFrame)}-${Frames(pylonMinStartFrame)}-${Frames(cannonMinStartFrame)}")
        if (naturalPylonNow) status("NaturalPylon")

        if (doForgeCannon) {
          status("DoForgeCannon")
          get(RequestUnit(Protoss.Forge,                                 minStartFrameArg = forgeMinStartFrame))
          if (injectPylon) {
            requestTower(Protoss.Pylon,       1, With.geography.ourFoyer,   DefendHall,     pylonMinStartFrame)
          }
          val n = Maff.clamp(enemies(Protoss.DarkTemplar) + 1, 2, 4)
          requestTower(Protoss.PhotonCannon,  n, With.geography.ourFoyer,   DefendHall,     cannonMinStartFrame)
        } else if (injectPylon) {
          requestTower(Protoss.Pylon,         1, With.geography.ourFoyer,   DefendHall,     ?(naturalPylonNow, 0, pylonMinStartFrame))
        }
      }
    }

    goObserver
  }
  private def requestTower(unitClass: UnitClass, quantity: Int, base: Base, label: PlaceLabel, startFrame: Int = 0): Unit = {
    // Hard per-base cannon ceiling (owner order 2026-12-26): DT
    // spam requests clamp the desired TOTAL to the cap against the
    // query's accepted existing (MacroSim's own diff set).
    val query = new PlacementQuery(unitClass)
      .requireBase(base)
      .requireLabelYes(Defensive)
      .preferLabelYes(Wall, DefendGround, label)
    val effectiveQuantity = cannonQuantityForQuery(quantity, unitClass, query)
    if (effectiveQuantity > 0) {
      get(RequestUnit(
        unitClass,
        effectiveQuantity,
        minStartFrameArg = startFrame,
        placementQueryArg = Some(query)))
    }
  }
}
