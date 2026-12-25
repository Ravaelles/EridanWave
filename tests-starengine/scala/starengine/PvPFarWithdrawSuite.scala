package starengine

import Information.Battles.Types.RetreatPenalties
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * PvP forced far withdraw (owner order 2026-12-24, RetreatPenalties
 * gate in FightOrFlee): a weak army (ASU <= 110) at least forty
 * ground tiles from main does not trade - it leaves. The pilot
 * mirrors the shipped decide seam (pvpFarWithdrawApplies with a
 * fixed weak-army ASU input, FightOrFlee falls back homeward):
 * far treated hulls walk home and open the distance; the same
 * hulls at 39 tiles (and the gate-off control) engage instead.
 */
class PvPFarWithdrawSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name) }

  private val mainX = 0.0
  private val mainY = 400.0
  private val weakArmyUnits = 100.0

  private class FarWithdrawPilot(gateOn: Boolean) extends Pilot {
    // Pilot-side hysteresis (38 in / 40 out): the shipped gate is
    // stateless, so a point pilot would flap on the exact boundary;
    // the latched pilot keeps the scenario about direction, and the
    // shipped verdict itself is pinned by RetreatPenaltiesSuite.
    private var withdrawing = false
    override def direct(me: Body, world: World): Directive = {
      val distToMainTiles = math.hypot(me.x - mainX, me.y - mainY) / 32.0
      if (distToMainTiles >= 40.0) withdrawing = true
      else if (distToMainTiles < 38.0) withdrawing = false
      val withdraw = gateOn && withdrawing && RetreatPenalties.pvpFarWithdrawApplies(
        enemyIsProtoss = true,
        armyStrengthUnits = weakArmyUnits,
        distToMainTiles = distToMainTiles)
      if (withdraw) MoveTo(mainX, mainY)
      else world.foes.view.filter(_.alive).sortBy(me.dist).headOption.map(f => Chase(f): Directive).getOrElse(Hold)
    }
  }

  private def run(startXTiles: Double, gateOn: Boolean): (Double, Double, Double) = {
    val startX = startXTiles * 32.0
    val dragoon = new Body(Protoss.Dragoon, startX, mainY, Protoss.Dragoon.maxTotalHealth)
    val foe = new Body(Protoss.Dragoon, startX + 260.0, mainY, Protoss.Dragoon.maxTotalHealth)
    foe.passive = true
    def pilot = new FarWithdrawPilot(gateOn)
    val world = new World(Seq(dragoon), Seq(foe), Map(dragoon -> pilot, foe -> new Pilots.Hold), Seq.empty)
    val startDist = dragoon.dist(foe)
    var i = 0
    while (i < 600) { world.step(); i += 1 }
    (dragoon.x, dragoon.dist(foe) - startDist, dragoon.hp)
  }

  test("a weak PvP army far from main withdraws instead of trading") {
    val (farX, farDelta, farHp) = run(startXTiles = 45.0, gateOn = true)
    val (nearX, nearDelta, _) = run(startXTiles = 30.0, gateOn = true)
    val (controlX, controlDelta, _) = run(startXTiles = 45.0, gateOn = false)
    println(s"DIAG farWithdraw far x=${farX.toInt} distDelta=${farDelta.toInt} hp=${farHp.toInt}; " +
      s"near30 x=${nearX.toInt} distDelta=${nearDelta.toInt}; control x=${controlX.toInt} distDelta=${controlDelta.toInt}")
    // far + weak: walks home of the gate line, distance to the foe
    // opens, no trade taken on the way out
    assert(farX < 45.0 * 32.0 - 140.0, "far weak dragoon did not withdraw homeward")
    assert(farDelta > 150.0, "far weak dragoon closed on the foe instead of leaving")
    assert(farHp == Protoss.Dragoon.maxTotalHealth, "withdrawing dragoon traded shots on the way out")
    // well inside forty tiles the gate never fires and the hull engages
    assert(nearX > 30.0 * 32.0 + 40.0 && nearDelta < -30.0, "near dragoon did not engage like the control")
    // gate-off control at the same start engages: the scenario discriminates
    assert(controlDelta < -100.0, "control dragoon never closed - the scenario does not discriminate")
    assert(controlX > farX, "control and treated ended indistinguishable")
  }
}
