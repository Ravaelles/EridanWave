package starengine

import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Burrow (engine addition, Body.burrowed): rooted underground
 * (orders stand, the body never moves), hidden from guns and
 * fog stamps unless a detector reveals it, still shooting -
 * the lurker ambush the production detection reads key on.
 * Off by default like cloak.
 */
class BurrowScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.DT.name + StarEngineTags.Scout.name) }

  private class HunterPilot extends Pilot {
    override def direct(me: Body, world: World): Directive =
      world.visibleFoes.filter(_.alive).sortBy(me.dist).headOption match {
        case Some(target) => Chase(target)
        case None         => MoveTo(900.0, 0.0)
      }
  }

  private def run(burrowed: Boolean, withObserver: Boolean): (Body, Body, Body) = {
    val lurker = new Body(Zerg.Lurker, 0.0, 0.0, Zerg.Lurker.maxTotalHealth)
    lurker.burrowed = burrowed
    val zealot = new Body(Protoss.Zealot, -400.0, 0.0, Protoss.Zealot.maxTotalHealth)
    val observer = new Body(Protoss.Observer, -100.0, 0.0, Protoss.Observer.maxTotalHealth)
    val lurkerPilot = new Pilot {
      override def direct(me: Body, world: World): Directive = MoveTo(500.0, 0.0)
    }
    val pilots = scala.collection.mutable.Map[Body, Pilot](
      lurker -> lurkerPilot,
      zealot -> new HunterPilot)
    val ours = Seq(zealot) ++ (if (withObserver) {
      pilots(observer) = new Pilots.Hold
      Seq(observer)
    } else Seq.empty)
    val world = new World(ours, Seq(lurker), pilots.toMap, Seq.empty)
    var f = 0
    while (f < 500) { world.step(); f += 1 }
    (lurker, zealot, observer)
  }

  test("burrowed lurker: rooted, hidden, still shooting from underground") {
    val (lurker, zealot, _) = run(burrowed = true, withObserver = false)
    println(s"DIAG burrow lurkerHp=${lurker.hp.toInt} lurkerX=${lurker.x.toInt} zealotHp=${zealot.hp.toInt} zealotX=${zealot.x.toInt}")
    assert(lurker.x == 0.0, "the burrowed lurker moved under a move order")
    assert(lurker.hp == lurker.maxHp, "the hidden lurker took fire it should never have drawn")
    assert(zealot.hp < zealot.maxHp, "the burrowed lurker never fired - the scenario does not discriminate")
    assert(zealot.x > 400.0, "the zealot never walked past the ambush")
  }

  test("a detector reveals the burrowed lurker and the hunter turns on it") {
    val (lurker, _, _) = run(burrowed = true, withObserver = true)
    val (unburrowed, _, _) = run(burrowed = false, withObserver = false)
    println(s"DIAG burrow-revealed lurkerHp=${lurker.hp.toInt} unburrowedHp=${unburrowed.hp.toInt}")
    assert(lurker.hp < lurker.maxHp, "the revealed lurker drew no fire from the hunter")
    assert(unburrowed.hp < unburrowed.maxHp, "the unburrowed control never drew fire - the scenario does not discriminate")
  }
}
