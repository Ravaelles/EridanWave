package Information.Battles.Types

import org.scalatest.funsuite.AnyFunSuite

class JudgmentModifiersSuite extends AnyFunSuite {

  test("linearBonus interpolates between the ends and clamps outside") {
    assert(JudgmentModifiers.linearBonus(min = 3.0, value = 3.0, max = 5.0, returnWhenMin = 0.25, returnWhenMax = 0.0) == 0.25)
    assert(JudgmentModifiers.linearBonus(min = 3.0, value = 5.0, max = 5.0, returnWhenMin = 0.25, returnWhenMax = 0.0) == 0.0)
    assert(JudgmentModifiers.linearBonus(min = 3.0, value = 4.0, max = 5.0, returnWhenMin = 0.25, returnWhenMax = 0.0) == 0.125)
    assert(JudgmentModifiers.linearBonus(min = 3.0, value = 1.0, max = 5.0, returnWhenMin = 0.25, returnWhenMax = 0.0) == 0.25)
    assert(JudgmentModifiers.linearBonus(min = 3.0, value = 9.0, max = 5.0, returnWhenMin = 0.25, returnWhenMax = 0.0) == 0.0)
    assert(JudgmentModifiers.linearBonus(min = 0.0, value = 0.5, max = 1.0, returnWhenMin = 0.0, returnWhenMax = 0.25) == 0.125)
  }

