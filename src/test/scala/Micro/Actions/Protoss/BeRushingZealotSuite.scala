package Micro.Actions.Protoss

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class BeRushingZealotSuite extends AnyFunSuite {

  test("the rush may only claim while its squad consensus is on") {
    // CherryPi incident (2026-12-23, frames 8000-11000): pure-zealot
    // islands kept rushing dozens of tiles from the enemy base after
    // the army disengaged (posture Regroup), holding a split formation
    // for ~100 seconds. Rush is an early micro leg under squad intent:
    // consensus off - or no squad at all - means the generic squad
    // travel owns the hull and the clusters converge on one attractor.
    assert(BeRushingZealot.rushMayClaim(squadConsensus = Some(true)))
    assert( ! BeRushingZealot.rushMayClaim(squadConsensus = Some(false)))
    assert( ! BeRushingZealot.rushMayClaim(squadConsensus = None))
  }

  test("the rush destination spreads per hull around the enemy heart, never one shared pixel") {
    // Every rushing zealot used to aim at the exact enemy-main heart
    // pixel: the pack body-blocked there (Unstick loops in the
    // incident trace, unit 170 x9). Per-hull offsets (stable per unit
    // id, bounded) give each hull its own patch of ground at the base.
    val heart = Pixel(2000, 2000)
    val dests = (0 until 25).map(id => BeRushingZealot.rushDestination(heart, id))
    assert(dests.forall(d => math.abs(d.x - heart.x) <= 96 && math.abs(d.y - heart.y) <= 96))
    assert(dests.distinct.size == 25)
    assert(BeRushingZealot.rushDestination(heart, unitId = 7) == BeRushingZealot.rushDestination(heart, unitId = 7))
  }

  test("rush leg constants are concrete and distinct (owner order 2026-12-27; wiring verified in perform)") {
    // Crona f11122 trace: the whole rush pack alternated
    // BeRushingZealot/Unstick with no way to tell a blocked move
    // from a fighting attack. Each perform branch acts under its
    // leg constant instead of act(this) - this pin covers the
    // constants; the branch wiring itself is live-verified by the
    // leg names appearing as chain tails in traces (RushAttack/
    // RushMove/RushRetreat observed decaying to Unstick counts).
    val legs = Vector(
      BeRushingZealot.legBattery,
      BeRushingZealot.legPotshot,
      BeRushingZealot.legMove,
      BeRushingZealot.legTrap,
      BeRushingZealot.legAttack,
      BeRushingZealot.legIntercept,
      BeRushingZealot.legRetreat)
    assert(legs.distinct.size == legs.size)
    assert( ! legs.contains("BeRushingZealot"))
    assert(legs.forall(_.startsWith("Rush")))
  }
}
