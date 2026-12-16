package starengine

import Micro.Actions.Protoss.Zealot.DuelDecision
import Tactic.Squads.Decisions.RetreatEligibility
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Retreat eligibility: only the front forty percent nearest the
 * enemy may start a retreat; the rear dresses or engages instead.
 * The pilot ranks the pack by engine distance to the nearest foe
 * and feeds the shipped RetreatEligibility kernel; a dying front
 * hull retreats, a dying rear hull never does. Far world: the
 * rear beyond formation range dresses (holds), the front chases.
 */
class RetreatEligibilityScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Retreat.name) }

  private class EligibilityPilot(home: (Double, Double)) extends Pilot {
    var retreats = 0
    var dresses = 0

    override def direct(me: Body, world: World): Directive = {
      val foes = (if (world.ours.contains(me)) world.foes else world.ours).filter(_.alive)
      val nearest = foes.sortBy(me.dist).headOption.getOrElse(return Hold)
      val mates = matesOf(me, world).filter(_.alive)
      def nearestTiles(b: Body): Double =
        foes.map(f => b.dist(f) / 32.0).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
      val ranked = mates.map(m => m -> nearestTiles(m)).sortBy(_._2)
      val rank = ranked.indexWhere(_._1 eq me)
      val eligible = RetreatEligibility.mayRetreat(rank, ranked.size)
      val distTiles = nearestTiles(me)
      if (eligible && me.hp < DuelDecision.dyingBelowHp) {
        retreats += 1

        MoveTo(home._1, home._2)
      } else if (RetreatEligibility.shouldDress(eligible, distTiles, 12.0)) {
        dresses += 1

        Hold
      } else if (me.dist(nearest) <= me.rangeAgainst(nearest)) Hold
      else Chase(nearest)
    }
  }

  private def matesOf(me: Body, world: World): Seq[Body] =
    if (world.ours.contains(me)) world.ours else world.foes

  private def line(y: Double, hp: Double = Protoss.Zealot.maxTotalHealth): Seq[Body] =
    (0 until 5).map(i => new Body(Protoss.Zealot, 600.0 + i * 32.0, y, hp))

  test("the front retreats dying, the rear never starts one") {
    val ours = line(100.0)
    ours(0).hp = 5.0
    ours(4).hp = 5.0
    val foes = line(132.0)
    foes.foreach(_.passive = true)
    val pilots = ours.map(b => b -> new EligibilityPilot((b.x, -200.0)))
    val world = new World(ours, foes, pilots.toMap, Seq.empty)
    world.run(10)

    println(s"DIAG eligibility frontRetreats=${pilots(0)._2.retreats} rearRetreats=${pilots(4)._2.retreats}")
    assert(pilots(0)._2.retreats > 0, "a dying front hull retreats")
    assert(pilots(4)._2.retreats == 0, "a dying rear hull never starts a retreat")
  }

  test("far rear hulls dress, the front chases") {
    val ours = line(100.0)
    val foes = line(700.0)
    foes.foreach(_.passive = true)
    val pilots = ours.map(b => b -> new EligibilityPilot((b.x, -200.0)))
    val world = new World(ours, foes, pilots.toMap, Seq.empty)
    world.run(10)

    println(s"DIAG eligibility farDress front=${pilots(0)._2.dresses} rear=${pilots(4)._2.dresses}")
    assert(pilots(4)._2.dresses > 0, "a far rear hull dresses with the line")
    assert(pilots(0)._2.dresses == 0, "the front hull chases instead of dressing")
  }
}
