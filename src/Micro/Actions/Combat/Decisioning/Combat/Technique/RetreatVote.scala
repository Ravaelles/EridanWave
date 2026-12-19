package Micro.Actions.Combat.Decisioning.Combat.Technique

import Lifecycle.With
import Macro.Facts.MacroFacts
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Skirmish.NoRetreat
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import Micro.Actions.Combat.Spells.Protoss.PsionicStorm
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.{NaturalChokeRetreat, PvPMidWithdraw, RetreatHome, RetreatVerdict}

/**
 * Retreat vote (owner order): ticks the shared RetreatVerdict bus with
 * frame-fresh inputs and obeys the held verdict. The raw inputs match
 * the old arm one for one; the only behavior change is the hold - a
 * verdict that flickered fight for a frame or two no longer flips the
 * technique out from under the retreat. CombatTechniques feeds it the
 * skim inputs it already computed; the bus owns the memory (DIP).
 */
object RetreatVote {

  def tick(
    unit: FriendlyUnitInfo,
    unitsScore: Double,
    expeditionScore: Double,
    nearestArmedTiles: Double,
    proxyRush: Boolean,
    hardCounterKnown: Boolean): Unit = {
      // Second verdict reader (step 2): the technique ticks the shared bus
      // with frame-fresh inputs and obeys the held verdict. The raw inputs
      // match the old arm one for one; the only behavior change is the hold
      // - a verdict that flickered fight for a frame or two, or a march
      // tick still arriving on the last frame's news, no longer flips the
      // technique out from under the retreat.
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
      // Sunken shadow (owner order): the sightless walk-home below fires
      // only with a live Sunken Colony inside fifteen tiles of the hull -
      // same read as the march arm, or the arms disagree about whose
      // shadow it is.
      val nearestSunkenTiles = Maff.minBy(With.units.enemy.view.filter(e =>
        e.alive && e.likelyStillThere && Zerg.SunkenColony(e)))(
        unit.pixelDistanceEdge(_))
        .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
      // Clear-skies eval (owner order): no live armed enemy inside fifteen
      // tiles of the hull means nothing to run from - same read as the
      // march arm, or the release itself flaps between the phases.
      // Warriors and armed statics count; unpowered masonry never does.
      val noArmedFoeNear = ! With.units.enemy.exists(e =>
        e.alive && e.likelyStillThere &&
          (e.unitClass.isWarrior || (e.unitClass.isStaticDefense && e.unitClass.canAttack)) &&
          unit.pixelDistanceEdge(e) * Maff.inv32 <= RetreatVerdict.evalClearTiles)
      // Quiet front (owner order, Crona scatter): same ban as the march
      // arm - a hull with nothing armed near neither votes nor obeys.
      val quietFront = RetreatVerdict.quietFront(With.enemies.exists(_.isZerg), noArmedFoeNear)
      // Past the middle (owner order): same read as the march arm - a
      // hull further from our main than the middle choke sits has
      // pushed past the point of no return. Computed once here so the
      // vote below reads the same number; no landmark means never past.
      val pastMidChoke = (for {
        main <- Information.Geography.Bases.main.map(_.heart)
        choke <- Information.Geography.Chokes.middleChoke
      } yield PvPMidWithdraw.pastChoke(
        unit.tile.groundTiles(main).toDouble,
        choke.pixelCenter.tile.groundTiles(main).toDouble)).getOrElse(false)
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
          nearestArmedTiles,
          proxyRush,
          hardCounterKnown,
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
          // Slowlot press (owner order, DragZeal): dragoons never hold a
          // retreat against slowlots alone - same kernel the sim vote
          // reads, so the bus never opens what the duel already owns.
          NoRetreat.dragoonPressesSlowlot(unit),
          // No-contact bar (owner order): no visible enemy unit inside
          // fifteen ground tiles of the hull means nothing to retreat
          // from - back-line dragoons never route while the army fights
          // ahead. Same read as the march arm above. Ground path, not
          // air; fog ghosts and masonry never count.
          Maff.minBy(With.units.enemy.view.filter(e =>
            e.alive && e.visible && ! e.unitClass.isBuilding))(
            e => unit.pixelDistanceTravelling(e.pixel))
            .map(e => unit.pixelDistanceTravelling(e.pixel) * Maff.inv32).getOrElse(Double.PositiveInfinity),
          // Early-cannon hold (owner order, PvP): before nine minutes with
          // Dragoons out and a known Cannon the line holds - fresh hulls
          // chew, only holed ones route, never under the wall mission.
          // Same read as the march arm above.
          With.enemies.exists(_.isProtoss),
          With.units.ours.count(o => o.alive && Protoss.Dragoon(o)),
          With.frame,
          With.unitsShown.allEnemies(Protoss.PhotonCannon) > 0,
          Maff.max(With.units.ours.view.filter(o => o.alive && Protoss.Dragoon(o)).map(_.shieldWound)).getOrElse(0),
          Micro.Targeting.ProtossWallIn.active()) ||
          // PvZ handful retreats to the natural choke: below ten hulls and
          // two hundred skim the line falls back and receives the wave
          // there instead of trading in the open. Corsairs never fall
          // back with the line (owner order, Steamhammer flap): only
          // their own flee owns their feet. Same gate on both arms.
          // A weak dragoon-less handful retreats outright (owner order):
          // at most one Dragoon, below one-ninety skim and a dozen
          // warriors the line walks home instead of trading in the open -
          // unless it already stands at home, where it defends. Same
          // census and the same home leg on both arms.
          // Ladder homes only: UMS duels are always joined, never judged.
          ! With.umsMode && ! Protoss.Corsair(unit) && (NaturalChokeRetreat.shouldRetreat(
            With.enemies.exists(_.isZerg),
            With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
            unitsScore,
            nearestArmedTiles) ||
            // F6 parity with the march arm: the weak handful holds home
            // under a Sunken shadow. Without this vote the technique
            // tick overwrote the march tick with false in the same
            // frame, so the held army verdict depended on tick order.
            // Same owner, same gate (owner order, Sprint-2 follow-up).
            NaturalChokeRetreat.shouldHoldHome(
              With.enemies.exists(_.isZerg),
              With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
              unitsScore,
              nearestSunkenTiles) ||
            Tactic.Squads.Decisions.PvZWeakRetreat.shouldRetreat(
              With.enemies.exists(_.isZerg),
              With.units.ours.count(u => u.alive && Protoss.Dragoon(u)),
              With.battles.globalAttack.us.skimStrengthUnits,
              With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
              Maff.min(With.units.ours.view.filter(o => o.alive && o.unitClass.isBuilding).map(b => unit.tile.groundTiles(b.tile)))
                .map(_.toDouble).getOrElse(Double.PositiveInfinity),
              nearestSunkenTiles) ||
            // Forced weak retreat (owner order, PvZ): below ten hulls
            // at or below one-seventy global with a halved-or-worse
            // local duel the line walks home, no questions asked. Same
            // census and the same local skim as the march arm, so
            // neither arm overwrites the other. F6 parity applies like
            // the gates above.
            Tactic.Squads.Decisions.PvZWeakRetreat.shouldForceRetreat(
              With.enemies.exists(_.isZerg),
              With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
              unitsScore,
              unit.combatEval() * 100.0) ||
            // PvP handful past the middle (owner order): same gate as
            // the march arm - at most twelve hulls at or below one-forty
            // skim walk home instead of donating past the middle choke.
            // F6 parity: without this vote the technique tick overwrote
            // the march tick with false in the same frame.
            PvPMidWithdraw.shouldWithdraw(
              With.enemies.exists(_.isProtoss),
              With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
              unitsScore,
              pastMidChoke)) ||
            // One hull fleeing routes the squad (owner order): a
            // personal Flee/Excuse votes the shared bus like every
            // other retreat read - same read as the march arm.
            unit.agent.combat.techniqueFleeing) &&
          // PvP proxy defense owns both verdict arms: with few hulls home
          // and an enemy ground army already inside, neither phase walks
          // the line home - the march and the technique read the same gate.
          ! NoRetreat.proxyDefense() &&
          // Escorted pack never votes to walk home (owner order,
          // Steamhammer mass retreat): two Dark Templar plus a
          // ninety-strong backbone with no enemy Observer answer
          // everything on the ground, so the shared bus stays quiet.
          ! NoRetreat.dtEscort(
            unit,
            With.enemies.exists(_.isProtoss),
            With.units.ours.count(u => u.alive && Protoss.DarkTemplar(u)),
            With.battles.globalAttack.us.skimStrengthUnits,
            With.units.enemy.exists(e => e.alive && Protoss.Observer(e))) &&
          // Forbidden retreat owns them too: an enemy on or past our
          // natural choke with our hull inside dueling range fights where
          // it stands instead of walking home through the enemy.
          ! NoRetreat.retreatForbidden(unit) &&
          ! RetreatVerdict.suppressUmsOpening(With.umsMode, With.frame),
        With.frame,
        toArmy = ! duelFallbackSolo,
        // Release hysteresis (owner order, BetaStar f18729, local since
        // the f8241 flap): same local skim ratio both arms read for the
        // overrule below (units, ~100 at parity) plus the road home, so
        // a held retreat lets go only into a +15% local edge or at home
        // - a recovered global never turns a locally outgunned hull back
        // into its fight. Clear skies read max instead: nothing to run
        // from, nothing to hold.
        advantageRatio = RetreatVerdict.advantageOrMax(
          unit.combatEval(),
          noArmedFoeNear),
        distMainTiles = RetreatHome.distMainTiles(unit),
        // Visible-contact gate (owner order): no live enemy inside
        // twenty tiles, this tick neither enters nor sustains a
        // retreat - fog memories cannot hold the bus. Same read as
        // the march arm below, or the arms disagree about contact.
        nearestVisibleEnemyTiles = RetreatHome.nearestVisibleEnemyTiles(unit))
  }
}
