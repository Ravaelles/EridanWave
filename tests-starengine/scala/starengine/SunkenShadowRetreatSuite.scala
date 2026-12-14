package starengine

import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitClasses.UnitClass
import Tactic.Squads.Decisions.{NaturalChokeRetreat, PvZWeakRetreat, RetreatVerdict}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Sunken-shadow retreat (owner order, Crona f20739 spiral): a weak PvZ
 * handful retreats only under a live Sunken shadow - without one there
 * is nothing to retreat from, so the line marches instead of sitting
 * home blind. And with no armed enemy near at all the eval reads max,
 * so a held retreat lets go the same frame instead of locking into a
 * death spiral at parity. Pilots call the shipped kernels with
 * engine-measured distances and obey the shipped bus; the engine owns
 * the loop only. Sunkens hold still and never shoot, so nobody dies
 * and every assertion is about the vote, never about micro.
 */
class SunkenShadowRetreatSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Retreat.name + StarEngineTags.Static.name) }

  private val home = (0.0, 900.0)
  private val starts = Seq((-150.0, 500.0), (-50.0, 500.0), (50.0, 500.0), (150.0, 500.0))
  private val kinds = Seq(Protoss.Dragoon, Protoss.Zealot, Protoss.Zealot, Protoss.Zealot)

  /** Weak backbone skim: below both handful bars by construction. */
  private val weakSkim = 100.0

  /** One hull voting the shipped weak gates off engine-measured reads. */
  private class ShadowPilot(key: Int, sunkens: Seq[Body]) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val warriors = world.ours.count(_.alive)
      val dragoons = world.ours.count(o => o.alive && o.kind == Protoss.Dragoon)
      val homeTiles = Math.hypot(me.x - home._1, me.y - home._2) / 32.0
      val sunkenTiles = sunkens.view.filter(_.alive).map(me.dist(_) / 32.0).reduceOption(_ min _)
        .getOrElse(Double.PositiveInfinity)
      // Quiet front (owner order): nothing armed near means no vote -
      // warriors and armed statics count, unpowered masonry never does.
      // Same ban the production bus reads, same fifteen tiles.
      val noArmedFoeNear = ! world.foes.exists(f =>
        f.alive && (f.kind.isWarrior || (f.kind.isStaticDefense && f.kind.canAttack)) &&
          me.dist(f) <= RetreatVerdict.evalClearTiles * 32.0)
      val quiet = RetreatVerdict.quietFront(vsZerg = true, noArmedFoeNear)
      val raw = ! quiet && (NaturalChokeRetreat.shouldHoldHome(
        enemyIsZerg = true, ourWarriors = warriors, armyUnitsScore = weakSkim, nearestSunkenTiles = sunkenTiles) ||
        PvZWeakRetreat.shouldRetreat(
          enemyIsZerg = true, dragoons = dragoons, armyUnits = weakSkim, warriors = warriors,
          nearestHomeTiles = homeTiles, nearestSunkenTiles = sunkenTiles))
      // Clear-skies eval (shipped wiring): quiet reads max, contact the
      // raw skim - a raw global skim would hold the bus forever at
      // parity instead.
      val ratio = RetreatVerdict.advantageOrMax(0.8, noArmedFoeNear)
      RetreatVerdict.update(key, raw, world.frame, toArmy = true, advantageRatio = ratio)
      if (RetreatVerdict.heldArmy(world.frame)) MoveTo(home._1, home._2) else Hold
    }
  }

  private def run(sunkenXY: Seq[(Double, Double)], killFrame: Int, frames: Int, watch: Set[Int], foeKind: UnitClass = Zerg.SunkenColony): (Seq[Body], Seq[Body], Map[Int, Boolean]) = {
    RetreatVerdict.reset()
    val ours = starts.zip(kinds).map { case ((x, y), k) => new Body(k, x, y, k.maxTotalHealth) }
    val sunkens = sunkenXY.map { case (x, y) => new Body(foeKind, x, y, foeKind.maxTotalHealth) }
    val pilots: Map[Body, Pilot] = ours.zipWithIndex.map { case (b, i) => b -> new ShadowPilot(i, sunkens) }.toMap
    val world = new World(ours, sunkens,
      pilots ++ sunkens.map(_ -> new Pilots.Hold).toMap, Seq.empty)
    var heldAt = Map.empty[Int, Boolean]
    while (world.frame < frames && ours.exists(_.alive)) {
      if (world.frame == killFrame) sunkens.foreach(_.hp = 0.0)
      world.step()
      if (watch.contains(world.frame)) heldAt += world.frame -> RetreatVerdict.heldArmy(world.frame)
    }
    (ours, sunkens, heldAt)
  }

  private def distHome(o: Body): Double = Math.hypot(o.x - home._1, o.y - home._2)
  private def distStart(o: Body, i: Int): Double = Math.hypot(o.x - starts(i)._1, o.y - starts(i)._2)

  test("a weak handful retreats home under the Sunken shadow") {
    // Sunkens ten tiles out: the sightless gates fire, the bus holds,
    // the line walks home instead of trading. Hulls outrun the shadow
    // as they go, so the bus is read while still inside it - the walk
    // itself is the assertion at the end.
    val (ours, _, heldAt) = run(Seq((-150.0, 180.0), (150.0, 180.0)), killFrame = -1, frames = 400, watch = Set(25))
    println(s"DIAG shadow held=${heldAt.get(25)} home=${ours.map(distHome(_).toInt).mkString(",")}")
    assert(heldAt.getOrElse(25, false), "bus should hold under the shadow")
    assert(ours.zipWithIndex.forall { case (o, i) => distStart(o, i) > 150.0 },
      "line did not walk out under the shadow")
  }

  test("lifting the shadow releases the retreat at once") {
    // Guns die at f200: the raw vote flips the same frame and the
    // clear-skies eval (no mobile foe anywhere) releases the hold
    // instead of locking it at parity - a raw global skim would hold
    // the bus forever and march the line home to the end of time.
    val watch = (350 until 600 by 50).toSet
    val (ours, _, heldAt) = run(Seq((-150.0, 180.0), (150.0, 180.0)), killFrame = 200, frames = 600, watch = watch)
    // Strict reads: every watched frame was sampled during the run, so
    // a missing sample fails instead of defaulting.
    val late = watch.toSeq.sorted.map(heldAt(_))
    println(s"DIAG lifted late=${late.mkString(",")} home=${ours.map(distHome(_).toInt).mkString(",")}")
    assert(late.forall(! _), "bus never released after the shadow lifted")
    assert(ours.zipWithIndex.forall { case (o, i) => distStart(o, i) > 150.0 },
      "line never walked out while the shadow stood")
  }

  test("with no shadow at all the weak line never retreats") {
    // No Sunkens anywhere: the sightless gates stay shut from f0, the
    // bus never holds, the line stands its ground instead of sitting
    // home blind.
    // Post-step frames only: f0 is never sampled, so the watch starts
    // at f25 - every watched frame below was sampled during the run.
    val watch = (25 until 400 by 25).toSet
    val (ours, _, heldAt) = run(Seq.empty, killFrame = -1, frames = 400, watch = watch)
    val early = watch.toSeq.sorted.map(heldAt(_))
    println(s"DIAG noshadow held=${early.mkString(",")} drift=${ours.zipWithIndex.map { case (o, i) => distStart(o, i).toInt }.mkString(",")}")
    assert(early.forall(! _), "bus held with no shadow in sight")
    assert(ours.zipWithIndex.forall { case (o, i) => distStart(o, i) <= 1.0 },
      "line moved with no vote behind it")
  }

  test("unarmed masonry never owns the retreat") {
    // Pylons at ten tiles are masonry, not guns: the weak gates would
    // fire on count alone, but the quiet front bans the vote - the
    // line stands instead of sitting home blind. Fails on the
    // pre-ban wiring, which routed quiet hulls through the army bus.
    val watch = (25 until 400 by 25).toSet
    val (ours, _, heldAt) = run(Seq((-150.0, 180.0), (150.0, 180.0)), killFrame = -1, frames = 400, watch = watch, foeKind = Protoss.Pylon)
    val early = watch.toSeq.sorted.map(heldAt(_))
    println(s"DIAG masonry held=${early.mkString(",")} drift=${ours.zipWithIndex.map { case (o, i) => distStart(o, i).toInt }.mkString(",")}")
    assert(early.forall(! _), "bus held for unarmed masonry")
    assert(ours.zipWithIndex.forall { case (o, i) => distStart(o, i) <= 1.0 },
      "line walked home from unarmed masonry")
  }
}
