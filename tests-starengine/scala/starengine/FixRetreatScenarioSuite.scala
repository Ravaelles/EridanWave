package starengine

import Tactic.Squads.Decisions.FixRetreat
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * FixRetreat: a land hull walking a retreat farther than three
 * tiles from its nearest land friend turns back to that friend
 * instead of following the homeward road through the enemy -
 * the High Templar death at Steamhammer f25613 walked exactly
 * that road. The pilot replicates the terminus override (entry
 * past three tiles, release inside one, then the duel owns the
 * hull again); home stands beyond the foe line, so following
 * the retreat answer would cross it.
 */
class FixRetreatScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Retreat.name) }

  private class IsolatedPilot(home: (Double, Double), friend: Body) extends Pilot {
    var latched = false
    var retreating = true
    var minDistToFriend = Double.PositiveInfinity

    override def direct(me: Body, world: World): Directive = {
      val distTiles = me.dist(friend) / 32.0
      minDistToFriend = math.min(minDistToFriend, me.dist(friend))
      if (! latched && FixRetreat.needsReturn(distTiles)) latched = true
      if (latched && FixRetreat.arrived(distTiles)) {
        latched = false
        retreating = false
      }
      if (latched) MoveTo(friend.x, friend.y)
      else if (retreating) MoveTo(home._1, home._2)
      else Hold
    }
  }

  test("an isolated hull under retreat walks back to its nearest friend") {
    val hull = new Body(Protoss.Zealot, 600.0, 300.0, Protoss.Zealot.maxTotalHealth)
    val friend = new Body(Protoss.Zealot, 900.0, 300.0, Protoss.Zealot.maxTotalHealth)
    val foes = Seq(
      new Body(Protoss.Zealot, 600.0, 500.0, Protoss.Zealot.maxTotalHealth),
      new Body(Protoss.Zealot, 700.0, 500.0, Protoss.Zealot.maxTotalHealth))
    foes.foreach(_.passive = true)
    val pilot = new IsolatedPilot((600.0, 700.0), friend)
    val pilots = Map[Body, Pilot](hull -> pilot, friend -> new Pilots.Hold)
    val world = new World(Seq(hull, friend), foes, pilots, Seq.empty)
    world.run(600)

    println(s"DIAG fixretreat endDist=${hull.dist(friend)} minDist=${pilot.minDistToFriend} endY=${hull.y}")
    assert(pilot.minDistToFriend < 32.0, "the hull reaches its friend inside one tile")
    assert(hull.y < 340.0, "the hull never crosses the foe line toward home")
  }
}
