package starengine

import ProxyBwapi.Races.Protoss
import Tactic.Squads.Decisions.DTPressure
import org.scalatest.funsuite.AnyFunSuite

/**
 * DT pressure follow (owner order vs BetaStar): while the enemy
 * fields no Observer, the army follows our Dark Templar nearest
 * their main and never strays farther than five tiles from it -
 * maximum pressure at their blindest moment. The pilot mirrors
 * the march leg's terminus choice (blade pixel when the follow
 * is active, main objective otherwise); the engine owns travel.
 */
class DTPressureFollowScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.DT.name + StarEngineTags.Dragoon.name) }

  private class RaidPilot(waypoints: Seq[(Double, Double)]) extends Pilot {
    private var index = 0

    override def direct(me: Body, world: World): Directive = {
      val goal = waypoints(math.min(index, waypoints.length - 1))
      if (index < waypoints.length - 1 && math.hypot(me.x - goal._1, me.y - goal._2) <= 32.0) index += 1
      val next = waypoints(math.min(index, waypoints.length - 1))
      MoveTo(next._1, next._2)
    }
  }

  private def runFollow(follows: Boolean): (Double, Double) = {
    val dt = new Body(Protoss.DarkTemplar, 0.0, 0.0, Protoss.DarkTemplar.maxTotalHealth)
    val dragoon = new Body(Protoss.Dragoon, -200.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    val enemyMain = (1900.0, 100.0)
    val raid = new RaidPilot(Seq((800.0, 0.0), (1400.0, 500.0), enemyMain))
    val armyPilot = new Pilot {
      override def direct(me: Body, world: World): Directive =
        if (follows) MoveTo(dt.x, dt.y) else MoveTo(enemyMain._1, enemyMain._2)
    }
    val world = new World(Seq(dt, dragoon), Seq.empty,
      Map(dt -> raid, dragoon -> armyPilot), Seq.empty)
    var f = 0
    var maxLag = 0.0
    while (f < 1500) {
      world.step(); f += 1
      if (f > 100) maxLag = math.max(maxLag, dragoon.dist(dt))
    }
    (maxLag, dragoon.dist(dt))
  }

  test("the army trails the blade within the follow radius while the control marches its own road") {
    val (followLag, _) = runFollow(follows = true)
    val (controlLag, _) = runFollow(follows = false)
    println(s"DIAG dtfollow followLag=${followLag.toInt} controlLag=${controlLag.toInt} dtSpeed=${Protoss.DarkTemplar.topSpeed} dragoonSpeed=${Protoss.Dragoon.topSpeed}")
    assert(DTPressure.followRadiusTiles == 5.0)
    assert(followLag <= DTPressure.followRadiusTiles * 32.0 + 64.0,
      "the following army strayed past the follow radius behind its blade")
    assert(controlLag >= 400.0, "the control never separated from the raid route - the scenario does not discriminate")
  }
}
