package Micro.Actions.Combat.Decisioning.Combat.Dress

import Lifecycle.With
import Mathematics.Maff
import Micro.Agency.Commander
import Micro.Actions.Protoss.Zealot.ZealotLeash
import Micro.Actions.Protoss.Zealot.Leash.{LeashDecision, LeashHome, LeashScreen, LeashStandDown, LeashSituation, LeashWalkdown}
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.Latch
import Micro.Actions.Combat.Decisioning.Formation.ZealotsBehindGoonsBehavior
import Micro.Actions.Combat.Decisioning.Combat.Combat

/**
 * Zealot leash (one question, answered beside the kernels): is this
 * blade past its dragoons? A Zealot never operates past its leash from
 * our Dragoons - a lone charge into their guns while ours fall back is
 * a donation, not pressure. The verdict lives in LeashDecision; this
 * object only holds the latch, reads the snapshot and moves the leg.
 */
object ZealotLeashBehavior extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Zealot(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = Protoss.Zealot(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /**
   * Leash latch (auto-registered, reset per game): the slot leg and the
   * leash leg share one actuator, so a raw boundary trades the Zealot
   * every few frames instead of committing to either leg.
   */
  private val zealotLeash = new Latch

  def run(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    if ( ! Protoss.Zealot(unit)) return false

    val anchor = Maff.minBy(With.units.ours.view.filter(u => u != unit && u.alive && Protoss.Dragoon(u)))(
      _.pixelDistanceCenter(unit.pixel))
    if (anchor.isEmpty) return false
    // Latch (execution-side hold, like the kite headings): whether the
    // walk-home leg owns the frame rides the latched state. The band
    // below mirrors the decider's leash branch so the two never
    // disagree about which dragoon holds the line.
    val warriors = unit.squad.map(_.units.count(o => o.alive && o.unitClass.isWarrior)).getOrElse(1)
    val blades = unit.squad.map(_.units.count(o => o.alive && Protoss.Zealot(o))).getOrElse(1)
    val dragoons = With.units.ours.count(u => u.alive && Protoss.Dragoon(u))
    val vsTerran = Lifecycle.Enemy.terran() && ! Lifecycle.Enemy.protoss() && ! Lifecycle.Enemy.zerg()
    val vsProtoss = Lifecycle.Enemy.protoss() && ! Lifecycle.Enemy.terran() && ! Lifecycle.Enemy.zerg()
    val leash = ZealotLeash.leashFor(blades.toDouble / math.max(1, warriors), dragoons, vsTerran, vsProtoss)
    val distTiles = anchor.get.pixelDistanceCenter(unit.pixel) * Maff.inv32
    val latched = zealotLeash(unit.id,
      fires = ZealotLeash.shouldRejoin(distTiles, leash),
      releases = distTiles < ZealotLeash.releaseFor(leash))
    // One decider owns the frame: walk a melee down, chew a de-fanged
    // static, screen behind the guns, or walk home latched. Behind the
    // guns owns the fall-through like before.
    LeashDecision.decide(LeashSituation.read(unit, combat.shouldRetreat), latched) match {
      case LeashWalkdown(pixel) =>
        unit.agent.act("ZealotWalkdown")
        Commander.attackMove(unit, pixel)

        return true

      case LeashScreen(pixel) =>
        unit.agent.act("ZealotScreen")
        Commander.attackMove(unit, pixel)

        return true

      case LeashHome(pixel) =>
        unit.agent.act("ZealotLeash")
        unit.agent.forceTo(pixel)
        Commander.move(unit)

        return true

      case LeashStandDown =>
        ZealotsBehindGoonsBehavior.run(unit)
    }
  }
}

