package starengine

import ProxyBwapi.Races.Protoss
import Tactic.Squads.Decisions._
import Utilities.Latches
import org.scalatest.funsuite.AnyFunSuite

/**
 * Catch-up march, KILLED (owner order 2026-12-10: the Attack/CatchUp
 * flap milled every duel it touched - no hull sprints at the pack
 * through the march while the duel owns the frame). The pilot below
 * drives the shipped kernels with engine-measured numbers to prove
 * the new shape holds: with the gate gone, a far assigned target
 * owns the march through the duel verdict - held Duel every frame, no
 * sprint, no dance between owners. The old BetaStar bill (mates
 * arriving together dancing on far targets) is the accepted risk on
 * record; the recall horizon owns parts of it now.
 */
class CatchUpMarchScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.PvP.name + StarEngineTags.Targeting.name) }

  private class TrailerPilot(
    id: Int,
    goal: (Double, Double),
    alpha: Seq[Body]) extends Pilot {

    var catchUps: Int = 0
    var advances: Int = 0
    var duels: Int = 0
    var duelsWhileTrailing: Int = 0

    override def direct(me: Body, world: World): Directive = {
      val foeSet = world.foes.filter(_.alive)
      val mates = world.ours.filter(m => m != me && m.alive)
      val alphaLive = alpha.filter(_.alive)
      val anchor = alphaLive.flatMap(a =>
        foeSet.filterNot(_.kind.isFlyer).sortBy(a.dist).headOption).sortBy(me.dist).headOption
      val alphaCentroid = (
        alphaLive.map(_.x).sum / alphaLive.size.max(1),
        alphaLive.map(_.y).sum / alphaLive.size.max(1))
      val behindTiles = anchor.map(g =>
        me.dist(g) / 32.0 - Math.hypot(alphaCentroid._1 - g.x, alphaCentroid._2 - g.y) / 32.0)
        .getOrElse(Double.NegativeInfinity)
      val nearestArmedTiles = foeSet.filter(f => f.damageAgainst(me) > 0).map(me.dist(_) / 32.0)
        .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
      val gapTiles = foeSet.filter(_.kind.isWarrior).map(me.dist(_) / 32.0)
        .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)

      val verdictRetreat = RetreatVerdict.shouldHold(
        isWarrior = true,
        isReaver = false,
        isCorsair = me.kind == Protoss.Corsair,
        canFlee = true,
        stormHold = false,
        shouldFight = true,
        totalHp = me.hp.toInt,
        unitsScore = 500.0,
        nearestArmedTiles = nearestArmedTiles,
        proxyRush = false,
        hardCounterKnown = false,
        nearestEnemyWarriorTiles = gapTiles)
      // A far assigned target, like the production Target hands the
      // march: hittable nowhere near, but owned by the squad. No
      // catch-up sprint anymore: the duel verdict owns the frame, so
      // the trailer duels its far target all the way in instead of
      // dancing between owners.
      val hasDuel = true
      val contact = foeSet.exists(f => me.canHit(f) && me.dist(f) <= me.rangeAgainst(f)) || world.underAttack(me)
      val desired = MotionVerdict.desired(verdictRetreat, hasDuel, dressing = false, inContact = contact)
      MotionVerdict.update(id, desired, world.frame)
      val heldNow = MotionVerdict.held(id, world.frame)
      if (heldNow == MotionVerdict.Advance) advances += 1
      else if (heldNow == MotionVerdict.Duel) {
        duels += 1
        if (behindTiles > CatchUpMarch.behindExitTiles) duelsWhileTrailing += 1
      }

      val facts = MarchFacts(
        enemyIsTerran = false,
        enemyIsProtoss = true,
        enemyHasTanks = false,
        enemyHasVultures = false,
        enemyDragoonSeen = true,
        bankedMinerals = 0,
        armyStrength = 200.0,
        armyUnitsScore = 500.0,
        supplyUsed = 0,
        proxyRush = false,
        home = None,
        catchUpAnchor = None,
        alphaAnchorTiles = Double.PositiveInfinity)
      val marchUnit = MarchUnit(
        unitId = id,
        isDarkTemplar = false,
        isCorsair = false,
        isDragoon = true,
        isHighTemplar = false,
        isWarrior = true,
        isLoadedShuttle = false,
        isSuicide = false,
        shouldFight = true,
        verdictRetreat = verdictRetreat,
        verdictDuel = heldNow == MotionVerdict.Duel,
        hasDuel = hasDuel,
        nearestWarriorTiles = mates.map(me.dist(_) / 32.0).reduceOption(_ min _),
        distHomeTiles = None,
        nearestArmedTiles = nearestArmedTiles,
        nearestStaticTiles = None,
        nearestVisibleArmedTiles = nearestArmedTiles,
        behindAlphaTiles = behindTiles,
        hasContact = contact)
      if (MarchGates.select(facts, marchUnit).contains(MarchLabel.CatchUp)) catchUps += 1

      if (heldNow == MotionVerdict.Advance) MoveTo(goal._1, goal._2)
      else foeSet.sortBy(me.dist).headOption.map(Chase).getOrElse(MoveTo(goal._1, goal._2))
    }
  }

  private def runJoin(frames: Int = 1500): (Body, TrailerPilot) = {
    val foes = Seq(
      new Body(Protoss.Dragoon, -60.0, 0.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 60.0, 0.0, Protoss.Dragoon.maxTotalHealth))
    foes.foreach(_.passive = true)
    val alpha = Seq(
      new Body(Protoss.Dragoon, -40.0, -120.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 0.0, -120.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 40.0, -120.0, Protoss.Dragoon.maxTotalHealth))
    alpha.foreach(_.passive = true)
    val trailer = new Body(Protoss.Dragoon, 0.0, -800.0, Protoss.Dragoon.maxTotalHealth)
    val mate = new Body(Protoss.Dragoon, 50.0, -800.0, Protoss.Dragoon.maxTotalHealth)
    Latches.resetAll()
    val trailerPilot = new TrailerPilot(31, (0.0, 100.0), alpha)
    val matePilot = new TrailerPilot(32, (0.0, 100.0), alpha)
    val pilots: Map[Body, Pilot] = Map(
      trailer -> trailerPilot,
      mate -> matePilot) ++
      alpha.map(_ -> new Pilots.Hold) ++
      foes.map(_ -> new Pilots.Hold)
    val world = new World(Seq(trailer, mate) ++ alpha, foes, pilots, Seq.empty)
    var f = 0
    while (f < frames && trailer.alive) { world.step(); f += 1 }
    (trailer, trailerPilot)
  }

  test("no sprint without the gate: a far duel owns the joining frames") {
    val (trailer, pilot) = runJoin()
    val goalDist = Math.hypot(trailer.x - 0.0, trailer.y - 100.0)
    println(s"DIAG no-sprint alive=${trailer.alive} catchUps=${pilot.catchUps} advances=${pilot.advances} duels=${pilot.duels} trailDuels=${pilot.duelsWhileTrailing} goalDist=${goalDist.toInt}px")
    assert(pilot.catchUps == 0, "the dead gate fired - CatchUp is off everywhere")
    assert(pilot.advances == 0, "the verdict read Advance on a joining march - the duel owns these frames now")
    assert(pilot.duels > 0, "the duel never owned the joining frames")
    assert(pilot.duelsWhileTrailing > 0, "no far duel on the way in - nothing proven about the accepted dance")
    assert(trailer.alive, "the reinforcement died joining with clear skies")
  }
}