  test("rich army retreat scale: half at 195 supply and 400 minerals, zero at the no-retreat lines") {
    // owner order 2026-12-23: 195+ supply and 400+ minerals -> retreat half as often
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 195, minerals = 400) == 0.5)
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 195, minerals = 999) == 0.5)
    // just under either line: no bonus (194 supply is still over the
    // 150 no-retreat line at 1000 minerals, so that pair is 0.0 below)
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 194, minerals = 999) == 1.0)
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 200, minerals = 399) == 1.0)
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 194, minerals = 1000) == 0.0)
    // no-retreat lines: 1500+ minerals alone, or 1000+ with 150+ supply
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 0, minerals = 1500) == 0.0)
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 150, minerals = 1000) == 0.0)
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 200, minerals = 1500) == 0.0)
    // 1000 minerals but supply under the no-retreat line: no bonus at all
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 149, minerals = 1499) == 1.0)
    // 195 supply + 1000 minerals hits the no-retreat line first (1000+ & 150+)
    assert(JudgmentModifiers.retreatScale(supplyUsed200 = 195, minerals = 1000) == 0.0)
  }

  test("rich army hold: 190 supply and 1200 minerals means no retreat at all") {
    // Owner order 2026-12-25 (HaoPan trace: 199 supply, 2000+
    // minerals, still retreating - the scale-zero RichHold sat
    // BELOW the false decides that sent hulls home).
    assert(JudgmentModifiers.richArmyHoldSupply == 190)
    assert(JudgmentModifiers.richArmyHoldMinerals == 1200)
    assert(JudgmentModifiers.richArmyHoldApplies(supplyUsed200 = 199, minerals = 2000))
    assert(JudgmentModifiers.richArmyHoldApplies(supplyUsed200 = 190, minerals = 1200))
    assert(JudgmentModifiers.richArmyHoldApplies(supplyUsed200 = 200, minerals = 1200))
    assert( ! JudgmentModifiers.richArmyHoldApplies(supplyUsed200 = 189, minerals = 5000))
    assert( ! JudgmentModifiers.richArmyHoldApplies(supplyUsed200 = 200, minerals = 1199))
    assert( ! JudgmentModifiers.richArmyHoldApplies(supplyUsed200 = 0, minerals = 0))
  }

  test("retreat bar scale composes rich, vulture and matchup penalty") {
    // Review fix (seam pin): the PvP early-far penalty (0.85) must
    // AMPLIFY positive retreat bars by 1/0.85 - including when the
    // product would otherwise sit at 1.0 and short-circuit. A zeroed
    // rich scale stays zero; penalties at/above 1.0 never amplify.
    assert(math.abs(JudgmentModifiers.retreatBarScale(1.0, 1.0, 0.85) - 1.0 / 0.85) < 1e-9)
    assert(math.abs(JudgmentModifiers.retreatBarScale(0.5, 0.6, 0.85) - 0.3 / 0.85) < 1e-9)
    assert(JudgmentModifiers.retreatBarScale(0.0, 0.6, 0.85) == 0.0)
    assert(JudgmentModifiers.retreatBarScale(1.0, 1.0, 1.0) == 1.0)
    assert(JudgmentModifiers.retreatBarScale(1.0, 1.0, 1.2) == 1.0)
    assert(JudgmentModifiers.retreatBarScale(0.5, 1.0, 1.0) == 0.5)
  }

  test("vulture hold: ready swing, healthy, no sieged tank close, vulture near") {
    // Owner order: unsupported Vultures within ten tiles, no sieged
    // tank within fourteen ground tiles, swing nearly ready and
    // shields mostly whole - hold the range advantage instead of
    // retreating (retreat bars scale down by the hold scale).
    assert(JudgmentModifiers.vultureHoldScale == 0.6)
    assert(JudgmentModifiers.vultureHoldApplies(cooldownLeft = 8, cooldownMax = 15, wound = 35, nearestSiegedTankGroundTiles = 14.1, nearestVultureTiles = 10.0))
    assert(JudgmentModifiers.vultureHoldApplies(cooldownLeft = 0, cooldownMax = 15, wound = 0, nearestSiegedTankGroundTiles = Double.PositiveInfinity, nearestVultureTiles = 0.0))
    // long-cycle guns hold for the same fraction: reaver cycle 60 -> ready at 30
    assert(JudgmentModifiers.vultureHoldApplies(cooldownLeft = 30, cooldownMax = 60, wound = 35, nearestSiegedTankGroundTiles = Double.PositiveInfinity, nearestVultureTiles = 5.0))
    assert( ! JudgmentModifiers.vultureHoldApplies(cooldownLeft = 31, cooldownMax = 60, wound = 35, nearestSiegedTankGroundTiles = Double.PositiveInfinity, nearestVultureTiles = 5.0))
    // each condition failing flips the hold off
    assert( ! JudgmentModifiers.vultureHoldApplies(cooldownLeft = 9, cooldownMax = 15, wound = 35, nearestSiegedTankGroundTiles = Double.PositiveInfinity, nearestVultureTiles = 5.0))
    assert( ! JudgmentModifiers.vultureHoldApplies(cooldownLeft = 8, cooldownMax = 15, wound = 36, nearestSiegedTankGroundTiles = Double.PositiveInfinity, nearestVultureTiles = 5.0))
    assert( ! JudgmentModifiers.vultureHoldApplies(cooldownLeft = 8, cooldownMax = 15, wound = 35, nearestSiegedTankGroundTiles = 14.0, nearestVultureTiles = 5.0))
    assert( ! JudgmentModifiers.vultureHoldApplies(cooldownLeft = 8, cooldownMax = 15, wound = 35, nearestSiegedTankGroundTiles = Double.PositiveInfinity, nearestVultureTiles = 10.1))
  }

  test("dragoon vs vultures: healthy shields and no tank inside fourteen tiles buys seventy percent (owner order 2026-12-28)") {
    // The generic hold above arms too rarely for dragoons (its
    // cooldown half-cycle and wound line switch it off mid-fight:
    // Crona f17325-17545 Fight/Retreat/Settle flicker). The dragoon
    // path drops the cooldown term, keys on shields standing
    // (>= 10, not wound <= 35), vetoes on ANY siege tank within
    // fourteen ground tiles, and scales positive retreat bars by
    // 1/1.7 - the fight side up seventy percent.
    assert(JudgmentModifiers.dragoonVultureBonus == 0.7)
    assert(Math.abs(JudgmentModifiers.dragoonVultureScale - 1.0 / 1.7) < 1e-9)
    assert(JudgmentModifiers.dragoonVultureShieldLine == 10)
    assert(JudgmentModifiers.vultureHoldTankGroundTiles == 14.0)
    // Tank veto (review fix): a would-be-aggressive dragoon inside
    // the stand-off suppresses the generic hold for the battle -
    // the vetoed kernel mirrors the aggression kernel's other terms.
    assert(JudgmentModifiers.dragoonVultureTankVetoed(shields = 10, nearestTankGroundTiles = 14.0, nearestVultureTiles = 10.0))
    assert(JudgmentModifiers.dragoonVultureTankVetoed(shields = 80, nearestTankGroundTiles = 0.0, nearestVultureTiles = 0.0))
    assert( ! JudgmentModifiers.dragoonVultureTankVetoed(shields = 9, nearestTankGroundTiles = 14.0, nearestVultureTiles = 10.0))
    assert( ! JudgmentModifiers.dragoonVultureTankVetoed(shields = 80, nearestTankGroundTiles = 14.1, nearestVultureTiles = 10.0))
    assert( ! JudgmentModifiers.dragoonVultureTankVetoed(shields = 80, nearestTankGroundTiles = 14.0, nearestVultureTiles = 10.1))
    assert(JudgmentModifiers.dragoonVultureAggressionApplies(isDragoon = true, shields = 10, nearestTankGroundTiles = Double.PositiveInfinity, nearestVultureTiles = 10.0))
    assert(JudgmentModifiers.dragoonVultureAggressionApplies(isDragoon = true, shields = 80, nearestTankGroundTiles = 14.1, nearestVultureTiles = 0.0))
    // each veto flips it off: shields spent, tank inside the
    // fourteen, no vulture near, or not a dragoon at all
    assert( ! JudgmentModifiers.dragoonVultureAggressionApplies(isDragoon = true, shields = 9, nearestTankGroundTiles = Double.PositiveInfinity, nearestVultureTiles = 0.0))
    assert( ! JudgmentModifiers.dragoonVultureAggressionApplies(isDragoon = true, shields = 80, nearestTankGroundTiles = 14.0, nearestVultureTiles = 0.0))
    assert( ! JudgmentModifiers.dragoonVultureAggressionApplies(isDragoon = true, shields = 80, nearestTankGroundTiles = Double.PositiveInfinity, nearestVultureTiles = 10.1))
    assert( ! JudgmentModifiers.dragoonVultureAggressionApplies(isDragoon = false, shields = 80, nearestTankGroundTiles = Double.PositiveInfinity, nearestVultureTiles = 0.0))
    // composition: the dragoon scale flows through the same
    // retreat-bar product as the generic hold
    assert(Math.abs(JudgmentModifiers.retreatBarScale(1.0, JudgmentModifiers.dragoonVultureScale, 1.0) - 1.0 / 1.7) < 1e-9)
  }

  test("a ready healthy Reaver with no long-range enemy near gets fifty percent (owner order 2026-12-28)") {
    // shieldWound <= 15, scarab cycle ready (cooldown 0, scarabs
    // carried), and no enemy inside fourteen tiles whose ground
    // range exceeds five tiles: retreat bars survive at 1/1.5.
    // Soft scale - the hard ReaverHold/ReaverBackline decides in
    // FightOrFlee keep their own, stricter conditions.
    assert(JudgmentModifiers.reaverRetreatBonus == 0.5)
    assert(Math.abs(JudgmentModifiers.reaverRetreatScale - 1.0 / 1.5) < 1e-9)
    assert(JudgmentModifiers.reaverBonusShieldWoundLine == 15)
    assert(JudgmentModifiers.reaverBonusRangeTiles == 14.0)
    assert(JudgmentModifiers.reaverBonusVetoRangeTiles == 5.0)
    // Veto-range boundary lives in the seam prefilter (review fix):
    // 128px unupgraded dragoon and exactly-160px weapons (cannon,
    // hydralisk, upgraded marine) never veto; 192px does.
    assert( ! JudgmentModifiers.vetoRangeApplies(rangePx = 128.0))
    assert( ! JudgmentModifiers.vetoRangeApplies(rangePx = 160.0))
    assert(JudgmentModifiers.vetoRangeApplies(rangePx = 192.0))
    assert(JudgmentModifiers.vetoRangeApplies(rangePx = 160.1))
    assert(JudgmentModifiers.reaverRetreatBonusApplies(isReaver = true, shieldWound = 15, cooldownLeft = 0, hasScarabs = true, nearestVetoEnemyTiles = Double.PositiveInfinity))
    assert(JudgmentModifiers.reaverRetreatBonusApplies(isReaver = true, shieldWound = 0, cooldownLeft = 0, hasScarabs = true, nearestVetoEnemyTiles = 14.1))
    // each term failing stands the bonus down
    assert( ! JudgmentModifiers.reaverRetreatBonusApplies(isReaver = true, shieldWound = 16, cooldownLeft = 0, hasScarabs = true, nearestVetoEnemyTiles = Double.PositiveInfinity))
    assert( ! JudgmentModifiers.reaverRetreatBonusApplies(isReaver = true, shieldWound = 15, cooldownLeft = 1, hasScarabs = true, nearestVetoEnemyTiles = Double.PositiveInfinity))
    assert( ! JudgmentModifiers.reaverRetreatBonusApplies(isReaver = true, shieldWound = 15, cooldownLeft = 0, hasScarabs = false, nearestVetoEnemyTiles = Double.PositiveInfinity))
    assert( ! JudgmentModifiers.reaverRetreatBonusApplies(isReaver = true, shieldWound = 15, cooldownLeft = 0, hasScarabs = true, nearestVetoEnemyTiles = 14.0))
    assert( ! JudgmentModifiers.reaverRetreatBonusApplies(isReaver = true, shieldWound = 15, cooldownLeft = 0, hasScarabs = true, nearestVetoEnemyTiles = 3.0))
    assert( ! JudgmentModifiers.reaverRetreatBonusApplies(isReaver = false, shieldWound = 15, cooldownLeft = 0, hasScarabs = true, nearestVetoEnemyTiles = Double.PositiveInfinity))
    // Pristine bonus (owner order 2026-12-30): a qualifying
    // Reaver with ZERO shield wound stacks another +15% fight
    // side on top of the base reaver scale (1/1.5 * 1/1.15).
    assert(JudgmentModifiers.reaverPristineBonus == 0.15)
    assert(Math.abs(JudgmentModifiers.reaverPristineScale - 1.0 / 1.15) < 1e-9)
    assert(Math.abs(JudgmentModifiers.retreatBarScale(1.0, 1.0, 1.0, JudgmentModifiers.reaverRetreatScale * JudgmentModifiers.reaverPristineScale) - (1.0 / 1.5) * (1.0 / 1.15)) < 1e-9)
    assert(JudgmentModifiers.reaverPristineApplies(isReaver = true, shieldWound = 0, cooldownLeft = 0, hasScarabs = true, nearestVetoEnemyTiles = Double.PositiveInfinity))
    assert( ! JudgmentModifiers.reaverPristineApplies(isReaver = true, shieldWound = 1, cooldownLeft = 0, hasScarabs = true, nearestVetoEnemyTiles = Double.PositiveInfinity))
    assert( ! JudgmentModifiers.reaverPristineApplies(isReaver = true, shieldWound = 0, cooldownLeft = 1, hasScarabs = true, nearestVetoEnemyTiles = Double.PositiveInfinity))
    assert( ! JudgmentModifiers.reaverPristineApplies(isReaver = true, shieldWound = 0, cooldownLeft = 0, hasScarabs = false, nearestVetoEnemyTiles = Double.PositiveInfinity))
    assert( ! JudgmentModifiers.reaverPristineApplies(isReaver = false, shieldWound = 0, cooldownLeft = 0, hasScarabs = true, nearestVetoEnemyTiles = Double.PositiveInfinity))
    // composition: multiplicative with the other retreat scales,
    // and inert by default for the three-arg call sites
    assert(Math.abs(JudgmentModifiers.retreatBarScale(1.0, 1.0, 1.0, JudgmentModifiers.reaverRetreatScale) - 1.0 / 1.5) < 1e-9)
    assert(JudgmentModifiers.retreatBarScale(1.0, 0.6, 1.0) == 0.6)
    // Baseless anti-retreat bonus (owner order 2026-12-28): with
    // no base held, positive retreat bars dampen to a quarter -
    // the army fights until genuinely overwhelmed instead of
    // judgment-retreating out of even trades (ZealDrag basics
    // trace). Situation read (rule 31), pinned here as numbers.
    assert(JudgmentModifiers.baselessRetreatScale == 0.25)
    assert(Math.abs(JudgmentModifiers.retreatBarScale(1.0, 1.0, 1.0, 1.0, JudgmentModifiers.baselessRetreatScale) - 0.25) < 1e-9)
  }

  test("choke penalty: base 0.15 plus narrowness-scaled 0.15, clamped at five tiles") {
    // owner order 2026-12-23: 0.25+0.25 was too strong - now 0.15 base
    // plus at most 0.15 extra for narrow passages
    assert(JudgmentModifiers.chokePenalty(widthTiles = 3.0, enemyMutalisks = 0) == 0.3)
    assert(JudgmentModifiers.chokePenalty(widthTiles = 2.0, enemyMutalisks = 0) == 0.3)
    assert(Math.abs(JudgmentModifiers.chokePenalty(widthTiles = 4.0, enemyMutalisks = 0) - 0.225) < 1e-9)
    assert(JudgmentModifiers.chokePenalty(widthTiles = 5.0, enemyMutalisks = 0) == 0.15)
    assert(JudgmentModifiers.chokePenalty(widthTiles = 9.0, enemyMutalisks = 0) == 0.15)
  }

  test("the vulture hold only applies to hulls that actually outrange Vultures") {
    // Review fix: `ranged` alone (range over 64px) admitted marines
    // and mutalisks, whose shorter reach lets Vultures kite them -
    // the hold is written for hulls that trade from outside Vulture
    // range. The seam feeds the holder's upgrade-aware range: an
    // upgraded dragoon reaches 192px against the vulture's 160,
    // while class-raw dragoon/marine read 128 and mutalisks 96.
    assert(ProxyBwapi.Races.Terran.Vulture.pixelRangeGround == 160.0)
    assert(ProxyBwapi.Races.Protoss.Dragoon.pixelRangeGround == 128.0)
    assert(JudgmentModifiers.outrangesVulture(rangePx = 128.0 + 64.0))
    assert( ! JudgmentModifiers.outrangesVulture(rangePx = ProxyBwapi.Races.Protoss.Dragoon.pixelRangeGround))
    assert( ! JudgmentModifiers.outrangesVulture(rangePx = ProxyBwapi.Races.Terran.Marine.pixelRangeGround))
    assert( ! JudgmentModifiers.outrangesVulture(rangePx = ProxyBwapi.Races.Terran.Vulture.pixelRangeGround))
    assert( ! JudgmentModifiers.outrangesVulture(rangePx = ProxyBwapi.Races.Zerg.Mutalisk.pixelRangeGround))
  }

  test("the whole choke modifier drops at three or more Mutalisks, speed slow included") {
    assert(JudgmentModifiers.chokeDroppedUnderMutalisks(enemyMutalisks = 3))
    assert(JudgmentModifiers.chokeDroppedUnderMutalisks(enemyMutalisks = 12))
    assert( ! JudgmentModifiers.chokeDroppedUnderMutalisks(enemyMutalisks = 2))
    assert( ! JudgmentModifiers.chokeDroppedUnderMutalisks(enemyMutalisks = 0))
  }

  test("choke penalty drops entirely against three or more enemy Mutalisks") {
    // owner order 2026-12-23: vs Zerg air harassment the march must
    // not slow for chokes - no penalty at all at 3+ Mutalisks
    assert(JudgmentModifiers.chokePenalty(widthTiles = 3.0, enemyMutalisks = 3) == 0.0)
    assert(JudgmentModifiers.chokePenalty(widthTiles = 9.0, enemyMutalisks = 12) == 0.0)
    assert(JudgmentModifiers.chokePenalty(widthTiles = 3.0, enemyMutalisks = 2) == 0.3)
  }

  test("tank line: three or more known sieged tanks tax required strength by twenty percent (owner order 2026-12-28)") {
    assert(JudgmentModifiers.tankLineMinCount == 3)
    assert(JudgmentModifiers.tankLinePenalty == 0.2)
    assert(JudgmentModifiers.tankLineTargetDelta(0) == 0.0)
    assert(JudgmentModifiers.tankLineTargetDelta(1) == 0.0)
    assert(JudgmentModifiers.tankLineTargetDelta(2) == 0.0)
    assert(JudgmentModifiers.tankLineTargetDelta(3) == 0.2)
    assert(JudgmentModifiers.tankLineTargetDelta(7) == 0.2)
  }

  test("static defense tax: weak army near defensive buildings must be 25% stronger to trade (owner order 2026-12-29)") {
    assert(JudgmentModifiers.staticDefenseTaxMaxArmyStrength == 135.0)
    assert(JudgmentModifiers.staticDefenseTaxTiles == 9.0)
    assert(JudgmentModifiers.staticDefenseTaxPenalty == 0.25)
    def tax(as: Double = 100.0, tiles: Double = 5.0): Double =
      JudgmentModifiers.staticDefenseTaxDelta(as, tiles)
    assert(tax() == 0.25)
    assert(tax(as = 135.0, tiles = 9.0) == 0.25)
    assert(tax(as = 135.1) == 0.0)
    assert(tax(as = 200.0) == 0.0)
    assert(tax(tiles = 9.1) == 0.0)
    assert(tax(tiles = Double.PositiveInfinity) == 0.0)
  }
}
