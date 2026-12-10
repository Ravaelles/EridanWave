package Information.Geography

import org.scalatest.funsuite.AnyFunSuite

class ChokesSuite extends AnyFunSuite {

  test("central and wide beats central and narrow") {
    assert(Chokes.middleScoreOf(distancePixels = 200, radiusPixels = 96) <
      Chokes.middleScoreOf(distancePixels = 200, radiusPixels = 16))
  }

  test("nearby and narrow beats far and wide") {
    assert(Chokes.middleScoreOf(distancePixels = 64, radiusPixels = 16) <
      Chokes.middleScoreOf(distancePixels = 640, radiusPixels = 96))
  }

  test("the lane between the mains beats a pocket hugging either base") {
    // Owner order: the staging choke minimizes our leg plus the enemy's
    // - a choke on the road between the mains beats a pocket hugging
    // our walls while the enemy walks the whole map (the TauCross pick).
    assert(Chokes.betweenScoreOf(ourDistPixels = 1000, enemyDistPixels = 1000) ==
      2000.0)
    assert(Chokes.betweenScoreOf(ourDistPixels = 1000, enemyDistPixels = 1000) <
      Chokes.betweenScoreOf(ourDistPixels = 100, enemyDistPixels = 3900))
    assert(Chokes.betweenScoreOf(ourDistPixels = 1000, enemyDistPixels = 1000) <
      Chokes.betweenScoreOf(ourDistPixels = 3900, enemyDistPixels = 100))
  }
}
