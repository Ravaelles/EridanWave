package Macro.Actions

import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitClasses.UnitClass
import org.scalatest.funsuite.AnyFunSuite

class ProductionPolicySuite extends AnyFunSuite {

  private def withProduction[T](reaver: Boolean)(body: => T): T = {
    val old = Strategery.StrategyToggles.reaverProductionEnabled
    Strategery.StrategyToggles.reaverProductionEnabled = reaver
    try body finally Strategery.StrategyToggles.reaverProductionEnabled = old
  }

  private def facts(
    dragoons: Int = 0,
    enemyIsProtoss: Boolean = true,
    enemyCannonKnown: Boolean = false,
    haveReaver: Boolean = false,
    haveBay: Boolean = false,
    templars: Int = 0,
    enemyIsZerg: Boolean = false,
    reavers: Int = 0): ProductionPolicy.Facts =
    ProductionPolicy.Facts(dragoons, enemyIsProtoss, enemyCannonKnown, haveReaver, haveBay, templars, enemyIsZerg, reavers)

  test("the first Reaver waits for fifteen Dragoons") {
    withProduction(reaver = true) {
      assert(ProductionPolicy.veto(Protoss.Reaver, facts(dragoons = 0)).isDefined)
      assert(ProductionPolicy.veto(Protoss.Reaver, facts(dragoons = 14)).isDefined)
      assert(ProductionPolicy.veto(Protoss.Reaver, facts(dragoons = 15)).isEmpty)
    }
  }

  test("a scouted Cannon answers without the backbone") {
    withProduction(reaver = true) {
      assert(ProductionPolicy.veto(Protoss.Reaver, facts(dragoons = 0, enemyCannonKnown = true)).isEmpty)
    }
  }

  test("the Bay waits with the first hull in a mirror") {
    withProduction(reaver = true) {
      assert(ProductionPolicy.veto(Protoss.RoboticsSupportBay, facts(dragoons = 3)).isDefined)
      assert(ProductionPolicy.veto(Protoss.RoboticsSupportBay, facts(dragoons = 15)).isEmpty)
    }
  }

  test("committed play flows") {
    withProduction(reaver = true) {
      assert(ProductionPolicy.veto(Protoss.Reaver, facts(dragoons = 0, haveReaver = true)).isEmpty)
      assert(ProductionPolicy.veto(Protoss.Reaver, facts(dragoons = 0, haveBay = true)).isEmpty)
      assert(ProductionPolicy.veto(Protoss.RoboticsSupportBay, facts(dragoons = 0, haveBay = true)).isEmpty)
    }
  }

  test("other matchups and classes always flow") {
    withProduction(reaver = true) {
      assert(ProductionPolicy.veto(Protoss.Reaver, facts(dragoons = 0, enemyIsProtoss = false)).isEmpty)
      assert(ProductionPolicy.veto(Protoss.RoboticsSupportBay, facts(dragoons = 0, enemyIsProtoss = false)).isEmpty)
      assert(ProductionPolicy.veto(Protoss.Dragoon, facts(dragoons = 0)).isEmpty)
      assert(ProductionPolicy.veto(Protoss.Gateway, facts(dragoons = 0)).isEmpty)
      assert(ProductionPolicy.veto(Protoss.Probe, facts(dragoons = 0)).isEmpty)
    }
  }

  test("the veto carries its reason") {
    withProduction(reaver = true) {
      val veto = ProductionPolicy.veto(Protoss.Reaver, facts(dragoons = 3))
      assert(veto.exists(_.label == "dragoons 3 < 15"))
    }
  }

  test("a disabled Reaver track vetoes hull and Bay with its reason") {
    withProduction(reaver = false) {
      assert(ProductionPolicy.veto(Protoss.Reaver, facts(dragoons = 30)).isDefined)
      assert(ProductionPolicy.veto(Protoss.RoboticsSupportBay, facts(dragoons = 30)).isDefined)
      assert(ProductionPolicy.veto(Protoss.Reaver, facts(dragoons = 30)).exists(_.label == "disabled: reaver production"))
    }
  }

  test("a disabled track still flows committed and foreign play") {
    withProduction(reaver = false) {
      assert(ProductionPolicy.veto(Protoss.Reaver, facts(dragoons = 0, haveBay = true)).isEmpty)
      assert(ProductionPolicy.veto(Protoss.Reaver, facts(dragoons = 0, enemyIsProtoss = false)).isEmpty)
      assert(ProductionPolicy.veto(Protoss.Dragoon, facts(dragoons = 0)).isEmpty)
    }
  }

