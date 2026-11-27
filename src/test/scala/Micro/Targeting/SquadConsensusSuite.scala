package Micro.Targeting

import org.scalatest.funsuite.AnyFunSuite

class SquadConsensusSuite extends AnyFunSuite {

  test("a firing pair outranks a lone vote") {
    assert(SquadConsensus.follow(Seq(7, 98, 98)) == Some(98))
    assert(SquadConsensus.follow(Seq(7)) == None)
    assert(SquadConsensus.follow(Seq.empty) == None)
  }

  test("vote ties break by id so the line agrees") {
    assert(SquadConsensus.follow(Seq(98, 98, 7, 7)) == Some(7))
  }

  test("the bar is two votes, tunable") {
    assert(SquadConsensus.follow(Seq(7), minVotes = 1) == Some(7))
    assert(SquadConsensus.follow(Seq(7, 98), minVotes = 2) == None)
  }
}
