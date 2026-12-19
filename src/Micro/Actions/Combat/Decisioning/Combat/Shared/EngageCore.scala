package Micro.Actions.Combat.Decisioning.Combat.Shared

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.BehaviorContract
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway.KiteAwayBehavior
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Engage core (minimal-core phase 1, owner order): the basic
 * attack in one decision - shoot a loaded gun's victim in
 * reach, chase a distant or fleeing one, delegate a cooling
 * ranged hull's rim work to KiteAway, pass with no victim.
 * This replaces the Engage stage zoo (volley/formation/cooling/
 * contain/forced/rejoin stages + their gates) one deletion at
 * a time in phase 2; until then it stands beside the stack,
 * unwired, proven by its kernel suite and a scenario mirror.
 * Picking today is nearest hittable visible enemy; the shared
 * target ladder is adopted at wiring time (phase 2).
 */
object EngageCore extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.unitClass.isWarrior && ! unit.loaded

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** The one engage answer (pure flags for the suite). */
  sealed trait Move
  object Move {

    /** Victim in reach, gun ready: fire (nearest-shot take). */
    case object Shoot extends Move

    /** Victim distant or fleeing: attack-order chase onto it. */
    case object Chase extends Move

    /** Cooling ranged hull, victim in reach: KiteAway maneuvers. */
    case object Kite extends Move

    /** PvZ zealot on a cooling gun vs melee: step back
      * out of the swipe instead of trading (owner order). */
    case object KiteBlade extends Move

    /** No victim: this leg wants nothing. */
    case object Pass extends Move
  }

  /** Blade-kite cooldown, in frames (owner order vs
    * Steamhammer lings): at or past this many cooldown frames
    * left, a zealot yields ground instead of trading. */
  val woundedBladeCooldownFrames: Int = 7

  /** Blade kite (pure flags for the suite, owner order): our
    * zealot, Zerg across, gun cooling seven-plus, victim melee -
    * kite away EVERY such frame, wounded or healthy (the wounded
    * gate muted the order wave after wave as shields regened
    * between contacts - Steamhammer replays showed no kite). */
  def woundedZealotKites(
      isZealot: Boolean,
      vsZerg: Boolean,
      cooldownLeft: Int,
      targetMelee: Boolean): Boolean =
    isZealot && vsZerg && cooldownLeft >= woundedBladeCooldownFrames && targetMelee

  /**
   * Designated victim (pure ids for the suite, owner order):
   * an existing designation from the target ladder beats the
   * core's own nearest pick - one writer chooses the victim
   * (Target/ZealotSupport ran before this core this frame), the
   * core only executes the cadence on it. Re-choosing nearest
   * every frame fought both writers and milled hulls at static
   * guns (BetaStar sunken mill). No designation: nearest stands.
   */
  def effectiveTarget(designatedId: Option[Int], nearestId: Option[Int]): Option[Int] =
    designatedId.orElse(nearestId)

  /** Engage read (pure flags for the suite): loaded in reach
    * shoots (even a fleeing victim - the shot is free), a
    * fleeing victim is chased before any kite, a PvZ zealot on
    * a cooling gun (seven-plus frames) kites melee every such
    * frame, a cooling grounded ranged hull in reach kites,
    * everything else with a victim chases (melee between
    * swings included). */
  def decide(
      hasTarget: Boolean,
      inReach: Boolean,
      cooldownLeft: Int,
      targetFleeing: Boolean,
      rangedGround: Boolean,
      isZealot: Boolean = false,
      vsZerg: Boolean = false,
      targetMelee: Boolean = false,
      volleyBlocked: Boolean = false): Move =
    if ( ! hasTarget) Move.Pass
    else if (inReach && cooldownLeft == 0 && ! volleyBlocked) Move.Shoot
    else if (targetFleeing) Move.Chase
    else if (woundedZealotKites(isZealot, vsZerg, cooldownLeft, targetMelee)) Move.KiteBlade
    else if (rangedGround && inReach) Move.Kite
    else Move.Chase

  def run(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    if ( ! appliesToUnit(unit)) return false
    // Intent gate (review fix): a hull whose squad intent forbids
    // fighting (morphing, held retreat vintages) is never pulled
    // into a chase by the core - posture owns that frame.
    if ( ! unit.squadIntent.canFight) return false

    // Designated victim owns the pick (owner order): the ladder
    // already named this frame's victim - execute on it instead
    // of re-choosing nearest and fighting the designator.
    val designated = unit.agent.toAttack.filter(t =>
      t.alive && t.visible && unit.canAttack(t))
    val nearest = Maff.minBy(unit.matchups.targets.view.filter(t =>
      t.alive && t.visible && unit.canAttack(t)))(unit.pixelDistanceEdge(_))
    val target = effectiveTarget(designated.map(_.id), nearest.map(_.id))
      .flatMap(id => designated.find(_.id == id).orElse(nearest))

    target.exists(t => {
      val move = decide(
        hasTarget   = true,
        inReach     = unit.inRangeToAttack(t),
        cooldownLeft = unit.cooldownLeft,
        targetFleeing = t.canMove && Maff.isTowards(unit.pixel, t.pixel, t.angleRadians),
        rangedGround  = ! unit.unitClass.melee && ! unit.flying,
        isZealot = Protoss.Zealot(unit),
        vsZerg = With.enemies.exists(_.isZerg),
        targetMelee = t.unitClass.melee,
        volleyBlocked = combat.marginHold)
      move match {
        case Move.Shoot =>
          NearestShot.take(unit, "EngageCore", Seq(t))
        case Move.Chase =>
          unit.agent.act("EngageCore")
          unit.agent.toAttack = Some(t)
          unit.agent.toAttackSource = "EngageCore"
          Commander.attack(unit, t)
          true
        case Move.Kite =>
          KiteAwayBehavior.run(unit, combat)
        case Move.KiteBlade =>
          kiteBladeStep(unit, t)
        case Move.Pass =>
          false
      }
    })
  }

  /** Wounded-blade step (owner order): straight back out of
    * the swipe, two tiles past the victim's edge - the ling
    * follows into the loaded swing instead of trading
    * through the cooldown. */
  private def kiteBladeStep(unit: FriendlyUnitInfo, t: ProxyBwapi.UnitInfo.UnitInfo): Boolean = {
    val away = unit.pixel.project(t.pixel, -(unit.pixelDistanceEdge(t) + 64.0)).walkablePixel
    // Own label (owner order): the step must read as itself in
    // the trace - under the shared EngageCore name the kite was
    // invisible in every replay audit for three days.
    unit.agent.act("KiteBlade")
    unit.agent.forceTo(away)
    Commander.move(unit)
    true
  }

  /** Blade-kite as a pre-rush claim (owner order, Steamhammer
    * lings): Fight calls this before BeRushingZealot - the
    * rush brain otherwise owns every early zealot frame and
    * the blade trades through its cooldown standing, and in
    * base-defense states the state-exclusive dispatch never
    * consults the duel phases this core sits in. Only the
    * KiteBlade verdict executes; everything else passes. */
  def runBladeKite(unit: FriendlyUnitInfo): Boolean = {
    if ( ! appliesToUnit(unit)) return false
    if ( ! unit.squadIntent.canFight) return false

    // Same designation rule as the core (owner order): a ladder
    // pick owns the victim - the blade-kite judges that victim,
    // never a nearer stranger the ladder already passed over.
    val designated = unit.agent.toAttack.filter(t =>
      t.alive && t.visible && unit.canAttack(t))
    val nearest = Maff.minBy(unit.matchups.targets.view.filter(t =>
      t.alive && t.visible && unit.canAttack(t)))(unit.pixelDistanceEdge(_))
    val target = effectiveTarget(designated.map(_.id), nearest.map(_.id))
      .flatMap(id => designated.find(_.id == id).orElse(nearest))

    target.exists(t =>
      woundedZealotKites(
        isZealot = Protoss.Zealot(unit),
        vsZerg = With.enemies.exists(_.isZerg),
        cooldownLeft = unit.cooldownLeft,
        targetMelee = t.unitClass.melee) &&
      ! (t.canMove && Maff.isTowards(unit.pixel, t.pixel, t.angleRadians)) &&
      kiteBladeStep(unit, t))
  }
}
