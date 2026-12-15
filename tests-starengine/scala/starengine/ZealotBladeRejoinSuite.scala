package starengine

import Mathematics.Maff
import ProxyBwapi.Races.{Protoss, Zerg}
import Tactic.Squads.Decisions.SquadRally
import org.scalatest.funsuite.AnyFunSuite

/**
 * Blade rejoin (owner order, Steamhammer scatter): a zealot chasing a
 * melee victim with no enemy inside three tiles turns back to its
 * nearest blade instead of trickling alone across the map. The test
 * runs a chase that can never catch (lings outrun blades), so a hull
 * without the rule would walk off the map - with it, the chase stays
 * bounded and the ball stays a ball.
 */
class ZealotBladeRejoinSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n ->
      (s + StarEngineTags.Zealot.name + StarEngineTags.Ling.name +
        StarEngineTags.PvZ.name + StarEngineTags.Cohesion.name) }

  /** Chaser pilot, production order: chase the melee victim while foes
    * crowd, walk the nearest blade once the duel runs dry. */
  private class ChasePilot(home: (Double, Double)) extends Pilot {
    var rejoinFires = 0
    var chaseFires = 0
    var maxDistHome = 0.0

    override def direct(me: Body, world: World): Directive = {
      maxDistHome = math.max(maxDistHome, math.hypot(me.x - home._1, me.y - home._2))
      val mate = Maff.minBy(world.ours.view.filter(b => b.alive && b.kind == Protoss.Zealot && (b ne me)))(me.dist)
      val foeNear = world.foes.exists(f => f.alive && me.dist(f) / 32.0 <= SquadRally.bladeClearTiles)
      val victim = world.nearestFoeOf(me, world.foes, (a, b) => a.canHit(b) && b.kind.melee)
      val mateFar = mate.exists(m => me.dist(m) / 32.0 > SquadRally.bladeMateTiles)
      if (victim.isDefined && ! foeNear && mateFar) {
        rejoinFires += 1
        MoveTo(mate.get.x, mate.get.y)
      } else victim match {
        case Some(ling) => chaseFires += 1; Chase(ling)
        case None       => MoveTo(home._1, home._2)
      }
    }
  }

  test("a chase past three tiles of clear ground turns back to the blades") {
    // A holds at home while a ling flees south forever (lings outrun
    // blades, so an unbound chase never ends). B starts on top of the
    // ling and chases: once the duel runs dry of nearby foes it must
    // walk back north instead of following the ling off the map.
    val home = (0.0, 0.0)
    val holder = new Body(Protoss.Zealot, 0.0, 0.0, Protoss.Zealot.maxTotalHealth)
    val chaser = new Body(Protoss.Zealot, 0.0, 32.0, Protoss.Zealot.maxTotalHealth)
    val ling = new Body(Zerg.Zergling, 0.0, 96.0, Zerg.Zergling.maxTotalHealth)
    val pilot = new ChasePilot(home)
    val world = new World(
      Seq(holder, chaser), Seq(ling),
      Map(holder -> new Pilots.Hold, chaser -> pilot, ling -> new Pilots.Flee(w => w.ours)),
      Seq.empty)
    var f = 0
    while (f < 1500 && chaser.alive) { world.step(); f += 1 }
    val endDist = math.hypot(chaser.x - home._1, chaser.y - home._2)
    println(s"DIAG rejoins=${pilot.rejoinFires} chases=${pilot.chaseFires} maxOut=${(pilot.maxDistHome / 32).toInt} end=${(endDist / 32).toInt} lingAlive=${ling.alive}")
    assert(pilot.rejoinFires > 0, "the chase never broke off toward the blades")
    assert(endDist <= 3 * 32.0, f"chaser never came home, ends ${endDist / 32}%.1f tiles out")
    assert(ling.alive, "the test proves bounded chasing, not a kill")
  }
}
