package starengine

import Gameplans.All.BaseCannonFloor
import Placement.Architecture.ArchitecturalAssessment
import ProxyBwapi.Races.Protoss
import Utilities.Time.Forever
import org.scalatest.funsuite.AnyFunSuite

/**
 * Per-base cannon floor on engine time (owner order): every
 * base holds two Photon Cannons, three at a rich bank. The
 * script mirrors the GlobalTech seam per tick - a pylon order
 * per base (the BuildDefense prerequisite leg), then cannon
 * orders up to BaseCannonFloor.wanted(wallet) - through the
 * shipped MacroLite gates (insertAt / scanAcceptable tiers /
 * builderNow) with engine-native power-gated warps. Cannon
 * tiles sit outside Nexus psi, so cannon warps tick only once
 * the base pylon lands: the power chain is part of the proof.
 * Placement generation itself is not exercised (supplied
 * slots, the documented MacroLite limit).
 */
class BaseCannonFloorScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Production.name + StarEngineTags.Static.name) }

  private class ProbePilot(harness: MacroLite) extends Pilot {
    override def direct(me: Body, world: World): Directive =
      harness.orderFor(me) match {
        case Some(order) if order.paid => BuildAt(order.building)
        case Some(order)               => MoveTo(order.building.x, order.building.y)
        case None                      => Hold
      }
  }

  private def warping(kind: ProxyBwapi.UnitClasses.UnitClass, x: Double, y: Double): Body = {
    val body = new Body(kind, x, y, kind.maxTotalHealth)
    body.remainingBuildFrames = kind.buildFramesFull
    body
  }

  private final case class BaseGeom(nexus: Body, pylon: Body, cannons: Seq[Body])

  private case class FloorResult(
      completedPerBase: Seq[Int],
      orderedPerBase: Seq[Int],
      firstCannonDoneFrame: Int,
      pylonDoneFrames: Seq[Int],
      mineralsLeft: Double)

  private def runFloor(startMinerals: Double, withPylon: Boolean): FloorResult = {
    val forge = new Body(Protoss.Forge, 1500.0, 400.0, Protoss.Forge.maxTotalHealth)
    def baseAt(x: Double): BaseGeom = {
      val nexus = new Body(Protoss.Nexus, x, 0.0, Protoss.Nexus.maxTotalHealth)
      val pylon = warping(Protoss.Pylon, x + 400.0, 0.0)
      val cannons = Seq(
        warping(Protoss.PhotonCannon, x + 480.0, 120.0),
        warping(Protoss.PhotonCannon, x + 500.0, 0.0),
        warping(Protoss.PhotonCannon, x + 480.0, -120.0))
      BaseGeom(nexus, pylon, cannons)
    }
    val bases = Seq(baseAt(0.0), baseAt(3000.0))
    val probes = Seq(200.0, 3200.0).flatMap(x =>
      Seq(-100.0, 100.0).map(y => new Body(Protoss.Probe, x, y, Protoss.Probe.maxTotalHealth)))
    val harness = new MacroLite(minerals = startMinerals, gas = 0.0, incomeMineralsPerFrame = 0.0, incomeGasPerFrame = 0.0)
    val pilots = scala.collection.mutable.Map[Body, Pilot](
      forge -> new Pilots.Hold,
      bases(0).nexus -> new Pilots.Hold,
      bases(1).nexus -> new Pilots.Hold)
    probes.foreach(p => pilots(p) = new ProbePilot(harness))
    val ours = Seq(forge) ++ bases.flatMap(b => Seq(b.nexus, b.pylon) ++ b.cannons) ++ probes
    val world = new World(ours, Seq.empty, pilots.toMap, Seq.empty)

    // The GlobalTech seam, scripted: pylon per base first, then
    // cannons up to the floor the wallet currently buys.
    def tickOrders(): Unit = {
      val wanted = BaseCannonFloor.wanted(harness.minerals)
      bases.foreach { b =>
        if (withPylon && ! harness.orders.exists(o => o.building == b.pylon))
          harness.request(Protoss.Pylon, urgent = false, b.pylon,
            () => (ArchitecturalAssessment.Accepted, 0, false))
        val have = harness.orders.count(o => o.kind == Protoss.PhotonCannon && b.cannons.contains(o.building))
        b.cannons.drop(have).take(wanted - have).foreach { slot =>
          harness.request(Protoss.PhotonCannon, urgent = false, slot,
            () => (ArchitecturalAssessment.Unpowered, Forever(),
              b.pylon.complete && b.pylon.dist(slot) <= World.PsiRadiusPx))
        }
      }
    }

    var firstCannonDone = -1
    var f = 0
    while (f < 30000) {
      tickOrders()
      harness.step(world)
      world.step()
      f += 1
      if (firstCannonDone < 0 && bases.flatMap(_.cannons).exists(_.complete))
        firstCannonDone = world.frame
      val wantedNow = BaseCannonFloor.wanted(harness.minerals)
      val doneEnough = bases.forall(b => b.cannons.count(_.complete) >= wantedNow)
      val allOrdered = bases.forall(b =>
        harness.orders.count(o => o.kind == Protoss.PhotonCannon && b.cannons.contains(o.building)) >= wantedNow)
      if (f > 100 && doneEnough && allOrdered) f = 30000
    }
    FloorResult(
      completedPerBase = bases.map(b => b.cannons.count(_.complete)),
      orderedPerBase = bases.map(b =>
        harness.orders.count(o => o.kind == Protoss.PhotonCannon && b.cannons.contains(o.building))),
      firstCannonDoneFrame = firstCannonDone,
      pylonDoneFrames = bases.map(b => if (b.pylon.complete) 1 else -1),
      mineralsLeft = harness.minerals)
  }

  test("two cannons per base at a poor bank, powered by the base pylon") {
    val r = runFloor(startMinerals = 900.0, withPylon = true)
    println(s"DIAG cannonfloor poor done=${r.completedPerBase} ordered=${r.orderedPerBase} pylons=${r.pylonDoneFrames} firstCannon=${r.firstCannonDoneFrame} minerals=${r.mineralsLeft}")
    assert(r.pylonDoneFrames.forall(_ > 0), "a base pylon never warped in")
    assert(r.completedPerBase == Seq(2, 2), "each base must complete exactly the two-cannon floor")
    assert(r.orderedPerBase == Seq(2, 2), "the poor bank ordered past the floor")
    assert(r.mineralsLeft == 900.0 - 2 * 100.0 - 4 * 150.0, s"wallet reads ${r.mineralsLeft}, prices must land exactly once")
  }

  test("three cannons per base at a rich bank") {
    val r = runFloor(startMinerals = 5000.0, withPylon = true)
    println(s"DIAG cannonfloor rich done=${r.completedPerBase} ordered=${r.orderedPerBase} pylons=${r.pylonDoneFrames} minerals=${r.mineralsLeft}")
    assert(r.completedPerBase == Seq(3, 3), "each base must complete the three-cannon rich floor")
    assert(r.orderedPerBase == Seq(3, 3), "the rich bank never ordered the third cannon")
    assert(r.mineralsLeft == 5000.0 - 2 * 100.0 - 6 * 150.0, s"wallet reads ${r.mineralsLeft}, prices must land exactly once")
  }

  test("without the base pylon the floor cannons never warp") {
    val r = runFloor(startMinerals = 5000.0, withPylon = false)
    println(s"DIAG cannonfloor nopylon done=${r.completedPerBase} ordered=${r.orderedPerBase} pylons=${r.pylonDoneFrames}")
    assert(r.orderedPerBase == Seq(3, 3), "the orders never queued - the scenario does not discriminate")
    assert(r.completedPerBase == Seq(0, 0), "an unpowered cannon warped - physics broken")
    assert(r.firstCannonDoneFrame < 0, "a cannon completed with no power to tick it")
  }
}
