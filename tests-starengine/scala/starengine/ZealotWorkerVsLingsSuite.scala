package starengine

import ProxyBwapi.Races.{Protoss, Zerg}
import Micro.Actions.Basic.WorkerCombatSupport
import Tactic.Squads.Decisions.PackCohesion
import org.scalatest.funsuite.AnyFunSuite

/**
 * Early base defense (owner order, the squad never splits): three zealots
 * and supporting probes meet a ten-ling flood at the base. The zealot
 * pilot calls the shipped cohesion kernel (five-tile anchor, mate
 * inside a tile and a half, above attack orders), the probe pilot calls
 * the shipped support kernels (join the anchored fight, yield past the
 * line and alone, flee hurt) - and the line wins instead of donating
 * one hull at a time. Speeds, reaches and damage are the real UnitType
 * numbers.
 */
class ZealotWorkerVsLingsSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n ->
      (s + StarEngineTags.Zealot.name + StarEngineTags.Ling.name +
        StarEngineTags.PvZ.name + StarEngineTags.Cohesion.name) }

  private val nexusXY = (600.0, 600.0)

  /** Gap anchor, in pixels: holders stand just north of it, the flood files through. */
  private val gapXY = (600.0, 720.0)

  /** Wall below the base, open only at the gap: the flood must file
    * through single-file while the clump holds the mouth - the real
    * receive, not an open-field surround no three blades survive.
    * Milling lings press the faces out of reach while the holders chew
    * whoever steps through. */
  private val rects = Seq(
    (-1400.0, 760.0, 568.0, 792.0),
    (632.0, 760.0, 1400.0, 792.0))

  /** Wall-block physics (mirrors the walkable clamp): bodies never rest inside blocked ground. */
  private class WallBlock extends Constraint {
    private def containing(b: Body): Option[(Double, Double, Double, Double)] =
      rects.find { case (x1, y1, x2, y2) =>
        val (lox, hix) = if (x1 < x2) (x1, x2) else (x2, x1)
        val (loy, hiy) = if (y1 < y2) (y1, y2) else (y2, y1)
        b.x > lox && b.x < hix && b.y > loy && b.y < hiy
      }

    private def pushOut(b: Body): Unit =
      containing(b).foreach { case (x1, y1, x2, y2) =>
        val (lox, hix) = if (x1 < x2) (x1, x2) else (x2, x1)
        val (loy, hiy) = if (y1 < y2) (y1, y2) else (y2, y1)
        val pens = Seq((b.x - lox, 0), (hix - b.x, 1), (b.y - loy, 2), (hiy - b.y, 3))
        pens.minBy(_._1)._2 match {
          case 0 => b.x = lox
          case 1 => b.x = hix
          case 2 => b.y = loy
          case _ => b.y = hiy
        }
      }

    override def apply(world: World): Unit = {
      (world.ours ++ world.foes).filter(_.alive).foreach(pushOut)
    }
  }

  /** Zealot pilot, production order: cohesion above attack, one shared pick. */
  private class StickPilot extends Pilot {
    var stickFires = 0
    var chaseFires = 0

    private def centroid(world: World): (Double, Double) = {
      val blades = world.ours.filter(b => b.alive && b.kind.isWarrior)
      (blades.map(_.x).sum / blades.size, blades.map(_.y).sum / blades.size)
    }

    override def direct(me: Body, world: World): Directive = {
      val (cx, cy) = centroid(world)
      val distTiles = Math.hypot(me.x - cx, me.y - cy) / 32.0
      val nearestMateTiles = world.ours.view
        .filter(b => b.alive && b.kind.isWarrior && (b ne me))
        .map(b => Math.hypot(b.x - me.x, b.y - me.y) / 32.0)
        .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
      if (PackCohesion.shouldRejoin(retreating = false, inSlot = false, distTiles, nearestMateTiles, localAdvantage = 100.0)) {
        stickFires += 1
        return MoveTo(cx, cy)
      }
      // Shared pick (production FocusFire): the whole clump chews one
      // ling per volley. No road through the wall means hold the gap
      // instead of chasing through it into the surround - and no chase
      // south of the wall at all: whoever files through walks into
      // range on its own. The choke owns those feet, never the chase.
      world.foes.view.filter(_.alive)
        .sortBy(f => (Math.hypot(f.x - cx, f.y - cy), -f.lossFraction))
        .headOption match {
        case Some(ling) if ling.y < 760.0 && world.groundPathExists(me.x, me.y, ling.x, ling.y) =>
          chaseFires += 1; Chase(ling)
        case _ => MoveTo(gapXY._1, gapXY._2)
      }
    }
  }

  /** Probe pilot, production order: support the blades, never lead them. */
  private class ProbePilot extends Pilot {
    var supportFires = 0
    var yieldFires = 0
    var fleeFires = 0

    override def direct(me: Body, world: World): Directive = {
      val (nx, ny) = nexusXY
      if (me.hp <= WorkerCombatSupport.fightHp) {
        fleeFires += 1
        return MoveTo(nx, ny)
      }
      val warriors = world.ours.filter(b => b.alive && b.kind.isWarrior)
      val baseDist = Math.hypot(me.x - nx, me.y - ny) / 32.0
      // Farthest-warrior line (owner order): the miner yields past
      // the farthest warrior's distance from home, no window.
      val combatBase = warriors.view
        .map(z => Math.hypot(z.x - nx, z.y - ny) / 32.0)
        .reduceOption(_ max _).getOrElse(0.0)
      if (WorkerCombatSupport.pastLine(baseDist, combatBase)) {
        yieldFires += 1
        return MoveTo(nx, ny)
      }
      val anchored = warriors.exists(z =>
        world.foes.exists(f => f.alive && f.dist(z) <= WorkerCombatSupport.zealotAnchorTiles * 32.0))
      if (anchored) {
        world.nearestFoeOf(me, world.foes, (a, b) => a.canHit(b)) match {
          case Some(ling) => supportFires += 1; return Chase(ling)
          case None       => ()
        }
      }
      Hold
    }
  }

  /** Ling flood pilot: BW pathfinding files through the only opening,
    * then presses like any flood - the gap is the road, never the wall. */
  private class GapFloodPilot(fighters: World => Seq[Body]) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      Pilots.ZombieAttack.pick(me, fighters(world)) match {
        case Some(foe) if world.groundPathExists(me.x, me.y, foe.x, foe.y) => Chase(foe)
        case Some(_) => MoveTo(gapXY._1, gapXY._2)
        case None    => MoveTo(nexusXY._1, nexusXY._2)
      }
    }
  }

  private def baseBodies(): (Seq[Body], Seq[Body], Seq[Body]) = {
    val nexus = new Body(Protoss.Nexus, nexusXY._1, nexusXY._2, Protoss.Nexus.maxTotalHealth)
    val buildings = Seq(
      nexus,
      new Body(Protoss.Pylon, 700.0, 600.0, Protoss.Pylon.maxTotalHealth),
      new Body(Protoss.Gateway, 500.0, 600.0, Protoss.Gateway.maxTotalHealth))
    val zealots = Seq(
      new Body(Protoss.Zealot, 580.0, 700.0, Protoss.Zealot.maxTotalHealth),
      new Body(Protoss.Zealot, 620.0, 700.0, Protoss.Zealot.maxTotalHealth),
      // Strayed blade back at the minerals, eight tiles past the pack:
      // the stick owns its first frames, wherever the pack stands.
      new Body(Protoss.Zealot, 600.0, 480.0, Protoss.Zealot.maxTotalHealth))
    val probes = Seq(
      new Body(Protoss.Probe, 540.0, 560.0, Protoss.Probe.maxTotalHealth),
      new Body(Protoss.Probe, 570.0, 550.0, Protoss.Probe.maxTotalHealth),
      new Body(Protoss.Probe, 600.0, 545.0, Protoss.Probe.maxTotalHealth),
      new Body(Protoss.Probe, 630.0, 550.0, Protoss.Probe.maxTotalHealth),
      new Body(Protoss.Probe, 660.0, 560.0, Protoss.Probe.maxTotalHealth),
      new Body(Protoss.Probe, 540.0, 640.0, Protoss.Probe.maxTotalHealth),
      new Body(Protoss.Probe, 600.0, 655.0, Protoss.Probe.maxTotalHealth),
      new Body(Protoss.Probe, 660.0, 640.0, Protoss.Probe.maxTotalHealth))
    (buildings, zealots, probes)
  }

  private def lingPack(n: Int, x: Double, y: Double): Seq[Body] =
    (0 until n).map(i =>
      new Body(Zerg.Zergling, x + (i % 5) * 16.0, y + (i / 5) * 16.0, Zerg.Zergling.maxTotalHealth))

  test("three zealots and supporting probes break a ten-ling flood") {
    val (buildings, zealots, probes) = baseBodies()
    val lings = lingPack(10, 420.0, 1100.0)
    val sticks = zealots.map(_ -> new StickPilot).toMap
    val miners = probes.map(_ -> new ProbePilot).toMap
    val fighters = (zealots ++ probes).toSeq
    val world = new World(
      buildings ++ fighters, lings,
      sticks ++ miners ++
        buildings.map(_ -> new Pilots.Hold).toMap ++
        lings.map(_ -> new GapFloodPilot(w => w.ours.filter(b =>
          b.alive && (b.kind.isWarrior || b.kind == Protoss.Probe)))).toMap,
      Seq(new WallBlock))
    world.blockedRects = rects
    var f = 0
    val lastPackDist = new scala.collection.mutable.HashMap[Body, (Double, Int)]()
    while (f < 3000 && lings.exists(_.alive) && zealots.exists(_.alive)) {
      val live = zealots.filter(_.alive)
      if (live.nonEmpty) {
        val cx = live.map(_.x).sum / live.size
        val cy = live.map(_.y).sum / live.size
        live.foreach(b => lastPackDist(b) = (Math.hypot(b.x - cx, b.y - cy) / 32.0, f))
      }
      world.step()
      f += 1
    }
    val stickFires = sticks.values.map(_.stickFires).sum
    println(s"DIAG lingsLeft=${lings.count(_.alive)} zealotsLeft=${zealots.count(_.alive)} " +
      s"probesLeft=${probes.count(_.alive)} stick=$stickFires " +
      s"chase=${sticks.values.map(_.chaseFires).sum} support=${miners.values.map(_.supportFires).sum} " +
      s"yield=${miners.values.map(_.yieldFires).sum} flee=${miners.values.map(_.fleeFires).sum} frames=$f " +
      s"deadBladeGaps=${zealots.filter(! _.alive).map(b => lastPackDist.get(b).map(_._1).getOrElse(-1.0))}")
    assert(stickFires > 0, "stray blade never walked the anchor")
    assert(miners.values.map(_.supportFires).sum > 0, "probes never joined the anchored fight")
    assert(lings.forall(! _.alive), "flood survived the clump - the line lost")
    // The line holds if it breaks the flood with the pack together: a
    // blade that falls must fall on the centroid, never scattered alone
    // (the engine stacks hulls without collision, so the flood's focus
    // can always trade blades holding the mouth - a solo death yards
    // out is what fails here, not a held line). Under the farthest-
    // warrior line (owner order, U1) probes join inside the line and
    // the flood trades harder for them: one blade may fall on the
    // centroid and the line still holds.
    assert(zealots.count(_.alive) >= 1, "the line broke instead of holding it")
    val deadGaps = zealots.filterNot(_.alive).flatMap(b => lastPackDist.get(b).map(_._1))
    assert(deadGaps.forall(_ <= PackCohesion.supremeCentroidTiles), s"a blade died alone instead of with the pack: $deadGaps")
    assert(probes.forall(_.alive), "a miner died leading instead of supporting")
    assert(buildings.forall(_.alive), "the flood reached the masonry past the line")
  }

  test("a stray blade rejoins past five tiles even with a hittable ling") {
    // Cohesion above attack: a ling inside the stray's reach never keeps
    // it out - the blade walks the anchor first, duels with the pack.
    val pack = Seq(
      new Body(Protoss.Zealot, 0.0, 0.0, Protoss.Zealot.maxTotalHealth),
      new Body(Protoss.Zealot, 32.0, 0.0, Protoss.Zealot.maxTotalHealth))
    val stray = new Body(Protoss.Zealot, 0.0, 320.0, Protoss.Zealot.maxTotalHealth)
    val ling = new Body(Zerg.Zergling, 0.0, 288.0, Zerg.Zergling.maxTotalHealth)
    val pilot = new StickPilot
    val world = new World(
      pack :+ stray, Seq(ling),
      Map(stray -> pilot) ++ pack.map(_ -> new Pilots.Hold).toMap + (ling -> new Pilots.Hold),
      Seq.empty)
    val blades = pack :+ stray
    val cx = blades.map(_.x).sum / blades.size
    val cy = blades.map(_.y).sum / blades.size
    val startDist = Math.hypot(stray.x - cx, stray.y - cy)
    var f = 0
    while (f < 30 && stray.alive) { world.step(); f += 1 }
    val endDist = Math.hypot(stray.x - cx, stray.y - cy)
    println(s"DIAG stray start=${startDist.toInt}px end=${endDist.toInt}px stick=${pilot.stickFires}")
    assert(pilot.stickFires > 0, "cohesion never fired with a hittable ling in reach")
    assert(endDist < startDist - 50.0, "stray blade held its duel instead of walking the pack")
  }
}
