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
    var isDragoon = false
    var hasLiveDuel = true
    def decide: ChargeVote.ChargeStep = ChargeVote.decide(
      cooldownLeft, targetsInRange, marginHold, crowdedHold, totalHp,
      nearestMeleeTiles, atEdge, dogfightingAir, melee, masonryHittable,
      sliding, breakFormation, dragoon, isDragoon, hasLiveDuel)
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

  test("a cooling dragoon with a live duel holds the edge instead of slotting") {
    // Owner order: in a live duel a cooling gun stands its ground
    // at range - slots dress packs before contact, never guns
    // inside one. Vetoed volleys keep today's leg (the kite owns
    // those frames), and non-dragoons keep the slot fallthrough.
    val cooling = base; cooling.isDragoon = true; cooling.cooldownLeft = 20
    assert(cooling.decide == ChargeVote.HoldEdge)
    val margin = base; margin.isDragoon = true; margin.cooldownLeft = 20; margin.marginHold = true
    assert(margin.decide == ChargeVote.Slot)
    val crowd = base; crowd.isDragoon = true; crowd.cooldownLeft = 20; crowd.crowdedHold = true
    assert(crowd.decide == ChargeVote.Slot)
    val loaded = base; loaded.isDragoon = true
    assert(loaded.decide == ChargeVote.Plant)
  }

  test("nothing hittable pushes at the enemy instead of slotting") {
    // Owner order: a hull with no hittable duel closes on the
    // enemy at full walk instead of walking a formation slot -
    // slide and break keep their more specific claims above it.
    val blind = base; blind.targetsInRange = false; blind.isDragoon = true; blind.hasLiveDuel = false
    assert(blind.decide == ChargeVote.Push)
    val pastReach = base; pastReach.targetsInRange = false; pastReach.isDragoon = true
    assert(pastReach.decide == ChargeVote.Push)
    val slide = base; slide.targetsInRange = false; slide.sliding = true
    assert(slide.decide == ChargeVote.Slide)
    val brk = base; brk.targetsInRange = false; brk.breakFormation = true
    assert(brk.decide == ChargeVote.Break)
  }
}
