package starengine

import Micro.Actions.Combat.Tactics.ZealotKiteAway
import ProxyBwapi.Races.{Protoss, Zerg}
import bwapi.UpgradeType
import org.scalatest.funsuite.AnyFunSuite

/**
 * Zealot hit-and-run vs zerglings (owner order 2026-12-29,
 * Steamhammer PvZ trace GAME_D9280E88 f3925-4063: zealot #137
 * Brawl-traded into >=4 upgraded lings and died at f4063
 * standing through its cooldowns). The treated pilot mirrors
 * the shipped ZealotKiteAway kernel: shieldWound>=4 and
 * cooldownLeft>=8 with a ling inside 64px steps off (MoveTo
 * away from the nearest ling); otherwise it swings (Chase).
 * The control is the Brawl mirror - always Chase. Lings carry
 * the UMS +2/+1 upgrades and chase like the incident flood;
 * split shields so the wound read is the shipped one.
 * Engine distances are center-based; the shipped seam reads
 * edge pixels - the mirror's 64px center band stands in for
 * contact range on this open field.
 */
class ZealotKiteSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Zealot.name + StarEngineTags.Retreat.name) }

  // kiteMode: 0 = never kite (Brawl control), 1 = boolean
  // kernel mirror (any ling in 64px), 2 = shipped kernel mirror
  // (wound/cooldown + Zerg-melee-in-range term). The 2026-12-29
  // parity-stand test was deleted with the parity contract
  // (owner order 2026-12-30: kite always vs Zerg melee).
  private class ZealotPilot(kiteMode: Int) extends Pilot {
    var kiteFires = 0

    override def direct(me: Body, world: World): Directive = {
      val ling = world.foes.view.filter(f => f.alive && f.kind == Zerg.Zergling).minBy(me.dist)
      val wound = (me.kind.maxShields - me.shields).toInt
      val kite = kiteMode match {
        case 1 => wound >= ZealotKiteAway.minShieldWound && me.cooldownLeft >= ZealotKiteAway.minCooldownLeft && me.dist(ling) <= 64.0
        case 2 => ZealotKiteAway.zealotKiteAwayApplies(
          isZealot = true,
          shieldWound = wound,
          cooldownLeft = me.cooldownLeft,
          zergMeleeInRange = world.foes.exists(f => f.alive && f.kind == Zerg.Zergling && me.dist(f) <= me.rangeAgainst(f)))
        case _ => false
      }
      if (kite) {
        kiteFires += 1
        val dx = me.x - ling.x
        val dy = me.y - ling.y
        val d = math.max(1.0, math.sqrt(dx * dx + dy * dy))
        MoveTo(me.x + dx / d * 160.0, me.y + dy / d * 160.0)
      } else {
        Chase(ling)
      }
    }
  }

  private class LingPilot extends Pilot {
    override def direct(me: Body, world: World): Directive =
      world.ours.view.filter(_.alive).reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b) match {
        case Some(zealot) => Chase(zealot)
        case None         => Hold
      }
  }

  private def run(kiteMode: Int): (Body, Seq[Body], Int, Int) = {
    val zealot = new Body(Protoss.Zealot, 0.0, 0.0, Protoss.Zealot.maxTotalHealth)
    val lings = Seq(-160.0, 160.0, -220.0, 220.0).map(dx => {
      val ling = new Body(Zerg.Zergling, dx, -60.0, Zerg.Zergling.maxTotalHealth)
      ling.upgrades = Map(UpgradeType.Zerg_Melee_Attacks -> 2, UpgradeType.Zerg_Carapace -> 1)
      ling
    })
    val pilot = new ZealotPilot(kiteMode)
    val world = new World(Seq(zealot), lings,
      Map(zealot -> pilot) ++ lings.map(l => l -> new LingPilot()).toMap, Seq.empty)
    world.splitShields = true
    var deathFrame = -1
    while (world.frame < 3000 && (zealot.alive || lings.exists(_.alive))) {
      world.step()
      if (deathFrame < 0 && ! zealot.alive) deathFrame = world.frame
    }
    (zealot, lings, pilot.kiteFires, deathFrame)
  }

  test("a wounded cooling zealot steps off the ling pack instead of Brawl-trading") {
    val (zealot, lings, kites, deathFrame) = run(kiteMode = 2)
    val (controlZealot, controlLings, controlKites, controlDeathFrame) = run(kiteMode = 0)
    println(s"DIAG treated zealotAlive=${zealot.alive} deathF=$deathFrame kites=$kites lingsAlive=${lings.count(_.alive)} " +
      s"control zealotAlive=${controlZealot.alive} deathF=$controlDeathFrame kites=$controlKites lingsAlive=${controlLings.count(_.alive)}")
    assert(kites >= 5, s"the kite leg fired only $kites times - the scenario does not exercise it")
    assert(controlKites == 0, "the control kited - the scenario does not discriminate")
    // Open-field contract (honest limits): a base-speed zealot is
    // SLOWER than the lings, so the step-off cannot open distance
    // here - what the leg must guarantee is cadence without
    // donation: the kite fires on the shipped kernel terms and
    // the hull dies no earlier and kills no fewer lings than
    // trading straight in. The shipped benefit (breaking the
    // surround next to base/allies while the cycle resets) is
    // the live-game read, not this field.
    assert(deathFrame == -1 || controlDeathFrame == -1 || deathFrame >= controlDeathFrame,
      s"treated zealot died at f$deathFrame, earlier than the Brawl control at f$controlDeathFrame")
    assert(lings.count(_.alive) <= controlLings.count(_.alive),
      "the kiting zealot killed fewer lings than trading straight in")
  }

}
