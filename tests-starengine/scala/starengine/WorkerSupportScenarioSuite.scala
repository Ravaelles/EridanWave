package starengine

import Micro.Actions.Basic.WorkerCombatSupport
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Worker combat support (Steamhammer scatter fix, race-generalized):
 * a miner joins a fight only while a friendly warrior anchors it -
 * a fighting warrior nearby (shipped mayFight), the fight already
 * at our warriors (shipped anchoredFight over the anchor-warrior
 * seam), at/behind the pack line (shipped holdsLine/pastLine) -
 * otherwise it withdraws instead of trading alone. The pilot
 * mirrors supported() stripped to one base at the origin (home
 * tiles are Manhattan here; production reads ground tiles, the
 * scenario field is open so the two agree) and the pack is every
 * living warrior (production reads the attack squad centroid).
 * Scenario C is the race regression: a Marine must anchor an SCV
 * exactly like a Zealot anchors a Probe - the old seam read
 * Protoss.Zealot literally and left other races' workers
 * permanently unsupported.
 */
class WorkerSupportScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Worker.name) }

  private class WorkerPilot(home: (Double, Double)) extends Pilot {
    var supportedFrames = 0
    var engagedFrames = 0

    private def manhattanTiles(x: Double, y: Double): Double =
      (math.abs(x - home._1) + math.abs(y - home._2)) / 32.0

    private def supportedMirror(me: Body, world: World): Boolean = {
      val warriors = world.ours.view.filter(u => u.alive && WorkerCombatSupport.isAnchorWarrior(u.kind.isWarrior, u.kind.isWorker)).toSeq
      val fightingNearby = warriors.count(w => (w ne me) && me.dist(w) <= WorkerCombatSupport.supportPixels)
      val nearestEnemyTiles = warriors.flatMap(w =>
        world.foes.view.filter(e => e.alive && ! e.kind.isFlyer).map(e => e.dist(w) / 32.0))
        .reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
      val centroidX = if (warriors.isEmpty) home._1 else warriors.map(_.x).sum / warriors.size
      val centroidY = if (warriors.isEmpty) home._2 else warriors.map(_.y).sum / warriors.size
      val farthestWarriorTiles = warriors.map(w => manhattanTiles(w.x, w.y)).reduceOption(_ max _).getOrElse(0.0)
      val myTiles = manhattanTiles(me.x, me.y)
      WorkerCombatSupport.mayFight(fightingNearby, me.hp.toInt) &&
        WorkerCombatSupport.anchoredFight(nearestEnemyTiles) &&
        WorkerCombatSupport.holdsLine(myTiles, manhattanTiles(centroidX, centroidY)) &&
        ! WorkerCombatSupport.pastLine(myTiles, farthestWarriorTiles)
    }

    override def direct(me: Body, world: World): Directive = {
      if (supportedMirror(me, world)) {
        supportedFrames += 1
        world.foes.view.filter(e => e.alive && ! e.kind.isFlyer).reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b) match {
          case Some(foe) =>
            engagedFrames += 1

            return Chase(foe)

          case None =>
        }
      }

      MoveTo(home._1, home._2)
    }
  }

  test("a probe joins the fight its zealot is already holding") {
    val home = (0.0, 0.0)
    val zealot = new Body(Protoss.Zealot, 320.0, 420.0, Protoss.Zealot.maxTotalHealth)
    val probe = new Body(Protoss.Probe, 300.0, 400.0, Protoss.Probe.maxTotalHealth)
    val ling = new Body(Zerg.Zergling, 345.0, 435.0, Zerg.Zergling.maxTotalHealth)
    val pilot = new WorkerPilot(home)
    val world = new World(Seq(zealot, probe), Seq(ling),
      Map(zealot -> new Pilots.ZombieAttack(_.foes, home), probe -> pilot, ling -> new Pilots.ZombieAttack(_.ours, home)), Seq.empty)
    while (world.frame < 600 && ling.alive) world.step()

    println(s"DIAG supported=${pilot.supportedFrames} engaged=${pilot.engagedFrames} lingAlive=${ling.alive} probeHp=${probe.hp.toInt}")
    assert(pilot.supportedFrames > 0, "supported probe never joined the anchored fight")
    assert(pilot.engagedFrames > 0, "supported probe never engaged")
    assert(! ling.alive, "the anchored fight never finished the ling")
    assert(probe.alive, "the probe died inside its own zealot's fight")
  }

  test("a lone probe withdraws instead of dueling alone") {
    val home = (0.0, 0.0)
    val probe = new Body(Protoss.Probe, 300.0, 400.0, Protoss.Probe.maxTotalHealth)
    val ling = new Body(Zerg.Zergling, 340.0, 430.0, Zerg.Zergling.maxTotalHealth)
    val pilot = new WorkerPilot(home)
    val world = new World(Seq(probe), Seq(ling),
      Map(probe -> pilot, ling -> new Pilots.ZombieAttack(_.ours, home)), Seq.empty)
    val homeDist0 = math.hypot(probe.x - home._1, probe.y - home._2)
    var homeDistAt60 = Double.PositiveInfinity
    while (world.frame < 300 && probe.alive) {
      world.step()
      if (world.frame == 60) homeDistAt60 = math.hypot(probe.x - home._1, probe.y - home._2)
    }

    println(s"DIAG supported=${pilot.supportedFrames} engaged=${pilot.engagedFrames} home0=${homeDist0.toInt} home60=${homeDistAt60.toInt} probeAlive=${probe.alive}")
    assert(pilot.supportedFrames == 0, "unsupported probe thought itself supported")
    assert(pilot.engagedFrames == 0, "unsupported probe engaged a solo duel")
    assert(homeDistAt60 < homeDist0 - 32.0, "unsupported probe did not withdraw toward home")
  }

  test("a marine anchors an SCV exactly like a zealot anchors a probe (race-general seam)") {
    val home = (0.0, 0.0)
    val marine = new Body(Terran.Marine, 320.0, 420.0, Terran.Marine.maxTotalHealth)
    val scv = new Body(Terran.SCV, 300.0, 400.0, Terran.SCV.maxTotalHealth)
    val ling = new Body(Zerg.Zergling, 345.0, 435.0, Zerg.Zergling.maxTotalHealth)
    val pilot = new WorkerPilot(home)
    val world = new World(Seq(marine, scv), Seq(ling),
      Map(marine -> new Pilots.ZombieAttack(_.foes, home), scv -> pilot, ling -> new Pilots.ZombieAttack(_.ours, home)), Seq.empty)
    while (world.frame < 600 && ling.alive) world.step()

    println(s"DIAG supported=${pilot.supportedFrames} engaged=${pilot.engagedFrames} lingAlive=${ling.alive} scvHp=${scv.hp.toInt}")
    assert(pilot.supportedFrames > 0, "SCV was never supported by its marine anchor (zealot-locked seam)")
    assert(pilot.engagedFrames > 0, "supported SCV never engaged")
  }
}
