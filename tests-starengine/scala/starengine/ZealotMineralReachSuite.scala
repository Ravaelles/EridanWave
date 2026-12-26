package starengine

import Micro.Actions.Combat.Decisionmaking.Combat
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitClasses.UnitClasses
import bwapi.UnitType
import org.scalatest.funsuite.AnyFunSuite

/**
 * Zealot duel-claim reach across a mineral tile (review fix
 * 2026-12-26, PvZ trace GAME_C70D2E56: zealot 135 held
 * DuelCommit claims for ~1000 frames against a drone separated
 * by one mineral tile - edge range read in-reach, BW center
 * reach whiffed forever). Pilots mirror the shipped shapes:
 * treated gates the melee scan on Combat.meleeReachable and
 * routes around the mineral via waypoint (Combat follow-through
 * shape); the control swings whenever edge range holds - in
 * engine terms it stands at the mineral edge holding (World
 * guns need center reach too, so the whiff is faithful: no
 * damage lands through the mineral).
 */
class ZealotMineralReachSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Zealot.name + StarEngineTags.Retreat.name) }

  private val waypoint = (450.0, 160.0)

  private class ReachPilot(drone: => Body, treated: Boolean) extends Pilot {
    private var routed = false
    override def direct(me: Body, world: World): Directive = {
      val centerDist = me.dist(drone)
      val reachable = Combat.meleeReachable(
        centerDistPx = centerDist,
        rangePx = me.rangeAgainst(drone),
        ownDimMax = me.kind.dimensionMax,
        targetDimMax = drone.kind.dimensionMax)
      val edgeInRange = centerDist - me.kind.dimensionMax - drone.kind.dimensionMax <= me.rangeAgainst(drone)
      if (treated) {
        if (reachable) Chase(drone)
        else if (!routed) {
          if (math.hypot(me.x - waypoint._1, me.y - waypoint._2) < 32.0) routed = true
          MoveTo(waypoint._1, waypoint._2)
        } else Chase(drone)
      } else {
        if (edgeInRange) Hold
        else Chase(drone)
      }
    }
  }

  private def run(treated: Boolean): (Body, Body) = {
    val zealot = new Body(Protoss.Zealot, 300.0, 0.0, Protoss.Zealot.maxTotalHealth)
    val mineral = new Body(UnitClasses.get(UnitType.Resource_Mineral_Field), 450.0, 0.0, 1500.0)
    mineral.passive = true
    val drone = new Body(Zerg.Drone, 520.0, 0.0, Zerg.Drone.maxTotalHealth)
    drone.passive = true
    def pilot = new ReachPilot(drone, treated)
    val world = new World(Seq(zealot), Seq(mineral, drone),
      Map(zealot -> pilot, mineral -> new Pilots.Hold, drone -> new Pilots.Hold), Seq.empty)
    var i = 0
    while (i < 1500 && drone.alive) { world.step(); i += 1 }
    (zealot, drone)
  }

  test("a zealot routes around the mineral instead of duel-claiming through it") {
    val (treatedZealot, treatedDrone) = run(treated = true)
    val (controlZealot, controlDrone) = run(treated = false)
    println(s"DIAG treated zealot=${treatedZealot.x.toInt},${treatedZealot.y.toInt} droneHp=${treatedDrone.hp.toInt}; " +
      s"control zealot=${controlZealot.x.toInt},${controlZealot.y.toInt} droneHp=${controlDrone.hp.toInt}")
    assert(!treatedDrone.alive, "reachable-gated zealot never routed around and killed the drone")
    assert(controlDrone.hp == Zerg.Drone.maxTotalHealth, "edge-range control connected through the mineral anyway - the scenario does not discriminate")
  }
}
