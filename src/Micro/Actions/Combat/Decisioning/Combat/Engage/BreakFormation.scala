package Micro.Actions.Combat.Decisioning.Combat.Engage

import Debugging.FormationAudit
import Debugging.Probe
import Lifecycle.With
import Micro.Actions.Combat.Decisioning.Combat.{Combat, EngagePipeline}
import Micro.Actions.Combat.Decisioning.Formation.{FormationHold, OverwhelminglyStronger}
import Micro.Actions.Combat.Decisioning.Kiting.KiteProfiles
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.MarchOrders

/**
 * Break-formation resolution (owner order): break for the attack once
 * no formation exists, the target is approached, close, or yolo
 * overrules. Past the pursuit horizon the formation is a freeze, not
 * a line: no living enemy holds still that far out while staying a
 * threat, so break and walk it down instead of dressing for a fight
 * that never starts (UMS duels held a twenty-tile standoff against
 * passive hulls until the timeout). A slotless straggler holds while
 * its formed pack stands calm - with no pixel of its own, breaking
 * means walking at the foe alone. CombatEngagement sequences, never
 * resolves.
 */
object BreakFormation {

  /**
   * Formation resolution: computes breakFormationToAttack, holds the
   * line against longer reach, and clears the perch when the line
   * stands. A pursuit in progress is never re-dressed: the hold would
   * re-arm at the cap edge and the march would stall twelve tiles out.
   */
  def resolve(unit: FriendlyUnitInfo, combat: Combat): Unit = {
    combat.breakFormationToAttack  = unit.formationEngage.isEmpty && ! slotlessHolds(unit, combat)
    combat.breakFormationToAttack ||= PursuitLatch.pursuing(unit, combat)
    combat.breakFormationToAttack ||= combat.target.exists(targ =>
      // Maintain formation if we're not ready to attack yet
      combat.distances.readyToApproachTarget
      // Maintain formation until arriving at a fight or the destinatation.
      // Melee arrives with the pack fight, not at sight or with a merely
      // assigned battle: a seen target eight tiles out is a slot-walk and
      // receive, never a charge - the line broke for screens and met the
      // main force piecemeal. Solo contact still breaks below, ranged
      // keeps the sight approach.
      && ((unit.battle.isDefined && ! unit.unitClass.melee)
        || (! unit.unitClass.melee && (unit.pixelDistanceEdge(targ) <= unit.sightPixels || (unit.pixelDistanceEdge(targ) <= 256 && targ.visible)))
        || (unit.unitClass.melee && combat.squadEngagedUpon))
      // Maintain formation while flanking
      && ! unit.formationEngage.exists(_.flanking)
      // Maintain formation until battle breaks out
      && ( ! combat.formationHelpsEngage || combat.squadEngagedUpon))
    combat.breakFormationToAttack ||= ! unit.formationEngage.exists(_.flanking) && combat.target.exists(unit.pixelsToGetInRange(_) < Math.max(0, 128 * unit.confidence11))
    combat.breakFormationToAttack ||= With.yolo.active
    combat.breakFormationToAttack ||= breakForPrey(unit, combat)
    combat.breakFormationToAttack ||= matePressed(unit)
    if ( ! PursuitLatch.pursuing(unit, combat)) holdLine(unit, combat)
    if (With.configuration.formationAudit) {
      FormationAudit.noteBreakState(
        With.frame,
        unit.id,
        unit.unitClass.toString,
        combat.breakFormationToAttack,
        unit.formationEngage.isDefined,
        combat.target.map(t => unit.pixelsToGetInRange(t) / 32.0),
        combat.target.map(_.unitClass.toString))
    }

    if ( ! combat.breakFormationToAttack) {
      unit.agent.perch.clear()
    }
  }

  /**
   * Contact-any release (owner order, 8Drag mirror): a pressed mate
   * breaks this hull's dress - the pack joins the bite instead of
   * posing in slots while the vanguard duels alone. Drill keeps its
   * window (no contact anywhere means no release), and sight-only
   * approaches keep dressing: only real contact (bitten, threatened
   * or shooting) releases. The seam reads the mates.
   */
  private def matePressed(unit: FriendlyUnitInfo): Boolean =
    unit.squad.exists(squad => squad.units.exists(o =>
      o.id != unit.id && o.alive &&
        (o.matchups.engagedUpon || o.matchups.threatsInRange.nonEmpty || o.matchups.targetsInRange.nonEmpty ||
          MarchOrders.chaseContact(o, KiteProfiles.forUnit(o)))))

