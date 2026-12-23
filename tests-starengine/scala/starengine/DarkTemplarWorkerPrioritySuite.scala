package starengine

import Micro.Actions.Protoss.BeDarkTemplar
import ProxyBwapi.Races.{Protoss, Terran}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Dark Templar worker priority (owner order 2026-12-23): a worker
 * in weapon range while the swing is nearly ready (cooldown <= 5)
 * is the DT's overriding target - ahead of combat units standing
 * closer. The pilot mirrors BeDarkTemplar's leg order stripped to
 * the raid: the shipped workerSwingReady kernel gates the worker
 * pick (weakest worker in weapon reach - engine center distance
 * against the real UnitType reach stands in for production
 * targetsInRange), otherwise the generic fall-through chases the
 * nearest foe. The control geometry puts the Marine closer than
 * the SCV, so nearest-first targeting would shoot the Marine:
 * only the worker leg explains an untouched Marine.
 */
class DarkTemplarWorkerPrioritySuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.DT.name + StarEngineTags.Worker.name) }

  private class DtPilot extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      if (BeDarkTemplar.workerSwingReady(me.cooldownLeft)) {
        val workers = world.foes.view.filter(f =>
          f.alive && f.kind.isWorker && me.dist(f) <= me.rangeAgainst(f))
        workers.reduceOption((a, b) => if (a.hp <= b.hp) a else b) match {
          case Some(worker) => return Chase(worker)
          case None         =>
        }
      }

      world.foes.view.filter(_.alive).reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b) match {
        case Some(foe) => Chase(foe)
        case None      => Hold
      }
    }
  }

  private def newDt(x: Double, y: Double, cooldownLeft: Int): Body = {
    val dt = new Body(Protoss.DarkTemplar, x, y, Protoss.DarkTemplar.maxTotalHealth)
    dt.cloaked = true
    dt.cooldownLeft = cooldownLeft
    dt
  }

  test("a ready swing takes the worker in range over a closer marine") {
    val dt = newDt(0.0, 0.0, cooldownLeft = 0)
    val marine = new Body(Terran.Marine, 10.0, 0.0, Terran.Marine.maxTotalHealth)
    val scv = new Body(Terran.SCV, 14.0, 0.0, Terran.SCV.maxTotalHealth)
    val world = new World(Seq(dt), Seq(marine, scv),
      Map(dt -> new DtPilot, marine -> new Pilots.ZombieAttack(_.ours, (0.0, 0.0)), scv -> new Pilots.Hold), Seq.empty)

    println(s"DIAG dt range=${dt.rangeAgainst(scv)} dmg=${dt.damageAgainst(scv)} scvHp=${Terran.SCV.maxTotalHealth} marineHp=${Terran.Marine.maxTotalHealth}")
    while (world.frame < 900 && scv.alive && dt.alive) world.step()

    println(s"DIAG scvAlive=${scv.alive} marineHp=${marine.hp.toInt} dtHp=${dt.hp.toInt} frames=${world.frame}")
    assert(! scv.alive, "the ready-swing DT never killed the worker in range")
    assert(marine.hp == Terran.Marine.maxTotalHealth, "the DT shot the marine while a worker stood in range")
  }

  test("with cooldown above five the worker is not the priority; at five the swing switches to it") {
    val dt = newDt(0.0, 0.0, cooldownLeft = 12)
    val marine = new Body(Terran.Marine, 10.0, 0.0, Terran.Marine.maxTotalHealth)
    val scv = new Body(Terran.SCV, 14.0, 0.0, Terran.SCV.maxTotalHealth)
    val world = new World(Seq(dt), Seq(marine, scv),
      Map(dt -> new DtPilot, marine -> new Pilots.ZombieAttack(_.ours, (0.0, 0.0)), scv -> new Pilots.Hold), Seq.empty)

    var scvHpWhenSwingReady = Double.PositiveInfinity
    while (world.frame < 900 && scv.alive && dt.alive) {
      if (scvHpWhenSwingReady == Double.PositiveInfinity && BeDarkTemplar.workerSwingReady(dt.cooldownLeft))
        scvHpWhenSwingReady = scv.hp
      world.step()
    }

    println(s"DIAG scvHpAtReady=$scvHpWhenSwingReady marineHp=${marine.hp.toInt} scvAlive=${scv.alive} dtHp=${dt.hp.toInt}")
    assert(scvHpWhenSwingReady == Terran.SCV.maxTotalHealth, "the worker took a swing before the cooldown line")
    assert(! scv.alive, "the ready swing never took the worker after the cooldown line")
    assert(marine.hp == Terran.Marine.maxTotalHealth, "the DT shot the marine while a worker stood in range")
  }
}
