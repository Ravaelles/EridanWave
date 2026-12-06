package Micro.Actions.Combat.Decisioning

import Micro.Actions.Combat.Decisioning.Combat.Kernels.ChargeVote
import Micro.Actions.Combat.Decisioning.Kiting.KiteProfiles
import org.scalatest.funsuite.AnyFunSuite

class ChargeVoteSuite extends AnyFunSuite {

  private val dragoon = KiteProfiles.DragoonVsZealots

  private def base = new {
    var cooldownLeft = 0
    var targetsInRange = true
    var marginHold = false
    var crowdedHold = false
    var totalHp = 160
    var nearestMeleeTiles = 5.0
    var atEdge = false
    var dogfightingAir = false
    var melee = false
    var masonryHittable = false
    var sliding = false
    var breakFormation = false
    def decide: ChargeVote.ChargeStep = ChargeVote.decide(
      cooldownLeft, targetsInRange, marginHold, crowdedHold, totalHp,
      nearestMeleeTiles, atEdge, dogfightingAir, melee, masonryHittable,
      sliding, breakFormation, dragoon)
  }

  test("a loaded gun with no veto plants instead of closing") {
    assert(base.decide == ChargeVote.Plant)
  }

  test("vetoed volleys never reach the hold") {
    val margin = base; margin.marginHold = true
    assert(margin.decide == ChargeVote.Slot)
    val crowd = base; crowd.crowdedHold = true
    assert(crowd.decide == ChargeVote.Slot)
    val cooling = base; cooling.cooldownLeft = 20
    assert(cooling.decide == ChargeVote.Slot)
  }

  test("branch order is plant, masonry, slide, dogfight, break, slot") {
    val masonry = base; masonry.cooldownLeft = 20; masonry.melee = true; masonry.masonryHittable = true
    assert(masonry.decide == ChargeVote.MeleeContact)
    val slide = base; slide.cooldownLeft = 20; slide.sliding = true
    assert(slide.decide == ChargeVote.Slide)
    val dog = base; dog.cooldownLeft = 20; dog.dogfightingAir = true
    assert(dog.decide == ChargeVote.Dogfight)
    val break = base; break.cooldownLeft = 20; break.breakFormation = true
    assert(break.decide == ChargeVote.Break)
    val slot = base; slot.cooldownLeft = 20
    assert(slot.decide == ChargeVote.Slot)
  }
}
