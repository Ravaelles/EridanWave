package Micro.Actions.Combat.Decisioning.Combat.Search

import Lifecycle.{PerGame, With}
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Kiting.{KiteProfiles}
import Micro.Targeting.{DarkTemplarHunt, DarkTemplarTargets}
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Micro.Actions.Combat.Decisioning.Combat.Shared.{NearestShot}

/**
 * Main-base Templar hunt: the army walks down a detected enemy Dark
 * Templar near our main, even out of contact - forty ground tiles out,
 * fifty while below thirty warriors.
 * A Templar at the workers kills for free while the ladder scores
 * shinier fights, so the hunt outranks retreat like the always-attack
 * ladder does. Already dueling one in range keeps its duel - the pick
 * is nearest to the main, never nearest to me, so hunters cannot flap
 * a shared victim between them. Reavers and our own Templars keep
 * their own disciplines and never enter. Baseless maps anchor on our
 * start tile instead of a main that does not exist; the anchor never
 * moves either way. Returns true when it hunts. Pre-Target override
 * (rule 19): one fixed-priority victim (the latched blade nearest the
 * main, via NearestShot.take), assigned in the High-band hunt stage
 * over Target.choose's pick for the frame; a victim already dueled in
 * range keeps its duel, Target owns everything else.
 */
object DarkTemplarHuntBehavior extends PerGame with Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.unitClass.isWarrior && unit.unitClass.attacksGround &&
      ! Protoss.Reaver(unit) && ! Protoss.DarkTemplar(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    ! unit.flying && unit.unitClass.isWarrior && unit.unitClass.attacksGround &&
      ! Protoss.Reaver(unit) && ! Protoss.DarkTemplar(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Latched mark by hunter: the hunted blade's id. Survives sighting
    * flicker so the pick never flaps between the hunt and an empty
    * slot; cleared on release and every game. */
  private val latched = new scala.collection.mutable.HashMap[Int, Int]()

  override def reset(): Unit = latched.clear()

  def run(unit: FriendlyUnitInfo): Boolean = {
    if (unit.flying) return false
    if ( ! unit.unitClass.isWarrior) return false
    if ( ! unit.unitClass.attacksGround) return false
    if (Protoss.Reaver(unit) || Protoss.DarkTemplar(unit)) return false
    // Cooling guns walk, never chew (owner order): a dragoon that cannot
    // answer this cycle yields instead of standing into the blades - the
    // kite leg below owns the escape, the hunt resumes off cooldown.
    if (Protoss.Dragoon(unit) && KiteProfiles.asDragoon(KiteProfiles.forUnit(unit)).mustHideFromTemplar(unit.cooldownLeft, templarNear = true)) return false

    if (unit.agent.toAttack.exists(t => Protoss.DarkTemplar(t) && unit.inRangeToAttack(t))) {
      // Keep dueling, but refresh the latch off the live pick: without
      // this the flicker bridge below can resolve from the stale pin
      // once this duel ends instead of re-picking.
      unit.agent.toAttack.filter(Protoss.DarkTemplar(_)).foreach(t => latched(unit.id) = t.id)

      return false
    }

    val main =
      if (With.geography.ourBases.nonEmpty) With.geography.ourMain.heart.center
      else With.geography.home.center
    // Below thirty warriors the whole army answers the blade: a small
    // force cannot spare a detachment, so the hunt reaches fifty ground
    // tiles out instead of forty. Large armies hold the old line.
    val warriors = With.units.ours.view.count(u => u.alive && u.unitClass.isWarrior)
    val candidates = unit.matchups.targets.view.filter(t =>
      t.alive && DarkTemplarTargets.isLiving(t.totalHealth) && t.visible && t.detected && Protoss.DarkTemplar(t) &&
        DarkTemplarHunt.inHuntRange(t.tile.groundPixels(main) * Maff.inv32, warriors)).toVector
    if (candidates.nonEmpty) {
      val marks = candidates.map(t =>
        DarkTemplarHunt.Mark(t.tile.groundPixels(main) * Maff.inv32))
      DarkTemplarHunt.pick(marks).foreach(i => {
        latched(unit.id) = candidates(i).id
        NearestShot.take(unit, "HuntEnemyTemplar", Seq(candidates(i)))
      })

      return true
    }

    // Flicker bridge (owner order, Goon_v_DT): the pick flapped between
    // the hunt and an empty slot every few frames while a blade sat on a
    // flickering edge, so the hull re-aimed instead of fighting. A live
    // blade seen within the mark memory stays the victim; the dead and
    // the long-gone release to the duel. Same 48-frame vintage as the
    // worker templar memory.
    val kept = latched.get(unit.id).exists(dtId =>
      With.units.getId(dtId).filter(dt =>
        DarkTemplarTargets.isLiving(dt.totalHealth) &&
        DarkTemplarHunt.keepMark(dt.alive, With.framesSince(dt.lastSeen)) &&
          DarkTemplarHunt.inHuntRange(dt.tile.groundPixels(main) * Maff.inv32, warriors)
      ).exists(dt => NearestShot.take(unit, "HuntEnemyTemplar", Seq(dt))))
    if ( ! kept) latched.remove(unit.id)

    kept
  }
}
