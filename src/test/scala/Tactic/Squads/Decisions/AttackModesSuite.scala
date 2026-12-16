package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class AttackModesSuite extends AnyFunSuite {

  test("forward modes march at the objective, holders keep their ground") {
    // Owner order: an attack squad committed to go somewhere walks there
    // steadily instead of milling on consensus - the duel owns contact
    // frames, the march owns the road. Contain, HoldMid and DefendBase
    // hold their ground instead: containing or defending is the mission,
    // never the walk-in.
    assert(AttackModes.advances(AttackModes.YOLO))
    assert(AttackModes.advances(AttackModes.RazeBase))
    assert(AttackModes.advances(AttackModes.RazeProxy))
    assert(AttackModes.advances(AttackModes.PushMain))
    assert(AttackModes.advances(AttackModes.PushExpo))
    assert(AttackModes.advances(AttackModes.CrushArmy))
    assert(AttackModes.advances(AttackModes.Backstab))
    assert(AttackModes.advances(AttackModes.ClearMap))
    assert(AttackModes.advances(AttackModes.HuntContact))
    assert( ! AttackModes.advances(AttackModes.ContainArmy))
    assert( ! AttackModes.advances(AttackModes.HoldMid))
    assert( ! AttackModes.advances(AttackModes.DefendBase))
  }
}
