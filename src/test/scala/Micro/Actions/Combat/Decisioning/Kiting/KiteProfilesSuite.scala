package Micro.Actions.Combat.Decisioning.Kiting

import org.scalatest.funsuite.AnyFunSuite

class KiteProfilesSuite extends AnyFunSuite {

  test("unified knobs read the same numbers the old objects pinned") {
    val p = KiteProfiles.Default
    assert(p.seriousWoundHp == 65)
    assert(p.criticalWoundHp == 25)
    assert(p.kiteVsRangedHp == 61)
    assert(p.sturdyHullHp == 80)
    assert(p.contactHp == 55)
    assert(p.bladeHoldHp == 60)
    assert(p.freshShieldWound == 14)
    assert(p.zergShieldWound == 8)
    assert(p.nearDeadShields == 5)
    assert(p.loadedCooldownFrames == 10)
    assert(p.criticalCooldown == 4)
    assert(p.mildCooldown == 18)
    assert(p.contactCooldownFrames == 15)
    assert(p.imminentVolleyFrames == 6)
    assert(p.volleyHoldCooldown == 20)
    assert(p.bladeHoldCooldown == 14)
    assert(p.calmFrames == 40)
    assert(p.calmHp == 41)
    assert(p.steadyHoldFrames == 8)
    assert(p.richBankMinerals == 1000)
    assert(p.enemyMarginTiles == 1.8)
    assert(p.kiteContactTiles == 2.6)
    assert(p.holdContactTiles == 2.7)
    assert(p.contactRadiusTiles == 2.0)
    assert(p.chaseTiles == 7.0)
    assert(p.packBandTiles == 6.0)
    assert(p.nearDeadTiles == 2.8)
    assert(p.meleeEscapeTiles == 1.0)
    assert(p.maxOffsetTiles == 1.4)
    assert(p.kiteEdgeTiles == 0.7)
    assert(p.packMateTiles == 2.0)
    assert(p.packKiteTiles == 1.0)
    assert(p.woundHp == 60)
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
    val aggressive = new KiteProfile {
      override def holdsVolley(cooldownLeft: Int, totalHealth: Int): Boolean = cooldownLeft >= 10
    }
    assert(aggressive.holdsVolley(cooldownLeft = 15, totalHealth = 100))
    assert( ! KiteProfiles.Default.holdsVolley(cooldownLeft = 15, totalHealth = 100))
    assert(aggressive.shouldRetreatRanged(totalHealth = 60, cooldownLeft = 11, enemyInMargin = true, hasMeleeNearby = false) ==
      KiteProfiles.Default.shouldRetreatRanged(totalHealth = 60, cooldownLeft = 11, enemyInMargin = true, hasMeleeNearby = false))
  }
}
