package Micro.Actions.Combat.Decisioning

import Micro.Actions.{BehaviorContract, UnitControl}
import Micro.Agency.UnitIntentionReason
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.{DispatchBand, Latch}

import scala.collection.mutable
import Micro.Actions.Combat.Decisioning.Combat.Combat

/**
 * Dispatched behavior contract (no game beyond the unit): one abstract
 * parent for every stage in every pipeline. Each stage states which
 * units it ever applies to; the shared template checks the gate first
 * and runs the doctrine second. Nobody overrides the template, nobody
 * dispatches a bare lambda - a new stage without a gate does not
 * compile, and the registry suite fails on a stage without coverage.
 * Reorder stages by moving the object, disable by commenting one out.
 *
 * The verdict type is the second half of the contract (owner order):
 * execute answers in UnitControl, never a bare boolean, so a stage
 * that forgets its verdict does not compile. Claiming credits the
 * stage name to the decision chain beside it - visibility is part of
 * claiming, not an afterthought.
 *
 * The third half is the reason (owner order, phase 1): WHY this stage
 * wants the frame, from the closed UnitIntentionReason vocabulary.
 * The shared template stamps it on the unit before executing, so every
 * BWAPI bid the stage posts below carries its reason into the resolve -
 * the Commander owns the rank table, behaviors never pass numbers.
 */
abstract class BehaviorStage(val name: String, val band: DispatchBand, val reason: UnitIntentionReason.Reason)
  extends BehaviorContract {

  /**
   * Unit context gate (no game beyond the unit itself): race and class,
   * ground or air, worker or warrior, mobile or held, loaded or free.
   * Map, squad, targets and verdicts stay in execute - this answers
   * only which hulls may ever run the stage.
   */
  def appliesToUnit(unit: FriendlyUnitInfo): Boolean

  /**
   * Unit subset gate (no game beyond the class): which family this
   * stage answers for, enforced beside the unit-context gate below.
   * Movers stay universal - a stage that walks its hulls must never
   * strand loners - while rejoiners answer for the line alone.
   */
  def unitSubset: Micro.Actions.UnitSubset

  protected def execute(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl

  /**
   * Stage-name reporting (owner order, Steamhammer phantom
   * TopPriority): claiming normally stamps this stage's name so a
   * silent leg still shows an issuer. A stage whose legs always
   * name themselves concretely opts out - its name must never
   * appear in a trace as if it were a behavior.
   */
  protected def reportStageName: Boolean = true

  /** Per-stage contract latch: enter to start, exit to release. */
  private val contractLatches = mutable.HashMap[String, Latch]()

  final def shouldRun(unit: FriendlyUnitInfo, combat: Combat, advance: Boolean): UnitControl = {
    if ( ! appliesToUnit(unit)) return UnitControl.Declined
    if ( ! appliesToRaces.contains(unit.unitClass.race)) return UnitControl.Declined
    if ( ! unitSubset.contains(unit.unitClass)) return UnitControl.Declined

    val latched = contractLatches.getOrElseUpdate(name, new Latch)
    if ( ! latched(unit.id, enterCondition(unit), exitCondition(unit))) return UnitControl.Declined

    unit.agent.bidReason = Some(reason)
    unit.agent.lastDecision = None
    val verdict = execute(unit, combat, advance)
    if (verdict.claimed) {
      if (reportStageName) unit.agent.act(name)
      // Typed decision stamp (owner order): a leg that named its
      // decision through act(UnitDecision) during execute has its
      // verdict upgraded here - one seam, every stage.
      verdict.decisionKind match {
        case Some(_) => verdict
        case None    => unit.agent.lastDecision.map(UnitControl.Decided(_)).getOrElse(verdict)
      }
    } else verdict
  }
}
