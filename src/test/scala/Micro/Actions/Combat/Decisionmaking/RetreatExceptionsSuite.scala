package Micro.Actions.Combat.Decisionmaking

import org.scalatest.funsuite.AnyFunSuite

class RetreatExceptionsSuite extends AnyFunSuite {

  test("PvZ: no retreat while a Zerg stands inside six tiles of any of our buildings (owner order 2026-12-30)") {
    // A Zerg inside six tiles of any of our buildings is at the
    // base itself - the defense is the retreat trigger's ground:
    // hulls fight from the base line instead of backing through
    // the mineral line they guard. Strictly closer than six.
    def banned(enemyIsZerg: Boolean = true, nearestOurBuildingTiles: Double = 5.0): Boolean =
      RetreatExceptions.pvzBaseGuardApplies(enemyIsZerg, nearestOurBuildingTiles)
    assert(RetreatExceptions.pvzBaseGuardTiles == 6.0)
    assert(banned())
    assert(banned(nearestOurBuildingTiles = 0.0))
    assert(banned(nearestOurBuildingTiles = 5.99))
    assert( ! banned(nearestOurBuildingTiles = 6.0))
    assert( ! banned(nearestOurBuildingTiles = 6.1))
    assert( ! banned(nearestOurBuildingTiles = Double.PositiveInfinity))
    assert( ! banned(enemyIsZerg = false))
  }

  test("a strong army clear of static defense does not retreat at all (owner order 2026-12-30)") {
    // 15+ combat units, ASU strictly above 300 (reliable read),
    // and farther than twelve tiles from the nearest enemy
    // ground-defense building: no static field justifies the
    // retreat, and the army is strong enough that token-local
    // judgment flips must not march it home. Inside the static
    // band the standoff/judgment verdicts own the hull again.
    def banned(combatUnits: Int = 15, armyStrengthUnits: Double = 301.0, nearestStaticTiles: Double = 13.0): Boolean =
      RetreatExceptions.strongAdvanceApplies(combatUnits, armyStrengthUnits, nearestStaticTiles)
    // Army floor and ASU line come from ArmyStrength.strongAdvantage
    // (single home, review fix): same 15 / 300 flips as the global
    // gate, inclusive at 300. Only the static band lives here.
    assert(Information.Battles.ArmyStrength.strongAdvantageMinCombatUnits == 15)
    assert(Information.Battles.ArmyStrength.strongAdvantageMinArmyStrengthUnits == 300.0)
    assert(RetreatExceptions.strongAdvanceStaticDistTiles == 12.0)
    assert(banned())
    assert(banned(combatUnits = 40, armyStrengthUnits = 1000.0, nearestStaticTiles = Double.PositiveInfinity))
    assert(banned(nearestStaticTiles = 12.01))
    assert(banned(armyStrengthUnits = 300.0))
    assert( ! banned(combatUnits = 14))
    assert( ! banned(armyStrengthUnits = 299.9))
    assert( ! banned(nearestStaticTiles = 12.0))
    assert( ! banned(nearestStaticTiles = 5.0))
  }

  test("PvT: no retreat with eleven-plus combat units while a Siege Tank sits inside eighteen tiles of the natural choke (owner order 2026-12-30)") {
    // The tank at the natural choke is shelling the expansion
    // itself: with a real army (>10 combat units) the line
    // stands and answers instead of backing off the natural.
    // Strictly inside eighteen tiles; ten units is not enough.
    def banned(enemyIsTerran: Boolean = true, combatUnits: Int = 11, nearestTankToNaturalChokeTiles: Double = 17.0): Boolean =
      RetreatExceptions.pvtNaturalTankGuardApplies(enemyIsTerran, combatUnits, nearestTankToNaturalChokeTiles)
    assert(RetreatExceptions.pvtNaturalTankGuardTiles == 18.0)
    assert(RetreatExceptions.pvtNaturalTankGuardMinCombatUnits == 10)
    assert(banned())
    assert(banned(combatUnits = 40, nearestTankToNaturalChokeTiles = 0.0))
    assert(banned(nearestTankToNaturalChokeTiles = 17.99))
    assert( ! banned(nearestTankToNaturalChokeTiles = 18.0))
    assert( ! banned(combatUnits = 10))
    assert( ! banned(combatUnits = 3))
    assert( ! banned(enemyIsTerran = false))
    assert( ! banned(nearestTankToNaturalChokeTiles = Double.PositiveInfinity))
  }

  test("a ready healthy hull beside our defense building never retreats (owner order 2026-12-31)") {
    // BetaStar trace f8448: dragoons stood at our Photon Cannon
    // under attack cycling CoverFire/Retreat without firing.
    // Within four tiles of a friendly defense building, gun
    // cooling six frames or less, totalHp 40+: the cannon's
    // cover fight owns the hull - no retreat completes.
    def hold(distTiles: Double = 4.0, cooldown: Int = 6, totalHp: Int = 40, attackingWarrior: Boolean = true): Boolean =
      RetreatExceptions.coverFireHoldApplies(distTiles, cooldown, totalHp, attackingWarrior)
    assert(RetreatExceptions.coverFireHoldTiles == 4.0)
    assert(RetreatExceptions.coverFireHoldMaxCooldown == 6)
    assert(RetreatExceptions.coverFireHoldMinTotalHp == 40)
    assert(hold())
    assert(hold(distTiles = 0.0, cooldown = 0, totalHp = 180))
    assert( ! hold(distTiles = 4.1))
    assert( ! hold(cooldown = 7))
    assert( ! hold(totalHp = 39))
    assert( ! hold(distTiles = Double.PositiveInfinity))
    // Weaponless/worker hulls never claim the hold.
    assert( ! hold(attackingWarrior = false))
  }

