package Micro.Agency

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class CommanderMoveJogSuite extends AnyFunSuite {

  test("a stuck hull jogs sideways and alternates sides by window") {
    // The jog forces BW to compute a new path around the clump
    // instead of pushing the same blocked ray. One side holds a
    // full window (BW needs several frames to path), then it tries
    // the other so a one-sided jog never pins the next wall.
    assert(CommanderMove.stuckJogTiles == 1.5)
    assert(CommanderMove.stuckJogWindowFrames == 24)
    val from = Pixel(0, 0)
    val goal = Pixel(320, 0)
    val first = CommanderMove.stuckJogGoal(unitId = 10, frame = 0, from, goal)
    val sameWindow = CommanderMove.stuckJogGoal(unitId = 10, frame = 23, from, goal)
    val nextWindow = CommanderMove.stuckJogGoal(unitId = 10, frame = 24, from, goal)
    assert(first == sameWindow)
    assert(first.y == -nextWindow.y)
    assert(math.abs(first.x - goal.x) < 2)
    assert(math.abs(math.abs(first.y - goal.y) - CommanderMove.stuckJogTiles * 32.0) < 2)
  }
}
