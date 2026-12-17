package Tactic.Squads

import Lifecycle.With
import Macro.Facts.MacroFacts
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Actions.Combat.Decisioning.Combat.EngageAdvance
import Micro.Actions.Combat.Spells.Protoss.PsionicStorm
import Micro.Agency.FarWalkContinue
import ProxyBwapi.Orders
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.{ClusterPosture, DistantRecall, FixRetreat, MarchDress, PackCohesion, SlotDiscipline, SquadState, MarchFacts, MarchGates, MarchLabel, MarchUnit, MotionVerdict, RetreatExtraPenalties, RetreatHome, RetreatVerdict, SuicideMission}
import Utilities.Latch
import Utilities.?

/**
 * Terminus selection (owner order): ticks the retreat and motion
 * buses from frame-fresh inputs, then picks where the hull walks -
 * gate table, retreat home, or the legs below. MarchOrders owns the
 * walk; this owns the choice (DIP).
 */
object MarchTerminus {

  // FixRetreat latch (owner order): entry past three tiles from
  // the nearest land friend, release inside one - one road back
  // instead of trading destinations on the entry edge.
  private val returnHold = new Latch

  private def holdReturn(unitId: Int, distToNearestFriendTiles: Double): Boolean =
    returnHold(
      unitId,
      fires    = FixRetreat.needsReturn(distToNearestFriendTiles),
      releases = FixRetreat.arrived(distToNearestFriendTiles),
      initial  = FixRetreat.needsReturn(distToNearestFriendTiles))

