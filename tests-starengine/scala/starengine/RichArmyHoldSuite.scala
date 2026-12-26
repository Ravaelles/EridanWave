package starengine

import Information.Battles.Types.JudgmentModifiers
import ProxyBwapi.Races.{Protoss, Zerg}
import bwapi.UpgradeType
import org.scalatest.funsuite.AnyFunSuite

/**
 * Rich-army no-retreat (owner order 2026-12-25, review fix
 * 2026-12-26): at 190+ supply and 1200+ minerals the Abuse
 * step-back (and every other Combat retreat source) is gated
 * off - the hull stands its ground and trades. The pilot
 * mirrors the shipped Abuse shape stripped to the duel:
 * treated checks JudgmentModifiers.richArmyHoldApplies with
 * the rich bank inputs and never steps back; the control
 * (poor bank) abuse-steps away whenever the ling closes
 * inside three tiles, exactly the pre-fix shuffle.
 */
class RichArmyHoldSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Retreat.name) }

  private class DragoonPilot(ling: => Body, rich: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val dist = me.dist(ling)
      val inRange = dist <= me.rangeAgainst(ling)
      val hold = JudgmentModifiers.richArmyHoldApplies(
        supplyUsed200 = if (rich) 199 else 100,
        minerals = if (rich) 2000 else 100)
      if ( ! hold && dist < 3 * 32.0) {
        // Abuse step-back shape: away from the threat, rifle range kept
        val dx = me.x - ling.x
        val dy = me.y - ling.y
        val d = math.max(1.0, math.hypot(dx, dy))
        MoveTo(me.x + dx / d * 160.0, me.y + dy / d * 160.0)
      } else if (inRange) Hold
      else Chase(ling)
    }
  }

  private class LingPilot extends Pilot {
    override def direct(me: Body, world: World): Directive =
      world.ours.view.filter(_.alive).sortBy(me.dist).headOption.map(f => Chase(f): Directive).getOrElse(Hold)
  }

  private def run(rich: Boolean): (Body, Body, Double) = {
    val dragoon = new Body(Protoss.Dragoon, 1000.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    val ling = new Body(Zerg.Zergling, 1300.0, 0.0, Zerg.Zergling.maxTotalHealth)
    ling.upgrades = Map(UpgradeType.Zerg_Melee_Attacks -> 2, UpgradeType.Zerg_Carapace -> 1)
    def pilot = new DragoonPilot(ling, rich)
    val world = new World(Seq(dragoon), Seq(ling),
      Map(dragoon -> pilot, ling -> new LingPilot), Seq.empty)
    var minX = dragoon.x
    var i = 0
    while (i < 900 && dragoon.alive && ling.alive) {
      world.step()
      minX = math.min(minX, dragoon.x)
      i += 1
    }
    (dragoon, ling, minX)
  }

  test("a rich-bank dragoon stands and trades instead of abuse-stepping") {
    val (treated, treatedLing, treatedMinX) = run(rich = true)
    val (control, _, controlMinX) = run(rich = false)
    println(s"DIAG rich dragoonX=${treated.x.toInt} minX=${treatedMinX.toInt} hp=${treated.hp.toInt} lingAlive=${treatedLing.alive}; " +
      s"poor minX=${controlMinX.toInt} hp=${control.hp.toInt}")
    assert(!JudgmentModifiers.richArmyHoldApplies(supplyUsed200 = 100, minerals = 100))
    assert(JudgmentModifiers.richArmyHoldApplies(supplyUsed200 = 199, minerals = 2000))
    assert(treatedMinX >= 968.0, "rich dragoon stepped back under the hold")
    assert(controlMinX < treatedMinX - 20.0, "poor-bank control never abuse-stepped - the scenario does not discriminate")
  }
}
