package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Combat.Decisioning.Kiting.KiteEngine
import ProxyBwapi.Races.{Neutral, Protoss}
import bwapi.UnitType
import ProxyBwapi.UnitClasses.UnitClasses
import org.scalatest.funsuite.AnyFunSuite

/**
 * Flee around resources, never into them (owner order, 1Drag_v_4Zeal):
 * a 10x10 mineral square plus a geyser sits on the escape lane while
 * a Dark Templar presses - every chosen flee spot must stay 1.8 tiles off every mineral and geyser pixel. The pilot mirrors
 * the shipped scan kernel (same stride, same ring, same ban); the
 * naive pilot drops the resource lists and must trip the ledger every
 * run, or this suite proves nothing.
 */
class FleeMineralsSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.DT.name) }

  private val mineralField: Seq[(Double, Double)] =
    for {
      tx <- 20 to 29
      ty <- 10 to 19
    } yield (tx * 32.0 + 16.0, ty * 32.0 + 16.0)
  private val geysers: Seq[(Double, Double)] = Seq((700.0, 500.0))

  private val mineralKind = UnitClasses.get(UnitType.Resource_Mineral_Field)

  private class FleePilot(withResources: Boolean, walkable: Mathematics.Points.Tile => Boolean = _ => true) extends Pilot {
    var goes = 0
    var plants = 0
    val spots = scala.collection.mutable.ListBuffer[(Double, Double)]()
    val violations = scala.collection.mutable.ListBuffer[String]()

    private def clearOf(px: Double, py: Double): Boolean = {
      val farEnough = (r: (Double, Double)) => math.hypot(px - r._1, py - r._2) >= 1.8 * 32.0
      mineralField.forall(farEnough) && geysers.forall(farEnough)
    }

    override def direct(me: Body, world: World): Directive = {
      val live = world.foes.filter(_.alive)
      if (live.isEmpty) return Hold

      val foe = live.minBy(me.dist)
      val minerals = if (withResources) mineralField.map { case (x, y) => Pixel(x.toInt, y.toInt) } else Seq.empty
      val gases = if (withResources) geysers.map { case (x, y) => Pixel(x.toInt, y.toInt) } else Seq.empty
      val spot = KiteEngine.scanEscape(
        Pixel(me.x.toInt, me.y.toInt),
        Pixel(foe.x.toInt, foe.y.toInt),
        6 * 32.0,
        walkable,
        minerals,
        gases)
      spot match {
        case None =>
          plants += 1
          Hold
        case Some(p) =>
          if ( ! clearOf(p.x.toDouble, p.y.toDouble))
            violations += s"spot ${p.x},${p.y} inside 1.8 tiles of a resource"
          spots += ((p.x.toDouble, p.y.toDouble))
          goes += 1
          MoveTo(p.x.toDouble, p.y.toDouble)
      }
    }
  }

  private def duel(withResources: Boolean, frames: Int, walkable: Mathematics.Points.Tile => Boolean = _ => true): FleePilot = {
    val foes = Seq(new Body(Protoss.DarkTemplar, 200.0, 400.0, Protoss.Dragoon.maxTotalHealth))
    foes.foreach(_.passive = true)
    val minerals = mineralField.map { case (x, y) => new Body(mineralKind, x, y, 100000.0) }
    val gases = geysers.map { case (x, y) => new Body(Neutral.Geyser, x, y, 100000.0) }
    val ours = Seq(new Body(Protoss.Dragoon, 500.0, 400.0, Protoss.Dragoon.maxTotalHealth))
    val pilot = new FleePilot(withResources, walkable)
    val pilots: Map[Body, Pilot] =
      ours.map(_ -> (pilot: Pilot)).toMap ++
        foes.map(_ -> (new Pilots.Hold: Pilot)).toMap ++
        (minerals ++ gases).map(_ -> (new Pilots.Hold: Pilot)).toMap
    val world = new World(ours ++ minerals ++ gases, foes, pilots, Seq.empty)
    world.run(frames)

    pilot
  }

  test("the naive flight walks into the field, every run") {
    val pilot = duel(withResources = false, frames = 120)
    println(s"DIAG naive goes=${pilot.goes} plants=${pilot.plants} violations=${pilot.violations.size}")
    assert(pilot.goes > 0, "naive never fled, nothing to judge")
    assert(pilot.violations.nonEmpty, "naive never tripped the ban - the suite proves nothing")
  }

  test("the latched flight never picks a spot inside 1.8 tiles of resources") {
    val pilot = duel(withResources = true, frames = 120)
    println(s"DIAG latched goes=${pilot.goes} plants=${pilot.plants} violations=${pilot.violations.size}")
    assert(pilot.goes > 0, "latched never fled, nothing to judge")
    assert(pilot.violations.isEmpty, s"fled into resources: ${pilot.violations.take(3).mkString("; ")}")
  }

  test("the flight routes around a walled pocket instead of into it") {
    // U-pocket opening west, deeper than the runway horizon: the
    // runway reads ten tiles past the stride, so a deep trap looks
    // open to it - the dead-end count sees the enclosure the runway
    // cannot. Spots are verdicts - movement ignores walls, choices must
    // not.
    def walled(t: Mathematics.Points.Tile): Boolean = {
      val side = (t.y >= 2 || t.y <= -2) && t.x >= 6 && t.x <= 18
      val back = t.x >= 18 && t.x <= 19
      ! (side || back)
    }
    val foes = Seq(new Body(Protoss.DarkTemplar, -640.0, 0.0, Protoss.DarkTemplar.maxTotalHealth))
    foes.foreach(_.passive = true)
    val ours = Seq(new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth))
    val pilot = new FleePilot(withResources = false, walled)
    val pilots: Map[Body, Pilot] = ours.map(_ -> (pilot: Pilot)).toMap ++ foes.map(_ -> (new Pilots.Hold: Pilot)).toMap
    val world = new World(ours, foes, pilots, Seq.empty)
    world.run(120)
    println(s"DIAG pocket goes=${pilot.goes} plants=${pilot.plants}")
    assert(pilot.goes > 0, "never fled, nothing to judge")
    val inside = pilot.spots.filter { case (x, y) => x > 6 * 32.0 && x < 18 * 32.0 && math.abs(y) < 2 * 32.0 }
    assert(inside.isEmpty, s"walked into the pocket: ${inside.take(3).mkString("; ")}")
  }
}
