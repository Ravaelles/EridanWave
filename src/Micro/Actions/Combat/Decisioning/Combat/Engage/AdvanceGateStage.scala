package Micro.Actions.Combat.Decisioning.Combat.Engage

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.BehaviorStage
import Micro.Actions.Combat.Decisioning.Combat.{Combat, EngageAdvance}
import Micro.Actions.Combat.Decisioning.Combat.Dress.{ApproachEnemyFormation, DressSnapshot}
import Micro.Actions.UnitControl
import Micro.Actions.Combat.Decisioning.Kiting.{FacingAway}
import Micro.Agency.Commander
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.Races.{Protoss}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Squads.Decisions.{MotionVerdict, SquadState}
import Tactic.Squads.MarchOrders
import Utilities.{DispatchBand}
import Debugging.{Probe}

/**
 * No advance, no prey (third claim): walk the march instead of
 * dueling. Any hull - the gait is the march's, not a duel's.
 */
private[Decisioning] object AdvanceGateStage extends BehaviorStage("AdvanceGate", DispatchBand.Low, UnitIntentionReason.March) {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /**
   * Outlier rally first: a hull fighting alone ahead of a clean
   * pack walks home to the live centroid whatever the march voted
   * - same feet as the terminal below, so the gait never splits
   * the frame against it. Templars never rally: the escort owns
   * their feet outright (march side), so the duel stands down
   * instead of yo-yoing home against it. Observers never rally:
   * the eye belongs ten tiles past the foremost hull (BeDetector
   * scout), and rallying it home blinds the pack. A held withdraw
   * never rallies either: the bus latched the feet to the retreat, so
   * the march home owns the frame (Zeal_v_Zeal--2 f249-275 flap).
   */
  private def rallyOutlier(
    unit: FriendlyUnitInfo,
    combat: Combat,
    liveContact: Boolean,
    movedRecently: Boolean,
    outgunsBadly: Boolean,
    armedNear: Boolean): Boolean = {
    // Rally into Pack DISABLED (owner order 2026-12-10): no vanguard
    // rallies home - it walks its slot or goal instead. Kept for
    // reference; see SquadRally.
    if (true) return false

    // No pack to rally to (owner order, Drag_v_Zeal lone-hull endgame):
    // a hull with no living warrior mates holds its own pixel as
    // "home" and statues there instead of fighting - the duel, the
    // chase and the march below own those frames instead.
    // Untouchable press (owner order, 4Drag_v_Lings stuck-visible
    // endgame): recalling off a visible victim with no land path
    // changes nothing - the hull yo-yoed home for thousands of frames
    // while the pack never followed and the clock rotted. Hold
    // instead; the roam below may still round the wall.
    // Recall horizon (owner order, 4Drag_v_Lings split endgame): past
    // twelve tiles the duel never walks home - the march owns far
    // regroups, never the duel (TargetRecall band). A splintered pack
    // chased its own centroid into a wall for thousands of frames
    // while the mop-up never ran. UMS only; ladder keeps today's
    // recall.
    val hasMates = unit.squad.exists(_.units.exists(o => o.id != unit.id && o.alive && o.unitClass.isWarrior))
    val home = unit.squad.map(_.centroidGround).getOrElse(unit.pixel)
    if (Protoss.HighTemplar(unit) || Protoss.Observer(unit) || ! hasMates || ! Tactic.Squads.MarchOrders.outlierStandsDown(unit) ||
      EngageAdvance.outlierRallyStandsDown(MotionVerdict.held(unit.id, With.frame)) ||
      (With.umsMode && unit.agent.toAttack.exists(t => t.visible && ! unit.hasLandPathTo(t))) ||
      (With.umsMode && unit.pixelDistanceCenter(home) * Mathematics.Maff.inv32 > Micro.Targeting.TargetRecall.recallTiles)) return false

    unit.agent.act("RallyingToPack")
    // Arrived holds break on live contact (owner order): walk
    // through home instead of stopping three tiles out under fire.
    if (unit.pixelDistanceCenter(home) > 3 * 32 || ! EngageAdvance.shouldHoldOnArrival(liveContact, movedRecently, outgunsBadly, armedNear)) {
      unit.agent.forceTo(home)
      combat.maneuvers.move()
    } else {
      Commander.hold(unit)
    }

    true
  }

  /**
   * Brace under threat (owner order, 1Drag_v_1Zeal): closing on a foe
   * that faces us or holds us targeted donates the exchange - the foe
   * hits us either way, so the hull braces instead of marching into
   * it. Ranged warriors only (blades must close), never retreating,
   * never into a one-touch donation, never in contact (the duel owns
   * contact frames).
   */
  private def braceUnderThreat(
    unit: FriendlyUnitInfo,
    combat: Combat,
    foe: Option[UnitInfo],
    liveContact: Boolean,
    forcedWindow: Boolean): Boolean = {
    val closingOnFoe = foe.exists(f => unit.speedApproaching(f.pixel) > 0)
    val displaced = unit.pixel != unit.previousPixel(2)
    val foeFacingUs = foe.exists(f => FacingAway.facingUs(f.angleRadians, f.pixel.radiansTo(unit.pixel)))
    val foeTargetingUs = foe.exists(f => f.orderTarget.contains(unit) || f.target.contains(unit))
    val foeClosingOnUs = foe.exists(f => f.speedApproaching(unit.pixel) > 0)
    val braceFires = unit.unitClass.isWarrior && ! unit.unitClass.melee && ! combat.shouldRetreat &&
      ! DuelGate.oneTouchVeto(unit, foe) &&
      EngageAdvance.entersBrace(closingOnFoe, displaced, foeFacingUs, foeTargetingUs, foeClosingOnUs, liveContact)
    val braceReleases = EngageAdvance.releasesBrace(foeFacingUs, foeTargetingUs, foeClosingOnUs, liveContact, forcedWindow, combat.shouldRetreat)
    if ( ! DuelGate.braceLatch(unit.id, braceFires, braceReleases)) return false

    Debugging.Probe.note("Brace", unit.id,
      s"closing=$closingOnFoe displaced=$displaced facing=$foeFacingUs targeting=$foeTargetingUs foeClosing=$foeClosingOnUs")
    Commander.hold(unit)

    true
  }

  private def drillOrChase(
    unit: FriendlyUnitInfo,
    combat: Combat,
    foe: Option[UnitInfo],
    liveContact: Boolean,
    movedRecently: Boolean,
    outgunsBadly: Boolean,
    armedNear: Boolean): Boolean = {
    // Forming leash (owner order, 4+3Zeal): while the squad drills, a
    // zealot past two tenths from every other live zealot holds for
    // the pack instead of walking out alone - an AdvanceGate walk ten
    // tiles ahead donates the vanguard. Two live zealots minimum: a
    // lone blade has no line to hold.
    if (unit.squad.exists(squad =>
      EngageAdvance.holdsFormingLeash(
        Protoss.Zealot(unit),
        SquadState.update(squad, With.frame) == SquadState.FormationPending,
        squad.units.count(o => o.alive && Protoss.Zealot(o)),
        Maff.minBy(squad.units.view.filter(o => o.alive && o.id != unit.id && Protoss.Zealot(o)))(
          unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)))) {
      Debugging.Probe.note("Gate2", unit.id, "formingleash")
      Commander.hold(unit)

      return true
    }

    if (Tactic.Squads.MarchOrders.isDrilling(unit)) {
      unit.squadIntent.terminus match {
        case Some(goal) if unit.pixelDistanceCenter(goal) > 3 * 32 =>
          unit.agent.forceTo(goal)
          combat.maneuvers.move()
        // Arrived holds break on live contact (owner order): a hull
        // that reached its drill slot keeps marching at the terminus
        // instead of standing on HoldPosition while lings chew it.
        case _ if EngageAdvance.shouldHoldOnArrival(liveContact, movedRecently, outgunsBadly, armedNear) =>
          Commander.hold(unit)
        case _ =>
          combat.maneuvers.move()
      }
    } else {
      // Visible chase (owner order, UMS maps): targetless with a
      // visible enemy, walk the nearest one down instead of marching
      // at the squad goal - the duel declined, the dress does not
      // own the frame. Lone hulls chase even designated (owner order,
      // Drag_v_Zeal lone-hull endgame): a stale pick on a dead or
      // distant victim must not park the last hull while live foes
      // stand in sight - the pack-focus doctrine needs a pack.
      val mateless = unit.unitClass.isWarrior && ! unit.squad.exists(_.units.exists(o =>
        o.id != unit.id && o.alive && o.unitClass.isWarrior))
      foe match {
        case Some(victim) if EngageAdvance.shouldChaseVisible(
          umsMode = With.umsMode,
          isWarrior = unit.unitClass.isWarrior,
          hasTarget = unit.agent.toAttack.isDefined,
          hasVisibleEnemy = true,
          dressEligible = DressSnapshot.eligible(unit, combat),
          retreating = combat.shouldRetreat) ||
          (mateless && ! combat.shouldRetreat) =>
          unit.agent.act("ChaseVisible")
          Commander.attackMove(unit, victim.pixel)
        case _ =>
          combat.maneuvers.move()
      }
    }

    true
  }

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    // DISABLED (owner order, 15Drag_v_16Drag experiment): the formation
    // owns the feet outright - the march gait below (Walk legs, tail
    // closein, post-drill charge) walks every approach the gate used to
    // own, and gating it removes the slot<->chase flap that pulled hulls
    // out of the dressed line. Revert to re-arm: delete this early-out.
    if (true) return UnitControl.Declined

    // AdvanceGate needs guns (owner order, Steamhammer zealot flap):
    // with no live visible enemy able to hit us inside fifteen tiles
    // the duel attack owns every frame - no slot dance, no formation,
    // only engage. The march gait below keeps walking on persisted
    // orders; the gate only stops overriding the attack.
    val nearestArmedTiles = Maff.minBy(unit.matchups.threats.view.filter(t =>
      t.alive && t.visible))(_.pixelDistanceEdge(unit.pixel))
      .map(t => unit.pixelDistanceEdge(t) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    if ( ! AdvanceGate.enemyArmedNear(nearestArmedTiles)) {
      Debugging.Probe.note("Gate", unit.id, "noGuns")

      return UnitControl.Declined
    }

    Debugging.Probe.note("Gate", unit.id, s"advance=$advance prey=${DuelGate.preyDrive(unit)} consensus=${combat.fightConsensus} home=${unit.squadIntent.marchHome} commit=${unit.agent.commit}")
    // Drill owns the march gait (owner order): while the squad forms,
    // walk the march's own terminus through a fresh force - it beats
    // formation slots that would otherwise drag the line at the enemy.
    // Hold in place on arrival, so no arrived-sleep keeps a stale spawn
    // attack-move alive.
    // A loaded gun with a truly hittable designated victim never
    // march-moves: the move resets the firing solution on every
    // consensus-off frame and the volley never lands (BetaStar:
    // StandAndFire/March flap till death). Truly means geometrically
    // designated (shared vintage with the volley gate below): a grid
    // blip past the epsilon parked hulls in silence, holding a march
    // for a volley the gun could not speak (Dragoons_v_Zealots
    // stuck-211f). On the line the hull closes instead.
    // The duel owns the frame instead - it holds or fires, never walks.
    // A blade with masonry hittable never march-moves either: its only
    // play against buildings is contact, so marching to a slot donates
    // while the hold below waits for a cooldown that never comes (PvZ:
    // StandAndFire/March flap at zero tiles). Retreating hulls keep the
    // march home; non-warriors keep walking.
    // Duel owns contact (owner order, AdvanceGate/ForceAttack flap):
    // one vintage for every leg below, so the force, the march and
    // the aiming hold never disagree about who owns a contact frame.
    // Written once per frame by the snapshot (rule 11), read here.
    val aimingVolley = DuelGate.aimingVolley(unit, combat)
    val meleeStatic = DuelGate.meleeStatic(unit, combat)
    // Close-vetoed advance (owner order, Dragoons_v_Zealots): the duel
    // wants to close but the squad state vetoes Close (still forming) -
    // the march owns the approach instead of standing the duel down,
    // or nobody ever closes and the frame rots on a stale order
    // (pred=Move with an unclaimed dispatch, Move>- in the shadow).
    val duelCannotClose = advance && ! Tactic.Squads.Decisions.SquadState.allows(unit, CloseDuelStage.name)
    // Live contact (visible mobile warriors): arrived holds break on
    // it - standing on HoldPosition while lings chew the hull donates
    // it (DEATHWATCH f12/f29 holds with AttackUnit f15+). Statics and
    // ghosts keep today's holds; the duel takes over on release.
    val liveContact = unit.matchups.targetsInRange.exists(t => t.visible && ! t.unitClass.isStaticDefense) ||
      unit.matchups.threatsInRange.exists(t => t.visible && ! t.unitClass.isStaticDefense)
    // Recent motion (owner order): a hull that has not moved for two
    // frames is never parked on Hold - the march owns the feet instead.
    // Immobile hulls keep today's hold: the gate is about feet that
    // could walk.
    val movedRecently = ! unit.canMove || unit.pixel != unit.previousPixel(2)
    // Outgun release (owner order): at +150% local skim the line walks
    // instead of posing, and with no armed enemy inside fifteen tiles
    // there is nothing to brace for - the march owns the feet.
    val (usSkim, foeSkim) = unit.combatForecast
      .map(battle => (battle.us.skimStrengthTotal, battle.enemy.skimStrengthTotal))
      .getOrElse((0.0, 0.0))
    val outgunsBadly = EngageAdvance.outgunsBadly(usSkim, foeSkim)
    val armedNear = unit.matchups.enemiesCanAttackUs(15.0).nonEmpty
    if (EngageAdvance.claimsForcedApproach(advance, duelCannotClose, DuelGate.preyDrive(unit), aimingVolley, meleeStatic)) {
      if (rallyOutlier(unit, combat, liveContact, movedRecently, outgunsBadly, armedNear)) return UnitControl.Claimed

      // The forced attack left the march (owner order, unit-state
      // dispatch): ForceAttack is a fight leg now, dueling in the
      // Close phase below. The march reads the same single vintage
      // the snapshot wrote - the window below releases the brace
      // like the old leg did, so no stale brace fires behind it.
      val foe = Maff.minBy(unit.matchups.enemies.view.filter(e =>
        e.alive && e.visible && e.unitClass.isWarrior))(unit.pixelDistanceEdge(_))
      if (braceUnderThreat(unit, combat, foe, liveContact, combat.forcedDuel)) return UnitControl.Claimed

      // Duel owns contact (owner order, AdvanceGate/ForceAttack flap):
      // the march legs below stand down - marching a slot or terminus
      // through contact while the duel abstains only trades the frame
      // back and forth. The forced window lives in the Close phase
      // now, on the same vintage, so contact still closes through it.
      if (EngageAdvance.duelOwnsContact(combat.foeNearContact)) return UnitControl.Declined

      drillOrChase(unit, combat, foe, liveContact, movedRecently, outgunsBadly, armedNear)

      UnitControl.Claimed
    } else UnitControl.Declined
  }
}