  /**
   * Helpless-prey break (owner order, 8Zeal_v_LingUp): workers-only
   * contacts break at any range (nothing shoots back), but a 3:1 skim
   * breaks only at contact range - a screen at 8-12 tiles is bait for
   * the unseen main force, not mop-up, and the audit watched the line
   * dissolve for it in the first seconds. The dressed line lets the
   * screen walk in instead of trickling out to meet it.
   */
  private def breakForPrey(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    if ( ! EngagePipeline.preyDrive(unit)) return false

    val targets = unit.matchups.targets
    val workersOnly = targets.nonEmpty && targets.forall(_.unitClass.isWorker)

    workersOnly || combat.target.exists(t =>
      unit.pixelsToGetInRange(t) < Math.max(0, 128 * unit.confidence11))
  }

  /**
   * Slotless hold (owner order, 8Zeal_v_LingUp): a warrior with no
   * placement in a standing formation holds instead of breaking while
   * its pack stands calm - no pixel means no slot to walk, and breaking
   * means a lone walk at the foe. Contact and pack fights still break.
   */
  private def slotlessHolds(unit: FriendlyUnitInfo, combat: Combat): Boolean =
    unit.unitClass.isWarrior &&
      unit.formationEngage.isEmpty &&
      unit.squad.exists(_.formationEngage.isDefined) &&
      unit.matchups.targetsInRange.isEmpty &&
      unit.matchups.threatsInRange.isEmpty &&
      ! combat.squadEngagedUpon

  // Hold the line while a LONGER-RANGED combat target sits well beyond
  // our firing range: keep formation slots and let the enemy come to us
  // instead of chasing piecemeal into answered fire. Against equal or
  // shorter reach the line never holds - walking into the first volley
  // wins it, so the duel closes instead of posing.
  // Only what can shoot back on the ground holds the line (isHoldableTarget):
  // air-only statics like Turrets never pin a formation - they cannot
  // answer a Dragoon, so the line marches them down instead of posing.
  // Buildings that shoot ground (Sunkens, Cannons) still hold it.
  // Inside ~1 tile of the range the fight starts - the unit steps in and
  // shoots. The hold also releases once the fight is on for this unit: an
  // enemy in range whose weapon is cooling down (it opened fire), or this
  // unit itself inside an enemy's range. A squad mate shooting elsewhere
  // must not turn the whole line into a charge. Melee must still close,
  // flankers must still circle, and an explicit yolo overrules.
  private def holdLine(unit: FriendlyUnitInfo, combat: Combat): Unit = {
    lazy val hold = combat.target.exists(t =>
      FormationHold.shouldHoldLine(
        tilesBeyondRange  = unit.pixelsToGetInRange(t) / 32.0,
        melee             = unit.unitClass.melee,
        hasFormation      = unit.formationEngage.isDefined,
        flanking          = unit.formationEngage.exists(_.flanking),
        unitEngaged       = unit.matchups.engagedUpon,
        enemyFired        = unit.matchups.threatsInRange.exists(_.cooldownLeft > 0),
        targetHoldable    = FormationHold.isHoldableTarget(
          t.unitClass.isWarrior,
          t.unitClass.attacksGround,
          t.unitClass.isBuilding,
          t.unitClass.isCombatBuilding),
        enemyOutranges    = t.pixelRangeAgainst(unit) > unit.pixelRangeAgainst(t) + 16.0))
    combat.target.foreach(t => Probe.note("Hold", unit.id, f"form=${unit.formationEngage.isDefined} flank=${unit.formationEngage.exists(_.flanking)} me=${unit.matchups.engagedUpon} fired=${unit.matchups.threatsInRange.exists(_.cooldownLeft > 0)} beyond=${unit.pixelsToGetInRange(t) / 32.0}%.1f hold=$hold target=${t.id}"))
    if ( ! OverwhelminglyStronger.skipFormation(unit) && ! With.yolo.active && hold) {
      combat.breakFormationToAttack = false
    }
  }
}