  test("PvT without sieged tanks: a healthy eval-winning warrior never retreats (owner order 2026-12-31)") {
    // Iron trace f7434+: barracks down, ASU 307, army still
    // cycled AttackWalk/Retreat instead of pressing. At
    // ASU>=110 with local eval>=0.8 and a healthy hull, the
    // retreat is off - unless a sieged tank already stands
    // (unsieged tanks do not stop the press).
    def hold(enemyTerran: Boolean = true, asu: Double = 110.0, eval: Double = 0.8,
             totalHp: Int = 50, siegedTank: Boolean = false, isWarrior: Boolean = true, canFire: Boolean = true): Boolean =
      RetreatExceptions.pvtNoSiegeHoldApplies(enemyTerran, asu, eval, totalHp, siegedTank, isWarrior, canFire)
    assert(RetreatExceptions.pvtNoSiegeHoldMinArmyStrengthUnits == 110.0)
    assert(RetreatExceptions.pvtNoSiegeHoldMinCombatEval == 0.8)
    assert(RetreatExceptions.pvtNoSiegeHoldMinTotalHp == 50)
    assert(hold())
    assert(hold(asu = 307.0, eval = 1.5, totalHp = 160))
    assert( ! hold(asu = 109.9))
    assert( ! hold(eval = 0.79))
    assert( ! hold(totalHp = 49))
    assert( ! hold(siegedTank = true))
    assert( ! hold(enemyTerran = false))
    assert( ! hold(isWarrior = false))
    // A scarabless Reaver reloads instead of standing to fight.
    assert( ! hold(canFire = false))
  }

  test("healthy PvT dragoons never retreat without a tank near (owner order 2027-01-01)") {
    // Iron trace GAME_3E7E34B7 f14913-15156: dragoons cycled
    // Fight(No)/Retreat <-> Abuse <-> RallyToPack for 1500+
    // frames at healthy hulls - judgment skim vs mech flipped
    // the verdict on every range-edge poke. At 80+ total HP
    // with no tank inside sixteen ground tiles, a dragoon
    // stands unless a combat unit is inside nine tiles while
    // locally losing (eval < 1.5).
    def hold(isDragoon: Boolean = true, enemyTerran: Boolean = true, totalHp: Int = 80,
             nearestTankGroundTiles: Double = Double.PositiveInfinity,
             nearestCombatTiles: Double = Double.PositiveInfinity, combatEval: Double = 0.0): Boolean =
      RetreatExceptions.pvtDragoonHoldApplies(isDragoon, enemyTerran, totalHp, nearestTankGroundTiles, nearestCombatTiles, combatEval)
    assert(RetreatExceptions.pvtDragoonHoldMinTotalHp == 80)
    assert(RetreatExceptions.pvtDragoonHoldTankTiles == 16.0)
    assert(RetreatExceptions.pvtDragoonHoldCombatTiles == 9.0)
    assert(RetreatExceptions.pvtDragoonHoldMinCombatEval == 1.5)
    assert(hold())
    assert(hold(totalHp = 160, nearestTankGroundTiles = 17.0, nearestCombatTiles = 20.0))
    assert(hold(nearestCombatTiles = 5.0, combatEval = 1.5))
    assert( ! hold(totalHp = 79))
    assert( ! hold(nearestTankGroundTiles = 16.0))
    assert(hold(nearestTankGroundTiles = 16.01))
    assert( ! hold(nearestCombatTiles = 9.0, combatEval = 1.49))
    assert( ! hold(nearestCombatTiles = 5.0, combatEval = 0.0))
    assert( ! hold(isDragoon = false))
    assert( ! hold(enemyTerran = false))
  }

  test("at combat eval five or more retreat is forbidden (owner order 2027-01-01)") {
    // BetaStar trace f16123: SquadChokeRetreat marched the
    // whole squad out of the choke at CE:10.00 - one fleeing
    // hull stamps the squad, and no hard hold read the local
    // crush. At CE >= 5 the retreat verdict is off outright.
    def hold(isWarrior: Boolean = true, canFire: Boolean = true, brainOwned: Boolean = false,
             isFlying: Boolean = false, combatEval: Double = 5.0): Boolean =
      RetreatExceptions.crushingEvalHoldApplies(isWarrior, canFire, brainOwned, isFlying, combatEval)
    assert(RetreatExceptions.crushingEvalMinCombatEval == 5.0)
    assert(hold())
    assert(hold(combatEval = 10.0))
    assert( ! hold(combatEval = 4.99))
    assert( ! hold(combatEval = 1.0))
    assert( ! hold(isWarrior = false))
    // Hulls that cannot fire (scarabless Reaver, birdless
    // Carrier) still reload/retreat; brain-owned DTs keep
    // their own survival legs; flyers keep air doctrines.
    assert( ! hold(canFire = false))
    assert( ! hold(brainOwned = true))
    assert( ! hold(isFlying = true))
  }
}
