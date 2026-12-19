package starengine

import Micro.Targeting.TerranWallBreak
import ProxyBwapi.Races.{Protoss, Terran}
import bwapi.UpgradeType
import org.scalatest.funsuite.AnyFunSuite

/**
 * Terran wall-in breach (owner order, copy of the PvP wall-in
 * solution): three Singularity dragoons chew the depot sealing
 * a Terran natural wall (bunker + depot + rax, marine screen)
 * from outside the 5.4-tile bunker stand floor - the bunker
 * itself is never entered or traded. The end-condition arm
 * parks a sieged tank inside fifteen tiles of the wall
 * ground: the mission ends outright and the depot stands.
 * The pilot mirrors TerranWallBreak.decide over engine reads
 * (center distances like the other scenario mirrors); the
 * 50-ground-tile zone gate is map truth the mirror cannot
 * price, so the scenario proves floor + chew + end condition.
 */
class TerranWallBreakScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Targeting.name + StarEngineTags.PvT.name) }

  private class BreakPilot(bunker: Body, tank: Option[Body], choke: (Double, Double), minRail: Array[Double]) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val fusedDist = me.dist(bunker)
      minRail(0) = math.min(minRail(0), fusedDist)
      // Edge tiles like production: center distance carries both boxes.
      val radii = Constraints.PushApart.radiusOf(bunker) + Constraints.PushApart.radiusOf(me)
      val edgeTiles = (fusedDist - radii) / 32.0
      // Mission end (owner order): a sieged tank inside fifteen
      // tiles of the wall ground ends the breach - decline.
      val tankEnds = tank.exists(t =>
        TerranWallBreak.tankEndsMission(math.hypot(t.x - choke._1, t.y - choke._2) / 32.0))
      if (tankEnds) return Hold

      def ringPoint(tiles: Double): (Double, Double) = {
        val dx = me.x - bunker.x
        val dy = me.y - bunker.y
        val d = math.max(1.0, math.hypot(dx, dy))
        val ringCenterPx = tiles * 32.0 + radii
        (bunker.x + dx / d * ringCenterPx, bunker.y + dy / d * ringCenterPx)
      }

      // Stand floor: inside 5.4 edge tiles of the live bunker the
      // chewer steps straight back out to the ring (attacked or not).
      if (TerranWallBreak.insideBunkerFloor(edgeTiles)) {
        val (x, y) = ringPoint(TerranWallBreak.bunkerStandTiles)

        return MoveTo(x, y)
      }

      val foes = world.foes.filter(_.alive)
      val hittable = foes.filter(f =>
        f.kind != Terran.Bunker && me.canHit(f) && me.dist(f) <= me.rangeAgainst(f))
      // Shoot ladder mirror: workers, then warriors, then masonry.
      val worker = hittable.filter(_.kind.isWorker).sortBy(_.hp).headOption
      val warrior = hittable.filter(_.kind.isWarrior).sortBy(_.hp).headOption
      val piece = hittable.filter(_.kind.isBuilding).sortBy(me.dist).headOption
      worker.orElse(warrior).orElse(piece) match {
        case Some(t) => return Chase(t)
        case None    =>
      }

      // Advance mirror: nearest chewable piece (the depot sealing
      // the lane), outside the bunker floor ring only.
      val depot = foes.filter(f => f.kind == Terran.SupplyDepot)
        .filter(d => me.dist(d) / 32.0 >= TerranWallBreak.bunkerStandTiles)
        .sortBy(me.dist).headOption
      depot.map(Chase).getOrElse(Hold)
    }
  }

  private def runBreak(withTankEnd: Boolean): (Boolean, Int, Double, Boolean) = {
    val ours = Seq(330.0, 380.0, 430.0).map(y =>
      new Body(Protoss.Dragoon, 150.0, y, Protoss.Dragoon.maxTotalHealth))
    ours.foreach(_.upgrades = Map(UpgradeType.Singularity_Charge -> 1))
    val bunker = new Body(Terran.Bunker, 700.0, 380.0, Terran.Bunker.maxTotalHealth)
    val depot = new Body(Terran.SupplyDepot, 560.0, 380.0, Terran.SupplyDepot.maxTotalHealth)
    depot.passive = true
    val rax = new Body(Terran.Barracks, 700.0, 520.0, Terran.Barracks.maxTotalHealth)
    rax.passive = true
    val marines = Seq(340.0, 390.0, 440.0).map(y =>
      new Body(Terran.Marine, 620.0, y, Terran.Marine.maxTotalHealth))
    val scv = new Body(Terran.SCV, 480.0, 400.0, Terran.SCV.maxTotalHealth)
    val tank = new Body(Terran.SiegeTankSieged, 650.0, 380.0, Terran.SiegeTankSieged.maxTotalHealth)
    tank.passive = true
    val choke = (700.0, 380.0)
    val minRail = Array(Double.PositiveInfinity)
    def marineDefense: Pilot = new Pilot {
      override def direct(me: Body, world: World): Directive = {
        val nearest = world.ours.filter(_.alive).sortBy(me.dist).headOption
        nearest match {
          case Some(n) if me.dist(n) <= 6.0 * 32.0 => Chase(n)
          case _ => Hold
        }
      }
    }
    val tankOpt = if (withTankEnd) Some(tank) else None
    val pilots = ours.map(o => o -> new BreakPilot(bunker, tankOpt, choke, minRail)).toMap ++
      marines.map(m => m -> marineDefense).toMap ++
      Map(bunker -> new Pilots.Hold, scv -> new Pilots.Hold)
    val foes = Seq(bunker, depot, rax, scv) ++ marines ++ (if (withTankEnd) Seq(tank) else Seq.empty)
    val world = new World(ours, foes, pilots, Seq.empty)
    var f = 0
    while (f < 20000 && depot.alive) {
      world.step()
      f += 1
    }
    (! depot.alive, ours.count(_.alive), minRail(0), bunker.alive)
  }

  test("dragoons chew the sealing depot outside the bunker floor") {
    val (depotDead, oursAlive, minBunkerDist, bunkerAlive) = runBreak(withTankEnd = false)
    println(s"DIAG terranwall depotDead=$depotDead oursAlive=$oursAlive minBunkerDist=${minBunkerDist.toInt} bunkerAlive=$bunkerAlive")
    assert(depotDead, "the sealing depot never fell - the breach never chewed")
    assert(oursAlive == 3, "a chewer died at the wall - the floor must hold the line alive")
    assert(bunkerAlive, "the bunker fell - the breach traded with the gun it must never enter")
    assert(minBunkerDist >= TerranWallBreak.bunkerStandTiles * 32.0 - 16.0,
      "a dragoon entered the bunker stand floor")
  }

  test("a sieged tank inside fifteen tiles ends the breach outright") {
    val (depotDead, oursAlive, _, _) = runBreak(withTankEnd = true)
    println(s"DIAG terranwall-end depotDead=$depotDead oursAlive=$oursAlive")
    assert( ! depotDead, "the depot fell through a sieged tank - the end condition never fired")
    assert(oursAlive == 3, "a hull died under the ended mission - the scenario does not discriminate")
  }
}
