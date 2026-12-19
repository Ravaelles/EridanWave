package starengine

import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Body collision (engine addition, opt-in Constraint): hulls
 * push apart to the sum of their real radii instead of passing
 * through each other, so separation and cohesion geometry stop
 * being pilot convention. Arms discriminate treatment from
 * control on identical geometry: without the constraint the
 * same pilots cross through each other and walk into buildings.
 */
class CollisionScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.March.name + StarEngineTags.Cohesion.name) }

  private def zealot(x: Double, y: Double): Body =
    new Body(Protoss.Zealot, x, y, Protoss.Zealot.maxTotalHealth)

  private class Goto(gx: Double, gy: Double) extends Pilot {
    override def direct(me: Body, world: World): Directive = MoveTo(gx, gy)
  }

  private case class CrossResult(minDist: Double, aHome: Boolean, bHome: Boolean)

  private def runCross(withPush: Boolean): CrossResult = {
    val a = zealot(0.0, 0.0)
    val b = zealot(1000.0, 20.0)
    val pilots: Map[Body, Pilot] = Map[Body, Pilot](a -> new Goto(1000.0, 20.0), b -> new Goto(0.0, 0.0))
    val constraints: Seq[Constraint] = if (withPush) Seq(Constraints.PushApart()) else Seq.empty
    val world = new World(Seq(a, b), Seq.empty, pilots, constraints)
    var minDist = Double.MaxValue
    var f = 0
    while (f < 1200) {
      world.step()
      f += 1
      minDist = math.min(minDist, a.dist(b))
    }
    CrossResult(minDist, a.dist(new Body(Protoss.Zealot, 1000.0, 20.0, 1.0)) < 32.0,
      b.dist(new Body(Protoss.Zealot, 0.0, 0.0, 1.0)) < 32.0)
  }

  test("overlapping hulls separate to the sum of their radii; without push they stack") {
    val a = zealot(0.0, 0.0)
    val b = zealot(10.0, 0.0)
    val want = Constraints.PushApart.radiusOf(a) + Constraints.PushApart.radiusOf(b)
    val pushed = new World(Seq(a, b), Seq.empty,
      Map[Body, Pilot](a -> new Pilots.Hold, b -> new Pilots.Hold), Seq(Constraints.PushApart()))
    pushed.step()
    println(s"DIAG collision stack want=$want dist=${a.dist(b)}")
    assert(a.dist(b) >= want - 0.001, "the push left hulls overlapping")

    val c = zealot(0.0, 0.0)
    val d = zealot(10.0, 0.0)
    val plain = new World(Seq(c, d), Seq.empty,
      Map[Body, Pilot](c -> new Pilots.Hold, d -> new Pilots.Hold), Seq.empty)
    plain.step()
    assert(c.dist(d) < want, "the control separated without the constraint - the scenario does not discriminate")
  }

  test("crossing hulls pass around each other instead of through") {
    val pushed = runCross(withPush = true)
    val plain = runCross(withPush = false)
    val want = 2 * Constraints.PushApart.radiusOf(zealot(0.0, 0.0))
    println(s"DIAG collision cross want=$want pushedMin=${pushed.minDist} plainMin=${plain.minDist} pushedHome=${pushed.aHome}/${pushed.bHome}")
    assert(plain.minDist < want, "the control never overlapped - the geometry does not discriminate")
    assert(pushed.minDist >= want - 0.001, "pushed hulls overlapped mid-crossing")
    assert(pushed.aHome && pushed.bHome, "pushed hulls never reached their goals")
  }

  test("a pack ordered onto one point stacks without push and spreads with it") {
    // Formation semantics (owner order: collision for formation
    // and melee tests): six zealots share one goal - the push
    // constraint settles them at real separations around it,
    // the control stacks every center on the goal pixel.
    def runPack(withPush: Boolean): (Double, Double) = {
      val pack = (0 until 6).map(i => zealot(i * 17.0, (i % 2) * 23.0))
      val pilots: Map[Body, Pilot] = pack.map(z => z -> new Goto(0.0, 0.0)).toMap
      val constraints: Seq[Constraint] = if (withPush) Seq(Constraints.PushApart()) else Seq.empty
      val world = new World(pack, Seq.empty, pilots, constraints)
      world.run(900)
      val alive = pack.filter(_.alive)
      val minPair = alive.indices.flatMap(i => alive.indices.filter(_ > i).map(j => alive(i).dist(alive(j)))).min
      val maxGoal = alive.map(z => z.dist(new Body(Protoss.Zealot, 0.0, 0.0, 1.0))).max
      (minPair, maxGoal)
    }

    val (treatedMin, treatedGoal) = runPack(withPush = true)
    val (controlMin, _) = runPack(withPush = false)
    println(s"DIAG collision pack treatedMin=$treatedMin treatedGoal=$treatedGoal controlMin=$controlMin")
    assert(controlMin < 2.0, "the control pack never stacked - the scenario does not discriminate")
    assert(treatedMin > controlMin + 10.0, "the pushed pack did not spread past the stack")
    assert(treatedGoal < 96.0, "the pushed pack settled nowhere near the shared goal")
  }

  test("a mobile hull stops at a building face instead of entering it") {
    val cannon = new Body(Protoss.PhotonCannon, 500.0, 0.0, Protoss.PhotonCannon.maxTotalHealth)
    val walker = zealot(0.0, 0.0)
    val want = Constraints.PushApart.radiusOf(walker) + Constraints.PushApart.radiusOf(cannon)
    val world = new World(Seq(walker, cannon), Seq.empty,
      Map[Body, Pilot](walker -> new Goto(500.0, 0.0), cannon -> new Pilots.Hold),
      Seq(Constraints.PushApart()))
    var f = 0
    while (f < 600) {
      world.step()
      f += 1
    }
    println(s"DIAG collision static want=$want dist=${walker.dist(cannon)} cannonX=${cannon.x}")
    assert(cannon.x == 500.0 && cannon.y == 0.0, "the static hull moved")
    assert(walker.dist(cannon) >= want - 0.001, "the walker entered the building box")
    assert(walker.x < 500.0, "the walker passed through the building")
  }
}
