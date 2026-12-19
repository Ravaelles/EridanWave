package Micro.Actions.Combat.Decisioning.Combat

import Debugging.Probe
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Actions.UnitControl
import Micro.Actions.Combat.Decisioning.Combat.Engage.AdvanceGate
import Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques._
import Micro.Coordination.Pushing.TrafficPriorities
import Tactic.Squads.Decisions.ClusterPosture
import Tactic.Squads.Decisions.MotionVerdict
import Tactic.Squads.Decisions.RetreatVerdict
import Tactic.Squads.MarchOrders
import Micro.Actions.Combat.Decisioning.Formation.FormationHold
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Squads.Group.GenericFriendlyUnitGroup
import Tactic.Squads.Group.TFriendlyUnitGroup
import Tactic.Squads.Group.UnitGroup
import Utilities.Time.Forever
import Utilities.?
import Micro.Actions.Combat.Decisioning.Combat.Shared.{VolleyHold, CombatSituation, CombatDistances}


final class Combat(unit: FriendlyUnitInfo) extends Action with CombatSituation {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  // Context holder, not a behavior: every agent owns one, the combat
  // pipeline reads through it. The contract still applies (no skips),
  // so kinds/races/entry read universally true.
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = true
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss, bwapi.Race.Terran, bwapi.Race.Zerg)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = true
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  var restrained            : Boolean = false
  var restrainedFrames      : Double  = 0.0
  /** Slowlot safety margin, written once per frame by FightSnapshot.read
    * (owner order, rule 11): yield while the nearest slow blade's margin
    * falls under the HP-scaled required - every shooting leg reads this
    * vintage instead of recomputing the edge. */
  var marginHold            : Boolean = false
  /** Slowlot crowd hold, written once per frame by FightSnapshot.read
    * (owner order, Drag_v_Zeal, rule 11): more than three slow blades
    * inside three tiles keep the hull yielding until at most two stay
    * inside three-two - every shooting leg reads this vintage through
    * VolleyHold.isAllowedToVolley beside the margin above. */
  var crowdedHold           : Boolean = false
  /** Forced-duel window, written once per frame by FightSnapshot.read
    * (owner order, rule 11): a healthy warrior with a hittable victim
    * inside the forced band owns a fight approach - the state reads it
    * to close instead of dressing, the fight leg and the march brace
    * below read this vintage instead of rescanning the victim. */
  var forcedDuel            : Boolean = false
  var forcedVictim          : Option[UnitInfo] = None
  /** Live contact band, written once per frame by FightSnapshot.read
    * (owner order, rule 11): a live visible warrior inside our reach
    * plus two - the march legs and the fight forced attack below read
    * this vintage instead of rescanning the enemy set each. */
  var foeNearContact        : Boolean = false
  var technique             : Technique = Fight
  var framesUntilShot       : Int = Forever()
  var framesToPokeTarget    : Option[Int] = None
  var idealTargetDistance   : Double = _
  var hasSpacetimeToPoke    : Boolean = _
  var breakFormationToAttack: Boolean = _
  var trapped               : Boolean = _

  private[Decisioning] val techniques  = new CombatTechniques(this, unit)
  private[Decisioning] val distances   = new CombatDistances(this, unit)
  private[Decisioning] val maneuvers   = new CombatManeuvers(this, unit)
  private[Decisioning] val engagement  = new CombatEngagement(this, unit)

  private[Decisioning] def group                 : UnitGroup with TFriendlyUnitGroup = unit.squad.orElse(unit.friendlyTeam).getOrElse(new GenericFriendlyUnitGroup(unit))
  private[Decisioning] def target                : Option[UnitInfo]  = unit.agent.toAttack
  private[Decisioning] def squadEngagedUpon      : Boolean = unit.squad.map(_.engagedUpon).getOrElse(unit.matchups.engagedUpon)
  private[Decisioning] def squadEngagingOn       : Boolean = unit.squad.map(_.engagingOn).getOrElse(unit.matchups.engagingOn)
  private[Decisioning] def fightConsensus        : Boolean = unit.squad.map(_.fightConsensus).getOrElse(unit.agent.shouldFight)
  private[Decisioning] def targetFleeing         : Boolean = target.exists(t => t.canMove && Maff.isTowards(unit.pixel, t.pixel, t.angleRadians))

  /**
   * Designated victim truly in range (owner order, Dragoons_v_Zealots
   * stuck-211f): the volley gate and the march gate read one vintage -
   * a grid-hittable blip past the geometric epsilon must never hold
   * the march while the volley it protects cannot fire. Inside the
   * epsilon the shot is real; on the line the hull closes instead.
   */
  private[Decisioning] def designatedInRange: Boolean = target.exists(t =>
    unit.inRangeToAttack(t) && VolleyHold.geometricallyInRange(unit.pixelDistanceEdge(t), unit.pixelRangeAgainst(t)))
  private[Decisioning] def targetDistanceHere    : Double  = target.map(unit.pixelDistanceEdge).getOrElse(0d)
  private[Decisioning] def targetDistanceThere   : Double  = target.map(unit.pixelDistanceEdgeFrom(_, unit.agent.destinationNext())).getOrElse(0d)
  private[Decisioning] def formationHelpsEngage  : Boolean = targetDistanceThere <= Math.min(targetDistanceHere, target.map(unit.pixelRangeAgainst).getOrElse(0d))
  private[Decisioning] def formationHelpsChase   : Boolean = targetDistanceThere <= targetDistanceHere
  // How much of the engage formation sits in its slots (1.0 = the line is formed).
  // Supplies FormationHold.shouldAdvanceInFormation; empty/missing formation counts as formed so it never blocks.
  private[Decisioning] def formationReadiness    : Double  = unit.formationEngage
    .map(f => FormationHold.fractionInSlot(f.placements.view.map(p => p._1.pixelDistanceCenter(p._2))))
    .getOrElse(1.0)
  private[Decisioning] def idealDistanceForward  : Double  = target.map(unit.pixelDistanceEdge(_) - idealTargetDistance).getOrElse(0d)
  private[Decisioning] def confidentEnoughToChase: Boolean = unit.confidence11 > confidenceChaseThreshold
  private[Decisioning] val confidenceChaseThreshold = 0.25
  private[Decisioning] def shouldChase           : Boolean = (idealDistanceForward > 0 && confidentEnoughToChase && targetFleeing) || (target.exists(_.isAny(Terran.SiegeTankSieged, Protoss.Reaver) && ! With.fingerprints.bio()) && ! unit.flying && ! Protoss.Reaver(unit))
  private[Decisioning] def allThreatsAbusable    : Boolean = unit.matchups.threats.forall(t => canAbuse(t) || t.pixelsToGetInRange(unit) > 24 * 5)
  private[Decisioning] def nudged                : Boolean = unit.agent.receivedPushPriority() > TrafficPriorities.Nudge
  private[Decisioning] def nudgedTowards         : Boolean = nudged && Maff.isTowards(unit.pixel, unit.agent.destinationNext(), unit.agent.receivedPushForce().radians)
  private[Decisioning] def pushThrough           : Boolean = shouldEngage && unit.formationEngage.isDefined && nudged && nudgedTowards && ! unit.flying
  private[Decisioning] def ground10              : Double  = ?(unit.flying, 0, 1)
  private[Decisioning] def shouldRetreat         : Boolean = techniqueIs(Fallback, Flee, Excuse)
  private[Decisioning] def shouldEngage          : Boolean = techniqueIs(Fight, Abuse, Scavenge)

  /**
   * Public retreat read (owner order, BetaStar split): whether this
   * hull's technique walks its own way out right now. The march reads
   * it to hold position instead of marching a slot through the fight
   * while the duel retreats behind a released army verdict - same
   * Fallback/Flee/Excuse the duel answers, never a re-derivation.
   */
  def techniqueRetreating: Boolean = techniqueIs(Fallback, Flee, Excuse)

  /** Public flee read (owner order): the hull's technique is
    * running away right now - Flee/Excuse only, never the fighting
    * Fallback. The march vote reads it to rout the whole squad
    * behind one hull's retreat; the shooting fallback never does. */
  def techniqueFleeing: Boolean = techniqueIs(Flee, Excuse)
  private[Decisioning] def canAbuse(t: UnitInfo) : Boolean = unit.canAttack(t) && unit.squadIntent.canFight && ( ! t.canAttack(unit) || (unit.topSpeed > t.topSpeed && unit.pixelRangeAgainst(t) > t.pixelRangeAgainst(unit)))

  override def allowed(unit: FriendlyUnitInfo): Boolean = (unit.canMove || unit.canAttack) && unit.squadIntent.canFight
  override def perform(unused: FriendlyUnitInfo = null): UnitControl = {
    restrained = false
    innerPerform()
    restrainedFrames += ?(restrained, 1.0, -0.5) * With.framesSince(unit.agent.lastFrame)
    restrainedFrames = Math.max(0, restrainedFrames)
    UnitControl.claimedIf(! unit.ready)
  }
  def innerPerform(): Unit = {
    TargetAcquisition.run(unit)
    updateVerdicts()
    selectTechnique()
    dispatchByTechnique()
    // Final target log (owner order): whoever named the victim signed it,
    // so the line shows frame, hull, victim with hp/shields and the
    // choosing class - the split has nowhere to hide. Change-only by
    // Probe construction: a repeated pick stays silent.
    unit.agent.toAttack match {
      case Some(t) =>
        val side = if (t.isEnemy) "Enemy" else if (t.isFriendly) "Our" else "Neutral"
        Probe.note("Target", unit.id,
          s"-> ${t.unitClass}#${t.id} ($side, ${t.hitPoints}hp ${t.shieldPoints}sh) src=${unit.agent.toAttackSource} sq=${unit.squad.map(_.hashCode).getOrElse(0)}")
      case None =>
        Probe.note("Target", unit.id, "-")
    }
  }


  private def updateVerdicts(): Unit = {
    framesUntilShot       = Maff.min((Seq(unit.pixel) ++ unit.agent.perch.pixel).view.flatMap(p =>  unit.matchups.threats.map(_.framesToGetInRange(unit, p)))).getOrElse(Forever())
    framesToPokeTarget    = target.map(unit.framesToLaunchAttack(_) + unit.unitClass.framesToPotshot + With.reaction.agencyMax + With.latency.latencyFrames)
    idealTargetDistance   = distances.getIdealTargetDistance
    hasSpacetimeToPoke    = framesToPokeTarget.exists(_ < framesUntilShot) && unit.agent.perch.pixel.forall(p => ! unit.matchups.threats.exists(t => t.inRangeToAttack(unit, p.project(t.pixel, 16))))
  }

  private def selectTechnique(): Unit = {
    techniques.selectBaseTechnique(safePassage)
    techniques.applyTransitions()
    techniques.syncConsensus()
    Debugging.Probe.note("Tech", unit.id, technique.toString)
  }

  private def safePassage: Boolean =
    unit.matchups.ignorant || unit.topSpeedTransported >= 0.9 * group.meanTopSpeed && unit.matchups.pixelsToThreatRange.forall(_ > 32 * ?(unit.agent.receivedPushPriority() < TrafficPriorities.Bump, 2, 16))

  /**
   * Dispatch order is load-bearing (first claim wins - never reorder
   * without reading every leg below). Bands, top to bottom: HIGH owns
   * survival and unconditional kills (unseen killers, shells, the
   * always-attack ladder, static keep-off); MEDIUM owns the duel
   * (stands, chases, brawls, engages, and the rearguard cover that
   * holds instead of turning); LOW is whatever the squad phase decided
   * before us (march legs, slots, rally). A higher band with a live
   * claim ends the dispatch - lower bands are not even asked, so no
   * threshold inside them can overrule a retreat, a dodge or a snipe.
   */
  private def dispatchByTechnique(): Unit = {

    // The cluster posture bounds the duel claims: Withdraw/Regroup never
    // brawl, abuse, stand or chase - the technique only picks how inside
    // Fight/HoldLine. Squads without a posture keep the full dispatch.
    // The held verdict bounds the duel from below too: posture opens it,
    // the verdict closes it. While held, the advance-gated lines (stands,
    // brawls, abuses, kites, the engage below) do not run and the unit
    // coasts on the march home order, shooting only through the
    // always-attack ladder and the retreat potshot above.
    val posture = unit.squad.flatMap(_.battlePosture)
    val overruled = ClusterPosture.overrulesRetreat(
      posture,
      Information.Battles.ArmyStrength.score(
        With.battles.globalAttack.us.skimStrengthUnits,
        With.battles.globalAttack.enemy.skimStrengthUnits))
    // Committed duelists advance while no retreat is held (owner
    // order): the sim forecasts trades, but a losing trade the unit
    // can kite is still a duel, and without advance the technique
    // never runs - the march walks losing duels out of the map
    // instead of kiting them. One kernel reads it (AdvanceGate):
    // the march phase and this technique read the same seam.
    val committedAdvance = AdvanceGate.committedAdvance(unit)
    // The dressed line owns the approach: while assembly holds, the
    // duel waits with the march instead of charging through it - first
    // volley plus concave beats a meeting engagement. Releases on
    // contact (the wait itself releases), so the duel loses nothing.
    // Ghost hunts and victim shots do not need advance and keep running.
    // The held Dress covers the pack dress too: a unit the march holds
    // for its pack does not duel past the line through its own orders.
    // The hold lags the release by the bus window; contact answers on
    // the next ticks, never on the old line. (Far dress-and-wait
    // retired (owner order): only assembly/drilling dress remains.)
    val advance = ((posture.forall(ClusterPosture.advances) && (! RetreatVerdict.heldArmy(With.frame) || overruled)) ||
      committedAdvance) &&
      ! MarchOrders.assemblyHolding(unit) &&
      MotionVerdict.held(unit.id, With.frame) != MotionVerdict.Dress

    // FightFlow owns the whole duel dispatch (owner order): one ordered
    // table of phases instead of the technique-plus-engage loops - the
    // stages keep their exact gates, only the global order is new.
    // engage() runs unconditionally here (it used to need an unclaimed
    // technique plus fight-and-advance); retreat, walk and dodge frames
    // claim through their own phases now instead of skipping the duel.
    // The bid window opens and resolves once inside the dispatch.
    engagement.engage(advance)
  }

  private[Decisioning] def techniqueIs(candidates: Technique*): Boolean = candidates.contains(technique)
  private[Decisioning] def transition(newTechnique: Technique, predicate: => Boolean): Unit = {
    if (unit.ready && technique.canTransition(newTechnique) && predicate) {
      technique = newTechnique
      // Retreats carry their reason plus both skim shares in parens -
      // a stronger army routing with no enemy in front reads exactly
      // what it voted and at what odds, instead of a bare Retreat.
      unit.agent.act(?(techniqueIs(Fallback, Flee, Excuse),
        Tactic.Squads.Decisions.RetreatVerdict.retreatLabel(
          unit.agent.fightReason,
          With.battles.globalAttack.us.skimStrengthUnits,
          With.battles.globalAttack.enemy.skimStrengthUnits),
        technique.toString))
    }
  }

  def tryDodge(): Boolean = maneuvers.tryDodge()
}
