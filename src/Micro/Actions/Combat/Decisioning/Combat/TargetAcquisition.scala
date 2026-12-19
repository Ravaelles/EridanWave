package Micro.Actions.Combat.Decisioning.Combat

import Mathematics.Maff
import Micro.Actions.BehaviorContract
import Micro.Actions.Combat.Maneuvering.ArtilleryKeepOff
import Micro.Agency.Commander
import Tactic.Squads.Decisions.RetreatVerdict
import Micro.Targeting.{EnemyWallInDetected, FocusMemory, ReaverTargets, Target, TargetChaff, WallBreachTarget, WallIn, WorkerSpread, ZealotDragoonSupport}
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Target acquisition (owner order): the ladder fills an empty slot,
 * the squad victim owns pack fights, breach doctrines chew walls -
 * one seam sequencing the target behaviors every frame, so Combat
 * owns the order and nothing else. Writes picks, so it contracts
 * like every order-writing seam (the dispatch never calls it
 * directly; innerPerform does).
 */
object TargetAcquisition extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = true

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Thin seam: runs the acquisition chain for one hull. */
  def run(unit: FriendlyUnitInfo): Unit = {
    releaseStaleTarget(unit)
    // Reaver special picks first: vs Zerg the nearest detected Lurker
    // outranks masonry, vs Protoss the nearest Dark Templar does.
    // Loaded and unarmed hulls keep the old targeting untouched.
    if (unit.agent.toAttack.forall(t =>
      ! Zerg.Lurker(t) && ! Protoss.DarkTemplar(t))) ReaverTargets.check(unit)
    // Zealot support (pre-Target doctrine, rule 19): a blade inside five
    // tiles of a gun takes the gun's fight instead of its own nearest -
    // support first, exposure never. Ground enemies only.
    if (unit.agent.toAttack.isEmpty) ZealotDragoonSupport.check(unit)
    if (unit.agent.toAttack.isEmpty) {
      Target.choose(unit)
    }
    // Single ownership (owner order): in a pack fight the squad victim
    // is authoritative every frame - a slot pinned on an approach-time
    // ladder pick splits fire for the whole duel, because the ladder
    // only runs on an empty slot. Outside pack fights the slot keeps
    // its pick: no flap, finish what you started. Ranged hulls only;
    // the brawl owns the blades.
    if (unit.agent.toAttack.nonEmpty &&
      unit.unitClass.canAttack && ! unit.unitClass.melee &&
      unit.squad.exists(FocusMemory.packFighting)) {
      Target.choose(unit)
    }

    WallBreachTarget.run(unit)
    // Detected wall-in fight first: blades and fresh guns chew the depot
    // nearest the cluster instead of posing before it - spent hulls
    // yield the frame to the retreat instead.
    // Every wall behavior enters through the ONE WallIn wrapper
    // (owner order): the Protoss mission inside its zone gate, the
    // Terran breach as its fallback - no direct ProtossWallIn calls.
    if ( ! EnemyWallInDetected.check(unit)) WallIn.act(unit)
    spreadWorkers(unit)
    unit.agent.choosePerch()
    Commander.defaultEscalation(unit)
  }

  // A corpse is not a target: the ladder only fills an empty slot, so a
  // stale kill (squad focus included) would pin the unit on thin air
  // forever while real buildings stand next door. Remembered fogged
  // contacts keep alive=true, so only confirmed kills release the slot.
  // Lifted off counts as gone for whoever cannot hit air - a tasked
  // building that takes to the sky is re-picked, not chewed through. A
  // memory is not a contact either: with another hittable target in
  // range the fogged recollection drops and the ladder re-picks, so a
  // zealot posed at a far memory shoots the base a tile away instead.
  // Past the memory horizon it drops too, re-verified or not: parking
  // on a ghost until timeout donates the game where a walk would have
  // re-checked it. Buildings never expire: masonry does not move.
  // The pack's committed head is exempt: the pack chose that victim
  // deliberately through the shared queue, so dropping it here just
  // re-picks the same head next frame - or worse, flaps to a solo duel
  // while the pack keeps chewing.
  private def releaseStaleTarget(unit: FriendlyUnitInfo): Unit =
    if (unit.agent.toAttack.exists(t =>
      ! t.alive
      || TargetChaff.isChaff(t.unitClass)
      || Target.shouldDropLifted(t.unitClass.isFlyingBuilding, unit.canAttackAir)
      || ((Target.memoryExpired(isBuilding = t.unitClass.isBuilding, framesSinceSeen = Lifecycle.With.framesSince(t.lastSeen))
        || Target.shouldDropMemory(
          targetVisible = t.visible,
          otherHittableInRange = unit.matchups.targetsInRange.exists(o =>
            o.visible && o.id != t.id && unit.canAttack(o)))) &&
        ! unit.squad.exists(s => FocusMemory.read(s).headOption.contains(t.id))))) unit.agent.toAttack = None

  /**
   * Worker spread (unit-owned claim): when the ladder picked a worker and
   * more are hittable, deal by attacker id instead of queuing the whole
   * line on the weakest one. Only re-points worker picks - combat targets
   * keep the ladder's word untouched, and a lone worker keeps its duel.
   */
  private def spreadWorkers(unit: FriendlyUnitInfo): Unit = {
    // Spread gate (owner order, HaoPan f8059): never re-point
    // under senior fire (siege tanks own the ground) or while
    // retreating - the ladder pick / the flee keeps the frame.
    val seniorThreatNear = unit.matchups.threatsInRange.exists(ArtilleryKeepOff.isArtillery)
    val retreating = RetreatVerdict.heldArmy(Lifecycle.With.frame) ||
      RetreatVerdict.held(unit.id, Lifecycle.With.frame) || unit.agent.combat.techniqueFleeing
    if ( ! WorkerSpread.spreadAllowed(seniorThreatNear, retreating)) return

    if ( ! unit.agent.toAttack.exists(_.unitClass.isWorker)) return

    val hittable = unit.matchups.targetsInRange.filter(_.unitClass.isWorker).sortBy(_.id).toVector
    if (hittable.size < 2) return

    val pick = hittable(WorkerSpread.pickSlot(unit.id, hittable.size))
    if ( ! unit.agent.toAttack.contains(pick)) {
      unit.agent.act("SpreadWorkers")
      unit.agent.toAttack = Some(pick)
      unit.agent.toAttackSource = "spread-workers"
    }
  }
}
