package starengine

import ProxyBwapi.Races.{Protoss, Terran}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Settle-travel firing (review fix 2026-12-25, HaoPan trace
 * f25424+: dragoons in the enemy base cycled Push/Settle around
 * buildings without firing). Root cause in
 * Combat.travelToStation: the spacing-force check short-circuited
 * attackIfReady(), so in a crowded pack (spacing always nonzero)
 * a ready gun with its building target in range never got a
 * volley off while dressing on slots. The pilot mirrors the
 * shipped travel condition both ways: treated evaluates the
 * attack first (fires), control keeps the spacing-skip shape
 * (shuffles to the slot forever - the mate follows at spacing
 * distance, so the skip never clears).
 */
class DragoonSettleFireSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Formation.name) }

  private val slotX = 0.0

  private class SettlePilot(building: => Body, mate: => Body, attackFirst: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val inRange = me.dist(building) <= me.rangeAgainst(building)
      val crowded = me.dist(mate) < 96.0
      def attack(): Directive = if (me.cooldownLeft == 0) Chase(building) else Hold
      if (attackFirst) {
        if (inRange && me.cooldownLeft == 0) return attack()
        if (inRange) return Hold
      } else if (!crowded && inRange && me.cooldownLeft == 0) {
        return attack()
      }
      MoveTo(slotX, me.y)
    }
  }

  private class TagalongPilot(lead: => Body) extends Pilot {
    override def direct(me: Body, world: World): Directive =
      MoveTo(lead.x + 30.0, lead.y)
  }

  private def run(attackFirst: Boolean): (Body, Body) = {
    val dragoon = new Body(Protoss.Dragoon, 300.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    val mate = new Body(Protoss.Dragoon, 330.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    val factory = new Body(Terran.Factory, 410.0, 0.0, Terran.Factory.maxTotalHealth)
    factory.passive = true
    def pilot = new SettlePilot(factory, mate, attackFirst)
    def matePilot = new TagalongPilot(dragoon)
    val world = new World(Seq(dragoon, mate), Seq(factory),
      Map(dragoon -> pilot, mate -> matePilot, factory -> new Pilots.Hold), Seq.empty)
    var i = 0
    while (i < 900) { world.step(); i += 1 }
    (dragoon, factory)
  }

  test("a settling dragoon fires on the building in range instead of shuffling to its slot") {
    val (treated, treatedFactory) = run(attackFirst = true)
    val (control, controlFactory) = run(attackFirst = false)
    println(s"DIAG treated dragoonX=${treated.x.toInt} factoryHp=${treatedFactory.hp.toInt}; " +
      s"control dragoonX=${control.x.toInt} factoryHp=${controlFactory.hp.toInt}")
    assert(treatedFactory.hp < Terran.Factory.maxTotalHealth, "attack-first dragoon never fired on the building in range")
    // The spacing-skip control gets at most the engine's opening
    // auto-volley before shuffling out of range; the treated hull
    // empties the building. The gap is the verdict.
    assert(controlFactory.hp > treatedFactory.hp + 500.0, "spacing-skip control emptied the building anyway - the scenario does not discriminate")
    assert(control.x < 150.0, "spacing-skip control never shuffled home to its slot")
  }
}
