package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Combat.Decisionmaking.Combat
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Pack cohesion (owner order 2027-01-02, Steamhammer trace
 * f9052-9186): half the army fought (Chase/Approach orders)
 * while the other half walked slots (WalkToSlot/RallyToPack) -
 * a split-brain army where every hull did something different.
 * The rule under test: while ANY packmate has a foe in weapon
 * reach, slot walking is forbidden squad-wide
 * (Combat.slotWalkForbiddenApplies) - all attack or all
 * retreat. The fronts trade from frame zero; the contact read
 * (World.anyFoeInRangeOf) must go true immediately and the
 * ban kernel must forbid slot walking for every hull.
 */
class PackCohesionSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name) }

  /** SlotDresser pilot: walks to its slot and holds (the
    * pre-ban rear-half behavior). */
  private class SlotDresser(slot: Pixel) extends Pilot {
    override def direct(me: Body, world: World): Directive = MoveTo(slot.x.toDouble, slot.y.toDouble)
  }

  test("no slot walking while any packmate fights", StarEngineTags.Dragoon) {
    // Front pair already trading range of the foe line; rear
    // six dressing on slots behind the line.
    val fronts = (0 until 2).map(_ => new Body(Protoss.Dragoon, 200.0, 0.0, Protoss.Dragoon.maxTotalHealth))
    val rears  = (0 until 6).map(i => new Body(Protoss.Dragoon, -400.0 + i * 32.0, 64.0, Protoss.Dragoon.maxTotalHealth))
    val foes   = (0 until 8).map(i => new Body(Protoss.Dragoon, 320.0 + (i % 4) * 32.0, (i / 4) * 64.0 - 32.0, Protoss.Dragoon.maxTotalHealth))
    val ours = fronts ++ rears

    val pilots = scala.collection.mutable.Map.empty[Body, Pilot]
    fronts.foreach(b => pilots(b) = new Pilots.AttackMove(_ => foes, (_, _) => true, (0.0, 0.0)))
    rears.foreach(b => pilots(b) = new SlotDresser(Pixel(b.x.toInt, b.y.toInt)))
    val world = new World(ours, foes.toSeq, pilots.toMap, Seq.empty)

    var contactFrame = -1
    var i = 0
    while (i < 900 && contactFrame < 0) {
      world.step()
      if (world.anyFoeInRangeOf(ours)) contactFrame = world.frame
      i += 1
    }
    assert(contactFrame >= 0, "fronts never traded with the foe line")
    assert(
      Combat.slotWalkForbiddenApplies(hasFormation = true, anyFoeInRange = world.anyFoeInRangeOf(ours)),
      "slot walking must be forbidden squad-wide once anyone fights")
    println(s"DIAG cohesion contactFrame=$contactFrame anyFoeInRange=${world.anyFoeInRangeOf(ours)}")
  }
}