  private[Squads] def select(squad: Squad, unit: FriendlyUnitInfo, meanDistToGoalTiles: Double, defaultReturn: Option[Pixel], facts: MarchFacts): (Pixel, MarchLabel, Boolean) = {
    val suicide = SuicideMission.assign(unit)
    // The verdict postdates the read (it needs the armed scan below),
    // so the gate reads it through a copy: the duel and retreat facts
    // ride the same unit, never two vintages.
    val marchUnit = MarchUnit.read(squad, unit, facts, verdictRetreat = false)
    // First verdict reader (step 2): the march ticks the shared bus with
    // the unified raw inputs and obeys the held verdict instead of
    // re-deriving retreat. Same vintage as before (shouldFight arrives
    // from the unit phase); only the inputs unify - a committed hull or
    // a storm-holding Templar no longer marches home under a technique
    // that walks or duels beside it.
    // Weak far expedition (owner order): a thin force deep out counts
    // three quarters of its skim, so it walks home instead of trading.
    // Same penalized score on all three arms, or the trio drifts apart.
    val expeditionScore = RetreatExtraPenalties.expeditionScore(facts.armyUnitsScore)
    // Slowlot press (owner order, DragZeal): dragoons never hold a
    // retreat against slowlots alone - same kernel the sim vote reads,
    // so the bus never opens what the duel already owns.
    val pressSlowlot = Micro.Actions.Combat.Decisioning.Skirmish.NoRetreat.dragoonPressesSlowlot(unit)
    // Per-hull fallback stays per-hull (owner order, 4+3Zeal): a mobbed or
    // dying blade's mirror-duel fallback never routes the army on a baseless
    // map - the hull runs alone through the unit bus while the ball keeps
    // fighting. Ladder keeps the old OR; army-level votes still route.
    val duelFallbackSolo = With.umsMode &&
      Micro.Actions.Protoss.Zealot.DuelDecision.perHullFallbackReasons.contains(unit.agent.fightReason)
    // Lonely-20 anchor: the pack centroid, own pixel when squadless.
    // Selection and measurement read the same point, so every hull
    // votes one number - an outlier's brush with a warrior the pack
    // never met must not route the army through the shared bus.
    val lonelyCentroid = unit.squad.map(_.centroidGround).getOrElse(unit.pixel)
    // Reinforcement en route (owner order): a far hull is travelling,
    // not forming - tick the shared latch once per frame here; the
    // fight snapshot only peeks it (rule 11), so the legs and the duel
    // kernel never disagree about who walks. Squadless releases: the
    // own-pixel anchor reads zero distance, exactly the no-pack release.
    Tactic.Squads.Decisions.Reinforcement.held(
      unit.id,
      squadless = unit.squad.isEmpty,
      unit.pixelDistanceCenter(lonelyCentroid) * Maff.inv32)
    // Sunken shadow (owner order): the sightless weak votes below fire
    // only with a live Sunken Colony inside fifteen tiles of the hull -
    // without one there is nothing to retreat from and the line marches
    // instead of sitting home blind. Morphing colonies count: a colony
    // about to finish is the threat. Computed once here so both votes
    // below read the same number.
    val nearestSunkenTiles = Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && Zerg.SunkenColony(e)))(
      unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    // Past the middle (owner order): a hull further from our main than
    // the middle choke sits has pushed past the point of no return.
    // Computed once here so both votes below read the same number; no
    // landmark means never past it, never a vote off a rumor.
    val pastMidChoke = (for {
      main <- Information.Geography.Bases.main.map(_.heart)
      choke <- Information.Geography.Chokes.middleChoke
    } yield Tactic.Squads.Decisions.PvPMidWithdraw.pastChoke(
      unit.tile.groundTiles(main).toDouble,
      choke.pixelCenter.tile.groundTiles(main).toDouble)).getOrElse(false)
    // Clear-skies eval (owner order): no live armed enemy inside fifteen
    // tiles of the hull means nothing to run from - the eval reads max
    // so the release lets go the same frame instead of holding the
    // retreat into a death spiral at parity. Warriors and armed statics
    // count (a Sunken is armed); unpowered masonry never counts.
    val noArmedFoeNear = ! With.units.enemy.exists(e =>
      e.alive && e.likelyStillThere &&
        (e.unitClass.isWarrior || (e.unitClass.isStaticDefense && e.unitClass.canAttack)) &&
        unit.pixelDistanceEdge(e) * Maff.inv32 <= RetreatVerdict.evalClearTiles)
    // Quiet front (owner order, Crona scatter): against Zerg a hull with
    // nothing armed near neither votes nor obeys a retreat - computed
    // once here so the vote and the verdict below read the same ban.
    val quietFront = RetreatVerdict.quietFront(With.enemies.exists(_.isZerg), noArmedFoeNear)
    RetreatVerdict.update(
      unit.id,
      ! quietFront && (RetreatVerdict.shouldHold(
        unit.unitClass.isWarrior,
        Protoss.Reaver(unit),
        Protoss.Corsair(unit),
        unit.squadIntent.canFlee,
        Protoss.HighTemplar(unit) && PsionicStorm.canCast(unit),
        unit.agent.shouldFight,
        unit.totalHealth,
        expeditionScore,
        marchUnit.nearestArmedTiles,
        facts.proxyRush,
        MacroFacts.enemyHardCounterKnown,
        // Lonely pack (owner order, Steamhammer mass retreat): no live
        // visible enemy ground warrior inside twenty tiles of the pack
        // centroid means nothing to withdraw from - fog memories and
        // fliers never count, so one hull's ghost never routes the army
        // through the shared bus. Same read on both arms, or the arms
        // disagree about whose ghost it is.
        Maff.minBy(With.units.enemy.view.filter(e =>
          e.alive && e.visible && e.unitClass.isWarrior && ! e.unitClass.isFlyer))(
          _.pixelDistanceCenter(lonelyCentroid))
          .map(e => lonelyCentroid.pixelDistance(e.pixel) * Maff.inv32).getOrElse(Double.PositiveInfinity),
        pressSlowlot,
        // No-contact bar (owner order): no visible enemy unit inside
        // fifteen ground tiles of the hull means nothing to retreat
        // from - back-line dragoons never route while the army fights
        // ahead. Same read on both arms. Ground path, not air; fog
        // ghosts and masonry never count.
        Maff.minBy(With.units.enemy.view.filter(e =>
          e.alive && e.visible && ! e.unitClass.isBuilding))(
          e => unit.pixelDistanceTravelling(e.pixel))
          .map(e => unit.pixelDistanceTravelling(e.pixel) * Maff.inv32).getOrElse(Double.PositiveInfinity),
        // Early-cannon hold (owner order, PvP): before nine minutes with
        // Dragoons out and a known Cannon the line holds - fresh hulls
        // chew, only holed ones route, never under the wall mission.
        // Same read on both arms.
        With.enemies.exists(_.isProtoss),
        With.units.ours.count(o => o.alive && Protoss.Dragoon(o)),
        With.frame,
        With.unitsShown.allEnemies(Protoss.PhotonCannon) > 0,
        Maff.max(With.units.ours.view.filter(o => o.alive && Protoss.Dragoon(o)).map(_.shieldWound)).getOrElse(0),
        Micro.Targeting.ProtossWallIn.active()) ||
        // PvZ handful retreats to the natural choke: below ten hulls and
        // two hundred skim the line falls back and receives the wave
        // there instead of trading in the open. Corsairs never fall back
        // with the line (owner order, Steamhammer flap). Same gate on
        // both arms.
        // A weak handful holds home outright, enemy sighted or not:
        // marching blind out of the base donates the wave before it
        // arrives, and no consensus outranks the empty roster - only
        // recovery releases it. Ladder homes only: UMS duels are always
        // joined, never judged.
        // A weak dragoon-less handful retreats outright (owner order):
        // at most one Dragoon, below one-ninety skim and a dozen
        // warriors the line walks home instead of trading in the open -
        // unless it already stands at home, where it defends. Same
        // census and the same home leg on both arms.
        // The armed-foe retreat above keeps its own twelve-tile gate -
        // a handful facing real fangs still falls back, Sunkens or not.
        // The sightless votes below read the shadow computed above.
        ! With.umsMode && ! Protoss.Corsair(unit) && (Tactic.Squads.Decisions.NaturalChokeRetreat.shouldRetreat(
          With.enemies.exists(_.isZerg),
          With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
          facts.armyUnitsScore,
          marchUnit.nearestArmedTiles) ||
          Tactic.Squads.Decisions.NaturalChokeRetreat.shouldHoldHome(
            With.enemies.exists(_.isZerg),
            With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
            facts.armyUnitsScore,
            nearestSunkenTiles) ||
          Tactic.Squads.Decisions.PvZWeakRetreat.shouldRetreat(
            With.enemies.exists(_.isZerg),
            With.units.ours.count(u => u.alive && Protoss.Dragoon(u)),
            With.battles.globalAttack.us.skimStrengthUnits,
            With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
            Maff.min(With.units.ours.view.filter(o => o.alive && o.unitClass.isBuilding).map(b => unit.tile.groundTiles(b.tile)))
              .map(_.toDouble).getOrElse(Double.PositiveInfinity),
            nearestSunkenTiles) ||
          // Forced weak retreat (owner order, PvZ): below ten hulls at
          // or below one-seventy global with a halved-or-worse local
          // duel the line walks home, no questions asked - no sunken
          // shadow, no home gate, no dragoon census. Same census and
          // the same local skim as the technique arm.
          Tactic.Squads.Decisions.PvZWeakRetreat.shouldForceRetreat(
            With.enemies.exists(_.isZerg),
            With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
            facts.armyUnitsScore,
            unit.combatEval() * 100.0) ||
          // PvP handful past the middle (owner order): at most twelve
          // hulls at or below one-forty skim walk home instead of
          // donating past the middle choke. Same census and the same
          // past-mid read on both arms.
          Tactic.Squads.Decisions.PvPMidWithdraw.shouldWithdraw(
            With.enemies.exists(_.isProtoss),
            With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
            facts.armyUnitsScore,
            pastMidChoke))) &&
        // PvP proxy defense owns both verdict arms: with few hulls home
        // and an enemy ground army already inside, neither phase walks
        // the line home - the march and the technique read the same gate.
        ! Micro.Actions.Combat.Decisioning.Skirmish.NoRetreat.proxyDefense() &&
        // Escorted pack never votes to walk home (owner order, Steamhammer
        // mass retreat): two Dark Templar plus a ninety-strong backbone
        // with no enemy Observer answer everything on the ground, so no
        // hull's vote may route the army through the shared bus.
        ! Micro.Actions.Combat.Decisioning.Skirmish.NoRetreat.dtEscort(
          unit,
          With.enemies.exists(_.isProtoss),
          With.units.ours.count(u => u.alive && Protoss.DarkTemplar(u)),
          With.battles.globalAttack.us.skimStrengthUnits,
          With.units.enemy.exists(e => e.alive && Protoss.Observer(e))) &&
        // Forbidden retreat owns them too: an enemy on or past our
        // natural choke with our hull inside dueling range fights where
        // it stands instead of walking home through the enemy.
        ! Micro.Actions.Combat.Decisioning.Skirmish.NoRetreat.retreatForbidden(unit) &&
        ! RetreatVerdict.suppressUmsOpening(With.umsMode, With.frame),
      With.frame,
      toArmy = ! duelFallbackSolo,
      // Same release read as the technique arm above: one advantage
      // number for both voters, or the hysteresis itself flaps. Clear
      // skies read max (owner order): no live armed enemy inside
      // fifteen tiles of the hull means nothing to run from, so the
      // release lets go the same frame instead of holding the retreat
      // into a death spiral at parity. Local since the f8241 flap:
      // a recovered global never turns a locally outgunned hull back
      // into its fight; the road home gates the hold beside it.
      advantageRatio = RetreatVerdict.advantageOrMax(
        unit.combatEval(),
        noArmedFoeNear),
      distMainTiles = RetreatHome.distMainTiles(unit))
    // An overwhelming line marches instead of going home: the same
    // release that frees the technique owns the march, or the two
    // phases split the frame between home and the duel. Corsairs never
    // march home on an army verdict (owner order, Steamhammer flap):
    // only their own flee owns their feet.
    // F3: the guard and the token read ONE vintage - the token mints
    // beside this read, never re-read at the label, so a bus tick
    // between the two can never throw or split the frame.
    val armyRetreat = RetreatVerdict.heldArmy(With.frame)
    val retreatToken = RetreatVerdict.token(With.frame)
    val exemptRetreat = Protoss.Corsair(unit) ||
      ClusterPosture.overrulesRetreat(squad.battlePosture, facts.armyUnitsScore) ||
      // Quiet front obeys nothing (owner order, Crona scatter): a hull
      // with nothing armed near owns its feet - the army bus may route
      // the hulls in contact, never the stragglers far from the grind.
      quietFront ||
      // Slowlot press (owner order, DragZeal): a pressing dragoon never
      // sees the army retreat - the squad may walk home without it.
      pressSlowlot
    // Personal retreat follows the technique latch (owner order, BetaStar
    // split): while the duel walks its own way out, the march holds
    // position instead of marching a slot through the fight - no slots
    // while fighting, dress owns the handback. Same exemptions as the
    // army vote, so pressing dragoons and corsairs keep today's feet.
    val verdictRetreat = (armyRetreat || unit.agent.combat.techniqueRetreating) && ! exemptRetreat
    // Stage 2 motion verdict: tick the desired owner from the fresh duel
    // and dressing scans. The gates read the latched side instead of
    // re-deriving their own; the legs always march, the technique duels
    // through its own orders. Upgrades preempt sharp (contact answers
    // the same frame the march sees it), downgrades wait out the
    // release, so a one-frame target flicker never marches the duel
    // out of the map.
    // CatchUp DISABLED (owner order 2026-12-10: the Attack/CatchUp
    // flap milled every duel it touched): every hull reads its own
    // duel, no forced march-through - far duels duel instead of
    // marching home. See MarchGates for the doctrinal risk on record.
    val catchUpFullSpeed = false
    // Drill pins the verdict (owner order, extraordinary formation):
    // while the squad drills every warrior dresses - even sight-only or
    // momentarily blind. Per-unit visibility flickers at sight range and
    // would otherwise flap Dress/Duel every few frames, wedging the
    // latch on Duel and marching the duel out of the map. Contact hulls
    // rally home through the outlier leg below; the verdict still holds
    // the line. Eyes keep their jobs.
    val drilling = unit.unitClass.isWarrior && ! unit.flying && ! Protoss.DarkTemplar(unit) &&
      unit.squad.exists(s => SquadState.update(s, With.frame) == SquadState.FormationPending)
    // Contact release (owner order, 4+3Zeal): a dressed line that meets
    // the enemy stops dressing - the duel owns contact frames (its own
    // reach plus the contact band, same vintage the technique reads)
    // instead of posing through them while the march walks the line
    // home and back.
    val foeNearContact = unit.matchups.enemies.exists(e =>
      e.alive && e.visible && e.unitClass.isWarrior && unit.canAttack(e, EngageAdvance.contactDuelTiles))
    val wanted = MotionVerdict.desired(verdictRetreat, marchUnit.hasDuel && ! catchUpFullSpeed, MarchOrders.farWaitHolding(unit) || MarchOrders.assemblyHolding(unit) || drilling, foeNearContact)
    MotionVerdict.update(unit.id, wanted, With.frame)
    val verdictDuel = MotionVerdict.held(unit.id, With.frame) == MotionVerdict.Duel
    val latched = marchUnit.copy(verdictRetreat = verdictRetreat, verdictDuel = verdictDuel)
    // Rejoin first (owner order, Steamhammer f6423): a fresh hull
    // still past the cohesion band walks the median anchor before
    // any homeward answer - reinforcements marching home on the
    // retreat verdict split the army they were sent to join. One
    // kernel row decides both this arm and the march legs below.
    val rallyAnchor = PackCohesion.recallDestination(squad, unit)
    val rejoinFirst = PackCohesion.shouldRejoin(
      retreating = verdictRetreat,
      inSlot = unit.stationEngage.exists(station => unit.pixelDistanceCenter(station) * Maff.inv32 <= PackCohesion.slotExemptTiles),
      distCentroidTiles = unit.pixelDistanceCenter(rallyAnchor) * Maff.inv32,
      nearestMateTiles = squad.units.view.filter(o => o != unit && o.alive && o.unitClass.isWarrior)
        .map(o => unit.tileDistanceCenter(o.pixel)).reduceOption(_ min _)
        .getOrElse(Double.PositiveInfinity),
      localAdvantage = unit.combatEval() * 100.0,
      hasTargetInRange = unit.matchups.targetsInRange.nonEmpty)
    // FixRetreat override (owner order): a land hull walking a
    // retreat past three tiles from its nearest land friend is
    // misrouted - its road leads through the enemy it fled (a
    // High Templar died walking straight into the army that
    // found it). Latched back to that friend until inside one
    // tile. Fliers never read it: their roads pass over armies
    // by right. Scoped to retreat walks: march goals keep theirs.
    val nearestFriend = if (unit.flying) None else
      Maff.minBy(squad.units.view.filter(o => o != unit && o.alive && ! o.flying))(
        o => unit.pixelDistanceCenter(o.pixel))
        .map(friend => (friend.pixel, unit.pixelDistanceCenter(friend.pixel) * Maff.inv32))
    val fixReturn = nearestFriend.filter { case (_, dist) => holdReturn(unit.id, dist) }.map(_._1)
    // Distant recall (owner order, BetaStar drift): a small healthy force
    // far from home walks the main instead of milling out there. Dying
    // hulls keep their flee, scouts keep their mission, solo blades keep
    // their hunts and corsairs keep their hunt; baseless maps have
    // nowhere to walk. March-owned feet only: the duel still owns
    // contact frames through its own orders.
    val mainHeart = Information.Geography.Bases.main.map(_.heart)
    val farHome = ! With.umsMode && unit.unitClass.isWarrior && unit.canMove && ! unit.agent.isScout &&
      ! Protoss.Corsair(unit) && ! Protoss.DarkTemplar(unit) && mainHeart.isDefined &&
      DistantRecall.shouldRecall(
        With.units.ours.count(o => o.alive && o.unitClass.isWarrior),
        unit.tile.groundTiles(mainHeart.get).toDouble,
        unit.totalHealth)
    val (terminus, marchLabel, recalling) = MarchGates.select(facts, latched) match {
      // A lone hull kites better from a set line than from a march: at
      // five tiles outside gun reach it dresses and waits instead of
      // walking into the enemy corner, where there is nowhere left to
      // kite to. Same gate as the dressed far-wait, same creep.
      case Some(MarchLabel.LoneMarch) if MarchOrders.farWaitHolding(unit) => (MarchLegs.farCreepPixel(unit), MarchLabel.WaitingForPack, false)
      case Some(label) => (squad.vicinity, label, false)
      case None if verdictRetreat && armyRetreat && retreatToken.isDefined =>
        // Retreat outranks every formation rule below: the verdict already
        // sent this hull home, so no gate and no leg gets asked - the line
        // to the Guard slot is the whole order for this frame. A forbidden
        // retreat (strong and clear, or proxy answered, unless dying)
        // falls through to the legs instead, so the line marches instead
        // of milling home. The token minted beside armyRetreat above:
        // this arm never re-reads the bus, so the label cannot throw.
        // FixRetreat first (owner order): an isolated hull turns
        // back to its nearest land friend before any homeward or
        // median answer - nearest friend is the shortest road
        // that does not cross the enemy.
        if (fixReturn.isDefined) (fixReturn.get, MarchLabel.RallyingToPack, false)
        // Rejoin first (owner order, Steamhammer f6423): past the
        // cohesion band the hull walks the median anchor, not home -
        // the retreat owns hulls that are with the army, never the
        // reinforcements still walking to it.
        else if (rejoinFirst) (rallyAnchor, MarchLabel.RallyingToPack, false)
        else (MarchHome.getReturn(unit, squad, defaultReturn), MarchLabel.Retreating(retreatToken.get), false)
      case None if verdictRetreat =>
        // Personal retreat holds (owner order, BetaStar split): the duel
        // walks its own way out while the army fights on - the march
        // holds position instead of marching a slot through the fight.
        // Never a slot while fighting; dress owns the handback. No token
        // mints here: only the army verdict designates home.
        // FixRetreat still overrides the hold (owner order): an
        // isolated hull standing alone among enemies walks back to
        // its nearest land friend instead of waiting in place.
        fixReturn match {
          case Some(friend) => (friend, MarchLabel.RallyingToPack, false)
          case None         => (unit.pixel, MarchLabel.WaitingForPack, false)
        }
      case None if farHome && mainHeart.isDefined && ! rejoinFirst && fixReturn.isEmpty =>
        // A lost healthy hull walks the main outright - no slots, no
        // dress, no advance while fifty-plus tiles out with a small
        // army. The duel still owns contact frames; the march owns the
        // road home.
        (mainHeart.get.center.walkablePixel, MarchLabel.MarchingHome, false)
      case None =>
        val finalTravel = getTravel(unit, squad, defaultReturn)
        MarchLegs.marchLegs(squad, unit, facts, meanDistToGoalTiles, finalTravel, suicide, verdictRetreat)
    }
    // Far-walk continuation (owner order, Crona march/rush flap): with
    // no visible land warrior inside fifteen tiles, a hull already
    // walking at a far goal keeps its standing BW order - the march
    // adopts the standing target instead of trading destinations with
    // the rush brain every frame (acceleration reset, stop-start
    // crawl). Fresh eyes only, like the dress skip above: fog ghosts
    // never break a cruise, contact and the duel still own real danger
    // through their own live reads. The buses above stay fresh; only
    // the issued goal cruises. Retreats, stands, arrivals, near foes
    // and stuck hulls never cruise.
    // Same live reads as the rush brain below, or the two writers
    // disagree about who owns the walk.
    val cruising = FarWalkContinue.continues(
      moving        = unit.pixel != unit.previousPixel(2),
      orderIsMove   = unit.order == Orders.Move,
      orderGoalFar  = unit.orderTargetPixel.exists(t =>
        FarWalkContinue.goalIsFar(unit.pixelDistanceCenter(t) * Maff.inv32)),
      noLandFoeNear = ! unit.matchups.enemies.exists(e =>
        e.alive && e.visible && e.unitClass.isWarrior && ! e.unitClass.isFlyer &&
          unit.pixelDistanceEdge(e) * Maff.inv32 <= FarWalkContinue.foeHorizonTiles),
      stuck         = unit.seeminglyStuck,
      retreating    = verdictRetreat)
    val cruised = if (cruising) unit.orderTargetPixel.getOrElse(terminus) else terminus
    // Stage 2 motion audit: the desired owner, the latched verdict the
    // technique obeys, and what the march actually ordered. The change-only
    // probe keeps quiet maps quiet; want-vs-held disagreements inside the
    // release are the flicker the bus absorbs. Duels own no march label:
    // the legs always march, the technique duels through its own orders -
    // so have=Duel never appears and want=Duel against have=Advance is
    // the healthy split, not a flap.
    val actual = marchLabel match {
      case _: MarchLabel.Retreating => MotionVerdict.Withdraw
      case MarchLabel.WaitingForPack => MotionVerdict.Dress
      case _                        => MotionVerdict.Advance
    }
    // L1 rivalry tripwire: the march retreats a held duel - the line walks
    // the fight out of the map. (Was compared against the mapped motion
    // verdict, which can never equal a march label - the tripwire never
    // fired. It reads the march label now, as intended.)
    if (MarchLabel.isRetreating(marchLabel) && MotionVerdict.held(unit.id, With.frame) == MotionVerdict.Duel) {
      Debugging.MotionMismatch.bumpMarch(unit.id, unit.unitClass.toString, With.frame)
    }

    Debugging.Probe.note("Motion", unit.id, s"want=${wanted.label} have=${actual.label} held=${MotionVerdict.held(unit.id, With.frame).label}")
    (cruised, marchLabel, recalling)
  }

  /**
   * Posture marching (one predicate for the send and the travel legs):
   * an attacking cluster walks at the goal and a regrouping one dresses
   * out to it - both move without consensus, and the legs stay inert
   * without it, so the column walks instead of dancing. Squads without
   * a posture keep the consensus gate untouched.
   */
  private[Squads] def postureMarches(squad: Squad): Boolean =
    squad.battlePosture.exists(p => ClusterPosture.advances(p) || p == ClusterPosture.Regroup)

  private def getTravel(unit: FriendlyUnitInfo, squad: Squad, defaultReturn: Option[Pixel] = None): Pixel =
    ?(squad.hasGround, None, Some(squad.vicinity))
      .orElse(
        squad
          .formations
          .headOption
          .find(_.placements.contains(unit))
          .map(_.placements(unit))
          // No slots while dueling (owner order, BetaStar dress/attack
          // flap): a hull with a live victim inside two tiles of its
          // slot keeps the duel instead of dressing sideways into it -
          // the rank still forms around victimless hulls, which arrive
          // as before.
          .filter(slot => ! SlotDiscipline.holdsNearSlot(
            unit.pixelDistanceCenter(slot) * Maff.inv32,
            unit.agent.toAttack.exists(_.alive))))
      // Hold-at-anchor (owner order): a HoldLine cluster walks its
      // named deploy ground, never the forward vicinity - holding
      // where the mode points is how weak lines ended up
      // mid-map (BetaStar 50/47 walk-out). Formation slots above
      // still outrank it for slotted hulls.
      .orElse(?(squad.battlePosture.contains(ClusterPosture.HoldLine), squad.holdAnchor, None))
      // Attack goal outranks consensus (owner order): an attack squad
      // committed to a forward objective walks there steadily instead
      // of milling home on a lost vote - the duel owns contact frames,
      // the march owns the road. Retreats, suicides and drills keep
      // their own branches above, so the vote still owns those.
      .getOrElse(?(squad.fightConsensus || postureMarches(squad) || squad.advancesToGoal, squad.vicinity, MarchHome.getReturn(unit, squad, defaultReturn)))
}
