package Micro.Actions.Combat.Decisioning.Kiting

import org.scalatest.funsuite.AnyFunSuite

class KiteProfilesSuite extends AnyFunSuite {

  test("unified knobs read the same numbers the old objects pinned") {
    val b = KiteProfiles.Default
    assert(b.seriousWoundHp == 65)
    assert(b.criticalWoundHp == 25)
    assert(b.freshShieldWound == 14)
    assert(b.zergShieldWound == 8)
    assert(b.richBankMinerals == 1000)
    assert(b.enemyMarginTiles == 1.8)
    assert(b.chaseTiles == 7.0)
    assert(b.packBandTiles == 6.0)
    assert(b.maxOffsetTiles == 1.4)
    assert(b.kiteEdgeTiles == 0.7)
    assert(b.steadyHoldFrames == 8)
    val d = KiteProfiles.DragoonVsDragoons
    assert(d.kiteVsRangedHp == 61)
    assert(d.sturdyHullHp == 80)
    assert(d.contactHp == 55)
    assert(d.loadedCooldownFrames == 10)
    assert(d.criticalCooldown == 4)
    assert(d.mildCooldown == 18)
    assert(d.contactCooldownFrames == 15)
    assert(d.imminentVolleyFrames == 6)
    assert(d.volleyHoldCooldown == 20)
    assert(d.holdContactTiles == 2.7)
    assert(d.kiteContactTiles == 2.6)
    assert(d.contactRadiusTiles == 2.0)
    assert(d.nearDeadShields == 5)
    assert(d.nearDeadTiles == 2.8)
    assert(d.meleeEscapeTiles == 1.0)
    val z = KiteProfiles.ZealotVsProtoss
    assert(z.bladeHoldHp == 60)
    assert(z.bladeHoldCooldown == 14)
    assert(z.woundHp == 60)
    assert(z.calmFrames == 40)
    assert(z.calmHp == 41)
    assert(z.packMateTiles == 2.0)
    assert(z.packKiteTiles == 1.0)
  }

  test("specialists start identical, ready to diverge per matchup") {
    val specialists = Seq(
      KiteProfiles.DragoonVsDragoons,
      KiteProfiles.DragoonVsZealots,
      KiteProfiles.DragoonVsMixed,
      KiteProfiles.DragoonVsZerg,
      KiteProfiles.ZealotVsProtoss,
      KiteProfiles.ZealotVsZerg)
    assert(specialists.forall(_.seriousWoundHp == 65))
    assert(specialists.forall(_.packBandTiles == 6.0))
  }

  test("forDuel names the duel, never a blend") {
    assert(KiteProfiles.forDuel(isDragoon = true, foeZealots = false, foeDragoons = true, foeZerg = false) == KiteProfiles.DragoonVsDragoons)
    assert(KiteProfiles.forDuel(isDragoon = true, foeZealots = true, foeDragoons = false, foeZerg = false) == KiteProfiles.DragoonVsZealots)
    assert(KiteProfiles.forDuel(isDragoon = true, foeZealots = true, foeDragoons = true, foeZerg = false) == KiteProfiles.DragoonVsMixed)
    assert(KiteProfiles.forDuel(isDragoon = true, foeZealots = false, foeDragoons = false, foeZerg = true) == KiteProfiles.DragoonVsZerg)
    assert(KiteProfiles.forDuel(isDragoon = false, foeZealots = false, foeDragoons = false, foeZerg = true) == KiteProfiles.ZealotVsZerg)
    assert(KiteProfiles.forDuel(isDragoon = false, foeZealots = true, foeDragoons = false, foeZerg = false) == KiteProfiles.ZealotVsProtoss)
    assert(KiteProfiles.forDuel(isDragoon = false, foeZealots = false, foeDragoons = false, foeZerg = false) == KiteProfiles.ZealotVsProtoss)
  }

  test("a specialist overrides one verdict without touching the ladder") {
    val aggressive = new DragoonDuel {
      override def holdsVolley(cooldownLeft: Int, totalHealth: Int): Boolean = cooldownLeft >= 10
    }
    assert(aggressive.holdsVolley(cooldownLeft = 15, totalHealth = 100))
    assert( ! KiteProfiles.DragoonVsDragoons.holdsVolley(cooldownLeft = 15, totalHealth = 100))
    assert(aggressive.shouldRetreatRanged(totalHealth = 60, cooldownLeft = 11, enemyInMargin = true, hasMeleeNearby = false) ==
      KiteProfiles.DragoonVsDragoons.shouldRetreatRanged(totalHealth = 60, cooldownLeft = 11, enemyInMargin = true, hasMeleeNearby = false))
  }
}
