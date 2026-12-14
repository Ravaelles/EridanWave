package starengine

import Micro.Targeting.CannonDiscipline
import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Dragoon cannon discipline (owner order, BetaStar grind): a cannon
 * ringed by lesser masonry is chewed building-first - dragoons that
 * start inside the wound-scaled trigger walk straight out, then chew
 * the pylons and the gateway, and never pick the gun itself without
 * +50%. Pilots call the shipped kernels with engine-measured reads;
 * the engine owns the loop only. The cannon shoots back, so standing
 * inside is death, not patience.
 */
class DragoonVsCannonSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Retreat.name + StarEngineTags.Static.name) }

  /** Hulls start inside the trigger: the first order must be the walk-out. */
  private val starts = Seq((-60.0, 200.0), (0.0, 230.0), (60.0, 200.0))
  private val cannonXY = (0.0, 0.0)
  private val masonryXY = Seq((-400.0, 100.0), (400.0, 100.0), (0.0, 420.0))

  /** Chew what can be chewed, leave the gun's shadow, never pick the gun. */
  private class CannonPilot(score: Double) extends Pilot {
    var insideTrigger = 0

    override def direct(me: Body, world: World): Directive = {
      val guns = world.foes.filter(f => f.alive && f.kind == Protoss.PhotonCannon)
      val cannonTiles = guns.map(me.dist(_) / 32.0).reduceOption(_ min _)
        .getOrElse(Double.PositiveInfinity)
      val advantaged = CannonDiscipline.advantaged(score)
      if (CannonDiscipline.shouldLeave(cannonTiles, me.lossFraction, advantaged)) {
        insideTrigger += 1
        val gun = guns.minBy(me.dist)
        val dist = me.dist(gun) max 1.0
        val stand = CannonDiscipline.keepOffTiles(me.lossFraction) * 32.0 + 32.0

        return MoveTo(gun.x + (me.x - gun.x) / dist * stand, gun.y + (me.y - gun.y) / dist * stand)
      }

      val picks = world.foes.view.filter(f =>
        f.alive && f.kind.isBuilding && CannonDiscipline.mayPickCannon(
          f.kind == Protoss.PhotonCannon,
          advantaged,
          me.dist(f) <= me.rangeAgainst(f))).toSeq.sortBy(me.dist)
      picks.headOption match {
        case Some(prey) => Chase(prey)
        case None => Hold
      }
    }
  }

  private def run(score: Double, frames: Int): (Seq[Body], Seq[Body], Seq[CannonPilot]) = {
    val ours = starts.map { case (x, y) => new Body(Protoss.Dragoon, x, y, Protoss.Dragoon.maxTotalHealth) }
    val foes = new Body(Protoss.PhotonCannon, cannonXY._1, cannonXY._2, Protoss.PhotonCannon.maxTotalHealth) +:
      masonryXY.map { case (x, y) => new Body(Protoss.Pylon, x, y, Protoss.Pylon.maxTotalHealth) }
    val pilots = ours.map(b => new CannonPilot(score))
    val world = new World(ours, foes,
      ours.zip(pilots).toMap ++ foes.map {
        case b if b.kind == Protoss.PhotonCannon => b -> new Pilots.ZombieAttack(_.ours, (0.0, 100.0))
        case b => b -> new Pilots.Hold
      }.toMap,
      Seq.empty)
    while (world.frame < frames && ours.exists(_.alive) && foes.exists(_.alive)) world.step()
    (ours, foes, pilots)
  }

  test("without +50% the line walks out and chews the masonry, never the gun") {
    val (ours, foes, pilots) = run(100.0, 3000)
    val cannon = foes.find(_.kind == Protoss.PhotonCannon).get
    val masonryLeft = foes.count(f => f.alive && f.kind != Protoss.PhotonCannon)
    val minDist = ours.filter(_.alive).map(_.dist(cannon) / 32.0).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    println(s"DIAG weak cannonHp=${cannon.hp.toInt} masonryLeft=$masonryLeft minDist=${minDist.toInt} exits=${pilots.map(_.insideTrigger).mkString(",")}")
    assert(pilots.exists(_.insideTrigger > 0), "keep-off never fired from inside the shadow")
    assert(ours.forall(_.alive), "a hull donated itself inside the trigger")
    assert(masonryLeft == 0, "masonry stood while the veto watched")
    assert(cannon.alive, "gun died without +50% - the veto never fired")
    assert(minDist >= CannonDiscipline.keepOffTiles(0.0), f"a hull sat inside the trigger at ${minDist}%.1f tiles")
  }

  test("at +50% the line grinds the gun too") {
    val (ours, foes, pilots) = run(200.0, 3000)
    val cannon = foes.find(_.kind == Protoss.PhotonCannon).get
    println(s"DIAG strong cannonHp=${cannon.hp.toInt} left=${foes.count(_.alive)}")
    assert( ! cannon.alive, "gun stood at +50% - the advantage never released the pick")
  }
}
