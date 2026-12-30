package starengine

import Micro.Targeting.PvTWallIn
import ProxyBwapi.Races.{Protoss, Terran}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Dragoon wall chew vs pre-siege Terran wall (owner order
 * 2026-12-30, Iron Bot trace f6633-6685: dragoons cycled
 * Engage/Reposition before a wall whose tanks had no siege yet -
 * the mission's zone gates (completed bunker known, deep ground,
 * natural-choke detection) never opened, so the depot was never
 * chewed). The treated pilot mirrors PvTWallIn's calm rule
 * through the shipped kernel: no squad dragoon damaged inside
 * PvTWallIn.squadQuietFrames and shieldWound <= calmMaxShieldWound
 * (split shields, shipped wound read) -> Chase the Supply Depot;
 * otherwise Hold (the claimed frame declines to Combat). The
 * control mirrors the traced behavior: Chase the nearest foe
 * unit (tanks/marines), never the depot masonry. Geometry is the
 * incident's: tanks unsieged behind the depot cannot reach
 * dragoons standing at depot range, so the calm window holds in
 * the treated arm. Engine distances are center-based; ranges
 * read through Body.rangeAgainst like every pilot here.
 */
class PvTWallInSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.PvT.name) }

  private class DragoonPilot(treated: Boolean) extends Pilot {
    var wallFires: Int = 0

    override def direct(me: Body, world: World): Directive = {
      val depot = world.foes.view.filter(f => f.alive && f.kind == Terran.SupplyDepot)
        .reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b)
      if ( ! treated) {
        val control = world.foes.view.filter(f => f.alive && f.kind != Terran.SupplyDepot)
          .reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b) match {
            case Some(foe) => Chase(foe)
            case None      => Hold
          }
        return control

      }

      val squadQuiet = world.ours.view.forall(o =>
        o.lastDamageFrame < 0 || world.frame - o.lastDamageFrame > PvTWallIn.squadQuietFrames)
      val wound = (me.kind.maxShields - me.shields).toInt
      depot match {
        case Some(depotBody) if PvTWallIn.calmFreshApplies(squadQuiet, wound) =>
          wallFires += 1
          Chase(depotBody)
        case Some(_) => Hold
        case None =>
          world.foes.view.filter(_.alive)
            .reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b) match {
              case Some(foe) => Chase(foe)
              case None      => Hold
            }
      }
    }
  }

  private class HoldPilot extends Pilot {
    override def direct(me: Body, world: World): Directive = Hold
  }

  private def run(treated: Boolean): (Seq[Body], Seq[Body], Body, Int) = {
    val ours = (0 until 3).map(i =>
      new Body(Protoss.Dragoon, -600.0, -120.0 + i * 120.0, Protoss.Dragoon.maxTotalHealth))
    val depot = new Body(Terran.SupplyDepot, 0.0, 0.0, Terran.SupplyDepot.maxTotalHealth)
    val rax = new Body(Terran.Barracks, 0.0, 320.0, Terran.Barracks.maxTotalHealth)
    val tanks = (0 until 2).map(i =>
      new Body(Terran.SiegeTankUnsieged, 560.0, -180.0 + i * 360.0, Terran.SiegeTankUnsieged.maxTotalHealth))
    val marines = (0 until 2).map(i =>
      new Body(Terran.Marine, 320.0, -120.0 + i * 240.0, Terran.Marine.maxTotalHealth))
    val foes = Seq(depot, rax) ++ tanks ++ marines
    val pilot = new DragoonPilot(treated)
    val pilots = scala.collection.mutable.Map[Body, Pilot]()
    ours.foreach(b => pilots(b) = pilot)
    foes.foreach(b => pilots(b) = new HoldPilot)
    val world = new World(ours, foes, pilots.toMap, Seq.empty)
    world.splitShields = true
    while (world.frame < 1800 && depot.alive && ours.exists(_.alive)) world.step()
    (ours, foes, depot, pilot.wallFires)
  }

  test("calm dragoons chew the depot down; the traced control never touches it") {
    val (treatedOurs, _, treatedDepot, fires) = run(treated = true)
    val (controlOurs, _, controlDepot, controlFires) = run(treated = false)
    println(s"DIAG pvt-wall treated depotAlive=${treatedDepot.alive} hp=${treatedDepot.hp.toInt} fires=$fires " +
      s"dragoonsAlive=${treatedOurs.count(_.alive)} control depotHp=${controlDepot.hp.toInt} fires=$controlFires " +
      s"dragoonsAlive=${controlOurs.count(_.alive)}")
    assert(fires >= 50, s"the calm chew fired only $fires times - the scenario does not exercise PvTWallIn")
    assert(controlFires == 0, "the control chewed the depot - the scenario does not discriminate")
    assert( ! treatedDepot.alive,
      s"treated dragoons never brought the depot down (hp ${treatedDepot.hp.toInt})")
    assert(controlDepot.alive && controlDepot.hp >= Terran.SupplyDepot.maxTotalHealth - 1,
      "control damaged the depot - the traced behavior is not reproduced")
    assert(treatedOurs.forall(_.alive),
      "treated dragoons died chewing - the unsieged tanks were supposed to be out of reach")
  }
}
