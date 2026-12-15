package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

/**
 * Reinforcement en route (owner order): the latched verdict decides
 * when a hull is travelling instead of forming. Thresholds reuse the
 * rally precedents; the suite pins entry, release and the breathing
 * band between them, where the old walk-stop-walk flap lived.
 */
class ReinforcementSuite extends AnyFunSuite {

  test("thresholds reuse the rally precedents: enter past eight, release inside six") {
    assert(Reinforcement.enterTiles == SquadRally.rallyFarTiles)
    assert(Reinforcement.enterTiles == 8.0)
    assert(Reinforcement.exitTiles == SquadRally.rallyArriveTiles)
    assert(Reinforcement.exitTiles == 6.0)
    assert(Reinforcement.enters(8.01))
    assert( ! Reinforcement.enters(8.0))
    assert(Reinforcement.exits(5.99))
    assert( ! Reinforcement.exits(6.0))
  }

  test("a far hull enters en route and stays joining through the band until arrival") {
    val id = 91001
    // Fresh id far out: joining from the first read.
    assert(Reinforcement.held(id, squadless = false, 20.0))
    // Breathing inside the band (6..8) and just past the entry edge:
    // the latch holds its side, never flaps walk-stop-walk.
    assert(Reinforcement.held(id, squadless = false, 7.0))
    assert(Reinforcement.held(id, squadless = false, 6.5))
    assert(Reinforcement.held(id, squadless = false, 8.5))
    assert(Reinforcement.held(id, squadless = false, 6.0))
    // Arrival inside six releases.
    assert( ! Reinforcement.held(id, squadless = false, 5.99))
  }

  test("a near hull never enters, and the band alone does not start a join") {
    val id = 91002
    assert( ! Reinforcement.held(id, squadless = false, 0.0))
    assert( ! Reinforcement.held(id, squadless = false, 6.5))
    assert( ! Reinforcement.held(id, squadless = false, 8.0))
    // Only strictly past the entry edge.
    assert(Reinforcement.held(id, squadless = false, 8.01))
  }

  test("oscillation inside the band holds the arrived side; past the edge it re-enters at once") {
    val id = 91003
    assert(Reinforcement.held(id, squadless = false, 30.0))
    assert( ! Reinforcement.held(id, squadless = false, 2.0))
    // Breathing inside the band (6..8): the arrived side holds, no flap.
    assert( ! Reinforcement.held(id, squadless = false, 7.9))
    assert( ! Reinforcement.held(id, squadless = false, 6.1))
    // Past the entry edge the latch fires again the same frame -
    // hysteresis guards the band, never the far side.
    assert(Reinforcement.held(id, squadless = false, 8.4))
    assert(Reinforcement.held(id, squadless = false, 7.0))
    assert( ! Reinforcement.held(id, squadless = false, 5.0))
  }

  test("squadless frames never join and release a stale hold") {
    val id = 91004
    assert(Reinforcement.held(id, squadless = false, 20.0))
    assert( ! Reinforcement.held(id, squadless = false, 0.0))
    // Squadless wide open: still no join (no pack to arrive at).
    assert( ! Reinforcement.held(id, squadless = true, 40.0))
    assert( ! Reinforcement.peek(id))
  }

  test("peek reads the latch without moving it") {
    val id = 91005
    assert( ! Reinforcement.peek(id))
    assert(Reinforcement.held(id, squadless = false, 12.0))
    assert(Reinforcement.peek(id))
    // A peek at a released distance does not release the hold.
    assert(Reinforcement.peek(id))
    assert( ! Reinforcement.held(id, squadless = false, 3.0))
    assert( ! Reinforcement.peek(id))
  }
}