  test("no Templar leaves the Gate before ten Dragoons, any matchup") {
    // Owner order: the battery casts over an escort, never alone.
    assert(ProductionPolicy.veto(Protoss.HighTemplar, facts(dragoons = 0, templars = 0, enemyIsProtoss = false)).isDefined)
    assert(ProductionPolicy.veto(Protoss.HighTemplar, facts(dragoons = 9, templars = 0)).isDefined)
    assert(ProductionPolicy.veto(Protoss.HighTemplar, facts(dragoons = 10, templars = 0)).isEmpty)
    assert(ProductionPolicy.veto(Protoss.HighTemplar, facts(dragoons = 30, templars = 0)).isEmpty)
  }

  test("the battery never outnumbers its dragoon escort") {
    // Owner order: never produce Templars while they outnumber Dragoons.
    assert(ProductionPolicy.veto(Protoss.HighTemplar, facts(dragoons = 10, templars = 10)).isEmpty)
    assert(ProductionPolicy.veto(Protoss.HighTemplar, facts(dragoons = 12, templars = 10)).isEmpty)
    assert(ProductionPolicy.veto(Protoss.HighTemplar, facts(dragoons = 10, templars = 11)).isDefined)
    assert(ProductionPolicy.veto(Protoss.HighTemplar, facts(dragoons = 0, templars = 1, enemyIsProtoss = false)).isDefined)
  }

  test("thirteen Templars is the whole battery") {
    // Owner order: max 13, however deep the escort.
    assert(ProductionPolicy.maxTemplars == 13)
    assert(ProductionPolicy.veto(Protoss.HighTemplar, facts(dragoons = 30, templars = 12)).isEmpty)
    assert(ProductionPolicy.veto(Protoss.HighTemplar, facts(dragoons = 30, templars = 13)).isDefined)
    assert(ProductionPolicy.veto(Protoss.HighTemplar, facts(dragoons = 30, templars = 20)).isDefined)
  }

  test("the Templar veto carries its reason") {
    assert(ProductionPolicy.veto(Protoss.HighTemplar, facts(dragoons = 3, templars = 0)).exists(_.label == "dragoons 3 < 10"))
    assert(ProductionPolicy.veto(Protoss.HighTemplar, facts(dragoons = 10, templars = 11)).exists(_.label == "templars 11 > 10 dragoons"))
    assert(ProductionPolicy.veto(Protoss.HighTemplar, facts(dragoons = 30, templars = 13)).exists(_.label == "templars 13 >= 13"))
  }

  test("other classes ignore the Templar battery rules") {
    assert(ProductionPolicy.veto(Protoss.Dragoon, facts(dragoons = 0, templars = 99)).isEmpty)
    assert(ProductionPolicy.veto(Protoss.Zealot, facts(dragoons = 0, templars = 99, enemyIsProtoss = false)).isEmpty)
    assert(ProductionPolicy.veto(Protoss.Reaver, facts(dragoons = 30, templars = 99, enemyIsProtoss = false)).isEmpty)
  }

  test("at most two Reavers at once vs Zerg, losses re-open the gate") {
    // Owner order: the ferry multiplies shells, not hulls.
    assert(ProductionPolicy.maxReaversVsZerg == 2)
    assert(ProductionPolicy.veto(Protoss.Reaver, facts(enemyIsProtoss = false, enemyIsZerg = true, reavers = 0)).isEmpty)
    assert(ProductionPolicy.veto(Protoss.Reaver, facts(enemyIsProtoss = false, enemyIsZerg = true, reavers = 1)).isEmpty)
    assert(ProductionPolicy.veto(Protoss.Reaver, facts(enemyIsProtoss = false, enemyIsZerg = true, reavers = 2)).isDefined)
    assert(ProductionPolicy.veto(Protoss.Reaver, facts(enemyIsProtoss = false, enemyIsZerg = true, reavers = 5)).isDefined)
  }

  test("other matchups keep their Reaver tracks") {
    withProduction(reaver = true) {
      assert(ProductionPolicy.veto(Protoss.Reaver, facts(dragoons = 30, reavers = 5)).isEmpty)
    }
  }

  test("the Zerg Reaver cap carries its reason") {
    assert(ProductionPolicy.veto(Protoss.Reaver, facts(enemyIsProtoss = false, enemyIsZerg = true, reavers = 2)).exists(_.label == "reavers 2 >= 2 vs Zerg"))
  }
}
