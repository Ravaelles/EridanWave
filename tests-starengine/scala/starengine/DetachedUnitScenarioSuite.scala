package starengine

import Debugging.DetachedUnitAudit
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Detached-unit detector in engine physics (owner order
 * 2026-12-22): three dragoons hold an assigned slot line while
 * the front hull's pilot charges the enemy instead - the live
 * 8Drag disease shape (one hull torn away from ally and slot
 * while the formation hold forbids breaking). The production
 * DetachedUnitAudit.isDetached kernel is the judge: slot-seeking
 * hulls must never flag, the charging hull must flag by the
 * time it is hundreds of pixels from both. Mirrors the kernel,
 * not Combat.perform - the live half (force summation) stays
 * with the detached-unit.log audit.
 */
class DetachedUnitScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Formation.name) }

  private class SlotPilot(slotX: Double, slotY: Double) extends Pilot {
    override def direct(me: Body, world: World): Directive = MoveTo(slotX, slotY)
  }

  private class ChargePilot extends Pilot {
    override def direct(me: Body, world: World): Directive =
      world.foes.filter(_.alive).sortBy(me.dist).headOption.map(f => MoveTo(f.x, f.y)).getOrElse(Hold)
  }

  private def edgeTo(a: Body, b: Body): Double = Math.max(a.dist(b) - 32.0, 0.0)

  test("a charging hull detaches from ally and slot while slot-holders stay dressed") {
    val hp = Protoss.Dragoon.maxTotalHealth
    val holderA = new Body(Protoss.Dragoon, 0.0, 0.0, hp)
    val holderB = new Body(Protoss.Dragoon, 0.0, 64.0, hp)
    val charger = new Body(Protoss.Dragoon, 0.0, 128.0, hp)
    val foe = new Body(Protoss.Dragoon, 900.0, 64.0, hp)
    val slots: Map[Body, (Double, Double)] = Map(
      holderA -> (0.0, 0.0), holderB -> (0.0, 64.0), charger -> (0.0, 128.0))
    val world = new World(
      Seq(holderA, holderB, charger),
      Seq(foe),
      Map(holderA -> new SlotPilot(0.0, 0.0), holderB -> new SlotPilot(0.0, 64.0), charger -> new ChargePilot),
      Seq.empty)
    while (world.frame < 400 && charger.alive) world.step()

    def detached(b: Body): Boolean = {
      val (sx, sy) = slots(b)
      val slotDist = Math.hypot(b.x - sx, b.y - sy)
      val allyEdge = Seq(holderA, holderB, charger).filter(o => !(o eq b)).map(edgeTo(b, _)).min
      DetachedUnitAudit.isDetached(allyEdge, slotDist, holdingFormation = true)
    }

    assert(Math.hypot(holderA.x, holderA.y) < 32.0, "slot holder A drifted from its slot")
    assert(Math.hypot(holderB.x, holderB.y - 64.0) < 32.0, "slot holder B drifted from its slot")
    assert( ! detached(holderA), "slot holder A flagged detached")
    assert( ! detached(holderB), "slot holder B flagged detached")
    assert(charger.x > 300.0, "charger never tore away toward the enemy")
    assert(detached(charger), "charging hull not flagged detached from ally and slot")
  }
}
