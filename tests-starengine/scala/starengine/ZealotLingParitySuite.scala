package starengine

import Micro.Actions.Combat.Decisionmaking.Combat
import ProxyBwapi.Races.{Protoss, Zerg}
import bwapi.UpgradeType
import org.scalatest.funsuite.AnyFunSuite

/**
 * Zealot-vs-lings geometry (UMS 2Zeal_v_LingUp, owner order
 * 2026-12-24): both upgraded lings start on zealot A, zealot B
 * walks in from the east. Pre-fix, A fell back on any adjacent
 * ling - one potshot per cooldown cycle, retreat through the
 * cooldown (focus log: Fallback/Potshot <-> Retreat every ~28
 * frames, hull draining 160->31 in 140 frames while fleeing) -
 * and died alone; B cycled the same way. At parity the zealots
 * simply win the straight trades once they stand and swing.
 *
 * The pilot mirrors the shipped Combat verdict shape stripped to
 * the duel: treatment gates the fallback through the shipped
 * zealotFallbackApplies kernel (speedlings in weapon range vs
 * friendly melee SQUAD-WIDE - the shipped friendlyMeleeCount read,
 * review fix: the old pilot counted a local 256px radius the
 * shipped seam never used, so it could not catch the seam being
 * wrong), so at 1v2, 2v2 and 3v2 the zealots stand and trade; the
 * control is the pre-fix shape (swing once in range, step back out
 * of it, re-approach), which trades one hit per cycle while the
 * faster lings keep contact. Lings carry +2 melee / +1 carapace
 * (the map's LingUp upgrades) and chase the nearest zealot, like
 * the incident lings did.
 */
class ZealotLingParitySuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Zealot.name + StarEngineTags.Retreat.name) }

  private class ZealotPilot(gated: Boolean) extends Pilot {
    var fallbackFires: Int = 0
    var firesWhileBothAlive: Int = 0

    override def direct(me: Body, world: World): Directive = {
      val lingsInRange = world.foes.count(f => f.alive && f.kind == Zerg.Zergling && me.dist(f) <= me.rangeAgainst(f))
      // Shipped read (FightOrFlee.friendlyMeleeCount): squad-wide,
      // no distance gate - zealot B counts for A from 400px out.
      val friendlyMelee = world.ours.count(z => z.alive && z.kind == Protoss.Zealot)
      val fallback = if (gated) Combat.zealotFallbackApplies(lingsInRange, friendlyMelee) else lingsInRange > 0
      val ling = world.foes.view.filter(_.alive).minBy(me.dist)
      if (fallback && me.cooldownLeft > 0) {
        fallbackFires += 1
        if (friendlyMelee >= 2) firesWhileBothAlive += 1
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

  private def run(gated: Boolean, lingCount: Int = 2): (Seq[Body], Seq[Body], Double, Int, Int) = {
    val zealotA = new Body(Protoss.Zealot, 0.0, 0.0, Protoss.Zealot.maxTotalHealth)
    val zealotB = new Body(Protoss.Zealot, 400.0, 0.0, Protoss.Zealot.maxTotalHealth)
    val lings = Seq(-48.0, 48.0, 0.0).take(lingCount).map(dx => {
      val ling = new Body(Zerg.Zergling, dx, 0.0, Zerg.Zergling.maxTotalHealth)
      ling.upgrades = Map(UpgradeType.Zerg_Melee_Attacks -> 2, UpgradeType.Zerg_Carapace -> 1)
      ling
    })
    val zealots = Seq(zealotA, zealotB)
    val zealotPilots = zealots.map(z => new ZealotPilot(gated))
    val world = new World(zealots, lings,
      zealots.zip(zealotPilots).toMap ++ lings.map(l => l -> new LingPilot()).toMap, Seq.empty)
    var aMaxExcursion = 0.0
    while (world.frame < 1500 && zealots.exists(_.alive) && lings.exists(_.alive)) {
      world.step()
      aMaxExcursion = math.max(aMaxExcursion, math.hypot(zealotA.x, zealotA.y))
    }
    (zealots, lings, aMaxExcursion, zealotPilots.map(_.fallbackFires).sum, zealotPilots.map(_.firesWhileBothAlive).sum)
  }

  test("zealots at parity stand and swing instead of potshot-retreat cycling") {
    // The engine's attrition math lets even the cycling control
    // eventually kill the lings; the pinned defect is the cadence
    // itself - a fallback step-back on every swing cycle (the
    // incident focus log: Fallback/Potshot <-> Retreat every ~28
    // frames while the hull drained). Treatment never fires the
    // fallback at parity; the control fires it every cycle.
    val (_, treatedLings, treatedExcursion, treatedFires, _) = run(gated = true)
    val (_, controlLings, controlExcursion, controlFires, _) = run(gated = false)
    println(s"DIAG treatment lingsAlive=${treatedLings.count(_.alive)} aExcursion=${treatedExcursion.toInt}px fallbackFires=$treatedFires " +
      s"control lingsAlive=${controlLings.count(_.alive)} aExcursion=${controlExcursion.toInt}px fallbackFires=$controlFires")
    assert(treatedLings.forall( ! _.alive), "gated zealots never killed both lings")
    assert(treatedFires == 0, s"gated zealots fell back $treatedFires times at parity")
    assert(controlFires >= 5, "the potshot-cycle control never fell back - the scenario does not discriminate")
  }

  test("three lings against two zealots still stands on the squad-wide count") {
    // Discriminating case (review fix): with the old local-256px read
    // zealot A (B stands 400px east) counted friendlyMelee = 1 and
    // 3 lings >= 2*1 fell back; the shipped squad-wide count is 2,
    // and 3 < 2*2, so the gate holds and both zealots trade straight.
    val (_, _, _, fires, firesBothAlive) = run(gated = true, lingCount = 3)
    val (_, _, _, controlFires, controlBothAlive) = run(gated = false, lingCount = 3)
    println(s"DIAG 3v2 fallbackFires=$fires firesWhileBothAlive=$firesBothAlive controlFires=$controlFires controlBothAlive=$controlBothAlive")
    // While both zealots live the squad count is 2 and 3 < 2*2: no
    // fallback. (After a death the survivor legitimately falls back
    // at 3v1 - total fires may be nonzero; the pinned defect is the
    // both-alive window the local read got wrong.)
    assert(firesBothAlive == 0, s"gated zealots fell back $firesBothAlive times while both lived at 3v2 - the squad-wide read is not wired")
    assert(controlBothAlive >= 5, "the ungated control never fell back while both lived - the scenario does not discriminate")
  }
}
