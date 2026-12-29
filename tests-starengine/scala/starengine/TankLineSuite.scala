package starengine

import Information.Battles.Types.JudgmentModifiers
import Mathematics.Maff
import ProxyBwapi.Races.{Protoss, Terran}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Tank-line strength tax (owner order 2026-12-28: transient
 * entries into sieged-tank range followed by retreats bleed
 * hulls; require 20% more local strength before trading into a
 * known line of three or more sieged tanks). The treated pilot
 * mirrors the production judgment shape stripped to the duel:
 * local skim score (subjective values within 20 tiles) must
 * clear JudgmentModifiers.tankLineTargetDelta(count) - the
 * control runs the same score with no tax. Tanks are passive:
 * the scenario judges the ENTRY decision, not fire. Superiority
 * leg: a clearly stronger force still attacks through the tax.
 * Mirror limits (review note 2026-12-29): the pilot pool is a
 * 20-tile radius skim score; production counts sieged tanks by
 * chained battle membership with the weighed sim+skim score.
 * The kernel (tankLineTargetDelta) is shared; the pools are not.
 */
class TankLineSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.PvT.name) }

  private val localRadiusPx: Double = 640.0

  private class DragoonPilot(treated: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val localUs = world.ours.view.filter(b => b.alive && me.dist(b) <= localRadiusPx)
      val localFoes = world.foes.view.filter(b => b.alive && me.dist(b) <= localRadiusPx).toSeq
      val usSkim = localUs.map(_.kind.subjectiveValue).sum
      val foeSkim = localFoes.map(_.kind.subjectiveValue).sum
      val score = if (usSkim + foeSkim > 0.0) (usSkim - foeSkim) / (usSkim + foeSkim) else 0.0
      val tankCount = localFoes.count(f => f.kind == Terran.SiegeTankSieged)
      val target = if (treated) JudgmentModifiers.tankLineTargetDelta(tankCount) else 0.0
      if (score >= target) {
        Maff.minBy(localFoes)(f => me.dist(f)) match {
          case Some(foe) => Chase(foe)
          case None      => MoveTo(600.0, me.y)
        }
      } else Hold
    }
  }

  private class HoldPilot extends Pilot {
    override def direct(me: Body, world: World): Directive = Hold
  }

  private def run(dragoons: Int, treated: Boolean): (Seq[Body], Seq[Body]) = {
    val ours = (0 until dragoons).map(i => new Body(Protoss.Dragoon, 0.0, -200.0 + i * 80.0, Protoss.Dragoon.maxTotalHealth))
    val tanks = (0 until 3).map(i => {
      val t = new Body(Terran.SiegeTankSieged, 600.0, -96.0 + i * 96.0, Terran.SiegeTankSieged.maxTotalHealth)
      t.passive = true
      t
    })
    val pilots = scala.collection.mutable.Map[Body, Pilot]()
    ours.foreach(b => pilots(b) = new DragoonPilot(treated))
    tanks.foreach(b => pilots(b) = new HoldPilot)
    val world = new World(ours, tanks, pilots.toMap, Seq.empty)
    var i = 0
    while (i < 600) { world.step(); i += 1 }
    (ours, tanks)
  }

  private def minDist(ours: Seq[Body], tanks: Seq[Body]): Double =
    ours.view.flatMap(o => tanks.map(t => o.dist(t))).min

  test("a taxed force never enters sieged range; the untaxed control walks in") {
    val (treatedOurs, treatedTanks) = run(dragoons = 6, treated = true)
    val (controlOurs, controlTanks) = run(dragoons = 6, treated = false)
    val tankRangePx = treatedTanks.head.rangeAgainst(treatedOurs.head)
    println(s"DIAG tankline treated minDist=${minDist(treatedOurs, treatedTanks).toInt}px control=${minDist(controlOurs, controlTanks).toInt}px tankRange=${tankRangePx.toInt}px")
    assert(minDist(treatedOurs, treatedTanks) >= tankRangePx,
      "treated dragoons entered sieged range under the tax - gate never fired")
    assert(minDist(controlOurs, controlTanks) < tankRangePx,
      "control dragoons never entered sieged range - scenario broken")
  }

  test("clear local superiority attacks through the tax") {
    val (ours, tanks) = run(dragoons = 12, treated = true)
    val tankRangePx = tanks.head.rangeAgainst(ours.head)
    println(s"DIAG tankline superior minDist=${minDist(ours, tanks).toInt}px tankRange=${tankRangePx.toInt}px")
    assert(minDist(ours, tanks) < tankRangePx,
      "superior treated force never closed - tax blocks even winning fights")
  }
}
