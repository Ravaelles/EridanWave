package starengine

import ProxyBwapi.Races.Protoss
import Tactic.Squads.Decisions.RetreatHome
import org.scalatest.funsuite.AnyFunSuite

/**
 * Dragoon-mass retreat (owner order, BetaStar): a dragoon below
 * +25% of the enemy dragoon count never trades - ordinary
 * retreat owns the hull. The pilot calls the shipped kernel
 * on live counts (ours 2 vs theirs 3: 2 < 3.75, the bar bites)
 * and flees the centroid; the control pilot is the old duel:
 * close and trade at a structural disadvantage. Enemy holds
 * its line and answers fire like the game.
 */
class DragoonMassRetreatScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Retreat.name) }

  private class MassPilot(retreatWhenOutnumbered: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val ours = world.ours.count(o => o.alive && o.kind == Protoss.Dragoon)
      val foes = world.foes.count(f => f.alive && f.kind == Protoss.Dragoon)
      if (retreatWhenOutnumbered && RetreatHome.dragoonMassRetreat(ours, foes)) {
        val liveFoes = world.foes.filter(_.alive)
        val cx = liveFoes.map(_.x).sum / liveFoes.size
        val cy = liveFoes.map(_.y).sum / liveFoes.size
        val dx = me.x - cx
        val dy = me.y - cy
        val d = math.max(1.0, math.hypot(dx, dy))

        MoveTo(me.x + dx / d * 320.0, me.y + dy / d * 320.0)
      } else {
        world.foes.filter(_.alive).sortBy(me.dist).headOption match {
          case Some(foe) => Chase(foe)
          case None      => Hold
        }
      }
    }
  }

  private def run(withMassRule: Boolean): (Seq[Body], Seq[Body], Double) = {
    val ours = Seq(
      new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 0.0, 120.0, Protoss.Dragoon.maxTotalHealth))
    val foes = Seq(0.0, 60.0, 120.0).map(y =>
      new Body(Protoss.Dragoon, 520.0, y, Protoss.Dragoon.maxTotalHealth))
    val pilots: Map[Body, Pilot] = ours.map(o => o -> new MassPilot(withMassRule)).toMap ++
      foes.map(f => f -> new Pilots.Hold).toMap
    val world = new World(ours, foes, pilots, Seq.empty)
    var f = 0
    while (f < 900 && ours.exists(_.alive) && foes.exists(_.alive)) { world.step(); f += 1 }
    val nearest = ours.filter(_.alive).map(o => foes.filter(_.alive).map(o.dist).reduceOption(_ min _).getOrElse(0.0)).reduceOption(_ min _).getOrElse(0.0)
    (ours, foes, nearest)
  }

  test("two dragoons refuse a three-dragoon trade and live; trading in, they do not") {
    val (retreatOurs, _, retreatNearest) = run(withMassRule = true)
    val (fightOurs, _, _) = run(withMassRule = false)
    println(s"DIAG retreat alive=${retreatOurs.count(_.alive)} hp=${retreatOurs.map(_.hp).sum.toInt} nearest=${retreatNearest.toInt}")
    println(s"DIAG fight alive=${fightOurs.count(_.alive)} hp=${fightOurs.map(_.hp).sum.toInt}")
    assert(retreatOurs.forall(_.alive), "a retreating dragoon died to a mass it was ordered to refuse")
    assert(retreatOurs.forall(_.hp == Protoss.Dragoon.maxTotalHealth), "a retreating dragoon took fire it was ordered never to trade into")
    assert(retreatNearest > 240.0, "the retreating dragoons never opened the distance")
    assert(fightOurs.count(_.alive) < 2 || fightOurs.exists(_.hp < Protoss.Dragoon.maxTotalHealth * 0.5),
      "the control duel walked away untouched - the scenario does not discriminate")
  }
}
