package Micro.Actions.Combat.Decisioning

import org.scalatest.funsuite.AnyFunSuite

/**
 * State-permission cross-check: every dispatched stage must be allowed
 * in at least one squad state, and every name a state allows must name
 * a real stage. Adding a stage without assigning it fails here (not in
 * a game), and renaming a stage without updating the lists fails here
 * too. The per-state lists themselves are pinned in SquadStateSuite.
 */
class StatePermissionsSuite extends AnyFunSuite {

  private def pipelineNames: Set[String] =
    (EngagePipeline.stages ++ EngagePipeline.duelStages ++ TechniquePipeline.stages)
      .map(_.name).toSet

  private def listedNames: Set[String] =
    Tactic.Squads.Decisions.SquadState.allStates.flatMap(_.allowed).toSet

  test("every dispatched stage is allowed in at least one squad state") {
    val orphans = pipelineNames -- listedNames
    assert(orphans.isEmpty, f"stages without a state: $orphans")
  }

  test("every allowed name is a real dispatched stage") {
    val ghosts = listedNames -- pipelineNames
    assert(ghosts.isEmpty, f"states allow unknown stages: $ghosts")
  }
}
