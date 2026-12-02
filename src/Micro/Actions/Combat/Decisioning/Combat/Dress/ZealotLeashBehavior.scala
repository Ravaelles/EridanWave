package Micro.Actions.Combat.Decisioning.Combat.Dress

import Lifecycle.With
import Mathematics.Maff
import Micro.Agency.Commander
import Micro.Actions.Protoss.Zealot.ZealotLeash
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.SuicideMission
import Utilities.Latch
import Micro.Actions.Combat.Decisioning.Formation.ZealotsBehindGoonsBehavior
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.Combat.Decisioning.Combat.Kernels.TankHug

/**
 * Zealot leash (one question: is this blade past its dragoons?): a Zealot
 * never operates past its leash from our Dragoons - a lone charge into
 * their guns while ours fall back is a donation, not pressure. Minority
 * blades screen their guns on a tight leash (3.8 tiles); otherwise the
 * open leash (5.5) holds. Attacking blades keep their duel; scouts keep
 * scouting, suicides and yolo pushes keep their explicit orders, and
 * with no Dragoons mustered there is nothing to leash to.
 */
object ZealotLeashBehavior extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Zealot(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = Protoss.Zealot(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /**
   * Leash latch (auto-registered, reset per game): the slot leg and the
   * leash leg share one actuator, so a raw 5.5-tile boundary trades the
   * Zealot every few frames instead of committing to either leg.
   */
  private val zealotLeash = new Latch

  def run(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    if ( ! Protoss.Zealot(unit)) return false
    // Committed duelists stay leashed: on UMS everyone commits, so
    // excluding commit would void the leash exactly where the line
    // forms. Explicit all-ins keep their orders through suicide and
    // yolo instead; scouts keep scouting.
    if (unit.agent.isScout || With.yolo.active || SuicideMission.held(unit)) return false
    // A retreating blade walks home with the pack, never back to its
    // dragoons against the retreat - the leash would trade the march
    // home for a walk across it every other frame while the technique
    // already owns the feet (ladder Crona: ZealotLeash/Retreat
    // alternating 126 times). Same gate as the rejoin below.
    if (combat.shouldRetreat) return false
    // Attacking blades keep their duel: the leash binds the approach,
    // never the fight in progress. Only a hittable target releases -
    // being shot at is not attacking, and neither is somebody else's
    // fight: a hull that cannot answer rejoins instead of standing
    // alone, wherever the pack brawls.
    if (unit.matchups.targetsInRange.nonEmpty) return false

    val anchor = Maff.minBy(With.units.ours.view.filter(u => u != unit && u.alive && Protoss.Dragoon(u)))(
      _.pixelDistanceCenter(unit.pixel))
    if (anchor.isEmpty) return false

    val distTiles = anchor.get.pixelDistanceCenter(unit.pixel) * Maff.inv32
    // A blade on a sieged tank stays on it: the leash would trade a
    // free point-blank kill for a walk home, the same no-reason retreat
    // the technique floor already forbids.
    if (Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && Terran.SiegeTankSieged(e)))(
      _.pixelDistanceEdge(unit)).exists(t => TankHug.holdsTank(unit.pixelDistanceEdge(t) * Maff.inv32, isMelee = true))) return false
    // Static guns veto the leash outright (owner order): rejoining
    // across a Sunken or a Cannon walks the blade into guns that never
    // miss, so the duel (or the behind-goons hold) owns the frame.
    val nearCombatBuildingTiles = Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.isCombatBuilding && e.unitClass.attacksGround))(
      _.pixelDistanceEdge(unit)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    if (ZealotLeash.staticVetoed(nearCombatBuildingTiles)) return false
    // Walk-down (owner order, ZDZD grind): a blade with nothing hittable
    // itself but a foe inside some dragoon's range walks that foe down
    // instead of leashing home or holding the slot - the pack's guns
    // already reach it, so standing donates the volley window while the
    // leash below would march it away from the fight.
    val walkdown = Maff.minBy(unit.matchups.enemies.view.filter(e =>
      e.alive && e.visible && unit.canAttack(e) && With.units.ours.exists(o =>
        o.alive && Protoss.Dragoon(o) && e.pixelDistanceEdge(o) <= o.pixelRangeAgainst(e))))(
      unit.pixelDistanceCenter)
    if (walkdown.nonEmpty) {
      unit.agent.act("ZealotWalkdown")
      Commander.attackMove(unit, walkdown.get.pixel)

      return true
    }
    // Minority blades screen their guns: below three quarters of the
    // pack the leash pulls them back to their Dragoon instead of
    // roaming, and holds them there. Mustered Terran guns glue them
    // outright: a blade that leaves its Dragoons against Terran guns
    // donates itself alone.
    val warriors = unit.squad.map(_.units.count(o => o.alive && o.unitClass.isWarrior)).getOrElse(1)
    val blades = unit.squad.map(_.units.count(o => o.alive && Protoss.Zealot(o))).getOrElse(1)
    val dragoons = With.units.ours.count(u => u.alive && Protoss.Dragoon(u))
    val vsTerran = Lifecycle.Enemy.terran() && ! Lifecycle.Enemy.protoss() && ! Lifecycle.Enemy.zerg()
    val vsProtoss = Lifecycle.Enemy.protoss() && ! Lifecycle.Enemy.terran() && ! Lifecycle.Enemy.zerg()
    val leash = ZealotLeash.leashFor(blades.toDouble / math.max(1, warriors), dragoons, vsTerran, vsProtoss)
    if (zealotLeash(
      unit.id,
      fires = ZealotLeash.shouldRejoin(distTiles, leash),
      releases = distTiles < ZealotLeash.releaseFor(leash))) {
      unit.agent.act("ZealotLeash")
      unit.agent.forceTo(anchor.get.pixel)
      Commander.move(unit)

      return true
    }

    // Behind the guns when the leash stands down: same zealot, same
    // dragoons, different question - not how far, but whether to duel
    // hydras at all. Owns the frame when it fires (hold or walk back
    // to the line); falls through to the duel otherwise.
    ZealotsBehindGoonsBehavior.run(unit)
  }
}
