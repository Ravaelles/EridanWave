package Tactic

import org.scalatest.funsuite.AnyFunSuite

class ClusterSplitSuite extends AnyFunSuite {

  test("forty-five percent may leave, fifty-five stays") {
    assert(ClusterSplit.maxDelegated(100) == 45)
    assert(ClusterSplit.maxDelegated(20) == 9)
    assert(ClusterSplit.maxDelegated(0) == 0)
  }

  test("over-delegation trips past the cap") {
    assert(ClusterSplit.overDelegated(totalWarriors = 100, delegated = 46))
    assert( ! ClusterSplit.overDelegated(totalWarriors = 100, delegated = 45))
    assert( ! ClusterSplit.overDelegated(totalWarriors = 10, delegated = 4))
  }

  test("below twenty warriors the army never splits") {
    assert(ClusterSplit.minSplitArmy == 20)
    assert(ClusterSplit.keepTogether(0))
    assert(ClusterSplit.keepTogether(19))
    assert( ! ClusterSplit.keepTogether(20))
    assert( ! ClusterSplit.keepTogether(100))
  }

  test("PvP small armies keep at most one hull per base squad") {
    // Owner order: below twenty-five warriors every SquadsBase holds
    // at most one hull - everything past the first guard marches with
    // Alpha instead of feeding piecemeal. Other matchups keep today's
    // split at every size.
    assert(ClusterSplit.pvpDeathballWarriors == 25)
    assert(ClusterSplit.keepSingles(vsProtoss = true, totalWarriors = 0))
    assert(ClusterSplit.keepSingles(vsProtoss = true, totalWarriors = 24))
    assert( ! ClusterSplit.keepSingles(vsProtoss = true, totalWarriors = 25))
    assert( ! ClusterSplit.keepSingles(vsProtoss = true, totalWarriors = 200))
    assert( ! ClusterSplit.keepSingles(vsProtoss = false, totalWarriors = 10))
    assert( ! ClusterSplit.keepSingles(vsProtoss = false, totalWarriors = 24))
  }

  test("small PvP and PvZ armies hold no base squads at all") {
    // Owner order: below twenty warriors every base-assigned hull
    // marches with Alpha instead of feeding piecemeal - no defense
    // divisions, no standing guards, and a threatened main pulls the
    // whole deathball home. Terran keeps today's split (mines need
    // answers even small).
    assert(ClusterSplit.holdDeathball(vsProtoss = true, vsZerg = false, totalWarriors = 0))
    assert(ClusterSplit.holdDeathball(vsProtoss = true, vsZerg = false, totalWarriors = 19))
    assert(ClusterSplit.holdDeathball(vsProtoss = false, vsZerg = true, totalWarriors = 9))
    assert( ! ClusterSplit.holdDeathball(vsProtoss = true, vsZerg = false, totalWarriors = 20))
    assert( ! ClusterSplit.holdDeathball(vsProtoss = false, vsZerg = true, totalWarriors = 100))
    assert( ! ClusterSplit.holdDeathball(vsProtoss = false, vsZerg = false, totalWarriors = 9))
  }
}