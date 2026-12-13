package Micro.Actions.Combat.Decisioning.Kiting

import org.scalatest.funsuite.AnyFunSuite

/**
 * Posture holds never own vetoed frames (rule 11 + invariant I2):
 * marginHold/crowdedHold say no to the plant, and the fallback they
 * name is the yield - a StandDown that steals a vetoed frame stands
 * the hull under the blades with a loaded gun instead (DragZeal_v_Zeal
 * 2026-12-13: 143 blocked dragoon episodes, deaths standing with
 * loaded guns, KiteHold<->KiteAway flap). Holds yield vetoed frames to
 * the ladder's Away; the dying spend-first branch keeps them (spend,
 * then run).
 */
class KitePostureSuite extends AnyFunSuite {

  private val dragoon = KiteProfiles.DragoonVsZealots

  private var nextUnitId = 20000

  private def base: KiteSituation = {
    nextUnitId += 1
    KiteSituation(
      unitId = nextUnitId,
      isDragoon = true,
      isMelee = false,
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = true,
      meleeChase = true,
      gunsNear = true,
      hydraClosing = false,
      meleeNearMargin = true,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = true,
      contactCloseKite = true,
      meleeClose27 = true,
      meleeVeryClose25 = true,
      meleeInContactRadius = true,
      nearestEnemyTiles = 2.0,
      enemyCanAttackWithBonus = true,
      ownRangeTiles = 4.0,
      noFriendlyZealots = true,
      clearWithin2Tiles = false,
      nothingReachesWithBonus = false,
      victimInRange = true,
      preyVictim = false,
      outrangedVictim = false,
      fullyHealthy = false,
      cooldownLeft = 10,
      shieldWound = 0,
      shieldPoints = 80,
      maxShields = 80,
      totalHealth = 180,
      hitPoints = 100,
      hasHittable = false,
      hasVictim = true,
      nearestMeleeTiles = 5.0,
      edgeTiles = 3.3,
      atEdge = false,
      fastestBladeSpeed = 2.0,
      unitTopSpeed = 2.0,
      dragoonMatesHpTotal = 0,
      dragoonMatesCount = 0,
      hasDesignatedChaser = false,
      chaserGapPx = 0.0,
      chaserRangePx = 0.0,
      chaserClosingPxPerFrame = 0.0,
      chaserFacingUs = false,
      isVultureChaser = false,
      chaserTopSpeedPxPerFrame = 0.0,
      ownRangeVsChaserPx = 0.0,
      brakingGlidePx = 16.0,
      latencyFrames = 2,
      templarNear = false,
      anchorIsBuilding = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 0,
      matesInMargin = 0,
      packIntact = false,
      attackingMelee = false,
      victimStill = false,
      victimFacingAway = false,
      framesSinceDamage = 0,
      zealotPackHpTotal = 0,
      zealotPackCount = 0,
      squadKiteOrdered = false,
      localSkimRatio = 0.0)
  }

  private def hold(f: KiteSituation): Option[KiteVerdict] =
    KitePosture.hold(dragoon, zergRules = false, pvpRules = true, terranPure = false, f)

  test("a fresh loaded PvP hull holds its fire when the margin is clear") {
    // Regression pin: healthy gun, shields whole, blades near but the
    // slowlot margin intact - the hold owns the frame as before.
    assert(hold(base) == Some(StandDown))
  }

  test("no hold owns a margin-blocked frame") {
    // The veto names the yield: a blown slowlot margin hands the frame
    // to the ladder's Away instead of standing it under the blades.
    assert(hold(base.copy(marginHold = true)) == None)
  }

  test("no hold owns a crowd-blocked frame") {
    // Same pair for the pack veto: more than three slow blades inside
    // three tiles yield instead of posing.
    assert(hold(base.copy(crowdedHold = true)) == None)
  }

  test("a cooling healthy hull holds its volley in range when clear") {
    // Regression pin for the second StandDown: cooling gun, whole hull,
    // victim hittable - the volley hold owns the frame as before. Melee
    // contact and melee nearby kill the neighbouring branches, so only
    // the volley hold can fire.
    val cooling = base.copy(
      cooldownLeft = 25,
      totalHealth = 150,
      hasHittable = true,
      hasMeleeNearby = true,
      meleeContactHold = true)
    assert(hold(cooling) == Some(StandDown))
  }

  test("the cooling hold yields vetoed frames too") {
    // Same veto pair one branch down: a vetoed cooling hull falls
    // through to the Away instead of standing its slot down.
    val cooling = base.copy(
      cooldownLeft = 25,
      totalHealth = 150,
      hasHittable = true,
      hasMeleeNearby = true,
      meleeContactHold = true)
    assert(hold(cooling.copy(marginHold = true)) == None)
    assert(hold(cooling.copy(crowdedHold = true)) == None)
  }

  test("the dying spend-first branch keeps vetoed frames") {
    // Scope pin: a dying hull spends its loaded shot, then runs - the
    // spend-first intent outlives the veto (the execution gate is a
    // separate question). Contact kills the neighbouring holds, near
    // death kills the plant, so only the dying branch can fire.
    val dying = base.copy(
      cooldownLeft = 0,
      shieldPoints = 0,
      totalHealth = 100,
      hitPoints = 20,
      hasHittable = true,
      hasMeleeNearby = false,
      meleeContactHold = true,
      nearestMeleeTiles = 10.0)
    assert(hold(dying) == Some(HoldVolley))
    assert(hold(dying.copy(marginHold = true)) == Some(HoldVolley))
  }
}
