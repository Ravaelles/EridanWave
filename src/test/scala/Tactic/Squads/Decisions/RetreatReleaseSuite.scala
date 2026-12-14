package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class RetreatReleaseSuite extends AnyFunSuite {

  test("a fresh retreat holds at once, advantage or not") {
    assert(RetreatRelease.keepHolding(wasHolding = false, rawHold = true, advantageRatio = 0.5))
    assert(RetreatRelease.keepHolding(wasHolding = false, rawHold = true, advantageRatio = 2.0))
    assert( ! RetreatRelease.keepHolding(wasHolding = false, rawHold = false, advantageRatio = 0.5))
  }

  test("a held retreat releases only into fifteen percent or better") {
    // Owner order (BetaStar f18729): the sim flips Yes/No on noise at
    // parity, so every flip must not re-arm the army - hold through
    // parity and losing stands, let go at +15%.
    assert(RetreatRelease.keepHolding(wasHolding = true, rawHold = false, advantageRatio = 1.0))
    assert(RetreatRelease.keepHolding(wasHolding = true, rawHold = false, advantageRatio = 1.14))
    assert( ! RetreatRelease.keepHolding(wasHolding = true, rawHold = false, advantageRatio = 1.15))
    assert( ! RetreatRelease.keepHolding(wasHolding = true, rawHold = false, advantageRatio = 2.0))
    assert(RetreatRelease.keepHolding(wasHolding = true, rawHold = true, advantageRatio = 2.0))
  }
}
